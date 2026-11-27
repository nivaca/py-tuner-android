// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Un estroboscopio de verdad: cada banda sigue la fase de una parcial del
 * sonido, como strobe.py de py-tuner.
 *
 * Un estroboscopio mecánico gira a la frecuencia de la nota buscada y lo
 * ilumina el sonido: si la nota está afinada, el dibujo se queda quieto; si
 * no, gira tanto más rápido cuanto más se aparta. Aquí cada banda hace lo
 * mismo con números, como el estroboscopio de Entropy Piano Tuner (Haye
 * Hinrichsen y Christoph Wick): multiplica el sonido por un fasor que gira a
 * la frecuencia de su parcial (la demodulación), y guarda un promedio que se
 * olvida poco a poco; la fase de ese promedio es la posición del dibujo.
 *
 * Como en Strobie (Davorin Šego), la velocidad se escala para que un cent sea
 * una franja por segundo en cualquier nota, y una banda se apaga cuando su
 * parcial no sobresale del ruido que hay entre las parciales. Dos modos: en
 * "vernier", las tres bandas siguen la parcial más clara, a una, dos y cuatro
 * veces la velocidad; en "harmonics", cada banda muestra su parcial (la 1, la
 * 2 y la 3). Las parciales se buscan donde las pone la inarmonicidad medida de
 * la cuerda, así que en una cuerda afinada todas se quedan quietas.
 */
package io.github.nivaca.pytuner

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One band of the strobe as it is to be drawn: its position (in stripes) and how visible it is (0..1). */
data class Band(val position: Double, val alpha: Double)

class Strobe(rate: Double, mode: String = "vernier") {
    companion object {
        val MODES = listOf("vernier", "harmonics")
        // Las parciales que se siguen, y las velocidades de cada banda, por modo
        val VERNIER_PARTIALS = intArrayOf(1, 2, 3, 4)
        val VERNIER_SPEEDS = intArrayOf(1, 2, 4)
        val HARMONIC_PARTIALS = intArrayOf(1, 2, 3)
        // How fast each of the two averages forgets (seconds): longer is steadier and slower to follow a turn of
        // the peg. Dos promedios en cascada dejan pasar las parciales vecinas y la imagen del sonido unos 60 dB
        // por debajo, donde uno solo las dejaba a 35 dB y la fase temblaba un grado.
        const val TIME_CONSTANT = 0.05
        // A band shows fully when its partial stands this far over the noise between partials (dB), and not at
        // all below FADE_FROM_DB
        const val FADE_FROM_DB = 3.0
        const val FADE_FULL_DB = 18.0
        // Vernier: another partial is followed only when it stands this many dB clearer than the one followed
        const val SWITCH_DB = 6.0
        // Stripes per second for each cent of deviation, before a band's own speed
        const val STRIPES_PER_CENT = 1.0
    }

    val rate = rate
    var mode: String = if (mode in MODES) mode else "vernier"
    var target = 0.0
        private set
    var inharmonicity = 0.0
        private set
    private var clock = 0L  // muestras desde el principio: la fase de cada fasor sale de aquí, sin acumular error

    private lateinit var z1r: DoubleArray; private lateinit var z1i: DoubleArray  // el primer promedio
    private lateinit var zr: DoubleArray; private lateinit var zi: DoubleArray  // el segundo, el que se dibuja
    private lateinit var n1r: DoubleArray; private lateinit var n1i: DoubleArray
    private lateinit var nr: DoubleArray; private lateinit var ni: DoubleArray
    private lateinit var lastAngle: DoubleArray
    private lateinit var position: DoubleArray  // franjas por parcial, sin dar la vuelta
    private var vernier = 0.0  // franjas del vernier: lo que avanza la parcial elegida en cada momento
    private var best = 0
    private var ok: BooleanArray? = null

    init {
        reset()
    }

    val partials: IntArray get() = if (mode == "vernier") VERNIER_PARTIALS else HARMONIC_PARTIALS

    fun reset() {
        val n = partials.size
        z1r = DoubleArray(n); z1i = DoubleArray(n); zr = DoubleArray(n); zi = DoubleArray(n)
        n1r = DoubleArray(n); n1i = DoubleArray(n); nr = DoubleArray(n); ni = DoubleArray(n)
        lastAngle = DoubleArray(n) { Double.NaN }
        position = DoubleArray(n)
        vernier = 0.0
        best = 0
        ok = null
    }

    /** Point the bands at FREQUENCY (0: none). A new note (more than a quarter of a semitone away) starts the
     * averages over; the same note, a few cents moved by an offset or a smoothed B, keeps them. */
    fun setTarget(frequency: Double, inharmonicity: Double = 0.0) {
        val far = target <= 0 || frequency <= 0 || abs(Notes.cents(frequency, target)) > 25
        target = frequency
        this.inharmonicity = max(0.0, inharmonicity)
        if (far) reset()
    }

    /** Where each partial is looked for: n·f0·√(1+B·n²), with f0 such that the first partial is the target. */
    fun frequencies(): DoubleArray {
        val b = inharmonicity
        val f0 = target / sqrt(1 + b)
        return DoubleArray(partials.size) { val n = partials[it].toDouble(); n * f0 * sqrt(1 + b * n * n) }
    }

    /** Takes the newest SAMPLES[FROM, FROM+COUNT) (only those not fed before). */
    fun feed(samples: DoubleArray, from: Int = 0, count: Int = samples.size - from) {
        if (count <= 0) return
        val start = clock
        clock += count
        if (target <= 0) return
        val f = frequencies()
        val okNow = BooleanArray(f.size) { f[it] < 0.45 * rate }
        // Dos promedios que se olvidan, en cascada (z1[n] = d·z1[n-1] + u[n], z2[n] = d·z2[n-1] + z1[n]), de un
        // bloque de L muestras a la vez: z1 ← d^L·z1 + Σ d^(L-k)·u_k, z2 ← d^L·z2 + L·d^L·z1 + Σ (L-k+1)·d^(L-k)·u_k.
        val decay = exp(-1 / (TIME_CONSTANT * rate))
        val w1 = DoubleArray(count) { decay.pow((count - 1 - it).toDouble()) }
        val w2 = DoubleArray(count) { (count - it) * w1[it] }
        val old = decay.pow(count.toDouble())
        for (i in f.indices) {
            if (!okNow[i]) continue
            // Entre una parcial y la siguiente (a media f0 de distancia) no hay más que ruido: su nivel compara.
            for (between in 0..1) {
                val freq = if (between == 0) f[i] else f[i] + target / 2
                // la fase al principio del bloque, de la cuenta entera de muestras (solo la parte fraccionaria)
                val cycles = freq * start / rate
                val a0 = -2 * PI * (cycles - floor(cycles))
                val dr = cos(-2 * PI * freq / rate)
                val di = sin(-2 * PI * freq / rate)
                var er = cos(a0)
                var ei = sin(a0)
                var s1r = 0.0; var s1i = 0.0; var s2r = 0.0; var s2i = 0.0
                for (k in 0 until count) {
                    val x = samples[from + k]
                    s1r += w1[k] * x * er; s1i += w1[k] * x * ei
                    s2r += w2[k] * x * er; s2i += w2[k] * x * ei
                    val t = er * dr - ei * di
                    ei = er * di + ei * dr
                    er = t
                    if (k and 255 == 255) {
                        // de nuevo exacta cada 256 muestras, para que el giro no se desvíe
                        val c = freq * (start + k + 1) / rate
                        val a = -2 * PI * (c - floor(c))
                        er = cos(a); ei = sin(a)
                    }
                }
                if (between == 0) {
                    zr[i] = old * zr[i] + count * old * z1r[i] + s2r
                    zi[i] = old * zi[i] + count * old * z1i[i] + s2i
                    z1r[i] = old * z1r[i] + s1r
                    z1i[i] = old * z1i[i] + s1i
                } else {
                    nr[i] = old * nr[i] + count * old * n1r[i] + s2r
                    ni[i] = old * ni[i] + count * old * n1i[i] + s2i
                    n1r[i] = old * n1r[i] + s1r
                    n1i[i] = old * n1i[i] + s1i
                }
            }
        }
        // La fase de cada banda avanza tanto como giró su promedio, escalada a franjas por cent.
        val moved = DoubleArray(f.size)
        for (i in f.indices) {
            val angle = atan2(zi[i], zr[i])
            val step = if (lastAngle[i].isNaN()) 0.0 else {
                val d = angle - lastAngle[i] + PI
                d - 2 * PI * floor(d / (2 * PI)) - PI
            }
            lastAngle[i] = angle
            // un ciclo de diferencia a f Hz son 1200/(f·ln 2) cents por segundo
            val centsPerCycle = 1200 / (max(f[i], 1e-9) * ln(2.0))
            moved[i] = step / (2 * PI) * centsPerCycle * STRIPES_PER_CENT
            position[i] += moved[i]
        }
        ok = okNow
        // El vernier suma lo que avanza la parcial más clara; cambia de parcial solo si otra es mucho más clara
        // (tomar la posición de otra, que anduvo distinto, sería un salto).
        val snr = snr()
        for (i in snr.indices) if (!okNow[i]) snr[i] = Double.NEGATIVE_INFINITY
        var top = 0
        for (i in snr.indices) if (snr[i] > snr[top]) top = i
        if (snr[top] > snr[best] + SWITCH_DB) best = top
        vernier += moved[best]
    }

    /** How far each partial stands over the noise between partials, in dB. */
    fun snr(): DoubleArray = DoubleArray(zr.size) {
        20 * log10((sqrt(zr[it] * zr[it] + zi[it] * zi[it]) + 1e-12) / (sqrt(nr[it] * nr[it] + ni[it] * ni[it]) + 1e-12))
    }

    /** The three bands to draw (positions in stripes, as many cents as a stripe per second). */
    fun bands(): List<Band> {
        if (target <= 0) return List(3) { Band(0.0, 0.0) }
        val snr = snr()
        val alpha = DoubleArray(snr.size) {
            val a = ((snr[it] - FADE_FROM_DB) / (FADE_FULL_DB - FADE_FROM_DB)).coerceIn(0.0, 1.0)
            if (ok?.get(it) == false) 0.0 else a
        }
        if (mode == "vernier") {
            // la parcial más clara, a una, dos y cuatro veces su velocidad
            return VERNIER_SPEEDS.map { Band(vernier * it, alpha[best]) }
        }
        return position.indices.map { Band(position[it], alpha[it]) }
    }
}
