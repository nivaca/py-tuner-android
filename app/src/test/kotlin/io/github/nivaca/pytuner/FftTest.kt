// SPDX-License-Identifier: GPL-3.0-or-later
/* La transformada rápida, comparada con la de la definición. */
package io.github.nivaca.pytuner

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class FftTest {
    @Test
    fun rfftMatchesTheDefinition() {
        val rng = Random(3)
        val x = DoubleArray(100) { rng.nextGaussian() }
        val n = 256
        val s = Fft.rfft(x, n)
        for (k in 0..n / 2) {
            var re = 0.0
            var im = 0.0
            for (j in x.indices) {
                re += x[j] * cos(-2 * PI * k * j / n)
                im += x[j] * sin(-2 * PI * k * j / n)
            }
            assertEquals(re, s.re[k], 1e-9)
            assertEquals(im, s.im[k], 1e-9)
        }
    }

    @Test
    fun irfftUndoesRfft() {
        val rng = Random(4)
        for (n in listOf(2, 4, 64, 4096)) {
            val x = DoubleArray(n) { rng.nextGaussian() }
            val back = Fft.irfft(Fft.rfft(x, n), n)
            for (i in x.indices) assertEquals(x[i], back[i], 1e-10)
        }
    }

    @Test
    fun pow2() {
        assertEquals(1, Fft.pow2(1))
        assertEquals(8192, Fft.pow2(4097))
        assertEquals(4096, Fft.pow2(4096))
    }
}

class PercentileTest {
    @Test
    fun percentileMatchesTheSortedDefinition() {
        val rng = Random(9)
        for (n in listOf(1, 2, 5, 109, 110, 401)) for (q in listOf(0.0, 25.0, 50.0, 73.0, 100.0)) {
            val v = DoubleArray(n) { Math.round(rng.nextGaussian() * 4).toDouble() }  // (con valores repetidos)
            val sorted = v.sortedArray()
            val pos = q / 100 * (n - 1)
            val i = pos.toInt()
            val want = if (i + 1 < n) sorted[i] + (sorted[i + 1] - sorted[i]) * (pos - i) else sorted[i]
            assertEquals("$n $q", want, Pitch.percentile(v.copyOf(), q), 1e-12)
        }
    }
}
