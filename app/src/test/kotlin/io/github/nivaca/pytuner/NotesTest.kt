// SPDX-License-Identifier: GPL-3.0-or-later
/* Las notas: nombres, frecuencias, la lectura de un nombre, como test_notes.py. */
package io.github.nivaca.pytuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NotesTest {
    @Test
    fun frequencies() {
        assertEquals(440.0, Notes.frequency(69), 1e-9)
        assertEquals(261.6256, Notes.frequency(60), 1e-4)
        assertEquals(442.0, Notes.frequency(69, 442.0), 1e-9)
        assertEquals(69.0, Notes.midiOf(440.0), 1e-12)
        assertEquals(1200.0, Notes.cents(880.0, 440.0), 1e-9)
        assertEquals(57, Notes.nearest(220.0))
    }

    @Test
    fun names() {
        assertEquals("A", Notes.name(69))
        assertEquals("C♯", Notes.name(61))
        assertEquals("D♭", Notes.name(61, accidentals = "flats"))
        assertEquals("F♯/G♭", Notes.name(66, accidentals = "both"))
        assertEquals("A", Notes.name(69, accidentals = "both"))
        assertEquals("Sol♯", Notes.name(68, "latin"))
        assertEquals("Si♭", Notes.name(70, "latin", "flats"))
        assertEquals("H", Notes.name(71, "german"))
        assertEquals("B", Notes.name(70, "german"))
        assertEquals("Fis", Notes.name(66, "german"))
        assertEquals("Bb", Notes.name(70, accidentals = "flats", unicode = false))
        assertEquals("E2", Notes.fullName(40))
        assertEquals("B0", Notes.fullName(23))
        assertEquals(-1, Notes.octave(0))
    }

    @Test
    fun parse() {
        assertEquals(40, Notes.parse("E2"))
        assertEquals(30, Notes.parse("F#1"))
        assertEquals(22, Notes.parse("Bb0"))
        assertEquals(55, Notes.parse("Sol3"))
        assertEquals(47, Notes.parse("H2"))
        assertEquals(54, Notes.parse("F#/Gb3"))
        assertEquals(54, Notes.parse(" f♯ 3 "))
        assertThrows(IllegalArgumentException::class.java) { Notes.parse("X2") }
        assertThrows(IllegalArgumentException::class.java) { Notes.parse("E") }
        assertThrows(IllegalArgumentException::class.java) { Notes.parse("F#/Ab3") }
    }

    @Test
    fun roundTrip() {
        for (midi in 12..108) for (system in Notes.NAME_SYSTEMS) for (acc in listOf("sharps", "flats")) {
            if (system == "german") continue  // (Fis, Es... no se leen)
            assertEquals(midi, Notes.parse(Notes.fullName(midi, system, acc, unicode = false)))
        }
    }

    @Test
    fun instruments() {
        assertEquals(listOf("chromatic", "guitar", "bass", "double-bass", "violin"), Instruments.keys())
        val g = Instruments.find("guitar")
        assertEquals(listOf(40, 45, 50, 55, 59, 64), g.tunings[0].midis)
        assertEquals("Drop D", g.tuning("drop d").name)
        assertEquals("Standard", g.tuning("nothing").name)
        for (i in Instruments.ALL) for (t in i.tunings) t.midis  // (todas se leen)
        val custom = Instruments.withCustom(g, listOf(CustomTuning("guitar", "Nashville", "E3 A3 D4 G4 B3 E4"),
            CustomTuning("bass", "Other", "E1"), CustomTuning("guitar", "Bad", "X9")))
        assertEquals(g.tunings.size + 1, custom.tunings.size)
        assertEquals("Nashville", custom.tunings.last().name)
    }
}
