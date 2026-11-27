// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Solo en la versión de depuración: cuánto tarda el análisis de un cuadro en el teléfono, sin ventana.
 *
 *     adb push app-debug.apk /data/local/tmp/b.apk
 *     adb shell CLASSPATH=/data/local/tmp/b.apk app_process / io.github.nivaca.pytuner.Bench
 */
package io.github.nivaca.pytuner

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

object Bench {
    private fun tone(f1: Double, seconds: Double, rate: Int): DoubleArray {
        val n = (seconds * rate).toInt()
        val x = DoubleArray(n)
        val b = 1e-4
        val f0 = f1 / sqrt(1 + b)
        for (h in 1..20) {
            val fn = h * f0 * sqrt(1 + b * h * h)
            if (fn > 0.45 * rate) break
            for (i in 0 until n) x[i] += 0.1 / h * exp(-0.5 * sqrt(h.toDouble()) * i / rate) * sin(2 * PI * fn * i / rate + h)
        }
        return x
    }

    private fun ms(block: () -> Unit): Double {
        val times = (0 until 30).map { val t0 = System.nanoTime(); block(); (System.nanoTime() - t0) / 1e6 }
        return times.drop(10).sorted()[10]
    }

    /** The stages of one chromatic frame at 110 Hz, one by one. */
    private fun stages() {
        val rate = 48000.0
        val det = Detector(rate = rate, fmin = 23.4, fmax = 1720.0)
        val x = tone(110.0, 1.0, 48000).copyOfRange(0, det.history)
        println("highpass ${x.size}: %.1f ms".format(ms { Pitch.highpass(x, rate, 16.0) }))
        val coarse = x.copyOfRange(x.size - det.coarseSize, x.size)
        println("coarse ${coarse.size}: %.1f ms".format(ms { Pitch.coarsePeriod(coarse, rate, det.fmin, det.fmax) }))
        println("chooseOctave: %.1f ms".format(ms { Pitch.chooseOctave(x, rate, 110.0, det.fmin, det.fmax, 16.0) }))
        println("prominence 20945: %.1f ms".format(ms { Pitch.prominence(x, rate, from = x.size - 20945, count = 20945) }))
        val fine = x.copyOfRange(x.size - det.fineSize(110.0), x.size)
        println("refine ${fine.size}: %.1f ms".format(ms { Pitch.refine(fine, rate, 110.0) }))
        println("rfft 65536: %.1f ms".format(ms { Fft.rfft(x, 65536) }))
    }

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.firstOrNull() == "stages") return stages()
        val rate = 48000
        for ((label, s, f) in listOf(
            Triple("chromatic A2", Settings(), 110.0),
            Triple("guitar E2", Settings(instrument = "guitar"), 82.41),
            Triple("bass E1", Settings(instrument = "bass"), 41.2),
            Triple("chromatic E1", Settings(), 41.2),
            Triple("violin A4", Settings(instrument = "violin"), 440.0),
        )) {
            val tuner = Tuner(s, rate)
            val x = tone(f, 3.0, rate)
            val step = (Tuner.HOP * rate).toInt()
            val times = mutableListOf<Double>()
            var end = tuner.history
            var r = Reading()
            while (end <= x.size) {
                val t0 = System.nanoTime()
                r = tuner.analyze(x.copyOfRange(end - tuner.history, end), end.toDouble() / rate)
                times.add((System.nanoTime() - t0) / 1e6)
                end += step
            }
            val warm = times.drop(times.size / 3).sorted()
            println("%-14s history %6d  median %6.1f ms  p90 %6.1f ms  -> %s %+.2f c".format(label, tuner.history,
                warm[warm.size / 2], warm[warm.size * 9 / 10], r.targetMidi?.let { Notes.fullName(it) }, r.cents))
        }
    }
}
