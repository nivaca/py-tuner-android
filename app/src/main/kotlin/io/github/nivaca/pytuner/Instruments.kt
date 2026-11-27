// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Los instrumentos y sus afinaciones: guitarra, bajo, contrabajo y violín,
 * como instruments.py de py-tuner.
 *
 * Cada afinación es una lista de cuerdas, de la más grave a la más aguda,
 * escritas como notas con octava ("E2"). El modo cromático no tiene cuerdas:
 * la nota de referencia es siempre la más cercana. Además de las afinaciones
 * de fábrica, el usuario puede añadir las suyas en la configuración.
 */
package io.github.nivaca.pytuner

/** Un juego de cuerdas con nombre, de la más grave a la más aguda. */
data class Tuning(val name: String, val strings: List<String>) {
    val midis: List<Int> get() = strings.map { Notes.parse(it) }
}

/** An instrument: its key (as in the settings), its name, its tunings (the first is the usual one) and the range
 * its fundamental can reach, in MIDI numbers, for the analysis. */
data class Instrument(val key: String, val name: String, val tunings: List<Tuning>, val lowest: Int, val highest: Int) {
    /** La afinación llamada NAME (sin distinguir mayúsculas), o la primera. */
    fun tuning(name: String?): Tuning =
        tunings.firstOrNull { name != null && it.name.equals(name, ignoreCase = true) } ?: tunings[0]
}

/** A tuning of the user's own: for which instrument, its name, and its strings ("E2 A2 ..."). */
data class CustomTuning(val instrument: String, val name: String, val strings: String)

object Instruments {
    private fun t(name: String, strings: String) = Tuning(name, strings.split(" ").filter { it.isNotEmpty() })
    private fun p(note: String) = Notes.parse(note)

    // Los márgenes de análisis van algo más allá de la cuerda más grave (para
    // afinar desde una cuerda floja) y de las notas agudas de cada instrumento.
    val ALL: List<Instrument> = listOf(
        Instrument("chromatic", "Chromatic", emptyList(), p("A0"), p("G6")),
        Instrument("guitar", "Guitar", listOf(
            t("Standard", "E2 A2 D3 G3 B3 E4"),
            t("Drop D", "D2 A2 D3 G3 B3 E4"),
            t("Half step down", "Eb2 Ab2 Db3 Gb3 Bb3 Eb4"),
            t("Whole step down", "D2 G2 C3 F3 A3 D4"),
            t("Drop C", "C2 G2 C3 F3 A3 D4"),
            t("DADGAD", "D2 A2 D3 G3 A3 D4"),
            t("Open D", "D2 A2 D3 F#3 A3 D4"),
            t("Open G", "D2 G2 D3 G3 B3 D4"),
            t("Open E", "E2 B2 E3 G#3 B3 E4"),
            t("Open C", "C2 G2 C3 G3 C4 E4"),
            t("7-string", "B1 E2 A2 D3 G3 B3 E4"),
        ), p("A1"), p("E6")),
        Instrument("bass", "Bass", listOf(
            t("Standard", "E1 A1 D2 G2"),
            t("Drop D", "D1 A1 D2 G2"),
            t("Half step down", "Eb1 Ab1 Db2 Gb2"),
            t("5-string", "B0 E1 A1 D2 G2"),
            t("5-string high C", "E1 A1 D2 G2 C3"),
            t("6-string", "B0 E1 A1 D2 G2 C3"),
        ), p("A0"), p("G4")),
        Instrument("double-bass", "Double bass", listOf(
            t("Orchestral", "E1 A1 D2 G2"),
            t("Solo", "F#1 B1 E2 A2"),
            t("5-string (low B)", "B0 E1 A1 D2 G2"),
            t("5-string (low C)", "C1 E1 A1 D2 G2"),
            t("Fifths", "C1 G1 D2 A2"),
        ), p("A0"), p("G4")),
        Instrument("violin", "Violin", listOf(
            t("Standard", "G3 D4 A4 E5"),
            t("Cross (AEAE)", "A3 E4 A4 E5"),
            t("Scordatura GDGD", "G3 D4 G4 D5"),
        ), p("E3"), p("E7")),
    )

    /** El instrumento de clave KEY ("guitar", "double-bass"...), o NoSuchElementException. */
    fun find(key: String): Instrument = ALL.first { it.key == key }

    fun keys(): List<String> = ALL.map { it.key }

    /** INST with the user's own tunings for it added after the built-in ones; entries for other instruments or
     * with bad notes are skipped. */
    fun withCustom(inst: Instrument, custom: List<CustomTuning>): Instrument {
        val extra = mutableListOf<Tuning>()
        for (entry in custom) {
            if (entry.instrument != inst.key) continue
            val tuning = t(entry.name, entry.strings)
            if (tuning.strings.isEmpty() || entry.name.isBlank()) continue
            try {
                tuning.midis  // (comprueba que las notas sean válidas)
            } catch (_: IllegalArgumentException) {
                continue
            }
            extra.add(tuning)
        }
        return inst.copy(tunings = inst.tunings + extra)
    }
}
