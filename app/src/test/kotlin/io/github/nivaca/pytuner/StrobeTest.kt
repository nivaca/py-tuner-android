// SPDX-License-Identifier: GPL-3.0-or-later
/* El estroboscopio de verdad: sus bandas se mueven tantas franjas por segundo como cents se aparta el sonido, como
 * test_strobe.py; y lo que la pantalla hace con ellas (Display.kt). */
package io.github.nivaca.pytuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class StrobeTest {
    private fun run(st: Strobe, x: DoubleArray, chunk: Int = 1200): List<List<Band>> {
        val out = mutableListOf<List<Band>>()
        var i = 0
        while (i < x.size) {
            st.feed(x, i, minOf(chunk, x.size - i))
            out.add(st.bands())
            i += chunk
        }
        return out
    }

    /** Stripes per second of BAND over the second half of HISTORY. */
    private fun speed(h: List<List<Band>>, band: Int, seconds: Double): Double {
        val half = h.size / 2
        return (h.last()[band].position - h[half][band].position) / (seconds / 2)
    }

    @Test
    fun vernierBandsMoveOneTwoFourStripesPerCent() {
        for (c in listOf(1.0, -3.0, 0.3)) {
            val st = Strobe(RATE.toDouble(), "vernier")
            st.setTarget(110.0)
            val h = run(st, string(110.0 * 2.0.pow(c / 1200), seconds = 3.0, b = 0.0, decay = 0.1))
            for ((band, mult) in listOf(1, 2, 4).withIndex()) {
                val v = speed(h, band, 3.0)
                assertTrue("$c $band $v", abs(v - c * mult) <= maxOf(0.02, 0.05 * abs(c * mult)))
            }
            assertTrue(h.last().all { it.alpha > 0.9 })
        }
    }

    @Test
    fun inTuneStandsStill() {
        val st = Strobe(RATE.toDouble(), "vernier")
        st.setTarget(196.0)
        assertTrue(abs(speed(run(st, string(196.0, seconds = 2.0, b = 0.0, decay = 0.1)), 2, 2.0)) < 0.02)
    }

    @Test
    fun harmonicBandsFollowAStiffString() {
        // Una cuerda rígida afinada: con su inarmonicidad, las tres parciales se quedan quietas; sin ella, la 3 corre.
        val f = 82.41
        val b = 4e-4
        val x = string(f, seconds = 3.0, b = b, decay = 0.1)
        val st = Strobe(RATE.toDouble(), "harmonics")
        st.setTarget(f, b)
        val h = run(st, x)
        for (i in 0..2) assertTrue(abs(speed(h, i, 3.0)) < 0.05)
        val naive = Strobe(RATE.toDouble(), "harmonics")
        naive.setTarget(f, 0.0)
        val sharp = cents(sqrt(1 + 9 * b), sqrt(1 + b))
        assertEquals(sharp, speed(run(naive, x), 2, 3.0), 0.1 * sharp)
    }

    @Test
    fun noiseFadesTheBands() {
        val rng = Random(0)
        val st = Strobe(RATE.toDouble(), "vernier")
        st.setTarget(220.0)
        assertTrue(run(st, DoubleArray(RATE) { 0.1 * rng.nextGaussian() }).last().all { it.alpha < 0.3 })
    }

    @Test
    fun aNewNoteStartsOverAndNoneDrawsNothing() {
        val st = Strobe(RATE.toDouble())
        st.setTarget(110.0)
        run(st, string(110.0 * 2.0.pow(5.0 / 1200), seconds = 1.0, b = 0.0))
        assertNotEquals(0.0, st.bands()[0].position)
        st.setTarget(110.0 * 2.0.pow(10.0 / 1200))  // (unos cents: la misma nota, el promedio sigue)
        assertNotEquals(0.0, st.bands()[0].position)
        st.setTarget(146.8)
        assertEquals(0.0, st.bands()[0].position, 0.0)
        st.setTarget(0.0)
        assertTrue(st.bands().all { it.alpha == 0.0 })
    }

    @Test
    fun followerExtrapolatesBetweenReadings() {
        val f = Follower()
        f.update(listOf(Band(0.0, 1.0)), 10.0)
        f.update(listOf(Band(0.1, 1.0)), 10.025)  // 4 stripes per second
        assertEquals(0.14, f.phases(10.035)[0].first, 1e-9)
        assertEquals(0.1 + 4 * Follower.LIMIT, f.phases(11.0)[0].first, 1e-9)
        f.update(emptyList(), 11.0)
        assertTrue(f.phases(11.0).isEmpty())
    }

    @Test
    fun needleScales() {
        assertEquals(1.0, Display.needleFraction(50.0, "linear"), 1e-12)
        assertEquals(-1.0, Display.needleFraction(-50.0, "fine"), 1e-12)
        assertEquals(0.1, Display.needleFraction(5.0, "linear"), 1e-12)
        assertTrue(Display.needleFraction(5.0, "fine") > 0.5)
        assertEquals(1.0, Display.needleFraction(80.0, "fine"), 1e-12)
        val fine = Display.needleTicks("fine")
        assertTrue((0 to true) in fine && (-50 to true) in fine)
        assertEquals(21, Display.needleTicks("linear").size)
    }

    @Test
    fun spectrumAndPeaks() {
        val x = string(82.41, seconds = 0.5, snrDb = 60.0).tail(16384)
        val (freqs, levels) = Display.spectrum(x, RATE.toDouble(), points = 200)
        assertTrue(freqs.size == 200 && levels.size == 200 && freqs[0] < 40 && freqs.last() > 4000)
        val found = Display.peaks(x, RATE.toDouble())
        assertTrue(found.isNotEmpty() && abs(cents(found.minBy { it.first }.first, 82.41)) < 15)
        assertEquals("E2 +0", Display.peakLabel(82.41, Settings()))
    }

    @Test
    fun texts() {
        val r = Reading(frequency = 110.0, cents = 1.26)
        assertEquals("+1.3", Display.centsText(r))
        assertEquals("+1,3", Display.centsText(r, comma = true))
        assertEquals("0.0", Display.centsText(Reading(frequency = 110.0, cents = -0.04)))
        assertEquals("", Display.centsText(Reading()))
        assertEquals("82.407", Display.freqText(82.4069))
        assertEquals("440.00", Display.freqText(440.0))
        assertEquals(listOf("E2", "A2", "D3", "G3", "B3", "E4"), Display.stringLabels(Settings(instrument = "guitar")))
        assertEquals(listOf("F♯2", "B2", "E3", "A3", "C♯4", "F♯4"),
            Display.stringLabels(Settings(instrument = "guitar", capo = 2)))
        assertTrue(Display.stringLabels(Settings()).isEmpty())
        assertEquals(0, Display.deviationLevel(0.9, 1.0))
        assertEquals(1, Display.deviationLevel(-4.0, 1.0))
        assertEquals(2, Display.deviationLevel(6.0, 1.0))
    }

    @Test
    fun theToneIsAPluckedString() {
        val x = Tone.pluck(110.0, seconds = 1.0)
        assertEquals(48000, x.size)
        assertEquals(0.3, x.maxOf { abs(it).toDouble() }, 1e-6)
        assertEquals(0.0, x[0].toDouble(), 0.0)
        val e = Detector(rate = Tone.RATE.toDouble()).analyze(DoubleArray(x.size) { x[it].toDouble() })
        assertTrue(abs(cents(e.frequency, 110.0)) < 0.05)
    }
}
