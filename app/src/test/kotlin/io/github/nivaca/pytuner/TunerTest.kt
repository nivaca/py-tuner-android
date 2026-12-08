// SPDX-License-Identifier: GPL-3.0-or-later
/* El afinador completo: la nota o cuerda de referencia y los cents, como test_tuner.py. */
package io.github.nivaca.pytuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class TunerTest {
    private fun detuned(midi: Int, c: Double, a4: Double = 440.0) = Notes.frequency(midi, a4) * 2.0.pow(c / 1200)
    private fun last(t: Tuner, x: DoubleArray) = t.analyzeAll(x).last()

    @Test
    fun stringsAndCents() {
        for ((instrument, note, c) in listOf(
            Triple("guitar", "E2", 3.0), Triple("guitar", "B3", -12.5), Triple("bass", "E1", -0.4),
            Triple("bass", "G2", 7.0), Triple("double-bass", "A1", 1.5), Triple("violin", "G3", -2.25),
            Triple("violin", "E5", 0.6))) {
            val s = Settings(instrument = instrument, tuning = "")
            val tuner = Tuner(s, RATE)
            val midi = Notes.parse(note)
            val r = last(tuner, string(detuned(midi, c), seconds = 1.5))
            assertTrue(note, r.active)
            assertEquals(note, midi, r.targetMidi)
            assertEquals(note, s.instrumentPreset().tunings[0].midis.indexOf(midi), r.string)
            assertEquals(note, c, r.cents, 0.05)
            assertEquals(note, kotlin.math.abs(c) <= s.tolerance, r.inTune)
        }
    }

    @Test
    fun referenceA4() {
        // El mismo sonido, medido contra La 440 y contra La 442.
        val x = string(220.0, seconds = 1.2)
        val r440 = last(Tuner(Settings(), RATE), x)
        val r442 = last(Tuner(Settings(a4 = 442.0), RATE), x)
        assertEquals(0.0, r440.cents, 0.05)
        assertEquals(cents(220.0, 221.0), r442.cents, 0.05)
        assertEquals(221.0, r442.targetFrequency, 1e-9)
    }

    @Test
    fun chromaticFindsAnyNote() {
        val r = last(Tuner(Settings(), RATE), string(detuned(Notes.parse("C#3"), -20.0), seconds = 1.2))
        assertEquals(Notes.parse("C#3"), r.targetMidi)
        assertNull(r.string)
        assertEquals(-20.0, r.cents, 0.05)
    }

    @Test
    fun lockedString() {
        // Con la sexta cuerda fija, un La 110 se mide contra el Mi 82: +500 cents.
        val r = last(Tuner(Settings(instrument = "guitar", string = 0), RATE), string(110.0, seconds = 1.2))
        assertEquals(0, r.string)
        assertEquals(500.0, r.cents, 0.1)
    }

    @Test
    fun autoStringPicksTheNearest() {
        // un Re 3 muy bajo (70 cents) sigue siendo la cuarta cuerda
        val r = last(Tuner(Settings(instrument = "guitar"), RATE), string(detuned(Notes.parse("D3"), -70.0), seconds = 1.2))
        assertEquals(2, r.string)
    }

    @Test
    fun alternateTuning() {
        val r = last(Tuner(Settings(instrument = "guitar", tuning = "Drop D"), RATE),
            string(detuned(Notes.parse("D2"), 1.0), seconds = 1.5))
        assertEquals(Notes.parse("D2"), r.targetMidi)
        assertEquals(0, r.string)
    }

    @Test
    fun silenceReading() {
        val r = last(Tuner(Settings(), RATE), DoubleArray(RATE))
        assertFalse(r.active)
        assertEquals(Double.NEGATIVE_INFINITY, r.level, 0.0)
    }

    @Test
    fun readingsCountTheirFramesAndSpan() {
        val readings = Tuner(Settings(), RATE).analyzeAll(string(220.0, seconds = 1.0)).filter { it.active }
        assertEquals(1, readings.first().count)
        assertTrue(readings.last().count > 12)
        assertEquals(0.0, readings.first().span, 0.0)
        assertTrue(readings.last().span > 0.4 && readings.last().span <= 0.5 + 1e-9)
    }

    @Test
    fun theSearchStaysNearTheStrings() {
        // Con cuerdas, el margen va de una cuarta bajo la más grave a una quinta sobre la más aguda.
        val t = Tuner(Settings(instrument = "guitar", tuning = "Standard"), RATE)
        assertEquals(Notes.frequency(Notes.parse("B1")), t.detector.fmin, 1e-9)
        assertEquals(Notes.frequency(Notes.parse("B4")), t.detector.fmax, 1e-9)
        assertTrue(Tuner(Settings(), RATE).detector.fmin < 25)
    }

    @Test
    fun theNoteHeldHoldsPastHalfway() {
        // Una nota a 55 cents sobre La sigue siendo La si ya lo era; desde el silencio es La sostenido.
        val a = Notes.frequency(Notes.parse("A3"))
        val t = Tuner(Settings(), RATE)
        assertEquals(Notes.parse("A3"), t.target(a).first)
        assertEquals(Notes.parse("A3"), t.target(a * 2.0.pow(55.0 / 1200)).first)
        assertEquals(Notes.parse("A#3"), t.target(a * 2.0.pow(65.0 / 1200)).first)
        val fresh = Tuner(Settings(), RATE)
        assertEquals(Notes.parse("A#3"), fresh.target(a * 2.0.pow(55.0 / 1200)).first)
    }

    @Test
    fun theStringHeldHoldsPastHalfway() {
        val t = Tuner(Settings(instrument = "guitar"), RATE)
        val e2 = Notes.parse("E2").toDouble()
        val a2 = Notes.parse("A2").toDouble()
        assertEquals(0, t.target(Notes.frequency(e2)).second)
        // halfway from E2 to A2 is 2.5 semitones up; 2.55 still holds E2, 2.7 goes to A2
        assertEquals(0, t.target(Notes.frequency(e2 + 2.55)).second)
        assertEquals(1, t.target(Notes.frequency(e2 + 2.7)).second)
        assertEquals(1, t.target(Notes.frequency(a2 - 2.55)).second)
    }

    @Test
    fun offsetsMoveTheTarget() {
        val t = Tuner(Settings(instrument = "guitar", offsets = mapOf("B" to -2.0, "G" to 1.5)), RATE)
        val b3 = Notes.parse("B3")
        assertEquals(Notes.frequency(b3) * 2.0.pow(-2.0 / 1200), t.targetFrequency(b3), 1e-9)
        val r = last(t, string(Notes.frequency(b3) * 2.0.pow(-2.0 / 1200), seconds = 1.2))
        assertEquals(0.0, r.cents, 0.05)
        assertTrue(r.inTune)
    }

    @Test
    fun capoRaisesTheStrings() {
        val t = Tuner(Settings(instrument = "guitar", capo = 2), RATE)
        assertEquals(Notes.parse("F#2"), t.stringMidis[0])
        val r = last(t, string(Notes.frequency(Notes.parse("B2")), seconds = 1.2))
        assertEquals(Notes.parse("B2"), r.targetMidi)
        assertEquals(1, r.string)
    }

    @Test
    fun transposeChangesOnlyTheNames() {
        val s = Settings(transpose = 2)
        val r = last(Tuner(s, RATE), string(Notes.frequency(Notes.parse("Bb3")), seconds = 1.2))
        assertEquals(Notes.parse("Bb3"), r.targetMidi)
        assertEquals("C4", Display.noteFull(r.targetMidi!!, s))
    }

    @Test
    fun quietTonesInANoisyRoom() {
        // Un cuarto con ruido a -40 dBFS: un tono 5 dB sobre el ruido de la banda de las notas (la que mide el
        // nivel) no es nota; uno 25 dB sobre él, sí.
        val rng = java.util.Random(0)
        val band = kotlin.math.sqrt(Tuner(Settings(), RATE).detector.bandTop / (RATE / 2.0))
        fun case(over: Double, learn: Boolean): List<Reading> {
            val tone = string(220.0, seconds = 1.5, snrDb = null, decay = 0.0)
            val rms = kotlin.math.sqrt(tone.sumOf { it * it } / tone.size)
            val room = DoubleArray(2 * RATE) { 0.01 * rng.nextGaussian() }
            val x = room + DoubleArray(tone.size) {
                tone[it] * 0.01 * band * 10.0.pow(over / 20) / rms + 0.01 * rng.nextGaussian()
            }
            return Tuner(Settings(learnNoise = learn), RATE).analyzeAll(x)
        }
        val weak = case(5.0, true)
        assertFalse(weak.any { it.active })
        assertTrue(weak.last().gate > -55)
        assertTrue(case(25.0, true).any { it.active })
        // Sin aprender el ruido, el tono débil pasa (solo cuenta el nivel fijo, -80 dBFS).
        assertTrue(case(5.0, false).any { it.active })
    }

    /** A low plucked string, after LEAD seconds of silence, that starts GLIDE cents sharp and settles on F1 as it
     * fades (a pluck stretches the string: the louder, the sharper). */
    private fun glidingPluck(f1: Double, glide: Double, seconds: Double = 3.0, lead: Double = 0.5): DoubleArray {
        val n = (seconds * RATE).toInt()
        val skip = (lead * RATE).toInt()
        val x = DoubleArray(skip + n)
        val rng = java.util.Random(0)
        var phase = 0.0
        val body = DoubleArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            val env = kotlin.math.exp(-t / 1.5)
            phase += 2 * Math.PI * f1 * 2.0.pow(glide * env * env / 1200) / RATE
            var v = 0.0
            for (h in 1..8) v += env * kotlin.math.exp(-0.2 * h * t) * kotlin.math.sin(h * phase) / h
            body[i] = v * kotlin.math.min(1.0, t / 0.002)
        }
        val peak = body.maxOf { kotlin.math.abs(it) }
        for (i in 0 until n) x[skip + i] = 0.5 * body[i] / peak
        for (i in x.indices) x[i] += rng.nextGaussian() * 1e-4
        return x
    }

    @Test
    fun steadyResponseConfiguresTheAnalysis() {
        val t = Tuner(Settings(instrument = "double-bass", response = "steady"), RATE)
        assertEquals(Tuner.STEADY_WINDOW, t.stabilizer.window, 0.0)
        assertEquals(Tuner.STEADY_ATTACK, t.stabilizer.attack, 0.0)
        assertEquals(Tuner.STEADY_CLARITY, t.detector.minClarity, 0.0)
        t.configure(Settings(instrument = "double-bass", response = "steady", smoothing = 3.0))
        assertEquals(3.0, t.stabilizer.window, 0.0)  // (un promedio más largo que el suyo se respeta)
        t.configure(Settings(instrument = "double-bass"))
        assertEquals(0.5, t.stabilizer.window, 0.0)
        assertEquals(0.0, t.stabilizer.attack, 0.0)
        assertEquals(0.75, t.detector.minClarity, 0.0)
        // en el modo cromático, la claridad de siempre
        assertEquals(0.75, Tuner(Settings(response = "steady"), RATE).detector.minClarity, 0.0)
    }

    @Test
    fun steadyResponseHoldsASettlingDoubleBassString() {
        val a1 = Notes.frequency(Notes.parse("A1"))
        val x = glidingPluck(a1, glide = 10.0)
        fun shown(response: String) = Tuner(Settings(instrument = "double-bass", response = response), RATE)
            .analyzeAll(x).filter { it.active }
        val normal = shown("normal").map { it.cents }
        val steady = shown("steady")
        val sc = steady.map { it.cents }
        // nothing during the attack, then far less movement while the string settles
        assertTrue(steady.first().time >= 0.5 + Tuner.STEADY_ATTACK)
        assertTrue(sc.max() - sc.min() < 0.5 * (normal.max() - normal.min()))
        assertTrue(kotlin.math.abs(sc.last()) < 1.0)
    }

    @Test
    fun theNeedleLagsMoreWhenSteady() {
        val normal = Display.follow(0.0, 20.0, 0.1)
        val steady = Display.follow(0.0, 20.0, 0.1, "steady")
        assertTrue(0 < steady && steady < normal && normal < 20)
    }

    /** How a phone hears a bass's low E: when the first reading comes after the pluck (seconds, null: never), and
     * the share of the following three seconds the note is shown, and is E1. */
    private fun phoneE1(settings: Settings, x: DoubleArray): Triple<Double?, Double, Double> {
        val rs = Tuner(settings, RATE).analyzeAll(x).filter { it.time >= 1.0 }
        val first = rs.firstOrNull { it.active }?.let { it.time - 1.0 }
        val later = rs.filter { it.time - 1.0 in 0.5..3.5 }
        val e1 = Notes.parse("E1")
        return Triple(first, later.count { it.active }.toDouble() / later.size,
            later.count { it.active && it.targetMidi == e1 }.toDouble() / later.size)
    }

    @Test
    fun lowEThroughAPhoneMicrophone() {
        // La fundamental cortada por el micrófono (pasaaltos de cuarto orden a 200 Hz), el ruido a 20 dB: la nota
        // se lee en seguida y no se pierde mientras se apaga (antes: a los 0,6 s, y solo la mitad del tiempo).
        val x = phoneBass()
        for (s in listOf(Settings(instrument = "bass"), Settings())) {
            val (first, shown, right) = phoneE1(s, x)
            assertTrue("${s.instrument} first $first", first != null && first < 0.2)
            assertTrue("${s.instrument} shown $shown", shown > 0.85)
            assertEquals(s.instrument, shown, right, 1e-9)
        }
        val r = Tuner(Settings(instrument = "bass"), RATE).analyzeAll(x).last { it.active && it.time > 2.5 }
        assertEquals(0.0, r.cents, 0.5)
    }

    @Test
    fun lowEStillNotReadInTheRoomAlone() {
        // El mismo cuarto, sin nota: ni el pasabajos de la claridad ni la puerta en banda hacen notas del ruido.
        val room = phoneBass().copyOfRange(0, RATE)
        for (s in listOf(Settings(instrument = "bass", learnNoise = false, minLevel = -90.0),
                         Settings(learnNoise = false, minLevel = -90.0))) {
            assertFalse(Tuner(s, RATE).analyzeAll(room).any { it.raw > 0 })
        }
    }

    @Test
    fun aWaveringFundamentalDoesNotShakeTheReading() {
        // La fundamental se mece ±4 cents; las demás parciales, quietas: la lectura sigue a estas
        val rs = Tuner(Settings(), RATE).analyzeAll(wavering()).filter { it.time > 1.0 }
        val raw = rs.filter { it.raw > 0 }.map { cents(it.raw, 110.0) }
        val shown = rs.filter { it.active }.map { cents(it.frequency, 110.0) }
        assertTrue(raw.size > 60 && shown.size == rs.size)
        // each frame within a few tenths of a cent, and what is shown within two
        val mean = raw.average()
        assertTrue("sd", sqrt(raw.sumOf { (it - mean) * (it - mean) } / raw.size) < 0.3)
        assertTrue("shown", shown.maxOf { abs(it) } < 0.2)
    }

    @Test
    fun theMarginIsASetting() {
        // El afinador usa el margen de la configuración sobre el ruido aprendido
        val rng = java.util.Random(3)
        val room = DoubleArray(2 * RATE) { 10.0.pow(-50.0 / 20) * rng.nextGaussian() }
        val gates = listOf(2.0, 12.0).map { Tuner(Settings(noiseMargin = it), RATE).analyzeAll(room).last().gate }
        assertEquals(10.0, gates[1] - gates[0], 0.01)
    }

    @Test
    fun aFadingNoteIsReadUnderTheOldLevel() {
        // Una cuerda que se apaga en un cuarto callado (ruido a -70 dBFS): se lee aún bajo -60 dBFS, el nivel de
        // antes, y el cuarto solo no da altura
        val rng = java.util.Random(5)
        val hiss = 10.0.pow(-70.0 / 20)
        val note = string(110.0, seconds = 8.0, snrDb = null, decay = 0.6)
        val x = DoubleArray(RATE + note.size) { (if (it >= RATE) 0.3 * note[it - RATE] else 0.0) + hiss * rng.nextGaussian() }
        val read = Tuner(Settings(), RATE).analyzeAll(x).filter { it.raw > 0 && abs(cents(it.raw, 110.0)) < 50 }
        assertTrue(read.minOf { it.level } < -64)
        val room = DoubleArray(5 * RATE) { hiss * rng.nextGaussian() }
        assertFalse(Tuner(Settings(), RATE).analyzeAll(room).any { it.raw > 0 })
    }

    @Test
    fun aPluckUnderTheGateIsNoPluck() {
        val tuner = Tuner(Settings(), RATE)
        val quiet = string(110.0, seconds = 0.5, snrDb = null).map { it * 0.001 }.toDoubleArray()
        val loud = string(110.0, seconds = 0.5, snrDb = null)
        assertFalse(tuner.onset(quiet, 0.5, -60.0))
        assertTrue(tuner.onset(loud, 0.55, -60.0))
    }
}
