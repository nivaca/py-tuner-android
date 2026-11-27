// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El sonido del micrófono y el afinador que lo escucha, como audio.py y la
 * clase LiveTuner de tuner.py en py-tuner.
 *
 * Un hilo lee el micrófono (AudioRecord, en muestras de coma flotante) y las
 * deja en un búfer circular; otro, cada 25 ms, analiza las más recientes y
 * alimenta el estroboscopio con las que no había visto, y deja la lectura en
 * `reading`, de donde la ventana la toma al dibujar.
 */
package io.github.nivaca.pytuner

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import kotlin.math.max
import kotlin.math.min

/** The newest samples of the microphone, in a ring that keeps SECONDS of them. */
class RingBuffer(capacity: Int) {
    private val data = DoubleArray(capacity)
    /** How many samples have come in since the start. */
    @Volatile var total = 0L
        private set

    @Synchronized
    fun add(x: FloatArray, count: Int) {
        var t = total
        for (i in 0 until count) {
            data[(t % data.size).toInt()] = x[i].toDouble()
            t++
        }
        total = t
    }

    /** The COUNT samples that end at sample END (fewer if not so many came in, or the ring forgot them). */
    @Synchronized
    fun window(end: Long, count: Int): DoubleArray {
        val n = min(count.toLong(), min(end, data.size.toLong())).toInt()
        val start = end - n
        return DoubleArray(n) { data[((start + it) % data.size).toInt()] }
    }

    fun latest(count: Int): DoubleArray = window(total, count)
}

class Listener(private val context: Context, settings: Settings) {
    companion object {
        // la frecuencia que se pide; si el teléfono no la da, la que tenga
        val RATES = intArrayOf(48000, 44100)
        const val SECONDS = 4
    }

    var rate = 48000
        private set
    // (se hacen al abrir el micrófono, con la frecuencia que dé)
    lateinit var tuner: Tuner
        private set
    lateinit var strobe: Strobe
        private set
    private var current: Settings = settings.validated()
    lateinit var buffer: RingBuffer
        private set
    @Volatile var reading = Reading()
        private set
    @Volatile var error: String? = null
        private set
    /** A short description of the input: its source and its rate. */
    var description = ""
        private set
    private var record: AudioRecord? = null
    @Volatile private var running = false
    private var capture: Thread? = null
    private var analysis: Thread? = null
    private val lock = Object()
    private var inharmonicity = 0.0

    val settings get() = current

    /** Whether the microphone is open (and so the tuner, the strobe and the buffer exist). */
    fun isTuning() = this::tuner.isInitialized && this::buffer.isInitialized

    fun configure(s: Settings) = synchronized(lock) {
        current = s.validated()
        if (!this::tuner.isInitialized) return@synchronized
        tuner.configure(s)
        if (tuner.settings.strobeMode != strobe.mode) {
            strobe.mode = tuner.settings.strobeMode
            strobe.reset()
        }
    }

    /** Opens the microphone and starts listening; an exception if it cannot be opened. */
    @SuppressLint("MissingPermission")  // (la ventana pide el permiso antes)
    fun start() {
        val raw = settings.source == "raw"
        val unprocessed = raw && (context.getSystemService(AudioManager::class.java)
            ?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true")
        // Sin procesar, si el teléfono lo tiene; si no, el del reconocimiento de voz, que no lleva control de
        // ganancia ni supresión de ruido; o el micrófono tal como el teléfono lo trata.
        val source = when {
            unprocessed -> MediaRecorder.AudioSource.UNPROCESSED
            raw -> MediaRecorder.AudioSource.VOICE_RECOGNITION
            else -> MediaRecorder.AudioSource.MIC
        }
        var opened: AudioRecord? = null
        for (r in RATES) {
            val min = AudioRecord.getMinBufferSize(r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            if (min <= 0) continue
            val rec = try {
                AudioRecord(source, r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT,
                    max(min, r / 10 * 4))
            } catch (_: IllegalArgumentException) { continue }
            if (rec.state == AudioRecord.STATE_INITIALIZED) {
                opened = rec
                rate = r
                break
            }
            rec.release()
        }
        val rec = opened ?: throw IllegalStateException("the microphone cannot be opened")
        record = rec
        tuner = Tuner(current, rate)
        strobe = Strobe(rate.toDouble(), tuner.settings.strobeMode)
        buffer = RingBuffer(rate * SECONDS)
        description = when (source) {
            MediaRecorder.AudioSource.UNPROCESSED -> "unprocessed"
            MediaRecorder.AudioSource.VOICE_RECOGNITION -> "voice recognition"
            else -> "mic"
        } + " · $rate Hz"
        rec.startRecording()
        running = true
        capture = Thread({ captureLoop(rec) }, "py-tuner capture").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        analysis = Thread({ analysisLoop() }, "py-tuner analysis").apply { start() }
    }

    fun stop() {
        running = false
        capture?.join(1000)
        analysis?.join(2000)
        capture = null
        analysis = null
        record?.let {
            try { it.stop() } catch (_: IllegalStateException) {}
            it.release()
        }
        record = null
    }

    private fun captureLoop(rec: AudioRecord) {
        val chunk = FloatArray(rate / 100)
        while (running) {
            val n = rec.read(chunk, 0, chunk.size, AudioRecord.READ_BLOCKING)
            if (n > 0) buffer.add(chunk, n)
            else if (n < 0) {
                error = "AudioRecord error $n"
                break
            }
        }
    }

    /** Feeds the strobe the samples not seen before, points it at the reading's target, and puts its bands in
     * the reading. */
    private fun withStrobe(fresh: DoubleArray, r: Reading): Reading {
        strobe.feed(fresh)
        if (r.active && r.harmonics >= 4) {
            // la inarmonicidad, alisada: la de un cuadro solo tiembla
            inharmonicity += 0.1 * (r.inharmonicity - inharmonicity)
        }
        strobe.setTarget(if (r.active) r.targetFrequency else 0.0, inharmonicity)
        return r.copy(strobe = strobe.bands())
    }

    private fun analysisLoop() {
        var seen = 0L
        val hopMs = (Tuner.HOP * 1000).toLong()
        while (running) {
            val began = SystemClock.uptimeMillis()
            val total = buffer.total
            if (total == seen) {
                SystemClock.sleep(hopMs / 2)
                continue
            }
            val fresh = min(total - seen, (rate * SECONDS).toLong()).toInt()
            seen = total
            try {
                val r = synchronized(lock) {
                    val samples = buffer.window(total, tuner.history)
                    val read = tuner.analyze(samples, total.toDouble() / rate)
                    withStrobe(buffer.window(total, fresh), read)
                }
                reading = r
            } catch (e: Exception) {
                // un fallo del análisis se muestra, no mata el hilo
                error = "${e.javaClass.simpleName}: ${e.message}"
            }
            // Se espera lo que falte para el próximo cuadro, contando lo que tardó éste. (py-tuner espera al próximo
            // múltiplo de 25 ms; en un teléfono un cuadro puede tardar algo más que eso, y entonces esperaría casi
            // otro entero: aquí el siguiente empieza en seguida.)
            val wait = began + hopMs - SystemClock.uptimeMillis()
            if (wait > 0) SystemClock.sleep(wait)
        }
    }
}
