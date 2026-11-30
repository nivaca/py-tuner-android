// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El tono de referencia y el diapasón: una nota que suena por el altavoz,
 * para afinar de oído, como tone.py de py-tuner.
 *
 * Como la orden que da un tono de pianito (Axel Stevens). El tono no es un
 * seno puro sino una cuerda pulsada sintética, unos pocos armónicos que se
 * apagan, que se compara mejor de oído con un instrumento de cuerda. Suena a
 * la frecuencia exacta del objetivo: el La de referencia, la desviación propia
 * de la nota y, con cejilla, la cuerda pisada.
 *
 * El diapasón (Fork) es un tono que no se apaga: suena hasta que se detiene,
 * y su nota cambia mientras suena sin cortarse. Casi un seno, con dos
 * armónicos débiles que dejan oír las notas graves en un altavoz pequeño.
 */
package io.github.nivaca.pytuner

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

object Tone {
    const val RATE = 48000
    // La subida y la bajada del principio y el final (segundos), para que no chasquee
    const val FADE = 0.005

    /** A plucked-string tone of FREQUENCY Hz, SECONDS long, at most VOLUME (0..1). */
    fun pluck(frequency: Double, seconds: Double = 3.0, rate: Int = RATE, volume: Double = 0.3): FloatArray {
        val n = (seconds * rate).toInt()
        val x = DoubleArray(n)
        for (h in 1..8) {
            val fn = h * frequency
            if (fn > 0.45 * rate) break
            // los armónicos altos, más débiles y más breves
            for (i in 0 until n) {
                val t = i.toDouble() / rate
                x[i] += (1.0 / h) * exp(-(0.6 + 0.4 * h) * t) * sin(2 * PI * fn * t)
            }
        }
        val edge = (FADE * rate).toInt()
        if (edge > 0 && n > 2 * edge) {
            for (i in 0 until edge) {
                val ramp = i.toDouble() / (edge - 1)
                x[i] *= ramp
                x[n - 1 - i] *= ramp
            }
        }
        val peak = x.maxOfOrNull { abs(it) } ?: 0.0
        return FloatArray(n) { (if (peak > 0) volume * x[it] / peak else x[it]).toFloat() }
    }

    private var track: AudioTrack? = null

    /** Plays the tone through the speaker (or the headphones); it stops the one playing, if any. */
    @Synchronized
    fun play(frequency: Double, seconds: Double = 3.0) {
        stop()
        val samples = pluck(frequency, seconds)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 4)
            .build()
        t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        t.play()
        track = t
    }

    /** The note of the tone or the fork: the locked string, or else the note READING shows, or else A4. */
    fun targetMidi(s: Settings, tuner: Tuner, reading: Reading?): Int {
        val string = s.string
        return when {
            string != null && string < tuner.stringMidis.size -> tuner.stringMidis[string]
            reading != null && reading.active && reading.targetMidi != null -> reading.targetMidi
            else -> 69
        }
    }

    /** MIDI moved SEMITONES, within the notes of the fork. */
    fun step(midi: Int, semitones: Int): Int = (midi + semitones).coerceIn(Fork.LOW, Fork.HIGH)

    /** (pitch class, octave) of MIDI as its name is written, moved TRANSPOSE semitones as the names shown are. */
    fun written(midi: Int, transpose: Int = 0): Pair<Int, Int> {
        val w = midi + transpose
        return Pair(Math.floorMod(w, 12), Math.floorDiv(w, 12) - 1)
    }

    /** The note (MIDI) that sounds for the name PITCH_CLASS in OCTAVE, within the notes of the fork. */
    fun sounding(pitchClass: Int, octave: Int, transpose: Int = 0): Int =
        step(12 * (octave + 1) + pitchClass - transpose, 0)

    /** Stops a tone that is playing. */
    @Synchronized
    fun stop() {
        track?.let {
            try { it.stop() } catch (_: IllegalStateException) {}
            it.release()
        }
        track = null
    }
}

/**
 * A tuning fork: a tone that sounds until it is stopped, whose frequency can
 * change while it sounds. render() makes the next samples (the phase goes on
 * from one call to the next, so a change of note does not click); start()
 * and stop() play it through an AudioTrack fed by a thread of its own.
 */
class Fork(val rate: Int = Tone.RATE, val volume: Double = VOLUME) {
    companion object {
        // La fuerza de los armónicos 1, 2 y 3, el volumen, y la subida y bajada (segundos)
        val PARTIALS = doubleArrayOf(1.0, 0.3, 0.12)
        const val VOLUME = 0.25
        const val FADE = 0.03
        // Las notas que puede dar (MIDI): de C1 a C8
        const val LOW = 24
        const val HIGH = 108
        // Muestras por bloque que se escribe en la salida
        const val BLOCK = 1024
    }

    @Volatile var frequency = 440.0
    @Volatile private var target = 0.0  // adonde va la envolvente: 1 sonando, 0 apagándose
    private var phase = 0.0  // en ciclos
    private var gain = 0.0
    private val weights = PARTIALS.map { it / PARTIALS.sum() }
    private var thread: Thread? = null

    val playing: Boolean get() = target > 0

    /** Only for the tests: sound (or fade) without opening the output. */
    internal fun aim(on: Boolean) { target = if (on) 1.0 else 0.0 }
    internal val envelope: Double get() = gain

    /** The next FRAMES samples. */
    fun render(frames: Int): FloatArray {
        val f = frequency
        val goal = target
        val step = 1.0 / maxOf(1, (FADE * rate).toInt())
        val out = FloatArray(frames)
        for (i in 0 until frames) {
            phase = (phase + f / rate) % 1.0
            var x = 0.0
            for ((k, w) in weights.withIndex()) {
                // (los armónicos que pasarían de la mitad de la frecuencia de muestreo no suenan)
                if ((k + 1) * f < 0.45 * rate) x += w * sin(2 * PI * (k + 1) * phase)
            }
            // la envolvente sube o baja en línea recta, FADE de punta a punta
            gain = if (goal > gain) minOf(goal, gain + step) else maxOf(goal, gain - step)
            out[i] = (volume * gain * x).toFloat()
        }
        return out
    }

    /** Starts sounding FREQUENCY (or moves to it, if it already sounds). */
    @Synchronized
    fun start(frequency: Double) {
        this.frequency = frequency
        target = 1.0
        if (thread != null) return
        val size = maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT), BLOCK * 4 * 2)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(size)
            .build()
        track.play()
        // El hilo escribe bloques mientras suena, y después de callar deja sonar la bajada
        thread = Thread({
            try {
                while (target > 0 || gain > 0) {
                    val block = render(BLOCK)
                    track.write(block, 0, block.size, AudioTrack.WRITE_BLOCKING)
                }
            } finally {
                try { track.stop() } catch (_: IllegalStateException) {}
                track.release()
            }
        }, "py-tuner fork").apply { isDaemon = true; start() }
    }

    /** Fades the fork out; the thread closes the output when it is silent. */
    @Synchronized
    fun stop() {
        target = 0.0
        thread?.join(500)
        thread = null
    }
}
