// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Estimación de la frecuencia fundamental de un sonido de cuerda, en dos
 * pasos, como pitch.py de py-tuner.
 *
 * Primero, una estimación gruesa del período con el método de McLeod (la
 * función de diferencia cuadrada normalizada, NSDF, calculada con la FFT),
 * que resiste bien los errores de octava. Después, un refinamiento fino: la
 * frecuencia de cada armónico se busca como el máximo exacto de la
 * transformada de Fourier en tiempo discreto de la señal enventanada (Newton
 * sobre |X(f)|², sin el sesgo de la interpolación entre casillas de la FFT),
 * y la fundamental sale de un ajuste por mínimos cuadrados ponderados al
 * modelo de una cuerda real, f_n = n·f0·√(1 + B·n²), que tiene en cuenta su
 * inarmonicidad B.
 *
 * El módulo no sabe nada del audio ni de las notas: recibe muestras y
 * devuelve una frecuencia en Hz, con su claridad y su nivel.
 */
package io.github.nivaca.pytuner

import java.util.concurrent.ConcurrentHashMap
import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** What one analysis frame says.
 *
 * frequency: the first partial in Hz (0.0 when no pitch was found). clarity: the height of the chosen NSDF peak,
 * 0..1 (1 = perfectly periodic). level: the RMS level of the frame in dBFS, in the band of the notes
 * (Detector.bandLevel). inharmonicity: the fitted B
 * coefficient (0.0 when it could not be fitted). harmonics: how many partials took part in the fit; partials, which
 * (StringModel learns from them). */
data class Estimate(
    val frequency: Double,
    val clarity: Double,
    val level: Double,
    val inharmonicity: Double = 0.0,
    val harmonics: Int = 0,
    val partials: List<Partial> = emptyList(),
) {
    val found get() = frequency > 0.0
}

/** A partial found by the fine stage: its number, its frequency and its amplitude. */
data class Partial(val n: Int, val frequency: Double, val amplitude: Double)

object Pitch {
    // Ventana de Blackman-Harris de cuatro términos: lóbulos laterales a -92 dB,
    // de modo que un armónico vecino casi no desplaza el máximo de otro.
    private val BH = doubleArrayOf(0.35875, 0.48829, 0.14128, 0.01168)

    // The smallest frame the fine stage uses, whatever the pitch.
    const val MIN_FINE = 4096

    // Las ventanas ya hechas, por tamaño: el análisis repite los mismos cuarenta veces por segundo (no se
    // modifican nunca; quien las usa, las lee).
    private val bhWindows = ConcurrentHashMap<Int, DoubleArray>()
    private val hannWindows = ConcurrentHashMap<Int, DoubleArray>()

    /** Una ventana simétrica de Blackman-Harris de cuatro términos y N puntos. */
    fun blackmanHarris(n: Int): DoubleArray = bhWindows.getOrPut(n) {
        if (bhWindows.size > 64) bhWindows.clear()
        DoubleArray(n) {
            val k = it * (2 * PI / (n - 1))
            BH[0] - BH[1] * cos(k) + BH[2] * cos(2 * k) - BH[3] * cos(3 * k)
        }
    }

    /** numpy.hanning(N). */
    fun hanning(n: Int): DoubleArray = hannWindows.getOrPut(n) {
        if (hannWindows.size > 64) hannWindows.clear()
        if (n == 1) doubleArrayOf(1.0) else DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / (n - 1)) }
    }

    /** El nivel RMS de X[FROM, FROM+COUNT) en dBFS (-inf para el silencio). */
    fun levelDb(x: DoubleArray, from: Int = 0, count: Int = x.size - from): Double {
        if (count <= 0) return Double.NEGATIVE_INFINITY
        var sum = 0.0
        for (i in from until from + count) sum += x[i] * x[i]
        val rms = sqrt(sum / count)
        return if (rms > 0) 20 * log10(rms) else Double.NEGATIVE_INFINITY
    }

    fun mean(x: DoubleArray): Double = if (x.isEmpty()) 0.0 else x.sum() / x.size

    /** McLeod's normalized square difference function of X for lags 0..MAX_LAG.
     *
     * n(τ) = 2·r(τ) / m(τ), with r the autocorrelation and m(τ) = Σ (x[j]² + x[j+τ]²) over the overlapping
     * part. */
    fun nsdf(x: DoubleArray, maxLag: Int): DoubleArray {
        val w = x.size
        val size = Fft.pow2(2 * w)
        val spec = Fft.rfft(x, size)
        for (k in 0 until spec.size) {
            spec.re[k] = spec.re[k] * spec.re[k] + spec.im[k] * spec.im[k]
            spec.im[k] = 0.0
        }
        val r = Fft.irfft(spec, size)
        // m(τ) con sumas acumuladas: la energía de x[0:w-τ] más la de x[τ:w]
        val sq = DoubleArray(w + 1)
        for (i in 0 until w) sq[i + 1] = sq[i] + x[i] * x[i]
        val out = DoubleArray(maxLag + 1)
        for (lag in 0..maxLag) {
            if (lag > w) break
            val m = (sq[w - lag] - sq[0]) + (sq[w] - sq[lag])
            if (m > 1e-12) out[lag] = 2 * r[lag] / m
        }
        return out
    }

    /** The period of X in samples (fractional) and its clarity, by McLeod's method.
     *
     * Among the "key maxima" (the highest point between each pair of upward and downward zero crossings of the
     * NSDF) inside [rate/fmax, rate/fmin], the first whose height reaches K times the highest one is taken: the
     * first, and not the highest, so that twice the period is never chosen. (0.0, 0.0) when there is none. */
    fun coarsePeriod(x: DoubleArray, rate: Double, fmin: Double, fmax: Double, k: Double = 0.9): Pair<Double, Double> {
        val (period, clarity, _) = coarse(x, rate, fmin, fmax, k)
        return period to clarity
    }

    /** coarsePeriod, and the NSDF it was found in (null when there was none to compute). */
    fun coarse(x: DoubleArray, rate: Double, fmin: Double, fmax: Double, k: Double = 0.9):
        Triple<Double, Double, DoubleArray?> {
        val lo = max(2, floor(rate / fmax).toInt())
        var hi = ceil(rate / fmin).toInt()
        val limit = x.size / 2 + x.size / 4
        if (hi + 2 >= limit) hi = limit - 3
        if (hi <= lo) return Triple(0.0, 0.0, null)
        val n = nsdf(x, hi + 1)
        val (period, clarity) = keyMaximum(n, lo, hi, k)
        return Triple(period, clarity, n)
    }

    /** The first key maximum of the NSDF N within LO..HI that reaches K times the highest one. */
    private fun keyMaximum(n: DoubleArray, lo: Int, hi: Int, k: Double): Pair<Double, Double> {
        // Los máximos clave: el más alto de cada tramo positivo de la curva,
        // pasado el primer cruce por cero (antes está el pico trivial de τ = 0).
        val pos = BooleanArray(n.size) { n[it] > 0 }
        var firstNeg = pos.indexOfFirst { !it }
        if (firstNeg < 0) firstNeg = 0
        if (firstNeg == 0 && pos[0]) return 0.0 to 0.0
        val peaks = mutableListOf<Int>()
        var i = firstNeg
        val end = n.size - 1
        while (i < end) {
            while (i < end && !pos[i]) i++
            if (i >= end) break
            var j = i
            var best = i
            while (j < end && pos[j]) {
                if (n[j] > n[best]) best = j
                j++
            }
            if (j >= end && pos[j - 1]) {
                // un tramo que no se cierra puede no tener aún su máximo
                if (best < end - 1) peaks.add(best)
                break
            }
            peaks.add(best)
            i = j
        }
        val kept = peaks.filter { it in lo..hi && it > 0 && it < end }
        if (kept.isEmpty()) return 0.0 to 0.0
        val top = kept.maxOf { n[it] }
        if (top <= 0) return 0.0 to 0.0
        val chosen = kept.first { n[it] >= k * top }
        // Interpolación parabólica del pico, para un período fraccionario.
        val a = n[chosen - 1]
        val b = n[chosen]
        val c = n[chosen + 1]
        val den = a - 2 * b + c
        val shift = if (den < 0) 0.5 * (a - c) / den else 0.0
        val clarity = b - 0.25 * (a - c) * shift
        return (chosen + shift) to min(1.0, clarity)
    }

    // Los fasores se arman por bloques: un valor exacto cada BLOCK muestras por otro dentro del bloque, como
    // _phasors de py-tuner (dos exponenciales pequeñas en lugar de una grande, con la misma precisión).
    private const val BLOCK = 128

    /** The frequencies near GUESSES where |DTFT(Y)| is highest, and their amplitudes.
     *
     * Y is the already windowed frame. Newton's method on P(f) = |X(f)|², with the first and second derivatives
     * of X computed in the same pass. The harmonics are independent of each other, so they are solved in
     * parallel. */
    fun peakFrequencies(y: DoubleArray, rate: Double, guesses: DoubleArray, iterations: Int = 4):
        Pair<DoubleArray, DoubleArray> {
        val n = y.size
        val centre = (n - 1) / 2.0
        // tiempo centrado: fases pequeñas, mejor condicionado
        val ty = DoubleArray(n) { (it - centre) / rate * y[it] }
        val tty = DoubleArray(n) { (it - centre) / rate * ty[it] }
        val f = guesses.copyOf()
        val amps = DoubleArray(f.size)
        // Paso máximo: un cuarto del lóbulo principal (4 casillas de la FFT para Blackman-Harris).
        val maxStep = rate / n
        IntStream.range(0, f.size).parallel().forEach { h ->
            val s = DoubleArray(6)
            var freq = f[h]
            for (iteration in 0..iterations) {
                dtft(y, ty, tty, rate, freq, s, iteration < iterations)
                if (iteration == iterations) {
                    amps[h] = sqrt(s[0] * s[0] + s[1] * s[1])
                    break
                }
                val x0r = s[0]; val x0i = s[1]
                // x1 = -2πi·Σ e·t·y, x2 = -4π²·Σ e·t²·y
                val x1r = 2 * PI * s[3]; val x1i = -2 * PI * s[2]
                val x2r = -4 * PI * PI * s[4]; val x2i = -4 * PI * PI * s[5]
                val d1 = 2 * (x0r * x1r + x0i * x1i)
                val d2 = 2 * (x1r * x1r + x1i * x1i + x0r * x2r + x0i * x2i)
                val step = if (d2 < 0) -d1 / d2 else Math.signum(d1) * maxStep
                freq += step.coerceIn(-maxStep, maxStep)
            }
            f[h] = freq
        }
        return f to amps
    }

    /** Σ e·y (OUT[0], OUT[1]), and with DERIVATIVES also Σ e·t·y (OUT[2], OUT[3]) and Σ e·t²·y (OUT[4], OUT[5]),
     * with e = exp(-2πi·FREQ·t) over the centred times t. */
    private fun dtft(y: DoubleArray, ty: DoubleArray, tty: DoubleArray, rate: Double, freq: Double,
                     out: DoubleArray, derivatives: Boolean) {
        val n = y.size
        val start = -(n - 1) / 2.0 / rate
        val fineR = DoubleArray(BLOCK)
        val fineI = DoubleArray(BLOCK)
        for (j in 0 until BLOCK) {
            val a = -2 * PI * freq * j / rate
            fineR[j] = cos(a); fineI[j] = sin(a)
        }
        var s0r = 0.0; var s0i = 0.0; var s1r = 0.0; var s1i = 0.0; var s2r = 0.0; var s2i = 0.0
        var b = 0
        var base = 0
        while (base < n) {
            val a = -2 * PI * freq * (start + b * (BLOCK / rate))
            val cr = cos(a)
            val ci = sin(a)
            val stop = min(BLOCK, n - base)
            if (derivatives) {
                for (j in 0 until stop) {
                    val er = cr * fineR[j] - ci * fineI[j]
                    val ei = cr * fineI[j] + ci * fineR[j]
                    val k = base + j
                    s0r += er * y[k]; s0i += ei * y[k]
                    s1r += er * ty[k]; s1i += ei * ty[k]
                    s2r += er * tty[k]; s2i += ei * tty[k]
                }
            } else {
                for (j in 0 until stop) {
                    val k = base + j
                    s0r += (cr * fineR[j] - ci * fineI[j]) * y[k]
                    s0i += (cr * fineI[j] + ci * fineR[j]) * y[k]
                }
            }
            b++
            base += BLOCK
        }
        out[0] = s0r; out[1] = s0i; out[2] = s1r; out[3] = s1i; out[4] = s2r; out[5] = s2i
    }

    fun median(values: DoubleArray): Double {
        val s = values.sortedArray()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else 0.5 * (s[m - 1] + s[m])
    }

    /** The first partial of X, refined from F_GUESS with the harmonics: (frequency, B, partials).
     *
     * Each harmonic up to MAX_HARMONICS (and below Nyquist·0.9) is located exactly; those weaker than FLOOR_DB
     * below the strongest, or not clearly above the noise floor, are dropped. Then (f_n/n)² = f0²·(1 + B·n²) is
     * fitted by weighted least squares (weights (n·A_n)², which is how the variance of each estimate falls),
     * and the first partial is f0·√(1+B).
     *
     * With INHARMONICITY (the B already known of the string), the first partial comes instead from every partial
     * with B held there (heldFirst), each weighted further by its TRUST; the B returned is still this frame's own. */
    fun refine(x: DoubleArray, rate: Double, fGuess: Double, maxHarmonics: Int = 16, floorDb: Double = -50.0,
               inharmonicity: Double? = null, trust: Map<Int, Double>? = null):
        Triple<Double, Double, List<Partial>> {
        val win = blackmanHarris(x.size)
        var wsum = 0.0
        var wx = 0.0
        for (i in x.indices) { wsum += win[i]; wx += win[i] * x[i] }
        val avg = wx / wsum
        val y = DoubleArray(x.size) { (x[it] - avg) * win[it] }
        val count = min(maxHarmonics.toDouble(), floor(0.45 * rate / fGuess)).toInt()
        if (count < 1) return Triple(0.0, 0.0, emptyList())
        val floor = 10.0.pow(floorDb / 20)
        // El ruido de fondo, en las mismas unidades que |X(f)|: la mediana del
        // espectro, que los pocos armónicos casi no mueven. Un pico que no le saque
        // 12 dB es ruido, y con el peso n² de los armónicos altos dañaría el ajuste.
        // (numpy lo calcula con el tamaño exacto del cuadro; aquí, con ceros hasta
        // la potencia de dos siguiente, que da la misma escala.)
        val noise = 4 * median(Fft.rfft(y, Fft.pow2(y.size)).magnitudes())
        // Primera pasada con los armónicos bajos, donde la inarmonicidad casi no
        // mueve nada; de ahí salen f0 y B para predecir dónde están los altos.
        val low = IntArray(min(count, 6)) { it + 1 }
        var guesses = DoubleArray(low.size) { low[it] * fGuess }
        var (freqs, amps) = peakFrequencies(y, rate, guesses)
        var keep = plausible(freqs, guesses, amps, fGuess, floor, noise)
        var ns = low.filterIndexed { i, _ -> keep[i] }.toIntArray()
        var fs = freqs.filterIndexed { i, _ -> keep[i] }.toDoubleArray()
        var am = amps.filterIndexed { i, _ -> keep[i] }.toDoubleArray()
        var (f0, b) = if (ns.isNotEmpty()) fit(ns, fs, am) else 0.0 to 0.0
        if (f0 > 0 && count > low.size) {
            val all = IntArray(count) { it + 1 }
            guesses = DoubleArray(count) { all[it] * f0 * sqrt(1 + b * all[it] * all[it]) }
            val found = peakFrequencies(y, rate, guesses)
            freqs = found.first; amps = found.second
            keep = plausible(freqs, guesses, amps, fGuess, floor, noise)
            ns = all.filterIndexed { i, _ -> keep[i] }.toIntArray()
            fs = freqs.filterIndexed { i, _ -> keep[i] }.toDoubleArray()
            am = amps.filterIndexed { i, _ -> keep[i] }.toDoubleArray()
            val fitted = fit(ns, fs, am)
            f0 = fitted.first; b = fitted.second
        }
        val partials = ns.indices.map { Partial(ns[it], fs[it], am[it]) }
        if (f0 <= 0) return Triple(0.0, 0.0, partials)
        // Con el B de la cuerda ya sabido, el cuadro no lo vuelve a adivinar: así f0 y B no se compensan entre sí.
        if (inharmonicity != null && partials.isNotEmpty()) {
            return Triple(heldFirst(partials, inharmonicity, trust), b, partials)
        }
        return Triple(f0 * sqrt(1 + b), b, partials)
    }

    /** The first partial from PARTIALS, with the inharmonicity held at B. TRUST: a factor (0..1] for each
     * partial number, how steady it has been; a partial not in it gets the lowest one there. */
    fun heldFirst(partials: List<Partial>, b: Double, trust: Map<Int, Double>? = null): Double {
        // Uno que aún no tiene historia (recién salido del ruido) no vale más que el peor conocido
        val low = trust?.values?.minOrNull() ?: 1.0
        var sw = 0.0
        var swf = 0.0
        for (p in partials) {
            val n = p.n.toDouble()
            // Cada parcial dice dónde está la primera, si B es el de la cuerda: f_1 = f_n·√(1+B) / (n·√(1+B·n²))
            val one = p.frequency * sqrt(1 + b) / (n * sqrt(1 + b * n * n))
            // los mismos pesos del ajuste libre, (n·A_n)², por la confianza
            val w = (n * p.amplitude).pow(2) * (trust?.get(p.n) ?: low)
            sw += w
            swf += w * one
        }
        return swf / sw
    }

    /** Which found peaks count as harmonics: strong enough (FLOOR times the strongest, and above NOISE) and still
     * near where they were looked for (a peak that wandered a quarter of f0 away is something else). */
    private fun plausible(freqs: DoubleArray, guesses: DoubleArray, amps: DoubleArray, fGuess: Double,
                          floor: Double, noise: Double): BooleanArray {
        val top = amps.maxOrNull() ?: 0.0
        if (top <= 0) return BooleanArray(amps.size)
        return BooleanArray(amps.size) {
            amps[it] >= top * floor && amps[it] > noise && abs(freqs[it] - guesses[it]) < 0.25 * fGuess
        }
    }

    /** f0 y B a partir de los parciales (n, f_n, A_n), con B ≥ 0; (0, 0) si no se puede. */
    fun fit(ns: IntArray, freqs: DoubleArray, amps: DoubleArray): Pair<Double, Double> {
        if (ns.isEmpty()) return 0.0 to 0.0
        val y = DoubleArray(ns.size) { freqs[it] / ns[it] }
        val w = DoubleArray(ns.size) { (ns[it] * amps[it]).let { v -> v * v } }
        if (ns.size >= 3 && ns.max() >= 3) {
            // Al cuadrado, el modelo es lineal sin aproximación alguna:
            // (f_n/n)² = f0² + f0²·B·n². Mínimos cuadrados con los pesos, por
            // Gram-Schmidt sobre las dos columnas (como lstsq, sin las ecuaciones
            // normales, que pierden la mitad de las cifras).
            val sw = DoubleArray(w.size) { sqrt(w[it]) }
            val c1 = DoubleArray(ns.size) { sw[it] }
            val c2 = DoubleArray(ns.size) { ns[it].toDouble() * ns[it] * sw[it] }
            val rhs = DoubleArray(ns.size) { y[it] * y[it] * sw[it] }
            val r11 = sqrt(c1.sumOf { it * it })
            if (r11 > 0) {
                for (i in c1.indices) c1[i] /= r11
                val r12 = c1.indices.sumOf { c1[it] * c2[it] }
                for (i in c2.indices) c2[i] -= r12 * c1[i]
                val r22 = sqrt(c2.sumOf { it * it })
                if (r22 > 1e-300) {
                    for (i in c2.indices) c2[i] /= r22
                    val q1 = c1.indices.sumOf { c1[it] * rhs[it] }
                    val q2 = c2.indices.sumOf { c2[it] * rhs[it] }
                    val c = q2 / r22
                    val a = (q1 - r12 * c) / r11
                    if (a > 0 && c >= 0) {
                        val bb = c / a
                        // Los valores reales de B en estas cuerdas no pasan de unas milésimas.
                        if (bb < 0.02) return sqrt(a) to bb
                    }
                }
            }
        }
        // Sin ajuste posible: la media ponderada de f_n/n, sin inarmonicidad.
        return (w.indices.sumOf { w[it] * y[it] } / w.sum()) to 0.0
    }

    /** X without what lies under CORNER Hz: a Butterworth high-pass of ORDER applied by its magnitude in the
     * frequency domain, so without phase shift (the frequencies above keep their exact phase).
     *
     * Como en Strobie (Davorin Šego), que corta bajo A0: se lleva la continua y el retumbo bajo las notas, que
     * inflan la correlación de los períodos largos. */
    fun highpass(x: DoubleArray, rate: Double, corner: Double, order: Int = 2): DoubleArray {
        val n = x.size
        // Con ceros detrás, para que el filtro no dé la vuelta: py-tuner pone tantos como muestras, aquí basta
        // con lo que dura la respuesta del filtro (unos 4/CORNER segundos, cuando ya cayó bajo una millonésima),
        // que en un teléfono ahorra la mitad del trabajo.
        val size = Fft.pow2(n + ceil(4 * rate / corner).toInt())
        val spec = Fft.rfft(x, size)
        val gain = highpassGain(size, rate, corner, order)
        for (k in 0 until spec.size) {
            spec.re[k] *= gain[k]; spec.im[k] *= gain[k]
        }
        return Fft.irfft(spec, size).copyOf(n)
    }

    /** X without what lies over CORNER Hz: a Butterworth low-pass of ORDER, applied as highpass() is (by its
     * magnitude in the frequency domain, with zeros behind, without phase shift). */
    fun lowpass(x: DoubleArray, rate: Double, corner: Double, order: Int = 4): DoubleArray {
        val n = x.size
        // ceros detrás, tantos como dura la respuesta del filtro (unos 4/CORNER segundos), para que no dé la vuelta
        val size = Fft.pow2(n + ceil(4 * rate / corner).toInt())
        val spec = Fft.rfft(x, size)
        for (k in 0 until spec.size) {
            // The gain is real, so no bin moves its phase.
            val g = 1 / sqrt(1 + (k * rate / size / corner).pow(2 * order))
            spec.re[k] *= g; spec.im[k] *= g
        }
        return Fft.irfft(spec, size).copyOf(n)
    }

    // The low-pass of the second look at the clarity: this many times the pitch found, and never under this (Hz)
    const val COARSE_HARMONICS = 12.0
    const val COARSE_LOWPASS_MIN = 200.0
    // El nivel se mide hasta tantas veces la nota más aguda del margen, y nunca por debajo de tantos Hz
    const val LEVEL_BAND = 2.0
    const val LEVEL_BAND_MIN = 500.0

    private class Gain(val size: Int, val rate: Double, val corner: Double, val order: Int, val gain: DoubleArray)
    @Volatile private var lastGain: Gain? = null

    /** La ganancia del filtro en cada casilla, guardada: es la misma cuadro tras cuadro. */
    private fun highpassGain(size: Int, rate: Double, corner: Double, order: Int): DoubleArray {
        lastGain?.let { if (it.size == size && it.rate == rate && it.corner == corner && it.order == order) return it.gain }
        val gain = DoubleArray(size / 2 + 1) { k ->
            if (k == 0) 0.0 else 1 / sqrt(1 + (corner / max(k * rate / size, 1e-9)).pow(2 * order))
        }
        lastGain = Gain(size, rate, corner, order, gain)
        return gain
    }

    /** numpy.percentile(V, Q), with linear interpolation; V is reordered. Only the one or two values it needs
     * are put in place (a selection, not a sort). */
    fun percentile(v: DoubleArray, q: Double): Double {
        val pos = q / 100 * (v.size - 1)
        val i = floor(pos).toInt()
        val frac = pos - i
        val a = select(v, i)
        if (frac == 0.0 || i + 1 >= v.size) return a
        // el siguiente es el menor de los que quedaron por encima
        var b = Double.POSITIVE_INFINITY
        for (j in i + 1 until v.size) if (v[j] < b) b = v[j]
        return a + (b - a) * frac
    }

    /** The K-th smallest value of V (V is reordered so that it sits at K, the smaller ones before it). */
    private fun select(v: DoubleArray, k: Int): Double {
        var lo = 0
        var hi = v.size - 1
        while (lo < hi) {
            // la mediana de tres como pivote
            val mid = (lo + hi) ushr 1
            if (v[mid] < v[lo]) swap(v, mid, lo)
            if (v[hi] < v[lo]) swap(v, hi, lo)
            if (v[hi] < v[mid]) swap(v, hi, mid)
            val pivot = v[mid]
            var i = lo
            var j = hi
            while (i <= j) {
                while (v[i] < pivot) i++
                while (v[j] > pivot) j--
                if (i <= j) { swap(v, i, j); i++; j-- }
            }
            if (k <= j) hi = j else if (k >= i) lo = i else return v[k]
        }
        return v[k]
    }

    private fun swap(v: DoubleArray, a: Int, b: Int) { val t = v[a]; v[a] = v[b]; v[b] = t }

    /** How far each bin of X's spectrum stands over the sound around it, in dB (0..CAP), and the bin width in Hz.
     *
     * The background is the lower quartile of the bins within 40 Hz either side, worked out every few bins and
     * joined by straight lines, as Strobie's harmonic stack does: a partial and its lobes take a small share of
     * the bins around them, so the quartile falls between partials. A peak counts by how far it stands out, not
     * by its level, so a loud low rumble and a soft clear partial weigh alike. */
    fun prominence(x: DoubleArray, rate: Double, cap: Double = 40.0, from: Int = 0, count: Int = x.size - from):
        Pair<DoubleArray, Double> {
        val db = spectrumDb(x, from, count, rate)
        return prominenceOf(db.first, db.second, cap) to db.second
    }

    /** The spectrum of X[FROM, FROM+COUNT) in dB, Hann window, padded to twice its length (a power of two), and
     * the bin width. */
    fun spectrumDb(x: DoubleArray, from: Int, count: Int, rate: Double): Pair<DoubleArray, Double> {
        val size = Fft.pow2(2 * count)
        val win = hanning(count)
        var m = 0.0
        for (i in 0 until count) m += x[from + i]
        m /= count
        val y = DoubleArray(count) { (x[from + it] - m) * win[it] }
        val mag = Fft.rfft(y, size).magnitudes()
        val top = mag.maxOrNull() ?: 0.0
        val eps = 1e-12 * (top + 1e-30)
        return DoubleArray(mag.size) { 20 * log10(mag[it] + eps) } to rate / size
    }

    private fun prominenceOf(db: DoubleArray, df: Double, cap: Double): DoubleArray {
        val half = max(4, (40 / df).toInt())
        val step = max(1, half / 4)
        val len = db.size
        // la ventana de cada centro (cada STEP casillas), con el borde repetido fuera del espectro
        val centres = mutableListOf<Int>()
        val values = mutableListOf<Double>()
        val window = DoubleArray(2 * half + 1)
        var c = 0
        while (c < len) {
            for (j in -half..half) window[j + half] = db[(c + j).coerceIn(0, len - 1)]
            centres.add(c)
            values.add(percentile(window, 25.0))
            c += step
        }
        val out = DoubleArray(len)
        var seg = 0
        for (i in 0 until len) {
            while (seg + 1 < centres.size && centres[seg + 1] <= i) seg++
            val background = if (seg + 1 < centres.size) {
                val x0 = centres[seg]; val x1 = centres[seg + 1]
                values[seg] + (values[seg + 1] - values[seg]) * (i - x0).toDouble() / (x1 - x0)
            } else values[seg]
            out[i] = (db[i] - background).coerceIn(0.0, cap)
        }
        return out
    }

    // Lo que cuesta cada lugar de armónico en el que no hay nada (dB de prominencia): el ruido mismo sobresale
    // unos 5 o 6 dB de su cuartil, una parcial de verdad mucho más
    const val SLOT_COST_DB = 8.0
    // A partial this far over its background is clear (it sets the ceiling of the harmonics compared)
    const val CLEAR_DB = 12.0

    /** How well F0 explains the peaks of PROM up to CEILING Hz: for each of its harmonics, its prominence less
     * SLOT_COST_DB (an empty place costs), and less the prominence at each half-harmonic, (n - ½)·F0.
     *
     * Las posiciones intermedias restan, como los picos negativos del núcleo del reconocedor de teclas de Entropy
     * Piano Tuner (Hinrichsen y Wick), y la suma sobre los armónicos, como la pila de armónicos de Strobie
     * (Davorin Šego). Each harmonic is looked for within 1.2 % of n·F0, as a stiff string's partials run
     * sharp. */
    fun harmonicScore(prom: DoubleArray, df: Double, f0: Double, ceiling: Double): Double {
        val count = floor(ceiling / f0).toInt()
        if (count < 1) return Double.NEGATIVE_INFINITY
        fun peak(f: Double): Double {
            val lo = (f * 0.988 / df).toInt()
            val hi = ceil(f * 1.012 / df).toInt() + 1
            if (lo >= prom.size) return 0.0
            var best = Double.NEGATIVE_INFINITY
            for (i in max(lo, 0) until min(hi, prom.size)) best = max(best, prom[i])
            return best
        }
        var score = 0.0
        for (n in 1..count) score += peak(n * f0) - SLOT_COST_DB - peak((n - 0.5) * f0)
        return score
    }

    // The ratios to the coarse pitch that are tried as the real one: the octave and twelfth either side, the
    // usual errors of a period method (a sub-harmonic shared by two ringing partials, or the 2nd harmonic of a
    // string whose fundamental is weak).
    val CANDIDATES = doubleArrayOf(1.0 / 3, 1.0 / 2, 1.0, 2.0, 3.0)
    // How much better (dB of prominence) another candidate must score to replace the coarse pitch
    const val SWITCH_DB = 6.0
    // Lo que gana el candidato que sigue la nota que ya sonaba (a menos de 60 cents de ella): en la cola de una
    // nota, cuando sus parciales se apagan, un múltiplo o un submúltiplo puede ganar por poco y por azar.
    const val CONTINUITY_DB = 12.0
    // An octave or a twelfth up is only taken if the sound also repeats at that shorter lag: its NSDF there at
    // least this share of the NSDF at the period found
    const val UP_PERIODICITY = 0.8

    /** The candidate around GUESS that best explains the spectrum of X, GUESS itself unless another is clearly
     * better. PREFER, the pitch of the note already sounding, gives the candidate near it an advantage (as
     * Tuneo, by Braulio Ríos, narrows its search around the note while it decays). PERIODICITY(ratio), if given,
     * is how periodic the sound is at the period divided by RATIO, relative to the period found: a candidate
     * above GUESS needs it (a sound with a pitch of 3f repeats every third of the period of f). */
    fun chooseOctave(x: DoubleArray, rate: Double, guess: Double, fmin: Double, fmax: Double, periods: Double,
                     prefer: Double? = null, periodicity: ((Double) -> Double)? = null): Double {
        val options = CANDIDATES.filter { r ->
            val f = guess * r
            fmin <= f && f <= fmax && (r <= 1 || periodicity == null || periodicity(r) >= UP_PERIODICITY)
        }.map { guess * it }
        if (options.size < 2) return guess
        // Un cuadro con bastantes períodos del candidato más grave, para que sus armónicos se separen.
        val size = min(x.size, max(MIN_FINE.toDouble(), periods * rate / options.min()).toInt())
        val (prom, df) = prominence(x, rate, from = x.size - size, count = size)
        // Los armónicos se comparan hasta poco más allá de la parcial clara más alta (y no más de doce del
        // candidato del período): por encima no hay nada que explicar, y un seno no premia a sus múltiplos.
        val top = minOf(5000.0, 0.45 * rate, 12 * guess)
        var clear = -1
        for (i in 0 until min(prom.size, (top / df).toInt())) if (prom[i] >= CLEAR_DB) clear = i
        if (clear < 0) return guess
        val ceiling = min(top, 1.1 * clear * df)
        val scores = options.map { f ->
            var s = harmonicScore(prom, df, f, ceiling)
            if (prefer != null && prefer != 0.0 && abs(1200 * ln(f / prefer) / ln(2.0)) < 60) s += CONTINUITY_DB
            s
        }
        val guessScore = options.indexOf(guess).let { if (it >= 0) scores[it] else harmonicScore(prom, df, guess, ceiling) }
        var best = 0
        for (i in scores.indices) if (scores[i] > scores[best]) best = i
        return if (scores[best] > guessScore + SWITCH_DB) options[best] else guess
    }
}

/** The analysis settings, and the frame sizes they imply.
 *
 * rate: sample rate in Hz. fmin, fmax: the range of the fundamental. periods: how many periods of the found
 * pitch the fine frame holds (more: steadier and slower). minLevel: frames quieter than this (dBFS) are
 * silence. minClarity: frames less periodic than this have no pitch. */
class Detector(
    val rate: Double = 48000.0,
    val fmin: Double = 27.5,
    val fmax: Double = 1500.0,
    val periods: Double = 16.0,
    var minLevel: Double = -60.0,
    val minClarity: Double = 0.75,
    val maxHarmonics: Int = 16,
) {
    /** Las muestras que pide el paso grueso: tres períodos de la nota más grave. */
    val coarseSize: Int get() = ceil(3 * rate / fmin).toInt()

    /** Las muestras que usa el paso fino para una altura de FREQUENCY. */
    fun fineSize(frequency: Double): Int = max(Pitch.MIN_FINE.toDouble(), ceil(periods * rate / frequency)).toInt()

    /** The top of the band whose level is measured (Hz): a few times the highest note, so that the room's noise
     * counts only where the notes are. */
    // (bajo el Nyquist, siempre: a 44,1 kHz el modo cromático llega a unos 3,5 kHz)
    val bandTop: Double get() = min(0.45 * rate, max(Pitch.LEVEL_BAND * fmax, Pitch.LEVEL_BAND_MIN))

    /** The level (dBFS) of the last COUNT samples of the high-passed X, in the band of the notes (up to bandTop).
     *
     * A low note through a phone's microphone has its sound in a few narrow partials: in the whole band its
     * level falls into the room's noise long before its partials do. Measured in the band, the note and the
     * learned noise floor are compared where the note is. */
    fun bandLevel(x: DoubleArray, count: Int): Double {
        val tail = x.copyOfRange(x.size - count, x.size)
        return Pitch.levelDb(Pitch.lowpass(tail, rate, bandTop))
    }

    /** Samples a caller should keep: enough for both stages at the lowest note. */
    val history: Int get() = max(coarseSize, fineSize(fmin))

    /** The pitch of the most recent samples (the end of SAMPLES); PREFER, the note already sounding, if any;
     * INHARMONICITY and TRUST, what is known of its string (StringModel), if anything. */
    fun analyze(samples: DoubleArray, prefer: Double? = null, inharmonicity: Double? = null,
                trust: Map<Int, Double>? = null): Estimate {
        if (samples.isEmpty()) return Estimate(0.0, 0.0, Double.NEGATIVE_INFINITY)
        // the newest samples, which the level is measured on
        val lastN = min(samples.size, Pitch.MIN_FINE * 2)
        if (samples.size < 4 * rate / fmax) {
            // Too few samples for any period: only the level, as it comes.
            return Estimate(0.0, 0.0, Pitch.levelDb(samples, samples.size - lastN, lastN))
        }
        // sin lo que queda bajo el margen (a 0,7 de la nota más grave): la continua y el retumbo
        val m0 = Pitch.mean(samples)
        val x = Pitch.highpass(DoubleArray(samples.size) { samples[it] - m0 }, rate, 0.7 * fmin)
        // el nivel, medido solo donde están las notas (y el ruido que les toca)
        val level = bandLevel(x, lastN)
        if (level < minLevel) return Estimate(0.0, 0.0, level)
        val cn = min(x.size, coarseSize)
        val coarse = x.copyOfRange(x.size - cn, x.size)
        val cm = Pitch.mean(coarse)
        for (i in coarse.indices) coarse[i] -= cm
        val (period, firstClarity, found) = Pitch.coarse(coarse, rate, fmin, fmax)
        var clarity = firstClarity
        if (period > 0) {
            // La claridad, otra vez, sobre los parciales bajos de la altura hallada. Por un micrófono de teléfono la
            // fundamental de una cuerda grave llega débil y mandan los parciales altos, que suben por la
            // inarmonicidad y se hunden antes en el ruido: el cuadro deja de parecer periódico aunque la nota esté
            // clara. Como Strobie (Davorin Šego), que detecta bajo un pasabajos.
            val corner = max(Pitch.COARSE_LOWPASS_MIN, Pitch.COARSE_HARMONICS * rate / period)
            // (una nota aguda no lo necesita: su corte quedaría sobre la banda entera)
            if (corner < 0.4 * rate) {
                // Only the clarity is taken from the filtered frame; the period stays the one of the whole band.
                val (_, lowClarity) = Pitch.coarsePeriod(Pitch.lowpass(coarse, rate, corner), rate, fmin, fmax)
                clarity = max(clarity, lowClarity)
            }
        }
        if (period <= 0 || clarity < minClarity) return Estimate(0.0, clarity, level)
        // La periodicidad a una fracción del período, del mismo NSDF del paso grueso (el que ya se calculó, si
        // llega tan lejos: sus valores no dependen de hasta dónde se calcula)
        val need = ceil(period).toInt() + 2
        val n = if (found != null && found.size > need) found else Pitch.nsdf(coarse, need)
        val atPeriod = max(n[Notes.pyRound(period).coerceIn(0, n.size - 1)], 1e-9)
        val periodicity = { ratio: Double ->
            val i = Notes.pyRound(period / ratio)
            if (i >= 2) {
                var best = Double.NEGATIVE_INFINITY
                for (j in max(1, i - 1) until min(i + 2, n.size)) best = max(best, n[j])
                best / atPeriod
            } else 0.0
        }
        val guess = Pitch.chooseOctave(x, rate, rate / period, fmin, fmax, periods, prefer, periodicity)
        val size = fineSize(guess)
        if (x.size < size) {
            // Sin un cuadro fino entero (al empezar a escuchar, o en un teléfono lento) la estimación sería
            // pobre: mejor ninguna, hasta que haya muestras.
            return Estimate(0.0, clarity, level)
        }
        val (freq, b, partials) = Pitch.refine(x.copyOfRange(x.size - size, x.size), rate, guess, maxHarmonics,
            inharmonicity = inharmonicity, trust = trust)
        // El refinamiento no debe alejarse del período: si lo hace, algo lo engañó, y el cuadro no dice nada.
        if (freq <= 0 || abs(Notes.cents(freq, guess)) > 60) return Estimate(0.0, clarity, level)
        return Estimate(freq, clarity, level, b, partials.size, partials)
    }
}

/** What is learnt of the string sounding over its frames: its inharmonicity, and how steady each partial is.
 *
 * Fitted in one frame, f0 and B trade off one against the other: a frame that reads B high reads the first partial
 * low, and on a real string that swing (several cents) is most of the noise of the reading. And the fundamental of
 * a real string often wavers on its own (its two planes of vibration beat), while its upper partials hold still.
 * So B is averaged over the frames, and each partial is trusted by how little it has wandered: the weight of the
 * fit is (n·A_n)² times V/(V + its variance). */
class StringModel {
    // la frecuencia de la nota que se aprende (0: ninguna)
    var reference = 0.0
        private set
    var b = 0.0
        private set
    var frames = 0
        private set
    // por número de parcial: (media en cents, varianza, cuadros)
    private val partials = HashMap<Int, Triple<Double, Double, Int>>()
    val partialCount get() = partials.size

    fun reset() {
        reference = 0.0
        b = 0.0
        frames = 0
        partials.clear()
    }

    /** The B to hold for the note PREFER (the one sounding), or null while it is not known yet. */
    fun inharmonicity(prefer: Double?): Double? {
        if (prefer == null || frames < MODEL_FRAMES || reference <= 0) return null
        // otra nota: lo aprendido no le sirve
        if (abs(Notes.cents(prefer, reference)) > MODEL_CENTS) return null
        return b
    }

    /** V/(V + variance) of each partial seen in enough frames. */
    fun trust(): Map<Int, Double> =
        partials.filterValues { it.third >= MODEL_FRAMES }.mapValues { TRUST_VARIANCE / (TRUST_VARIANCE + it.value.second) }

    /** Takes what the frame EST says; HELD, the B the frame was analysed with (null: none). */
    fun learn(est: Estimate, held: Double?) {
        if (!est.found) return
        if (reference <= 0 || abs(Notes.cents(est.frequency, reference)) > MODEL_CENTS) {
            // A new note: everything starts over
            reset()
            reference = est.frequency
        }
        // B, only from frames with enough partials to tell it
        if (est.harmonics >= 4) {
            frames += 1
            // al principio una media simple; luego, una que olvida poco a poco
            b += (est.inharmonicity - b) * max(1.0 / frames, MODEL_RATE)
        }
        if (held == null) return
        // Lo que dice cada parcial de la primera (con el B sostenido), en cents absolutos
        for (p in est.partials) {
            val n = p.n.toDouble()
            val one = p.frequency * sqrt(1 + held) / (n * sqrt(1 + held * n * n))
            val off = Notes.cents(one, est.frequency)
            // far from all the others: another sound, not a partial
            if (abs(off) > MODEL_CENTS) continue
            val c = off + 1200 * ln(est.frequency) / ln(2.0)
            val (mean0, var0, k0) = partials[p.n] ?: Triple(c, 0.0, 0)
            val k = k0 + 1
            val r = c - mean0
            val g = max(1.0 / k, TRUST_RATE)
            // (la varianza se mide alrededor de la media propia de la parcial, no de la lectura: así no se refuerza
            // a sí misma la parcial que va ganando)
            val variance = if (k > 1) var0 + (r * r - var0) * g else 0.0
            partials[p.n] = Triple(mean0 + g * r, variance, k)
        }
    }

    companion object {
        // How many frames before what is learnt is used, how far (cents) another note is, how fast B and the
        // steadiness of the partials forget, and V, the variance (cents²) at which a partial counts half
        const val MODEL_FRAMES = 4
        const val MODEL_CENTS = 50.0
        const val MODEL_RATE = 0.03
        const val TRUST_RATE = 0.1
        const val TRUST_VARIANCE = 1.0
    }
}
