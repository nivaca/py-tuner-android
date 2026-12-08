// SPDX-License-Identifier: GPL-3.0-or-later
/* La precisión del detector, medida con cuerdas sintéticas de frecuencia conocida, como test_pitch.py. */
package io.github.nivaca.pytuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class PitchTest {
    // (nombre, primer parcial en Hz, inarmonicidad B): las cuerdas al aire de los
    // cuatro instrumentos, de la más grave del bajo de cinco a la más aguda del violín.
    private val strings = listOf(
        Triple("B0 bass", 30.868, 8e-5), Triple("E1 bass", 41.203, 5e-5), Triple("A1 bass", 55.0, 5e-5),
        Triple("E2 guitar", 82.407, 1e-4), Triple("A2 guitar", 110.0, 1e-4), Triple("D3 guitar", 146.832, 1e-4),
        Triple("G3 violin", 195.998, 2e-5), Triple("B3 guitar", 246.942, 2e-4), Triple("E4 guitar", 329.628, 3e-4),
        Triple("A4 violin", 440.0, 5e-5), Triple("E5 violin", 659.255, 5e-5),
    )

    /** The error (cents) of every frame through X; NaN where nothing was found. */
    private fun errors(x: DoubleArray, f1: Double, det: Detector, hop: Int = 2400): List<Double> {
        val out = mutableListOf<Double>()
        var end = det.history
        while (end <= x.size) {
            val e = det.analyze(x.copyOfRange(end - det.history, end))
            out.add(if (e.found) cents(e.frequency, f1) else Double.NaN)
            end += hop
        }
        return out
    }

    @Test
    fun openStringsWithinATenthOfACent() {
        // A 40 dB de relación señal/ruido, cada cuadro por sí solo cae a menos de 0,1 cent.
        for ((label, f1, b) in strings) {
            val err = errors(string(f1, seconds = 1.2, b = b, seed = f1.toLong()), f1, Detector(rate = RATE.toDouble()))
            assertTrue("$label: $err", err.isNotEmpty() && err.none { it.isNaN() })
            assertTrue("$label: $err", err.maxOf { abs(it) } < 0.1)
        }
    }

    @Test
    fun noisyStringsAreUnbiased() {
        // With noise only 20 dB down, single frames scatter, but their mean stays put.
        for ((label, f1, b) in strings.filterIndexed { i, _ -> i % 2 == 0 }) {
            val err = errors(string(f1, seconds = 3.0, b = b, snrDb = 20.0, decay = 0.2, seed = 7), f1,
                Detector(rate = RATE.toDouble()))
            assertTrue(label, err.none { it.isNaN() })
            val mean = err.average()
            val sd = sqrt(err.sumOf { (it - mean) * (it - mean) } / err.size)
            assertTrue("$label: mean $mean", abs(mean) < 0.1)
            assertTrue("$label: sd $sd", sd < 0.4)
        }
    }

    @Test
    fun weakFundamental() {
        // Un micrófono pequeño apenas recoge la fundamental de una cuerda grave:
        // la frecuencia sale de los armónicos y del ajuste de la inarmonicidad.
        for (f1 in listOf(41.203, 82.407, 196.0)) {
            val err = errors(string(f1, seconds = 1.2, fundamental = 0.02), f1, Detector(rate = RATE.toDouble()))
            assertTrue("$f1: $err", err.maxOf { abs(it) } < 0.1)
        }
    }

    @Test
    fun missingFundamental() {
        val f1 = 55.0
        val err = errors(string(f1, seconds = 1.2, fundamental = 0.0, b = 0.0), f1, Detector(rate = RATE.toDouble()))
        assertTrue(err.none { it.isNaN() })
        assertTrue("$err", err.maxOf { abs(it) } < 0.2)
    }

    @Test
    fun inharmonicityIsFittedAndDoesNotBias() {
        val det = Detector(rate = RATE.toDouble())
        val f1 = 82.407
        val b = 5e-4
        val e = det.analyze(string(f1, seconds = 1.2, b = b).tail(det.history))
        assertTrue(abs(cents(e.frequency, f1)) < 0.1)
        assertEquals(b, e.inharmonicity, 0.15 * b)
        assertTrue(e.harmonics >= 8)
    }

    @Test
    fun strongSecondHarmonicIsNotAnOctaveError() {
        val f1 = 110.0
        val a = sine(f1, amplitude = 0.2)
        val b = sine(2 * f1, amplitude = 0.8, phase = 1.0)
        val c = sine(3 * f1, amplitude = 0.3)
        val x = DoubleArray(a.size) { a[it] + b[it] + c[it] }
        val e = Detector(rate = RATE.toDouble()).analyze(x)
        assertTrue(abs(cents(e.frequency, f1)) < 0.05)
    }

    @Test
    fun pureSineIsExact() {
        for (f in listOf(31.0, 100.0, 440.0 * Math.pow(2.0, 0.37 / 1200), 1000.0)) {
            val e = Detector(rate = RATE.toDouble(), fmax = 1500.0).analyze(sine(f, phase = 0.3))
            assertTrue("$f: ${e.frequency}", abs(cents(e.frequency, f)) < 0.01)
        }
    }

    @Test
    fun otherSampleRates() {
        for (rate in listOf(44100, 96000)) {
            val det = Detector(rate = rate.toDouble())
            val e = det.analyze(string(110.0, seconds = 1.0, rate = rate).tail(det.history))
            assertTrue("$rate", abs(cents(e.frequency, 110.0)) < 0.1)
        }
    }

    @Test
    fun silenceAndQuietSoundsHaveNoPitch() {
        val det = Detector(rate = RATE.toDouble())
        assertFalse(det.analyze(DoubleArray(det.history)).found)
        assertEquals(Double.NEGATIVE_INFINITY, det.analyze(DoubleArray(det.history)).level, 0.0)
        val quiet = string(110.0, snrDb = null).map { it * 1e-4 }.toDoubleArray()  // -86 dBFS
        assertFalse(det.analyze(quiet.tail(det.history)).found)
        assertFalse(det.analyze(DoubleArray(0)).found)
    }

    @Test
    fun noiseHasNoPitch() {
        val rng = Random(5)
        val det = Detector(rate = RATE.toDouble())
        val found = (0 until 10).count { det.analyze(DoubleArray(det.history) { 0.1 * rng.nextGaussian() }).found }
        assertEquals(0, found)
    }

    @Test
    fun outOfRangeIsNotFound() {
        // Un La 440 cuando el margen acaba en 300 Hz no debe verse como otra nota.
        val e = Detector(rate = RATE.toDouble(), fmin = 27.5, fmax = 300.0).analyze(sine(440.0))
        assertTrue(!e.found || abs(cents(e.frequency, 220.0)) < 1)
    }

    @Test
    fun nsdfOfASinePeaksAtThePeriod() {
        val x = sine(100.0, seconds = 0.1, amplitude = 1.0)
        val n = Pitch.nsdf(x, 600)
        assertEquals(1.0, n[0], 1e-9)
        var best = 100
        for (i in 100..600) if (n[i] > n[best]) best = i
        assertEquals(480, best)
    }

    @Test
    fun levelDb() {
        assertEquals(0.0, Pitch.levelDb(DoubleArray(100) { 1.0 }), 1e-9)
        assertEquals(-20.0, Pitch.levelDb(DoubleArray(100) { 0.1 }), 1e-9)
        assertEquals(Double.NEGATIVE_INFINITY, Pitch.levelDb(DoubleArray(10)), 0.0)
    }

    @Test
    fun frameSizes() {
        val det = Detector(rate = 48000.0, fmin = 40.0, periods = 16.0)
        assertEquals(Pitch.MIN_FINE, det.fineSize(1000.0))
        assertEquals(19200, det.fineSize(40.0))
        assertTrue(det.history >= det.coarseSize)
    }

    @Test
    fun noPitchWithoutAWholeFineFrame() {
        // Al empezar a escuchar el búfer tiene pocas muestras: un cuadro corto no da altura, en vez de una mala.
        val det = Detector(rate = RATE.toDouble())
        val x = string(110.0, seconds = 1.0)
        assertFalse(det.analyze(x.tail(det.fineSize(110.0) - 100)).found)
        assertTrue(det.analyze(x.tail(det.fineSize(110.0))).found)
    }

    @Test
    fun weakOddHarmonicsAreNotAnOctaveUp() {
        // A string whose odd partials are weak (a steel string on a small microphone): the period alone reads an
        // octave up; the harmonic score finds the odd partials and keeps the octave.
        val rng = Random(1)
        val f = 82.41
        val x = DoubleArray(RATE)
        for (n in 1..12) {
            val p = sine(n * f, amplitude = if (n % 2 == 0) 1.0 / n else 0.06 / n, phase = rng.nextDouble() * 6)
            for (i in x.indices) x[i] += p[i]
        }
        val peak = x.maxOf { abs(it) }
        for (i in x.indices) x[i] = 0.4 * x[i] / peak + rng.nextGaussian() * 1e-4
        val e = Detector(rate = RATE.toDouble(), fmin = 50.0, fmax = 700.0).analyze(x)
        assertTrue("${e.frequency}", abs(cents(e.frequency, f)) < 0.1)
    }

    @Test
    fun chooseOctaveUpFromASubharmonic() {
        // Un período tres veces el verdadero (el submúltiplo de dos cuerdas que resuenan): la puntuación lo corrige.
        val x = string(143.0, seconds = 1.0, b = 0.0)
        val n = Pitch.nsdf(x.tail(8000), 4000)
        val period = RATE / 143.0
        val periodicity = { r: Double ->
            val i = Math.round(3 * period / r).toInt()
            maxOf(n[i - 1], n[i], n[i + 1]) / n[Math.round(3 * period).toInt()]
        }
        val f = Pitch.chooseOctave(x, RATE.toDouble(), 143.0 / 3, 40.0, 700.0, 16.0, null, periodicity)
        assertTrue("$f", abs(cents(f, 143.0)) < 5)
    }

    @Test
    fun continuityBreaksATie() {
        val x = string(110.0, seconds = 1.0, snrDb = 10.0, decay = 3.0)
        assertEquals(110.0, Pitch.chooseOctave(x, RATE.toDouble(), 110.0, 40.0, 700.0, 16.0, prefer = 110.0), 0.0)
    }

    @Test
    fun highpassKeepsThePhaseAboveTheCorner() {
        // (un retumbo de 3 Hz, 40 dB bajo un filtro de segundo orden a 30 Hz, y la continua)
        val a = sine(440.0, amplitude = 1.0)
        val r = sine(3.0, amplitude = 0.5)
        val x = DoubleArray(a.size) { a[it] + r[it] + 0.3 }
        val y = Pitch.highpass(x, RATE.toDouble(), 30.0)
        var worst = 0.0
        for (i in 2000 until x.size - 2000) worst = maxOf(worst, abs(y[i] - a[i]))
        assertTrue("$worst", worst < 0.02)
    }

    @Test
    fun prominenceMarksPartialsNotNoise() {
        val rng = Random(2)
        val s = sine(300.0, seconds = 16384.0 / RATE, amplitude = 1.0)
        val x = DoubleArray(s.size) { s[it] + rng.nextGaussian() * 0.01 }
        val (prom, df) = Pitch.prominence(x, RATE.toDouble())
        assertTrue(prom[(300 / df).toInt()] > 30)
        assertTrue(Pitch.median(prom) < 6)
    }

    @Test
    fun lowpassKeepsWhatIsUnderTheCorner() {
        // Un seno a 100 Hz pasa entero, uno a 1600 Hz (dos octavas sobre los 400 Hz del corte, cuarto orden)
        // queda 48 dB abajo; y sin desfase.
        val low = sine(100.0)
        val y = Pitch.lowpass(low, RATE.toDouble(), 400.0)
        val mid = RATE / 4 until 3 * RATE / 4
        assertEquals(0.0, mid.maxOf { abs(y[it] - low[it]) }, 1e-3)
        val high = Pitch.lowpass(sine(1600.0), RATE.toDouble(), 400.0)
        assertTrue(Pitch.levelDb(high, RATE / 4, RATE / 2) < Pitch.levelDb(sine(1600.0)) - 46)
    }

    @Test
    fun heldFirstPutsEveryPartialOnTheFirst() {
        // Parciales exactos de una cuerda con B conocido: con B sostenido, todas dicen lo mismo
        val b = 3e-4
        val f1 = 82.41
        val f0 = f1 / sqrt(1 + b)
        val ps = (1..8).map { Partial(it, it * f0 * sqrt(1 + b * it * it), 1.0 / it) }
        assertEquals(0.0, cents(Pitch.heldFirst(ps, b), f1), 1e-9)
        // a partial not trusted at all counts for nothing
        val bad = ps.mapIndexed { i, p -> if (i == 0) p.copy(frequency = p.frequency * 2.0.pow(10.0 / 1200)) else p }
        val trust = (2..8).associateWith { 1.0 } + (1 to 1e-9)
        assertEquals(0.0, cents(Pitch.heldFirst(bad, b, trust), f1), 1e-3)
    }

    @Test
    fun stringModelLearnsAndStartsOver() {
        val model = StringModel()
        // nada sabido aún: no se sostiene ningún B
        assertEquals(null, model.inharmonicity(110.0))
        val ps = (1..6).map { Partial(it, 110.0 * it * sqrt(1 + 2e-4 * it * it) / sqrt(1 + 2e-4), 1.0 / it) }
        val est = Estimate(110.0, 0.99, -20.0, 2e-4, 6, ps)
        repeat(StringModel.MODEL_FRAMES) { model.learn(est, null) }
        assertEquals(2e-4, model.inharmonicity(110.0)!!, 1e-12)
        // another note is not this string
        assertEquals(null, model.inharmonicity(220.0))
        repeat(StringModel.MODEL_FRAMES) { model.learn(est, 2e-4) }
        // partials that never moved are fully trusted
        assertTrue(model.trust().values.min() > 0.99)
        model.learn(Estimate(147.0, 0.99, -20.0, 0.0, 6), null)
        assertEquals(null, model.inharmonicity(147.0))
        assertEquals(0, model.partialCount)
    }
}
