// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * La configuración en las preferencias de la app, como el mismo JSON que
 * py-tuner guarda en ~/.config/py-tuner/settings.json: las mismas claves y
 * los mismos valores, de modo que un archivo de py-tuner se puede pegar aquí
 * (Configuración > Importar) y la configuración de aquí llevarse al
 * escritorio. Lo que el escritorio tiene y aquí no (device, rate, channel,
 * language) se lee sin error y se deja de lado.
 */
package io.github.nivaca.pytuner

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object Store {
    /** S as the JSON of py-tuner's settings.json (and this app's own keys). */
    fun toJson(s: Settings): JSONObject = JSONObject().apply {
        put("a4", s.a4)
        put("instrument", s.instrument)
        put("tuning", s.tuning)
        put("string", s.string ?: JSONObject.NULL)
        put("names", s.names)
        put("accidentals", s.accidentals)
        put("min_level", s.minLevel)
        put("learn_noise", s.learnNoise)
        put("noise_margin", s.noiseMargin)
        put("smoothing", s.smoothing)
        put("periods", s.periods)
        put("response", s.response)
        put("tolerance", s.tolerance)
        put("display", s.display)
        put("strobe_mode", s.strobeMode)
        put("show_trace", s.showTrace)
        put("needle_scale", s.needleScale)
        put("show_spectrum", s.showSpectrum)
        put("offsets", JSONObject().apply { for ((k, v) in s.offsets) put(k, v) })
        put("transpose", s.transpose)
        put("capo", s.capo)
        put("custom_tunings", JSONArray().apply {
            for (t in s.customTunings) put(JSONObject().put("instrument", t.instrument).put("name", t.name)
                .put("strings", t.strings))
        })
        // los de la app sola
        put("source", s.source)
        put("keep_screen_on", s.keepScreenOn)
    }

    /** The settings in TEXT (py-tuner's JSON), each value that is missing or wrong at its default. */
    fun fromJson(text: String): Settings {
        val o = try { JSONObject(text) } catch (_: JSONException) { return Settings() }
        val d = Settings()
        fun num(key: String, default: Double): Double =
            if (o.opt(key) is Number) (o.get(key) as Number).toDouble() else default
        fun int(key: String, default: Int): Int {
            val v = o.opt(key)
            return if (v is Number && v.toDouble() == Math.floor(v.toDouble())) v.toInt() else default
        }
        fun str(key: String, default: String): String = (o.opt(key) as? String) ?: default
        fun bool(key: String, default: Boolean): Boolean = (o.opt(key) as? Boolean) ?: default
        val offsets = mutableMapOf<String, Double>()
        o.optJSONObject("offsets")?.let { j ->
            for (k in j.keys()) (j.opt(k) as? Number)?.let { offsets[k] = it.toDouble() }
        }
        val custom = mutableListOf<CustomTuning>()
        o.optJSONArray("custom_tunings")?.let { a ->
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val strings = when (val v = e.opt("strings")) {
                    is JSONArray -> (0 until v.length()).joinToString(" ") { v.optString(it) }
                    is String -> v
                    else -> continue
                }
                custom.add(CustomTuning(e.optString("instrument"), e.optString("name"), strings))
            }
        }
        // Un archivo de antes de noise_margin con el nivel de fábrica de entonces: toma el de ahora, más bajo (nadie
        // lo eligió; venía puesto)
        val old = !o.has("noise_margin") && num("min_level", d.minLevel) == Settings.OLD_MIN_LEVEL
        val minLevel = if (old) d.minLevel else num("min_level", d.minLevel)
        val string = o.opt("string").let { if (it is Number && it.toDouble() >= 0) it.toInt() else null }
        return Settings(
            a4 = num("a4", d.a4), instrument = str("instrument", d.instrument), tuning = str("tuning", d.tuning),
            string = string, names = str("names", d.names), accidentals = str("accidentals", d.accidentals),
            source = str("source", d.source), minLevel = minLevel,
            learnNoise = bool("learn_noise", d.learnNoise), noiseMargin = num("noise_margin", d.noiseMargin), smoothing = num("smoothing", d.smoothing),
            periods = num("periods", d.periods), response = str("response", d.response), tolerance = num("tolerance", d.tolerance),
            display = str("display", d.display), strobeMode = str("strobe_mode", d.strobeMode),
            showTrace = bool("show_trace", d.showTrace), needleScale = str("needle_scale", d.needleScale),
            showSpectrum = bool("show_spectrum", d.showSpectrum), offsets = offsets,
            transpose = int("transpose", d.transpose), capo = int("capo", d.capo),
            keepScreenOn = bool("keep_screen_on", d.keepScreenOn), customTunings = custom,
        ).validated()
    }
}
