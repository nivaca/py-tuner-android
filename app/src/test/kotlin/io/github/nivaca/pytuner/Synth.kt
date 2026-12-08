// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Lo común de las pruebas: cuerdas sintéticas de frecuencia conocida, como
 * conftest.py de py-tuner.
 */
package io.github.nivaca.pytuner

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val RATE = 48000

/** A plucked-string tone whose FIRST PARTIAL is exactly F1 Hz.
 *
 * Partials at n·f0·√(1+B·n²) with amplitude 1/n (the first scaled by FUNDAMENTAL), each decaying a little faster
 * than the one below, random phases, and white noise SNR_DB below the signal (null: no noise). */
fun string(f1: Double, seconds: Double = 1.0, rate: Int = RATE, b: Double = 1e-4, harmonics: Int = 20,
           fundamental: Double = 1.0, snrDb: Double? = 40.0, decay: Double = 0.5, seed: Long = 0,
           attack: Boolean = false): DoubleArray {
    val rng = Random(seed)
    val n = (seconds * rate).toInt()
    val f0 = f1 / sqrt(1 + b)
    val x = DoubleArray(n)
    for (h in 1..harmonics) {
        val fn = h * f0 * sqrt(1 + b * h * h)
        if (fn > 0.45 * rate) break
        val a = (if (h == 1) fundamental else 1.0) / h
        val phase = rng.nextDouble() * 2 * PI
        val d = decay * sqrt(h.toDouble())
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            x[i] += a * exp(-d * t) * sin(2 * PI * fn * t + phase)
        }
    }
    if (attack) for (i in 0 until n) x[i] *= min(1.0, i.toDouble() / rate * 200)
    val peak = x.maxOf { abs(it) }
    for (i in 0 until n) x[i] *= 0.5 / peak
    if (snrDb != null) {
        val power = x.sumOf { it * it } / n / 10.0.pow(snrDb / 10)
        val sd = sqrt(power)
        for (i in 0 until n) x[i] += rng.nextGaussian() * sd
    }
    return x
}

fun sine(f: Double, seconds: Double = 1.0, amplitude: Double = 0.5, phase: Double = 0.0, rate: Int = RATE) =
    DoubleArray((seconds * rate).toInt()) { amplitude * sin(2 * PI * f * it / rate + phase) }

fun cents(f: Double, ref: Double) = 1200 * ln(f / ref) / ln(2.0)

fun DoubleArray.tail(n: Int) = copyOfRange(max(0, size - n), size)

/** A plucked bass E1 heard through a phone's microphone: LEAD seconds of the room's white noise, then the string
 * for SECONDS, through a high-pass at CORNER Hz of ORDER (the microphone), with the noise SNR_DB below the first
 * second of the note. The string starts DRIFT cents sharp and settles; its upper partials, which a stiff string
 * (B) puts sharp, die first. Its first partial is F1. */
fun phoneBass(f1: Double = 41.2034, corner: Double = 200.0, order: Int = 4, snrDb: Double = 20.0,
              b: Double = 3e-4, drift: Double = 8.0, lead: Double = 1.0, seconds: Double = 4.0,
              seed: Long = 1): DoubleArray {
    val rng = Random(seed)
    val rate = RATE.toDouble()
    val pre = (lead * RATE).toInt()
    val n = pre + (seconds * RATE).toInt()
    val x = DoubleArray(n)
    val f0 = f1 / sqrt(1 + b)
    for (h in 1..40) {
        val fn = h * f0 * sqrt(1 + b * h * h)
        if (fn > 0.45 * rate) break
        val a = 1.0 / h.toDouble().pow(0.7)
        val tau = 3.0 / (1 + 0.25 * h)
        var phase = rng.nextDouble() * 2 * PI
        for (i in pre until n) {
            val t = (i - pre) / rate
            phase += 2 * PI * fn * 2.0.pow(drift * exp(-t / 0.4) / 1200) / rate
            x[i] += a * exp(-t / tau) * min(1.0, t * 300) * sin(phase)
        }
    }
    val y = Pitch.highpass(x, rate, corner, order)
    var p = 0.0
    for (i in pre until min(n, pre + RATE)) p += y[i] * y[i]
    val g = 0.03 / sqrt(p / min(RATE, n - pre))  // unos -30 dBFS en el primer segundo
    val sd = 0.03 / 10.0.pow(snrDb / 20)
    return DoubleArray(n) { y[it] * g + rng.nextGaussian() * sd }
}

/** A string whose first partial F1 wavers DEPTH cents, BEAT times a second, while the others hold still.
 *
 * So beats the fundamental of a real string (its two planes of vibration, the body); the first partial is the
 * loudest, as through a good microphone. */
fun wavering(f1: Double = 110.0, seconds: Double = 3.0, b: Double = 2e-4, depth: Double = 4.0, beat: Double = 3.0,
             seed: Long = 2): DoubleArray {
    val rng = Random(seed)
    val n = (seconds * RATE).toInt()
    val f0 = f1 / sqrt(1 + b)
    val x = DoubleArray(n)
    for (h in 1..12) {
        val fn = h * f0 * sqrt(1 + b * h * h)
        val start = rng.nextDouble() * 2 * PI
        val a = (if (h == 1) 2.0 else 1.0) / h
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            var phase = 2 * PI * fn * t + start
            // la frecuencia se mece ±DEPTH cents: su fase, integrada
            if (h == 1) phase += fn * (2.0.pow(depth / 1200) - 1) * sin(2 * PI * beat * t) / beat
            x[i] += a * exp(-0.3 * t) * sin(phase)
        }
    }
    val peak = x.maxOf { abs(it) }
    for (i in 0 until n) x[i] = x[i] * 0.5 / peak + rng.nextGaussian() * 0.002
    return x
}
