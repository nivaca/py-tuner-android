// SPDX-License-Identifier: GPL-3.0-or-later
/* La configuración: sus valores de fábrica, los que no sirven, y el JSON de py-tuner de ida y vuelta. */
package io.github.nivaca.pytuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StoreTest {
    @Test
    fun badValuesGoBackToTheDefaults() {
        val s = Settings(a4 = 500.0, instrument = "banjo", names = "greek", tolerance = 0.0, capo = 20, transpose = -13,
            offsets = mapOf("H" to 3.0), string = -1, smoothing = Double.NaN).validated()
        val d = Settings()
        assertEquals(d.a4, s.a4, 0.0)
        assertEquals(d.instrument, s.instrument)
        assertEquals(d.names, s.names)
        assertEquals(d.tolerance, s.tolerance, 0.0)
        assertEquals(d.capo, s.capo)
        assertEquals(d.transpose, s.transpose)
        assertTrue(s.offsets.isEmpty())
        assertNull(s.string)
        assertEquals(d.smoothing, s.smoothing, 0.0)
        assertEquals("normal", Settings(response = "sluggish").validated().response)
    }

    @Test
    fun offsetsAreKeptInScaleOrderWithoutZeros() {
        val s = Settings(offsets = mapOf("B" to -2.004, "C" to 0.0, "G" to 1.5)).validated()
        assertEquals(listOf("G", "B"), s.offsets.keys.toList())
        assertEquals(-2.0, s.offsets.getValue("B"), 0.0)
    }

    @Test
    fun roundTrip() {
        val s = Settings(a4 = 442.5, instrument = "bass", tuning = "5-string", string = 1, names = "latin",
            accidentals = "both", source = "mic", minLevel = -50.0, learnNoise = false, noiseMargin = 4.0, smoothing = 0.8,
            periods = 20.0, tolerance = 2.0, display = "strobe", strobeMode = "harmonics", showTrace = false,
            needleScale = "fine", showSpectrum = true, offsets = mapOf("E" to -1.5), transpose = 2, capo = 3,
            response = "steady",
            keepScreenOn = false, customTunings = listOf(CustomTuning("bass", "Tenor", "A1 D2 G2 C3")))
        assertEquals(s, Store.fromJson(Store.toJson(s).toString()))
    }

    @Test
    fun readsTheDesktopFile() {
        // Un settings.json de py-tuner, con lo que aquí no se usa (device, rate, channel, language)
        val text = """
            {"a4": 441, "instrument": "guitar", "tuning": "Drop D", "string": null, "names": "german",
             "accidentals": "flats", "device": "USB", "rate": 44100, "channel": "2", "min_level": -55,
             "learn_noise": true, "smoothing": 0.5, "periods": 16, "tolerance": 1, "display": "needle",
             "strobe_mode": "vernier", "show_trace": true, "needle_scale": "linear", "show_spectrum": false,
             "offsets": {"B": -2}, "transpose": 0, "capo": 0, "language": "es",
             "custom_tunings": [{"instrument": "guitar", "name": "Nashville", "strings": ["E3", "A3", "D4", "G4", "B3", "E4"]}]}
        """
        val s = Store.fromJson(text)
        assertEquals(441.0, s.a4, 0.0)
        assertEquals("guitar", s.instrument)
        assertEquals("Drop D", s.tuning)
        assertEquals("german", s.names)
        assertEquals(-55.0, s.minLevel, 0.0)
        assertEquals("needle", s.display)
        assertEquals(mapOf("B" to -2.0), s.offsets)
        assertEquals("E3 A3 D4 G4 B3 E4", s.customTunings.single().strings)
        assertEquals("Nashville", s.instrumentPreset().tunings.last().name)
        assertEquals(Settings(), Store.fromJson("not json"))
        assertEquals(Settings(), Store.fromJson("{}"))
    }

    @Test
    fun tuningLines() {
        val (good, bad) = Dialogs.parseTunings("guitar | Nashville | E3  A3 D4 G4 B3 E4\n\nbanjo | X | G4\nviolin | Bad | Q9\nbass|Tenor|A1 D2 G2 C3")
        assertEquals(listOf(CustomTuning("guitar", "Nashville", "E3 A3 D4 G4 B3 E4"),
            CustomTuning("bass", "Tenor", "A1 D2 G2 C3")), good)
        assertEquals(2, bad.size)
        assertEquals("guitar | Nashville | E3 A3 D4 G4 B3 E4\nbass | Tenor | A1 D2 G2 C3", Dialogs.tuningLines(good))
    }

    @Test
    fun licencesAreListedAndShipped() {
        // (las pruebas corren en app/; LICENSES/ y docs/ están un nivel más arriba)
        val root = File("..").canonicalFile
        val thirdParty = File(root, "docs/THIRD-PARTY.md").readText()
        for (c in Licenses.components) {
            for (f in c.files) assertTrue(f, File(root, "LICENSES/$f").isFile)
            if (c.url.contains("py-tuner-android")) continue
            assertTrue(c.name, thirdParty.contains(c.name))
            assertTrue(c.name, thirdParty.contains(c.version))
        }
    }

    @Test
    fun spanishNames() {
        for (i in Instruments.ALL) {
            assertTrue(i.name, Names.tr(i.name, "es") != i.name)
            for (t in i.tunings) if (t.name !in listOf("Drop D", "Drop C", "DADGAD")) assertTrue(t.name, Names.tr(t.name, "es") != t.name)
        }
        assertEquals("Guitar", Names.tr("Guitar", "en"))
    }

    @Test
    fun anOldFileTakesTheNewLevel() {
        // Un archivo de antes, con el -60 que venía de fábrica: toma el de ahora, más bajo
        val old = Store.fromJson("""{"min_level": -60.0, "a4": 442.0}""")
        assertEquals(Settings.DEFAULT_MIN_LEVEL, old.minLevel, 0.0)
        assertEquals(442.0, old.a4, 0.0)
        assertTrue(old.minLevel < -60.0)
        // a level chosen, or a file that already has the margin, is kept
        assertEquals(-55.0, Store.fromJson("""{"min_level": -55.0}""").minLevel, 0.0)
        val kept = Store.fromJson("""{"min_level": -60.0, "noise_margin": 4.0}""")
        assertEquals(-60.0, kept.minLevel, 0.0)
        assertEquals(4.0, kept.noiseMargin, 0.0)
        // fuera del margen (0 a 30 dB): el de fábrica
        assertEquals(NoiseFloor.GATE_DB, Settings(noiseMargin = 40.0).validated().noiseMargin, 0.0)
    }
}
