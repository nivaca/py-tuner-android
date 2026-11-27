// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * La transformada rápida de Fourier de una señal real, lo que numpy.fft hace
 * en py-tuner (rfft e irfft), para tamaños que son potencias de dos.
 *
 * Una señal real de N muestras se transforma como una compleja de N/2 (las
 * muestras pares en la parte real, las impares en la imaginaria), y el
 * resultado se separa después: la mitad del trabajo de una compleja de N.
 * Las tablas de los giros se guardan por tamaño, porque el análisis repite
 * los mismos tamaños cuarenta veces por segundo.
 */
package io.github.nivaca.pytuner

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A spectrum: the real and imaginary parts of bins 0..N/2. */
class Spectrum(val re: DoubleArray, val im: DoubleArray) {
    val size get() = re.size
    // (sqrt y no Math.hypot, que en Android es varias veces más lenta; aquí no hay valores que desborden)
    fun magnitude(k: Int): Double = kotlin.math.sqrt(re[k] * re[k] + im[k] * im[k])
    fun magnitudes(): DoubleArray = DoubleArray(size) { magnitude(it) }
}

object Fft {
    private class Plan(val n: Int) {
        // cos y sin de 2πk/n, k < n/2, y el orden de los bits invertidos
        val cos = DoubleArray(n / 2) { cos(2 * PI * it / n) }
        val sin = DoubleArray(n / 2) { sin(2 * PI * it / n) }
        val reversed = IntArray(n).also { rev ->
            var bits = 0
            while ((1 shl bits) < n) bits++
            for (i in 0 until n) {
                var r = 0
                var v = i
                for (b in 0 until bits) { r = (r shl 1) or (v and 1); v = v shr 1 }
                rev[i] = r
            }
        }
    }

    private val plans = ConcurrentHashMap<Int, Plan>()
    private fun plan(n: Int) = plans.getOrPut(n) { Plan(n) }

    /** The smallest power of two that is at least N. */
    fun pow2(n: Int): Int {
        var size = 1
        while (size < n) size = size shl 1
        return size
    }

    /** En el sitio: la transformada compleja de (RE, IM), de tamaño potencia de dos; INVERSE sin el 1/n. */
    private fun complex(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        if (n <= 1) return
        val p = plan(n)
        for (i in 0 until n) {
            val j = p.reversed[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        val sign = if (inverse) 1.0 else -1.0
        var len = 2
        while (len <= n) {
            val half = len / 2
            val step = n / len
            var start = 0
            while (start < n) {
                var k = 0
                for (j in start until start + half) {
                    val wr = p.cos[k]
                    val wi = sign * p.sin[k]
                    val a = j + half
                    val xr = re[a] * wr - im[a] * wi
                    val xi = re[a] * wi + im[a] * wr
                    re[a] = re[j] - xr; im[a] = im[j] - xi
                    re[j] += xr; im[j] += xi
                    k += step
                }
                start += len
            }
            len = len shl 1
        }
    }

    /** numpy.fft.rfft(X, N): the spectrum of X cut or padded with zeros to N samples (N a power of two, ≥ 2). */
    fun rfft(x: DoubleArray, n: Int, from: Int = 0, count: Int = x.size - from): Spectrum {
        require(n >= 2 && n and (n - 1) == 0) { "the size must be a power of two" }
        val h = n / 2
        val zr = DoubleArray(h)
        val zi = DoubleArray(h)
        val used = minOf(count, n)
        for (i in 0 until used) {
            if (i and 1 == 0) zr[i shr 1] = x[from + i] else zi[i shr 1] = x[from + i]
        }
        complex(zr, zi, false)
        val re = DoubleArray(h + 1)
        val im = DoubleArray(h + 1)
        val p = plan(n)
        for (k in 0..h) {
            val a = k % h
            val b = (h - k) % h
            // Fe = (Z[k] + conj(Z[h-k]))/2, Fo = (Z[k] - conj(Z[h-k]))/(2i)
            val er = 0.5 * (zr[a] + zr[b]); val ei = 0.5 * (zi[a] - zi[b])
            val or = 0.5 * (zi[a] + zi[b]); val oi = -0.5 * (zr[a] - zr[b])
            // W^k = e^{-2πik/n}
            val wr = if (k < h) p.cos[k] else -1.0
            val wi = if (k < h) -p.sin[k] else 0.0
            re[k] = er + or * wr - oi * wi
            im[k] = ei + or * wi + oi * wr
        }
        return Spectrum(re, im)
    }

    /** numpy.fft.irfft(SPEC, N): the N real samples whose spectrum is SPEC (bins 0..N/2; the imaginary parts of
     * the first and the last are ignored). */
    fun irfft(spec: Spectrum, n: Int): DoubleArray {
        require(n >= 2 && n and (n - 1) == 0) { "the size must be a power of two" }
        val h = n / 2
        val p = plan(n)
        val zr = DoubleArray(h)
        val zi = DoubleArray(h)
        val xr = spec.re
        val xi = spec.im
        for (k in 0 until h) {
            val ak = if (k == 0) 0.0 else xi[k]
            val bk = if (h - k == h) 0.0 else xi[h - k]
            // Fe = (X[k] + conj(X[h-k]))/2, Fo = (X[k] - conj(X[h-k]))·e^{+2πik/n}/2
            val er = 0.5 * (xr[k] + xr[h - k]); val ei = 0.5 * (ak - bk)
            val dr = 0.5 * (xr[k] - xr[h - k]); val di = 0.5 * (ak + bk)
            val wr = p.cos[k]
            val wi = p.sin[k]
            val or = dr * wr - di * wi
            val oi = dr * wi + di * wr
            // Z = Fe + i·Fo
            zr[k] = er - oi
            zi[k] = ei + or
        }
        complex(zr, zi, true)
        val out = DoubleArray(n)
        val scale = 1.0 / h
        for (k in 0 until h) {
            out[2 * k] = zr[k] * scale
            out[2 * k + 1] = zi[k] * scale
        }
        return out
    }
}
