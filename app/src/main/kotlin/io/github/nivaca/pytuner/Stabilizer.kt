// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El paso de las estimaciones sueltas a una lectura estable, como
 * stabilizer.py de py-tuner.
 *
 * Cada cuadro de análisis da una frecuencia con su ruido; el afinador muestra
 * la media recortada (la mitad central) de las de los últimos instantes,
 * medidas en cents, que resiste un valor aislado y aun así afina por debajo de
 * lo que da un cuadro solo. Un salto grande y sostenido es una nota nueva y
 * vacía la historia; un salto aislado se descarta. Tras un rato sin tono, la
 * nota se apaga.
 */
package io.github.nivaca.pytuner

import kotlin.math.abs
import kotlin.math.pow

/** The steady reading: frequency in Hz, its spread (cents, the half-width of the central half of the recent
 * values), how many values it is made of, and the seconds of sound between the first of them and the last. */
data class Smoothed(val frequency: Double, val spread: Double, val count: Int, val span: Double = 0.0)

/** Smooths a stream of (time, frequency) estimates, 0.0 meaning no pitch.
 *
 * window: seconds of history the reading averages. hold: seconds without a pitch before the note ends. confirm:
 * how many consecutive estimates a jump needs to be taken as a new note. */
class Stabilizer(var window: Double = 0.5, val hold: Double = 0.4, val confirm: Int = 2) {
    companion object {
        // Un salto de más de un tercio de semitono no es la misma nota.
        const val JUMP_CENTS = 35.0
        // A new note right after a pluck (an onset in the last ONSET_S) is taken after `confirm` estimates;
        // without one, it must hold this long, and longer if it is a harmonic or an undertone of the note
        // sounding. Como en Strobie (Davorin Šego): en la cola de una nota, un múltiplo o un submúltiplo suyo
        // aparece a ratos, y una nota nueva de verdad casi siempre llega con un ataque.
        const val ONSET_S = 0.3
        const val NO_ONSET_S = 0.3
        const val RELATED_S = 0.6
        // Las relaciones que cuentan como armónico o subarmónico: la octava, la duodécima, la doble octava y la quinta
        val RELATED_RATIOS = doubleArrayOf(2.0, 3.0, 4.0, 1.5)
        // A note that has just ended is remembered this long: a harmonic or undertone of it that shows up from
        // silence without a pluck (its tail, read an octave down) waits as a jump would
        const val MEMORY_S = 2.0

        /** Whether a jump of CENTS is a harmonic or an undertone (within 50 cents of an octave, a twelfth...). */
        fun related(cents: Double): Boolean = RELATED_RATIOS.any { abs(abs(cents) - 1200 * Notes.log2(it)) < 50 }
    }

    private var values = ArrayDeque<Pair<Double, Double>>()  // (tiempo, cents absolutos)
    private var pending = mutableListOf<Pair<Double, Double>>()
    private var lastSeen = Double.NEGATIVE_INFINITY
    private var lastOnset = Double.NEGATIVE_INFINITY
    private var lastNote: Pair<Double, Double>? = null  // (cents, tiempo) de la última nota

    fun reset() {
        values.clear()
        pending.clear()
        lastSeen = Double.NEGATIVE_INFINITY
    }

    /** Toma una estimación y devuelve la lectura actual (null: no hay nota). ONSET: se acaba de pulsar. */
    fun push(time: Double, freq: Double, onset: Boolean = false): Smoothed? {
        if (onset) lastOnset = time
        if (freq > 0) {
            val c = 1200 * Notes.log2(freq / 440.0)
            var centre = centre()
            if (centre == null && suspect(c, time)) {
                // Desde el silencio, pero pariente de la nota que acaba de callar y sin ataque: se espera como un
                // salto desde ella.
                centre = lastNote!!.first
            } else if (centre == null) {
                pending.clear()
            }
            if ((centre == null || abs(c - centre) <= JUMP_CENTS) && (values.isNotEmpty() || centre == null)) {
                values.addLast(time to c)
                pending.clear()
                lastSeen = time
            } else {
                // Un salto: si los saltos seguidos coinciden entre sí, es otra nota.
                if (pending.isNotEmpty() && abs(c - pending.last().second) > JUMP_CENTS) pending.clear()
                pending.add(time to c)
                val span = pending.last().first - pending.first().first
                val need = if (time - lastOnset <= ONSET_S) 0.0
                else if (related(c - centre!!)) RELATED_S else NO_ONSET_S
                if (pending.size >= confirm && span >= need - 1e-9) {
                    values = ArrayDeque(pending)
                    pending = mutableListOf()
                    lastSeen = time
                }
            }
            if (values.isNotEmpty()) lastNote = centre()!! to time
        } else {
            // Una nota nueva se ve seguida: un cuadro sin altura borra el salto que esperaba.
            pending.clear()
        }
        // La nota se apaga tras HOLD sin un valor suyo (los de un salto que espera no la sostienen).
        if (values.isNotEmpty() && time - lastSeen > hold) {
            values.clear()
            pending.clear()
        }
        // La ventana se mide desde el último valor, no desde ahora: en una pausa
        // breve (dentro de HOLD) la lectura sigue en pantalla, sin encogerse.
        if (values.isNotEmpty()) {
            val latest = values.last().first
            while (values.first().first < latest - window) values.removeFirst()
        }
        return reading()
    }

    /** Whether CENTS, from silence, is a harmonic or undertone of the note that has just ended, with no pluck. */
    private fun suspect(cents: Double, time: Double): Boolean {
        val note = lastNote ?: return false
        if (time - lastOnset <= ONSET_S) return false
        val (last, whenSeen) = note
        return time - whenSeen <= MEMORY_S && abs(cents - last) > JUMP_CENTS && related(cents - last)
    }

    /** The frequency of the note sounding (the median of the recent values), or null. */
    fun centreFrequency(): Double? = centre()?.let { 440.0 * 2.0.pow(it / 1200) }

    fun recentOnset(time: Double): Boolean = time - lastOnset <= ONSET_S

    private fun centre(): Double? {
        if (values.isEmpty()) return null
        val cs = values.map { it.second }.sorted()
        return cs[cs.size / 2]
    }

    /** La media recortada de los valores recientes, o null si no hay ninguno. */
    fun reading(): Smoothed? {
        if (values.isEmpty()) return null
        val cs = values.map { it.second }.sorted()
        val n = cs.size
        val q = n / 4
        val middle = if (n >= 4) cs.subList(q, n - q) else cs
        val mean = middle.sum() / middle.size
        val spread = (middle.last() - middle.first()) / 2
        return Smoothed(440.0 * 2.0.pow(mean / 1200), spread, n, values.last().first - values.first().first)
    }
}
