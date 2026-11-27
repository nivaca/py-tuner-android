// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Lo que la ventana muestra y no depende de Android: los nombres, las cifras,
 * la escala de la aguja, el espectro con sus picos y el movimiento del
 * estroboscopio entre lecturas, como display.py de py-tuner. Así se prueba en
 * la JVM, y las cifras salen con las mismas reglas que en el escritorio.
 */
package io.github.nivaca.pytuner

import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object Display {
    // The needle's scale, in cents either side.
    const val NEEDLE_RANGE = 50.0
    // La inercia de la aguja (segundos, la constante de tiempo con que sigue a la lectura) en cada respuesta: en
    // la estable, lo bastante lenta para que el temblor de un cent no la sacuda
    val NEEDLE_LAG = mapOf("normal" to 0.06, "steady" to 0.3)

    /** The needle's next position: SHOWN moved towards CENTS (clipped to the scale) over DT seconds, with the lag
     * of RESPONSE. */
    fun follow(shown: Double, cents: Double, dt: Double, response: String = "normal"): Double {
        val target = cents.coerceIn(-NEEDLE_RANGE, NEEDLE_RANGE)
        val lag = NEEDLE_LAG[response] ?: NEEDLE_LAG.getValue("normal")
        val k = if (dt > 0) 1 - kotlin.math.exp(-dt / lag) else 1.0
        return shown + (target - shown) * k
    }
    // La rodilla de la escala fina (cents): a ±FINE_KNEE queda la mitad de cada lado de la escala
    const val FINE_KNEE = 5.0

    /** The name of MIDI as shown: transposed for a transposing instrument (only the name; the pitch is the same). */
    fun noteName(midi: Int, s: Settings): String = Notes.name(midi + s.transpose, s.names, s.accidentals)

    fun noteFull(midi: Int, s: Settings): String = Notes.fullName(midi + s.transpose, s.names, s.accidentals)

    /** Los nombres de las cuerdas de la afinación actual, de la más grave a la más aguda (vacía en modo cromático). */
    fun stringLabels(s: Settings): List<String> {
        val inst = s.instrumentPreset()
        if (inst.tunings.isEmpty()) return emptyList()
        return inst.tuning(s.tuning).midis.map { noteFull(it + s.capo, s) }
    }

    /** TEXT, a number written with a decimal point, as the language writes it (0,5 in Spanish). */
    fun number(text: String, comma: Boolean): String = if (comma) text.replace('.', ',') else text

    private fun fmt(pattern: String, v: Double) = String.format(Locale.ROOT, pattern, v)

    /** La desviación con signo y un decimal, al estilo "+0.0", o "" si no hay nota. */
    fun centsText(r: Reading, comma: Boolean = false): String {
        if (!r.active) return ""
        val c = Math.rint(r.cents * 10) / 10
        return number(if (c != 0.0) fmt("%+.1f", c) else "0.0", comma)
    }

    /** A frequency with three decimals below 100 Hz and two above (the digits shown should be ones that mean
     * something, not noise). */
    fun freqText(hz: Double, comma: Boolean = false): String =
        number(if (hz < 100) fmt("%.3f", hz) else fmt("%.2f", hz), comma)

    /** A4 with one decimal ("440.0"). */
    fun a4Text(a4: Double, comma: Boolean = false): String = number(fmt("%.1f", a4), comma)

    /** Where CENTS falls on the needle's scale, from -1 (-50 cents) to 1 (+50 cents): "linear" (a cent is a cent
     * anywhere) or "fine" (an arctangent, as the gauge of Tuneo, by Braulio Ríos: the cents near the centre spread
     * out, the far ones close up, ±50 still at the ends). */
    fun needleFraction(cents: Double, scale: String = "linear"): Double {
        val c = cents.coerceIn(-NEEDLE_RANGE, NEEDLE_RANGE)
        if (scale == "fine") return atan(c / FINE_KNEE) / atan(NEEDLE_RANGE / FINE_KNEE)
        return c / NEEDLE_RANGE
    }

    /** The marks of the scale: [(cents, major)], the majors labelled. */
    fun needleTicks(scale: String = "linear"): List<Pair<Int, Boolean>> {
        val marks = if (scale == "fine") {
            listOf(0, 1, 2, 5, 10, 20, 50).map { it to true } + listOf(3, 4, 30, 40).map { it to false }
        } else (0..50 step 5).map { it to (it % 10 == 0) }
        return marks.flatMap { (c, major) -> listOf(c to major, -c to major) }.distinct()
            .sortedWith(compareBy({ it.first }, { it.second }))
    }

    /** Green within the tolerance, amber within five times it, red beyond: 0, 1 or 2. */
    fun deviationLevel(cents: Double, tolerance: Double): Int {
        val a = abs(cents)
        return if (a <= tolerance) 0 else if (a <= 5 * tolerance) 1 else 2
    }

    // El espectro que se muestra: de dónde a dónde (Hz, en escala logarítmica) y cuántas muestras recientes
    const val SPECTRUM_LOW = 30.0
    const val SPECTRUM_HIGH = 5000.0
    const val SPECTRUM_SAMPLES = 16384
    // A peak named on the spectrum stands this far over its background (dB)
    const val PEAK_DB = 15.0

    /** The spectrum of SAMPLES as POINTS (frequency, dBFS) pairs, log-spaced from SPECTRUM_LOW to SPECTRUM_HIGH:
     * the loudest bin around each point, so a narrow partial never falls between two points. */
    fun spectrum(x: DoubleArray, rate: Double, points: Int = 400): Pair<DoubleArray, DoubleArray> {
        if (x.size < 256) return DoubleArray(0) to DoubleArray(0)
        val win = Pitch.hanning(x.size)
        val m = Pitch.mean(x)
        val size = Fft.pow2(x.size)
        val spec = Fft.rfft(DoubleArray(x.size) { (x[it] - m) * win[it] }, size)
        val scale = 2 / win.sum()
        val db = DoubleArray(spec.size) { 20 * log10(spec.magnitude(it) * scale + 1e-12) }
        val df = rate / size
        val hiEdge = min(SPECTRUM_HIGH, 0.45 * rate)
        val lnLo = ln(SPECTRUM_LOW)
        val lnHi = ln(hiEdge)
        val edges = DoubleArray(points + 1) { exp(lnLo + (lnHi - lnLo) * it / points) }
        val outF = DoubleArray(points)
        val outDb = DoubleArray(points)
        for (i in 0 until points) {
            val lo = edges[i]
            val hi = edges[i + 1]
            val a = (lo / df).toInt()
            val b = max(a + 1, ceil(hi / df).toInt())
            outF[i] = sqrt(lo * hi)
            outDb[i] = if (a < db.size) {
                var best = Double.NEGATIVE_INFINITY
                for (k in a until min(b, db.size)) best = max(best, db[k])
                best
            } else -240.0
        }
        return outF to outDb
    }

    /** The clearest peaks of the spectrum of X, [(frequency, dBFS)] loudest first: those standing PEAK_DB over
     * the sound around them (the prominence of Pitch.kt, as Strobie's spectrum names its loudest peaks). */
    fun peaks(x: DoubleArray, rate: Double, most: Int = 5): List<Pair<Double, Double>> {
        if (x.size < 1024) return emptyList()
        val (prom, df) = Pitch.prominence(x, rate)
        val size = Math.round(rate / df).toInt()
        val win = Pitch.hanning(x.size)
        val m = Pitch.mean(x)
        val spec = Fft.rfft(DoubleArray(x.size) { (x[it] - m) * win[it] }, size)
        val scale = 2 / win.sum()
        val db = DoubleArray(spec.size) { 20 * log10(spec.magnitude(it) * scale + 1e-12) }
        val lo = (SPECTRUM_LOW / df).toInt()
        val hi = min(db.size - 2, (SPECTRUM_HIGH / df).toInt())
        val found = mutableListOf<Pair<Double, Double>>()
        for (i in max(lo, 1) until hi) {
            if (prom[i] >= PEAK_DB && db[i] >= db[i - 1] && db[i] > db[i + 1]) {
                // el máximo entre casillas, por una parábola en dB
                val a = db[i - 1]; val b = db[i]; val c = db[i + 1]
                val den = a - 2 * b + c
                val shift = if (den < 0) 0.5 * (a - c) / den else 0.0
                found.add((i + shift) * df to b)
            }
        }
        found.sortBy { -it.second }
        // (sin dos picos del mismo lóbulo: a menos de un cuarto de tono, el más fuerte)
        val kept = mutableListOf<Pair<Double, Double>>()
        for ((f, level) in found) {
            if (kept.all { abs(Notes.cents(f, it.first)) > 50 }) kept.add(f to level)
            if (kept.size == most) break
        }
        return kept
    }

    /** A peak as the note nearest to it, with its cents: "E3 +2". */
    fun peakLabel(frequency: Double, s: Settings): String {
        val midi = Notes.nearest(frequency, s.a4)
        val c = Notes.cents(frequency, Notes.frequency(midi, s.a4))
        return noteFull(midi, s) + " " + String.format(Locale.ROOT, "%+.0f", c)
    }
}

/** The real strobe's bands (from the readings) drawn smoothly between readings.
 *
 * Las lecturas llegan cada 25 ms y la pantalla se dibuja cada 16: entre una y otra, cada banda sigue a la
 * velocidad que traía (como mucho 60 ms, por si las lecturas se detienen). */
class Follower {
    companion object {
        const val LIMIT = 0.06
    }

    private var bands: List<Band> = emptyList()
    private var time = 0.0
    private var speed: List<Double> = emptyList()

    fun update(new: List<Band>, now: Double) {
        if (new.isEmpty()) {
            bands = emptyList(); speed = emptyList()
            return
        }
        if (new != bands) {
            speed = if (bands.isNotEmpty() && bands.size == new.size && now > time) {
                val dt = now - time
                bands.indices.map { (new[it].position - bands[it].position) / dt }
            } else List(new.size) { 0.0 }
            bands = new
            time = now
        }
    }

    /** [(phase in 0..1, alpha), ...] of each band at NOW. */
    fun phases(now: Double): List<Pair<Double, Double>> {
        val ahead = min(max(0.0, now - time), LIMIT)
        return bands.indices.map {
            val p = bands[it].position + speed[it] * ahead
            (p - kotlin.math.floor(p)) to bands[it].alpha
        }
    }
}
