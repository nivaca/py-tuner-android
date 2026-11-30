// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El diapasón: suena a la frecuencia pedida, cambia de nota sin chasquido,
 * sube y baja sin golpe, y su nota se escribe como las que se muestran (como
 * test_tone.py de py-tuner).
 */
package io.github.nivaca.pytuner

import kotlin.math.abs
import kotlin.math.log2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneTest {
    @Test
    fun theForkHasThePitchAsked() {
        val fork = Fork()
        fork.aim(true)
        fork.frequency = 41.203
        val blocks = (0 until 60).map { fork.render(1024) }
        val all = blocks.flatMap { it.asList() }
        val last = DoubleArray(RATE) { all[all.size - RATE + it].toDouble() }
        val e = Detector(rate = RATE.toDouble()).analyze(last)
        assertTrue(abs(1200 * log2(e.frequency / 41.203)) < 0.05)
        assertTrue(all.maxOf { abs(it) } <= Fork.VOLUME + 1e-6)
    }

    @Test
    fun theForkChangesNoteWithoutAClick() {
        val fork = Fork()
        fork.aim(true)
        val a = (0 until 20).flatMap { fork.render(512).asList() }
        fork.frequency = 466.16
        val x = a + fork.render(512).asList()
        val steps = (1 until x.size).map { abs(x[it] - x[it - 1]) }
        val before = steps.subList(0, a.size - 4).maxOrNull()!!
        val around = steps.subList(a.size - 4, a.size + 4).maxOrNull()!!
        assertTrue(around <= before * 1.2)
    }

    @Test
    fun theForkFadesInAndOut() {
        val fork = Fork()
        val n = (Fork.FADE * RATE).toInt() * 2
        fork.aim(true)
        val x = fork.render(n)
        assertTrue(abs(x[0]) < 0.01)
        assertEquals(1.0, fork.envelope, 0.0)
        fork.aim(false)
        val y = fork.render(n)
        assertEquals(0.0, fork.envelope, 0.0)
        assertTrue((n - 10 until n).all { y[it] == 0f })
        assertFalse(fork.playing)
    }

    @Test
    fun theForkNoteAsWritten() {
        assertEquals(Pair(9, 4), Tone.written(69))
        assertEquals(Pair(4, 1), Tone.written(28))
        // un instrumento en si bemol: lo que suena como La 4 se escribe Si 4
        assertEquals(Pair(11, 4), Tone.written(69, 2))
        assertEquals(69, Tone.sounding(11, 4, 2))
        assertEquals(Fork.LOW, Tone.sounding(0, 0))
        assertEquals(Fork.HIGH, Tone.sounding(11, 8))
        assertEquals(70, Tone.step(69, 1))
        assertEquals(Fork.LOW, Tone.step(Fork.LOW, -1))
    }

    @Test
    fun theNoteOfTheTone() {
        val s = Settings(instrument = "double-bass", string = 0)
        val tuner = Tuner(s, 48000)
        assertEquals(tuner.stringMidis[0], Tone.targetMidi(s, tuner, null))
        val free = Settings()
        val shown = Reading(frequency = 82.5, targetMidi = 52, targetFrequency = 82.41)
        assertEquals(52, Tone.targetMidi(free, Tuner(free, 48000), shown))
        assertEquals(69, Tone.targetMidi(free, Tuner(free, 48000), null))
    }
}
