// SPDX-License-Identifier: GPL-3.0-or-later
/* El paso de estimaciones sueltas a una lectura estable, como test_stabilizer.py; y el ruido del cuarto aprendido,
 * como test_noise.py. */
package io.github.nivaca.pytuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.pow

class StabilizerTest {
    private fun feed(st: Stabilizer, freqs: List<Double>, start: Double = 0.0, step: Double = 0.025): Smoothed? {
        var out: Smoothed? = null
        for ((i, f) in freqs.withIndex()) out = st.push(start + i * step, f)
        return out
    }

    private fun rep(f: Double, n: Int) = List(n) { f }

    @Test
    fun averagesNoiseDown() {
        val rng = Random(1)
        val noisy = List(40) { 110.0 * 2.0.pow(rng.nextGaussian() * 0.3 / 1200) }  // 0.3 cents de dispersión
        val r = feed(Stabilizer(window = 0.5), noisy)!!
        // La media recortada de unos 20 valores con 0,3 cents de dispersión tiene un error típico de unos 0,075
        // cents: 0,2 es casi tres veces eso. (py-tuner pide 0,1, que su semilla de numpy cumple por suerte.)
        assertTrue(abs(cents(r.frequency, 110.0)) < 0.2)
        assertTrue(r.count in 20..21)  // 0,5 s de cuadros cada 25 ms, según el redondeo del borde
    }

    @Test
    fun isolatedOutlierIsIgnored() {
        val r = feed(Stabilizer(), rep(220.0, 10) + 440.0 + rep(220.0, 5))!!
        assertEquals(220.0, r.frequency, 1e-9)
    }

    @Test
    fun aNewNoteAfterAPluckNeedsTwoEstimates() {
        val st = Stabilizer(confirm = 2)
        feed(st, rep(220.0, 10))
        st.push(0.25, 246.94, onset = true)
        val r = st.push(0.275, 246.94)!!
        assertEquals(246.94, r.frequency, 1e-9)
        assertEquals(2, r.count)
    }

    @Test
    fun aNewNoteWithoutAPluckMustHold() {
        // Sin ataque, otra nota tiene que durar 0,3 s (un segundo afinándose, sin pulsar de nuevo).
        val st = Stabilizer(confirm = 2)
        feed(st, rep(220.0, 10))
        assertEquals(220.0, feed(st, rep(246.94, 5), start = 0.25)!!.frequency, 1e-9)
        assertEquals(246.94, feed(st, rep(246.94, 12), start = 0.375)!!.frequency, 1e-9)
    }

    @Test
    fun anOctaveWithoutAPluckWaitsLonger() {
        val st = Stabilizer(confirm = 2, hold = 1.0)
        feed(st, rep(220.0, 10))
        assertEquals(220.0, feed(st, rep(110.0, 16), start = 0.25)!!.frequency, 1e-9)
        assertEquals(110.0, feed(st, rep(110.0, 12), start = 0.65)!!.frequency, 1e-9)
    }

    @Test
    fun aGapRestartsTheWait() {
        val st = Stabilizer(confirm = 2, hold = 2.0)
        feed(st, rep(220.0, 10))
        var t = 0.25
        repeat(6) {  // runs of 0.1 s of another note, broken by frames without pitch
            feed(st, rep(246.94, 4), start = t)
            st.push(t + 0.1, 0.0)
            t += 0.125
        }
        assertEquals(220.0, st.centreFrequency()!!, 1e-9)
    }

    @Test
    fun undertoneOfANoteJustEndedIsSuspect() {
        // La cola de una nota leída una octava abajo, ya sin la nota: espera como un salto.
        val st = Stabilizer(confirm = 2, hold = 0.2)
        feed(st, rep(220.0, 10))
        assertNull(st.push(0.5, 0.0))
        assertNull(feed(st, rep(110.0, 6), start = 0.55))
        // A new note from silence, after a pluck, lights at once.
        st.push(1.0, 0.0, onset = true)
        assertNotNull(st.push(1.025, 329.63))
    }

    @Test
    fun related() {
        assertTrue(Stabilizer.related(1200.0) && Stabilizer.related(-1902.0) && Stabilizer.related(702.0))
        assertFalse(Stabilizer.related(200.0) || Stabilizer.related(1000.0))
    }

    @Test
    fun alternatingJumpsAreNotConfirmed() {
        assertEquals(220.0, feed(Stabilizer(confirm = 2), rep(220.0, 10) + listOf(300.0, 400.0, 450.0))!!.frequency, 1e-9)
    }

    @Test
    fun holdThenSilence() {
        val st = Stabilizer(window = 0.5, hold = 0.4)
        feed(st, rep(110.0, 10))
        assertNotNull(st.push(0.4, 0.0))
        assertNull(st.push(0.7, 0.0))
    }

    @Test
    fun spread() {
        val r = feed(Stabilizer(window = 10.0), listOf(-2.0, -1.0, 0.0, 1.0, 2.0, -1.0, 0.0, 1.0).map { 440.0 * 2.0.pow(it / 1200) })!!
        assertTrue(r.spread > 0 && r.spread <= 1.01)
    }

    @Test
    fun reset() {
        val st = Stabilizer()
        feed(st, rep(110.0, 5))
        st.reset()
        assertNull(st.reading())
    }

    private fun feedFloor(f: NoiseFloor, level: Double, pitch: Boolean, start: Double, seconds: Double): Double {
        var t = start
        while (t < start + seconds) {
            f.update(level, pitch, t)
            t += 0.025
        }
        return t
    }

    @Test
    fun noiseFloorLearnsTheBackgroundAndGatesOverIt() {
        val f = NoiseFloor()
        assertNull(f.gate())
        feedFloor(f, -50.0, false, 0.0, 0.3)
        assertNull(f.gate())
        feedFloor(f, -50.0, false, 0.3, 1.0)
        assertEquals(-50.0 + NoiseFloor.GATE_DB, f.gate()!!, 0.5)
    }

    @Test
    fun aNoteIsNeverLearned() {
        val f = NoiseFloor()
        val t = feedFloor(f, -50.0, false, 0.0, 2.0)
        feedFloor(f, -20.0, true, t, 5.0)
        assertTrue(f.floor!! < -49.0)
    }

    @Test
    fun aFadingTailIsNotLearned() {
        // Una nota que deja de leerse y se sigue apagando, de -30 a -48 dB en tres segundos: el piso no la aprende
        // (si no, la puerta subiría sobre ella); después, el fondo sí.
        val f = NoiseFloor()
        var t = feedFloor(f, -50.0, false, 0.0, 2.0)
        t = feedFloor(f, -20.0, true, t, 1.0)
        val start = t
        while (t < start + 3.0) {
            f.update(-30.0 - 6.0 * (t - start), false, t)
            t += 0.025
        }
        assertTrue(f.floor!! < -49.5)
        feedFloor(f, -46.0, false, t, 5.0)
        assertTrue(f.floor!! > -47.0)
    }

    @Test
    fun aLouderRoomIsCaughtUpSlowly() {
        val f = NoiseFloor()
        var t = feedFloor(f, -50.0, false, 0.0, 2.0)
        t = feedFloor(f, -40.0, false, t, 2.0)
        assertTrue(f.floor!! < -48.0)
        feedFloor(f, -40.0, false, t, 60.0)
        assertTrue(f.floor!! > -41.0)
    }

    @Test
    fun theAttackIsLeftOutAndTheNoteStays() {
        // La respuesta estable: lo que suena en el ataque (la cuerda alta) no entra en la lectura, y la nota sigue.
        val st = Stabilizer(attack = 0.5)
        feed(st, rep(110.0, 20))
        val sharp = 110.0 * 2.0.pow(10.0 / 1200)
        st.push(0.5, sharp, onset = true)
        val r = feed(st, rep(sharp, 15), start = 0.525)!!
        assertTrue(abs(cents(r.frequency, 110.0)) < 0.01)
    }

    @Test
    fun theAttackCountsFromTheFirstOnsetOfAPluck() {
        // The onset of Tuner.kt stays on for about a third of a second: the attack starts at the first one.
        val st = Stabilizer(attack = 0.5)
        for (i in 0 until 14) st.push(i * 0.025, 0.0, onset = true)
        assertNull(st.push(0.475, 110.0))
        assertNotNull(st.push(0.5, 110.0))
    }

    @Test
    fun afterTheAttackANewStringIsTakenAtOnceButOnlyOnce() {
        val st = Stabilizer(attack = 0.5)
        feed(st, rep(55.0, 20))
        st.push(0.5, 73.42, onset = true)
        var r = feed(st, rep(73.42, 19), start = 0.525)!!
        assertEquals(55.0, r.frequency, 1e-6)  // (durante el ataque, la nota que sonaba)
        r = feed(st, rep(73.42, 2), start = 1.0)!!
        assertEquals(73.42, r.frequency, 1e-6)
        // Tomada ya la cuerda nueva, un salto a la quinta (un armónico de otra cuerda que resuena) espera.
        r = feed(st, rep(110.0, 3), start = 1.05)!!
        assertEquals(73.42, r.frequency, 1e-6)
    }

    @Test
    fun withAnAttackANoteFromSilenceWithoutAPluckWaits() {
        val st = Stabilizer(attack = 0.5)
        assertNull(feed(st, rep(98.0, 8)))
        val r = feed(st, rep(98.0, 6), start = 0.2)!!
        assertEquals(98.0, r.frequency, 1e-6)
        // sin ataque que dejar fuera (la respuesta normal), enseguida
        assertNotNull(Stabilizer().push(0.0, 98.0))
    }
}
