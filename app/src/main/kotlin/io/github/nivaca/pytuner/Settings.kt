// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * La configuración del afinador, la misma que la de py-tuner (settings.py),
 * con los mismos nombres y valores de fábrica.
 *
 * Se guarda en las preferencias de la app como el mismo JSON que py-tuner
 * escribe en ~/.config/py-tuner/settings.json (Store.kt). Al leerla, un valor
 * que falte o no sirva se cambia por el de fábrica, sin error. Lo que en el
 * escritorio elige la tarjeta de sonido (device, rate, channel) aquí no hace
 * falta: se usa el micrófono del teléfono, y en su lugar está `source`, el
 * tratamiento que el sistema da a ese sonido.
 */
package io.github.nivaca.pytuner

import kotlin.math.round

data class Settings(
    val a4: Double = Notes.DEFAULT_A4,
    val instrument: String = "chromatic",
    val tuning: String = "",
    val string: Int? = null,
    val names: String = "english",
    val accidentals: String = "sharps",
    val source: String = "raw",
    val minLevel: Double = DEFAULT_MIN_LEVEL,
    val learnNoise: Boolean = true,
    val noiseMargin: Double = NoiseFloor.GATE_DB,
    val smoothing: Double = 0.5,
    val periods: Double = 16.0,
    val response: String = "normal",
    val tolerance: Double = 1.0,
    val display: String = "both",
    val strobeMode: String = "vernier",
    val showTrace: Boolean = true,
    val needleScale: String = "linear",
    val showSpectrum: Boolean = false,
    val offsets: Map<String, Double> = emptyMap(),
    val transpose: Int = 0,
    val capo: Int = 0,
    val keepScreenOn: Boolean = true,
    val customTunings: List<CustomTuning> = emptyList(),
) {
    companion object {
        val DISPLAYS = listOf("both", "needle", "strobe")
        val NEEDLE_SCALES = listOf("linear", "fine")
        val STROBE_MODES = listOf("vernier", "harmonics")
        // normal, o estable: para el contrabajo y las cuerdas graves que suenan movidas (Tuner.STEADY_*)
        val RESPONSES = listOf("normal", "steady")
        // raw: sin el tratamiento de la voz (el sonido sin procesar, o el del reconocimiento de voz, que no lleva
        // control de ganancia); mic: el del micrófono tal como el teléfono lo da
        val SOURCES = listOf("raw", "mic")
        // Note offsets go up to this many cents either way
        const val MAX_OFFSET = 50.0
        // El nivel más bajo que se analiza (dBFS). Antes era -60: la cola de una nota se perdía mientras aún se oía
        const val DEFAULT_MIN_LEVEL = -80.0
        const val OLD_MIN_LEVEL = -60.0
    }

    /** Una copia en la que cada valor que no sirve vuelve al de fábrica. */
    fun validated(): Settings {
        val good = Settings()
        fun ok(v: Double, lo: Double, hi: Double, default: Double) = if (v.isNaN() || v < lo || v > hi) default else v
        return Settings(
            a4 = ok(a4, Notes.MIN_A4, Notes.MAX_A4, good.a4),
            instrument = if (instrument in Instruments.keys()) instrument else good.instrument,
            tuning = tuning,
            string = string?.takeIf { it >= 0 },
            names = if (names in Notes.NAME_SYSTEMS) names else good.names,
            accidentals = if (accidentals in Notes.ACCIDENTALS) accidentals else good.accidentals,
            source = if (source in SOURCES) source else good.source,
            minLevel = ok(minLevel, -120.0, 0.0, good.minLevel),
            learnNoise = learnNoise,
            noiseMargin = ok(noiseMargin, 0.0, 30.0, good.noiseMargin),
            smoothing = ok(smoothing, 0.05, 5.0, good.smoothing),
            periods = ok(periods, 4.0, 64.0, good.periods),
            response = if (response in RESPONSES) response else good.response,
            tolerance = ok(tolerance, 0.1, 50.0, good.tolerance),
            display = if (display in DISPLAYS) display else good.display,
            strobeMode = if (strobeMode in STROBE_MODES) strobeMode else good.strobeMode,
            showTrace = showTrace,
            needleScale = if (needleScale in NEEDLE_SCALES) needleScale else good.needleScale,
            showSpectrum = showSpectrum,
            // (sin las de cero, y en el orden de la escala)
            offsets = if (offsets.all { (k, c) -> k in Notes.OFFSET_NAMES && c in -MAX_OFFSET..MAX_OFFSET })
                Notes.OFFSET_NAMES.filter { (offsets[it] ?: 0.0) != 0.0 }
                    .associateWith { round(offsets.getValue(it) * 100) / 100 }
            else good.offsets,
            transpose = if (transpose in -12..12) transpose else good.transpose,
            capo = if (capo in 0..12) capo else good.capo,
            keepScreenOn = keepScreenOn,
            customTunings = customTunings,
        )
    }

    /** The chosen instrument, with the user's tunings for it. */
    fun instrumentPreset(): Instrument = Instruments.withCustom(Instruments.find(instrument), customTunings)
}
