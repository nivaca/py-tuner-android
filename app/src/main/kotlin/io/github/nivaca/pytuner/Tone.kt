// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El tono de referencia: una nota que suena por el altavoz, para afinar de
 * oído, como tone.py de py-tuner.
 *
 * Como la orden que da un tono de pianito (Axel Stevens). El tono no es un
 * seno puro sino una cuerda pulsada sintética, unos pocos armónicos que se
 * apagan, que se compara mejor de oído con un instrumento de cuerda. Suena a
 * la frecuencia exacta del objetivo: el La de referencia, la desviación propia
 * de la nota y, con cejilla, la cuerda pisada.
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
