// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Las notas del temperamento igual: nombres, frecuencias y desviaciones en
 * cents, como notes.py de py-tuner.
 *
 * Todo se mide contra un La de referencia (A4) ajustable, 440 Hz por omisión.
 * Una nota es su número MIDI (A4 = 69, C4 = 60); de ahí salen su frecuencia,
 * su nombre en tres sistemas (inglés, latino y alemán) y la octava en la
 * numeración científica, en la que el Do central es C4.
 */
package io.github.nivaca.pytuner

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

object Notes {
    const val DEFAULT_A4 = 440.0
    // El margen del La de referencia: de un La barroco grave a uno muy brillante.
    const val MIN_A4 = 380.0
    const val MAX_A4 = 480.0
    // Common reference pitches, for the menu
    val COMMON_A4 = listOf(415.0, 430.0, 432.0, 435.0, 438.0, 439.0, 440.0, 441.0, 442.0, 443.0, 444.0, 446.0, 466.0)

    const val SHARP = "♯"
    const val FLAT = "♭"

    private val ENGLISH_SHARPS = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val ENGLISH_FLATS = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")
    private val LATIN_SHARPS = listOf("Do", "Do#", "Re", "Re#", "Mi", "Fa", "Fa#", "Sol", "Sol#", "La", "La#", "Si")
    private val LATIN_FLATS = listOf("Do", "Reb", "Re", "Mib", "Mi", "Fa", "Solb", "Sol", "Lab", "La", "Sib", "Si")
    // En alemán, Si bemol es B y Si natural es H; los demás llevan -is o -es.
    private val GERMAN_SHARPS = listOf("C", "Cis", "D", "Dis", "E", "F", "Fis", "G", "Gis", "A", "B", "H")
    private val GERMAN_FLATS = listOf("C", "Des", "D", "Es", "E", "F", "Ges", "G", "As", "A", "B", "H")

    val NAME_SYSTEMS = listOf("english", "latin", "german")
    // The names the note offsets are kept under, whatever names are shown
    val OFFSET_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    // "both" escribe las teclas negras de las dos maneras: F♯/G♭
    val ACCIDENTALS = listOf("sharps", "flats", "both")

    private val TABLES = mapOf(
        ("english" to "sharps") to ENGLISH_SHARPS, ("english" to "flats") to ENGLISH_FLATS,
        ("latin" to "sharps") to LATIN_SHARPS, ("latin" to "flats") to LATIN_FLATS,
        ("german" to "sharps") to GERMAN_SHARPS, ("german" to "flats") to GERMAN_FLATS,
    )

    private val PITCH_CLASS = mapOf(
        "C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11,
        "DO" to 0, "RE" to 2, "MI" to 4, "FA" to 5, "SOL" to 7, "LA" to 9, "SI" to 11, "H" to 11,
    )
    private val NOTE_RE = Regex("^\\s*(do|re|mi|fa|sol|la|si|[a-h])\\s*([#b♯♭]*)\\s*(-?\\d+)\\s*$", RegexOption.IGNORE_CASE)

    private val LN2 = ln(2.0)
    fun log2(x: Double) = ln(x) / LN2

    /** La frecuencia en Hz de la nota MIDI (puede ser fraccionaria). */
    fun frequency(midi: Double, a4: Double = DEFAULT_A4): Double = a4 * 2.0.pow((midi - 69) / 12)
    fun frequency(midi: Int, a4: Double = DEFAULT_A4): Double = frequency(midi.toDouble(), a4)

    /** The fractional MIDI number of FREQ (69.0 is A4 exactly). */
    fun midiOf(freq: Double, a4: Double = DEFAULT_A4): Double = 69 + 12 * log2(freq / a4)

    /** Cuántos cents está FREQ por encima de TARGET (negativo: por debajo). */
    fun cents(freq: Double, target: Double): Double = 1200 * log2(freq / target)

    /** El número MIDI de la nota temperada más cercana a FREQ. */
    fun nearest(freq: Double, a4: Double = DEFAULT_A4): Int = pyRound(midiOf(freq, a4))

    /** The name of the note MIDI without its octave ("A", "Sol♯", "Fis"; with "both", "F♯/G♭"). */
    fun name(midi: Int, system: String = "english", accidentals: String = "sharps", unicode: Boolean = true): String {
        if (accidentals == "both") {
            val sharp = name(midi, system, "sharps", unicode)
            val flat = name(midi, system, "flats", unicode)
            return if (sharp == flat) sharp else "$sharp/$flat"
        }
        var text = TABLES.getValue(system to accidentals)[Math.floorMod(midi, 12)]
        if (unicode && system != "german") {
            // En las tablas, un "#" o una "b" minúscula al final son siempre la
            // alteración (la B mayúscula del inglés es la nota misma).
            if (text.endsWith("#")) text = text.dropLast(1) + SHARP
            else if (text.length > 1 && text.endsWith("b")) text = text.dropLast(1) + FLAT
        }
        return text
    }

    /** La octava de MIDI en la numeración científica (C4 = 60 está en la 4). */
    fun octave(midi: Int): Int = Math.floorDiv(midi, 12) - 1

    /** La nota con su octava ("A4", "Mi2", "Fis3"). */
    fun fullName(midi: Int, system: String = "english", accidentals: String = "sharps", unicode: Boolean = true) =
        name(midi, system, accidentals, unicode) + octave(midi)

    /** The MIDI number of a note name with octave: "E2", "F#1", "Bb0", "Sol3", "H2", "F#/Gb3"; else an
     * IllegalArgumentException. */
    fun parse(text: String): Int {
        var t = text
        if ("/" in t) {
            // los dos nombres de una tecla negra: vale el primero, con la octava del final
            val first = t.substringBefore("/")
            val rest = t.substringAfter("/")
            val octv = Regex("-?\\d+\\s*$").find(rest)
            if (octv == null || parse(first + octv.value) != parse(rest))
                throw IllegalArgumentException("not a note name with octave: '$text'")
            t = first + octv.value
        }
        val m = NOTE_RE.matchEntire(t) ?: throw IllegalArgumentException("not a note name with octave: '$text'")
        val letter = m.groupValues[1].uppercase()
        val octv = m.groupValues[3].toInt()
        var pc = PITCH_CLASS.getValue(letter)
        for (mark in m.groupValues[2]) pc += if (mark == '#' || mark == '♯') 1 else -1
        return (octv + 1) * 12 + pc
    }

    /** round() de Python: la mitad va al par (así las notas salen como en py-tuner). */
    fun pyRound(x: Double): Int = Math.rint(x).roundToInt()
}
