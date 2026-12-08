// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Los diálogos de la ventana: la configuración menos frecuente (como el
 * diálogo de ajustes de py-tuner), las desviaciones de las notas, las
 * afinaciones propias, las licencias y el «Acerca de».
 *
 * Lo que en el escritorio es una ayuda emergente (tooltip) aquí va escrito
 * debajo de cada control, en letra pequeña: en un teléfono no hay ratón que
 * se pose encima.
 */
package io.github.nivaca.pytuner

import android.app.AlertDialog
import android.app.LocaleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.text.InputType
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

object Dialogs {
    private fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** A scrolling column for a dialog, and the column itself. */
    private fun column(context: Context): Pair<ScrollView, LinearLayout> {
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = context.dp(20)
            setPadding(pad, context.dp(8), pad, context.dp(8))
        }
        val scroll = ScrollView(context).apply { addView(col) }
        return scroll to col
    }

    private fun label(col: LinearLayout, text: String) {
        col.addView(TextView(col.context).apply {
            this.text = text
            setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Medium)
            setPadding(0, col.context.dp(12), 0, 0)
        })
    }

    private fun help(col: LinearLayout, text: String) {
        col.addView(TextView(col.context).apply {
            this.text = text
            setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Small)
            alpha = 0.75f
        })
    }

    private fun spinner(col: LinearLayout, labels: List<String>, selected: Int): Spinner =
        Spinner(col.context).apply {
            adapter = ArrayAdapter(col.context, android.R.layout.simple_spinner_dropdown_item, labels)
            setSelection(selected.coerceAtLeast(0))
            col.addView(this)
        }

    private fun number(col: LinearLayout, value: String, signed: Boolean, decimal: Boolean): EditText =
        EditText(col.context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or
                (if (signed) InputType.TYPE_NUMBER_FLAG_SIGNED else 0) or
                (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
            setText(value)
            col.addView(this, LinearLayout.LayoutParams(col.context.dp(140), ViewGroup.LayoutParams.WRAP_CONTENT))
        }

    private fun check(col: LinearLayout, text: String, checked: Boolean): CheckBox =
        CheckBox(col.context).apply {
            this.text = text
            isChecked = checked
            col.addView(this)
        }

    private fun EditText.double(default: Double): Double =
        text.toString().trim().replace(',', '.').toDoubleOrNull() ?: default

    private fun EditText.int(default: Int): Int = text.toString().trim().toIntOrNull() ?: default

    private fun plain(v: Double): String =
        if (v == Math.floor(v) && kotlin.math.abs(v) < 1e9) v.toLong().toString() else v.toString()

    /** The less frequent settings: input, note names, view and analysis. */
    fun settings(activity: MainActivity, s: Settings, apply: (Settings) -> Unit) {
        val (scroll, col) = column(activity)
        fun str(id: Int) = activity.getString(id)

        label(col, str(R.string.input))
        val source = spinner(col, listOf(str(R.string.input_raw), str(R.string.input_mic)),
            Settings.SOURCES.indexOf(s.source))
        help(col, str(R.string.input_help))

        label(col, str(R.string.note_names))
        val names = spinner(col, listOf(str(R.string.names_english), str(R.string.names_latin), str(R.string.names_german)),
            Notes.NAME_SYSTEMS.indexOf(s.names))
        label(col, str(R.string.accidentals))
        val accidentals = spinner(col, listOf(str(R.string.sharps), str(R.string.flats), str(R.string.both)),
            Notes.ACCIDENTALS.indexOf(s.accidentals))

        label(col, str(R.string.show))
        val view = spinner(col, listOf(str(R.string.show_both), str(R.string.show_needle), str(R.string.show_strobe)),
            Settings.DISPLAYS.indexOf(s.display))
        label(col, str(R.string.strobe))
        val strobe = spinner(col, listOf(str(R.string.strobe_vernier), str(R.string.strobe_harmonics)),
            Settings.STROBE_MODES.indexOf(s.strobeMode))
        help(col, str(R.string.strobe_help))
        label(col, str(R.string.needle_scale))
        val scale = spinner(col, listOf(str(R.string.scale_linear), str(R.string.scale_fine)),
            Settings.NEEDLE_SCALES.indexOf(s.needleScale))
        help(col, str(R.string.scale_help))
        val trace = check(col, str(R.string.show_trace), s.showTrace)
        val spectrum = check(col, str(R.string.show_spectrum), s.showSpectrum)
        val screen = check(col, str(R.string.keep_screen_on), s.keepScreenOn)

        label(col, str(R.string.in_tune_within))
        val tolerance = number(col, plain(s.tolerance), signed = false, decimal = true)
        help(col, str(R.string.tolerance_help))
        label(col, str(R.string.ignore_below))
        val minLevel = number(col, plain(s.minLevel), signed = true, decimal = true)
        help(col, str(R.string.min_level_help))
        val learn = check(col, str(R.string.learn_noise), s.learnNoise)
        help(col, str(R.string.learn_noise_help))
        label(col, str(R.string.over_the_noise))
        val margin = number(col, plain(s.noiseMargin), signed = false, decimal = true)
        help(col, str(R.string.noise_margin_help))
        // solo cuenta si se aprende el ruido
        margin.isEnabled = s.learnNoise
        learn.setOnCheckedChangeListener { _, on -> margin.isEnabled = on }
        label(col, str(R.string.smoothing))
        val smoothing = number(col, plain(s.smoothing), signed = false, decimal = true)
        help(col, str(R.string.smoothing_help))
        label(col, str(R.string.periods))
        val periods = number(col, plain(s.periods), signed = false, decimal = true)
        help(col, str(R.string.periods_help))
        label(col, str(R.string.response))
        val response = spinner(col, listOf(str(R.string.response_normal), str(R.string.response_steady)),
            Settings.RESPONSES.indexOf(s.response))
        help(col, str(R.string.response_help))
        label(col, str(R.string.transpose))
        val transpose = number(col, s.transpose.toString(), signed = true, decimal = false)
        help(col, str(R.string.transpose_help))
        label(col, str(R.string.capo))
        val capo = number(col, s.capo.toString(), signed = false, decimal = false)
        help(col, str(R.string.capo_help))

        // El idioma de esta app sola (Android 13 y posteriores); antes, el del sistema
        var languageBox: Spinner? = null
        val codes = listOf("", "en", "es")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            label(col, str(R.string.language))
            val manager = activity.getSystemService(LocaleManager::class.java)
            val now = manager.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language ?: ""
            languageBox = spinner(col, listOf(str(R.string.language_system), "English", "Español"),
                codes.indexOf(now).coerceAtLeast(0))
        }

        // La configuración de py-tuner, de ida y vuelta
        col.addView(Button(activity).apply {
            text = str(R.string.export_settings)
            isAllCaps = false
            setOnClickListener {
                val clip = activity.getSystemService(ClipboardManager::class.java)
                clip.setPrimaryClip(ClipData.newPlainText("settings.json", Store.toJson(s).toString(2)))
                Toast.makeText(activity, R.string.copied, Toast.LENGTH_LONG).show()
            }
        })

        var dialog: AlertDialog? = null
        col.addView(Button(activity).apply {
            text = str(R.string.import_settings)
            isAllCaps = false
            setOnClickListener {
                dialog?.dismiss()
                importSettings(activity, apply)
            }
        })

        dialog = AlertDialog.Builder(activity).setTitle(R.string.settings).setView(scroll)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                apply(s.copy(
                    source = Settings.SOURCES[source.selectedItemPosition],
                    names = Notes.NAME_SYSTEMS[names.selectedItemPosition],
                    accidentals = Notes.ACCIDENTALS[accidentals.selectedItemPosition],
                    display = Settings.DISPLAYS[view.selectedItemPosition],
                    strobeMode = Settings.STROBE_MODES[strobe.selectedItemPosition],
                    needleScale = Settings.NEEDLE_SCALES[scale.selectedItemPosition],
                    showTrace = trace.isChecked, showSpectrum = spectrum.isChecked, keepScreenOn = screen.isChecked,
                    tolerance = tolerance.double(s.tolerance), minLevel = minLevel.double(s.minLevel),
                    learnNoise = learn.isChecked, noiseMargin = margin.double(s.noiseMargin), smoothing = smoothing.double(s.smoothing),
                    periods = periods.double(s.periods), response = Settings.RESPONSES[response.selectedItemPosition],
                    transpose = transpose.int(s.transpose),
                    capo = capo.int(s.capo),
                ))
                languageBox?.let { box ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val code = codes[box.selectedItemPosition]
                        val manager = activity.getSystemService(LocaleManager::class.java)
                        val now = manager.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language ?: ""
                        if (code != now) manager.applicationLocales =
                            if (code.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList(Locale.forLanguageTag(code))
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun importSettings(activity: MainActivity, apply: (Settings) -> Unit) {
        val (scroll, col) = column(activity)
        help(col, activity.getString(R.string.import_help))
        val field = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 6
            col.addView(this)
        }
        AlertDialog.Builder(activity).setTitle(R.string.import_settings).setView(scroll)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                // (lo de la app sola, que py-tuner no tiene, se conserva si el archivo no lo trae)
                val text = field.text.toString()
                val imported = Store.fromJson(text)
                val mine = activity.s
                val json = try { org.json.JSONObject(text) } catch (_: org.json.JSONException) { null }
                apply(imported.copy(
                    source = if (json?.has("source") == true) imported.source else mine.source,
                    keepScreenOn = if (json?.has("keep_screen_on") == true) imported.keepScreenOn else mine.keepScreenOn,
                ))
                Toast.makeText(activity, R.string.imported, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    /** The cents each note name is tuned off equal temperament, in every octave (as Strobie's note offsets). */
    fun offsets(activity: MainActivity, s: Settings, apply: (Settings) -> Unit) {
        val (scroll, col) = column(activity)
        help(col, activity.getString(R.string.offsets_help))
        val boxes = mutableMapOf<String, EditText>()
        for ((i, key) in Notes.OFFSET_NAMES.withIndex()) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(TextView(activity).apply {
                text = Notes.name(i, s.names, s.accidentals)
                setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Medium)
            }, LinearLayout.LayoutParams(activity.dp(110), ViewGroup.LayoutParams.WRAP_CONTENT))
            val box = EditText(activity).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or
                    InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(s.offsets[key]?.let { plain(it) } ?: "0")
            }
            row.addView(box, LinearLayout.LayoutParams(activity.dp(110), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(TextView(activity).apply { text = "cents" })
            col.addView(row)
            boxes[key] = box
        }
        col.addView(Button(activity).apply {
            text = activity.getString(R.string.all_to_zero)
            isAllCaps = false
            setOnClickListener { boxes.values.forEach { it.setText("0") } }
        })
        AlertDialog.Builder(activity).setTitle(R.string.note_offsets).setView(scroll)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val out = boxes.mapValues { (_, b) -> b.double(0.0).coerceIn(-Settings.MAX_OFFSET, Settings.MAX_OFFSET) }
                    .filterValues { it != 0.0 }
                apply(s.copy(offsets = out))
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    /** The lines of the tunings editor, from the tunings and back. */
    fun tuningLines(custom: List<CustomTuning>): String =
        custom.joinToString("\n") { "${it.instrument} | ${it.name} | ${it.strings}" }

    /** The tunings in TEXT, and the lines that could not be read. */
    fun parseTunings(text: String): Pair<List<CustomTuning>, List<String>> {
        val good = mutableListOf<CustomTuning>()
        val bad = mutableListOf<String>()
        for (line in text.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            val parts = line.split("|").map { it.trim() }
            val t = if (parts.size == 3) CustomTuning(parts[0], parts[1], parts[2].split(Regex("\\s+")).joinToString(" "))
            else null
            val inst = t?.let { Instruments.ALL.firstOrNull { i -> i.key == it.instrument && i.tunings.isNotEmpty() } }
            if (t == null || inst == null || Instruments.withCustom(inst, listOf(t)).tunings.size == inst.tunings.size)
                bad.add(line)
            else good.add(t)
        }
        return good to bad
    }

    /** The user's own tunings, one per line ("guitar | Nashville | E3 A3 D4 G4 B3 E4"). */
    fun tunings(activity: MainActivity, s: Settings, apply: (Settings) -> Unit) {
        val (scroll, col) = column(activity)
        help(col, activity.getString(R.string.tunings_help))
        val field = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 4
            setText(tuningLines(s.customTunings))
            col.addView(this)
        }
        AlertDialog.Builder(activity).setTitle(R.string.my_tunings).setView(scroll)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val (good, bad) = parseTunings(field.text.toString())
                apply(s.copy(customTunings = good))
                if (bad.isNotEmpty()) AlertDialog.Builder(activity)
                    .setMessage(activity.getString(R.string.tunings_bad, bad.joinToString("\n")))
                    .setPositiveButton(android.R.string.ok, null).show()
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    fun about(activity: MainActivity) {
        val version = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: ""
        val text = TextView(activity).apply {
            val pad = activity.dp(20)
            setPadding(pad, pad / 2, pad, 0)
            text = "py-tuner · " + activity.getString(R.string.version, version) + "\n\n" +
                activity.getString(R.string.about_text) + "\n\n" +
                "Nicolas Vaughan <nicolasvaughan@proton.me>\n" + activity.getString(R.string.licence) + "\n\n" +
                "https://github.com/nivaca/py-tuner-android"
            Linkify.addLinks(this, Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES)
            movementMethod = LinkMovementMethod.getInstance()
        }
        AlertDialog.Builder(activity).setTitle(R.string.about_title).setView(text)
            .setPositiveButton(android.R.string.ok, null).show()
    }

    /** What the APK carries from others, with the full text of each licence. */
    fun licences(activity: MainActivity) {
        val items = Licenses.components.map { c ->
            c.name + (if (c.version.isNotEmpty()) " " + c.version else "") + "\n" + c.holder + " · " + c.license
        }
        AlertDialog.Builder(activity).setTitle(R.string.licences)
            .setItems(items.toTypedArray()) { _, which ->
                val c = Licenses.components[which]
                val body = c.files.joinToString("\n\n") { f ->
                    activity.assets.open(f).bufferedReader().use { Licenses.reflow(it.readText()) }
                }
                val (scroll, col) = column(activity)
                col.addView(TextView(activity).apply {
                    text = c.url + "\n\n" + body
                    setTextIsSelectable(true)
                    Linkify.addLinks(this, Linkify.WEB_URLS)
                })
                AlertDialog.Builder(activity).setTitle(c.name).setView(scroll)
                    .setPositiveButton(android.R.string.ok, null).show()
            }
            .setPositiveButton(android.R.string.ok, null).show()
    }
}
