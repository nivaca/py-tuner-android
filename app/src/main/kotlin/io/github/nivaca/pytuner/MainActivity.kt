// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * La ventana de py-tuner, ordenada como la del escritorio (gui/window.py):
 * arriba el instrumento, la afinación y el La de referencia; en el centro la
 * nota en grande, los cents y la frecuencia; debajo la aguja, el
 * estroboscopio, la historia de la desviación y el espectro, y una fila de
 * botones con las cuerdas (tocar uno fija esa cuerda; tocarlo otra vez
 * devuelve la elección automática). Todo cambio se guarda en el acto.
 *
 * El micrófono se abre al mostrarse la ventana y se cierra al dejarla: el
 * afinador no escucha en segundo plano.
 */
package io.github.nivaca.pytuner

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.Choreographer
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.Spinner
import android.widget.TextView
import android.widget.ImageButton
import kotlin.math.round

class MainActivity : Activity() {
    companion object {
        private const val PERMISSION = 1
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var instrumentBox: Spinner
    private lateinit var tuningBox: Spinner
    private lateinit var a4Button: Button
    private lateinit var noteText: TextView
    private lateinit var centsText: TextView
    private lateinit var infoText: TextView
    private lateinit var needle: NeedleView
    private lateinit var strobe: StrobeView
    private lateinit var trace: TraceView
    private lateinit var spectrum: SpectrumView
    private lateinit var stringsBox: View
    private lateinit var stringsRow: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var level: LevelView
    private lateinit var forkButton: ImageButton
    private lateinit var forkRow: View
    private lateinit var forkNote: Spinner
    private lateinit var forkOctave: Spinner
    private var forkLoading = false
    private val fork = Fork()
    private var forkMidi = 69
    private var inputText: CharSequence = ""  // lo que dice la barra de estado de la entrada
    private val stringButtons = mutableListOf<Button>()

    var s = Settings()
        private set
    private var listener: Listener? = null
    private var loading = false
    private var last = 0.0
    private var spectrumTime = 0.0
    private var shown: Reading? = null
    private var framing = false
    // (el permiso se pide una vez al abrir la ventana: el diálogo del sistema la pausa y la reanuda, y pedirlo
    // en cada reanudación lo mostraría otra vez tras una negativa)
    private var asked = false

    val language: String get() = resources.configuration.locales[0].language
    val comma: Boolean get() = language == "es"

    // --- el ciclo de la ventana

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.main)
        setActionBar(findViewById(R.id.toolbar))
        prefs = getSharedPreferences("settings", MODE_PRIVATE)
        s = Store.fromJson(prefs.getString("settings", "{}") ?: "{}")
        bind()
        // De borde a borde (obligatorio desde Android 15): nada queda bajo la barra de estado ni la de navegación
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        loadControls(s)
    }

    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
        else if (!asked) {
            asked = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERMISSION)
        } else statusText.text = getString(R.string.need_microphone)
        framing = true
        last = clock()
        Choreographer.getInstance().postFrameCallback(frame)
    }

    override fun onPause() {
        framing = false
        Choreographer.getInstance().removeFrameCallback(frame)
        stopListening()
        Tone.stop()
        // (el diapasón no suena en segundo plano)
        if (fork.playing) toggleFork(false)
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (code != PERMISSION) return
        if (results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED) start()
        else {
            statusText.text = getString(R.string.need_microphone)
            AlertDialog.Builder(this).setMessage(R.string.need_microphone)
                .setPositiveButton(R.string.grant) { _, _ ->
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERMISSION)
                }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    private fun bind() {
        instrumentBox = findViewById(R.id.instrument)
        tuningBox = findViewById(R.id.tuning)
        a4Button = findViewById(R.id.a4)
        noteText = findViewById(R.id.note)
        centsText = findViewById(R.id.cents)
        infoText = findViewById(R.id.info)
        needle = findViewById(R.id.needle)
        strobe = findViewById(R.id.strobe)
        trace = findViewById(R.id.trace)
        spectrum = findViewById(R.id.spectrum)
        stringsBox = findViewById(R.id.strings_box)
        stringsRow = findViewById(R.id.strings)
        statusText = findViewById(R.id.status)
        level = findViewById(R.id.level)

        instrumentBox.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            Instruments.ALL.map { Names.tr(it.name, language) })
        instrumentBox.onItemSelectedListener = selected { position ->
            val key = Instruments.ALL[position].key
            if (key == s.instrument) return@selected
            val inst = Instruments.withCustom(Instruments.find(key), s.customTunings)
            change(s.copy(instrument = key, tuning = inst.tunings.firstOrNull()?.name ?: "", string = null))
        }
        tuningBox.onItemSelectedListener = selected { position ->
            val inst = s.instrumentPreset()
            val name = inst.tunings.getOrNull(position)?.name ?: return@selected
            if (name == inst.tuning(s.tuning).name) return@selected
            change(s.copy(tuning = name, string = null))
        }
        val down = findViewById<Button>(R.id.a4_down)
        val up = findViewById<Button>(R.id.a4_up)
        down.setOnClickListener { stepA4(-0.1) }
        up.setOnClickListener { stepA4(0.1) }
        down.setOnLongClickListener { stepA4(-1.0); true }
        up.setOnLongClickListener { stepA4(1.0); true }
        down.tooltipText = getString(R.string.a4_down)
        up.tooltipText = getString(R.string.a4_up)
        a4Button.setOnClickListener { a4Menu() }
        findViewById<ImageButton>(R.id.tone).apply {
            setOnClickListener { playTone() }
            tooltipText = getString(R.string.tone_help)
        }
        forkButton = findViewById(R.id.fork)
        forkRow = findViewById(R.id.fork_row)
        forkNote = findViewById(R.id.fork_note)
        forkOctave = findViewById(R.id.fork_octave)
        forkButton.tooltipText = getString(R.string.fork_help)
        forkButton.setOnClickListener { toggleFork(!fork.playing) }
        findViewById<Button>(R.id.fork_down).apply {
            tooltipText = getString(R.string.fork_down)
            setOnClickListener { stepFork(-1) }
        }
        findViewById<Button>(R.id.fork_up).apply {
            tooltipText = getString(R.string.fork_up)
            setOnClickListener { stepFork(1) }
        }
        forkOctave.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, (0..8).map { it.toString() })
        val picked = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = forkPicked()
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        forkNote.onItemSelectedListener = picked
        forkOctave.onItemSelectedListener = picked
    }

    private fun selected(action: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
            if (!loading) action(position)
        }
        override fun onNothingSelected(parent: AdapterView<*>?) {}
    }

    // --- la configuración

    /** Pone S en los controles sin reaccionar a los cambios que eso causa. */
    private fun loadControls(s: Settings) {
        loading = true
        instrumentBox.setSelection(Instruments.keys().indexOf(s.instrument).coerceAtLeast(0))
        val inst = s.instrumentPreset()
        tuningBox.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            inst.tunings.map { "${Names.tr(it.name, language)}   (${it.strings.joinToString(" ")})" })
        // (el modo cromático no tiene afinaciones: la lista no se muestra)
        tuningBox.visibility = if (inst.tunings.isEmpty()) View.INVISIBLE else View.VISIBLE
        if (inst.tunings.isNotEmpty()) tuningBox.setSelection(inst.tunings.indexOf(inst.tuning(s.tuning)).coerceAtLeast(0))
        a4Button.text = Display.a4Text(s.a4, comma) + " Hz"
        fillStrings(s)
        needle.tolerance = s.tolerance
        strobe.tolerance = s.tolerance
        trace.tolerance = s.tolerance
        needle.scale = s.needleScale
        needle.response = s.response
        level.gate = s.minLevel
        needle.visibility = if (s.display == "both" || s.display == "needle") View.VISIBLE else View.GONE
        strobe.visibility = if (s.display == "both" || s.display == "strobe") View.VISIBLE else View.GONE
        trace.visibility = if (s.showTrace) View.VISIBLE else View.GONE
        spectrum.visibility = if (s.showSpectrum) View.VISIBLE else View.GONE
        if (s.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        loading = false
    }

    private fun fillStrings(s: Settings) {
        stringsRow.removeAllViews()
        stringButtons.clear()
        val labels = Display.stringLabels(s)
        for ((i, label) in labels.withIndex()) {
            val b = Button(this, null, 0, R.style.SmallButton).apply {
                text = label
                minWidth = (52 * resources.displayMetrics.density).toInt()
                tooltipText = getString(R.string.string_help)
                setOnClickListener { change(this@MainActivity.s.copy(string = if (this@MainActivity.s.string == i) null else i)) }
            }
            stringsRow.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                (44 * resources.displayMetrics.density).toInt()).apply { marginStart = 3; marginEnd = 3 })
            stringButtons.add(b)
        }
        stringsBox.visibility = if (labels.isEmpty()) View.GONE else View.VISIBLE
        styleStrings(null)
    }

    /** Applies NEW: saves it and gives it to the listener (which reopens the input if that changed). */
    fun change(new: Settings) {
        val v = new.validated()
        val oldString = s.string
        val inputChanged = v.source != s.source
        s = v
        loadControls(v)
        prefs.edit().putString("settings", Store.toJson(v).toString()).apply()
        if (inputChanged && listener != null) {
            stopListening()
            start()
        } else listener?.configure(v)
        // el diapasón pasa a la cuerda fijada, y sigue al La, a las desviaciones y a la cejilla
        if (fork.playing) {
            val string = v.string
            val tuner = currentTuner()
            if (string != null && string != oldString && string < tuner.stringMidis.size)
                forkMidi = tuner.stringMidis[string]
            soundFork()
        }
    }

    private fun stepA4(delta: Double) {
        val v = (round((s.a4 + delta) * 10) / 10).coerceIn(Notes.MIN_A4, Notes.MAX_A4)
        change(s.copy(a4 = v))
    }

    /** The common reference pitches, and another one typed in. */
    private fun a4Menu() {
        val menu = PopupMenu(this, a4Button)
        for ((i, hz) in Notes.COMMON_A4.withIndex()) {
            val label = (if (hz == Math.floor(hz)) hz.toInt().toString() else Display.a4Text(hz, comma)) + " Hz"
            menu.menu.add(0, i, i, label)
        }
        menu.menu.add(0, -1, 100, R.string.a4_other)
        menu.setOnMenuItemClickListener { item ->
            if (item.itemId >= 0) change(s.copy(a4 = Notes.COMMON_A4[item.itemId]))
            else askA4()
            true
        }
        menu.show()
    }

    private fun askA4() {
        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(Display.a4Text(s.a4))
            selectAll()
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(TextView(context).apply {
                text = getString(R.string.a4_range, Display.a4Text(Notes.MIN_A4, comma), Display.a4Text(Notes.MAX_A4, comma))
            })
            addView(field)
        }
        AlertDialog.Builder(this).setTitle(R.string.a4_title).setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                field.text.toString().replace(',', '.').toDoubleOrNull()?.let {
                    change(s.copy(a4 = (round(it * 10) / 10).coerceIn(Notes.MIN_A4, Notes.MAX_A4)))
                }
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    // --- el menú

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        // la configuración, como una rueda dentada en la barra (si cabe)
        menu.add(0, 1, 1, R.string.menu_settings).apply {
            setIcon(R.drawable.ic_settings)
            setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        }
        menu.add(0, 2, 2, R.string.menu_offsets)
        menu.add(0, 3, 3, R.string.menu_tunings)
        menu.add(0, 4, 4, R.string.menu_licences)
        menu.add(0, 5, 5, R.string.menu_about)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> Dialogs.settings(this, s) { change(it) }
            2 -> Dialogs.offsets(this, s) { change(it) }
            3 -> Dialogs.tunings(this, s) { change(it) }
            4 -> Dialogs.licences(this)
            5 -> Dialogs.about(this)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    // --- el sonido

    private fun start() {
        if (listener != null) return
        val l = Listener(this, s)
        try {
            l.start()
        } catch (e: Exception) {
            l.stop()
            statusText.text = getString(R.string.cannot_open, e.message ?: e.javaClass.simpleName)
            return
        }
        listener = l
        inputText = describe(l)
        statusText.text = inputText
    }

    private fun describe(l: Listener): String {
        val what = when {
            l.description.startsWith("unprocessed") -> getString(R.string.unprocessed)
            l.description.startsWith("voice") -> getString(R.string.voice_recognition)
            else -> getString(R.string.mic)
        }
        return "$what · ${l.rate} Hz"
    }

    private fun stopListening() {
        listener?.stop()
        listener = null
    }

    /** The tuner listening, or one made for the settings (the targets are the same). */
    private fun currentTuner(): Tuner = listener?.takeIf { it.isTuning() }?.tuner ?: Tuner(s, 48000)

    /** Starts the tuning fork on the note of the tone, or stops it. */
    private fun toggleFork(on: Boolean) {
        showFork(on)
        if (!on) {
            fork.stop()
            statusText.text = inputText
            return
        }
        forkMidi = Tone.targetMidi(s, currentTuner(), shown)
        soundFork()
    }

    /** The fork's button highlighted, and its row shown, while it sounds. */
    private fun showFork(on: Boolean) {
        val accent = obtainStyledAttributes(intArrayOf(android.R.attr.colorAccent)).run {
            val c = getColor(0, 0); recycle(); c
        }
        forkButton.backgroundTintList = if (on) ColorStateList.valueOf(accent) else null
        forkRow.visibility = if (on) View.VISIBLE else View.GONE
    }

    /** Puts the fork's note in its two lists, in the names of the settings, without reacting to it. */
    private fun fillFork() {
        forkLoading = true
        val names = (0 until 12).map { Notes.name(it, s.names, s.accidentals) }
        val adapter = forkNote.adapter
        if (adapter == null || (0 until adapter.count).map { adapter.getItem(it) } != names)
            forkNote.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        val (pc, octave) = Tone.written(forkMidi, s.transpose)
        forkNote.setSelection(pc, false)
        forkOctave.setSelection(octave.coerceIn(0, 8), false)
        // (los avisos de la selección llegan después, en la cola: se los deja pasar antes de escuchar otra vez)
        forkRow.post { forkLoading = false }
    }

    /** Another note or octave chosen for the fork. */
    private fun forkPicked() {
        if (forkLoading || !fork.playing) return
        val midi = Tone.sounding(forkNote.selectedItemPosition, forkOctave.selectedItemPosition, s.transpose)
        if (midi == forkMidi) return
        forkMidi = midi
        soundFork()
    }

    private fun stepFork(semitones: Int) {
        if (!fork.playing) return
        forkMidi = Tone.step(forkMidi, semitones)
        soundFork()
    }

    /** Sounds the fork at its note, tuned as the tuner tunes it, and says which. */
    private fun soundFork() {
        val freq = currentTuner().targetFrequency(forkMidi)
        try {
            fork.start(freq)
        } catch (e: Exception) {
            statusText.text = getString(R.string.cannot_play, e.message ?: e.javaClass.simpleName)
            showFork(false)
            return
        }
        fillFork()
        statusText.text = getString(R.string.fork_playing, Display.noteFull(forkMidi, s), Display.freqText(freq, comma))
    }

    /** Plays the locked string, or else the note shown, or else A4 (as pianito's tone, by Axel Stevens). */
    private fun playTone() {
        val tuner = currentTuner()
        val midi = Tone.targetMidi(s, tuner, shown)
        val freq = tuner.targetFrequency(midi)
        try {
            Tone.play(freq)
        } catch (e: Exception) {
            statusText.text = getString(R.string.cannot_play, e.message ?: e.javaClass.simpleName)
            return
        }
        statusText.text = getString(R.string.tone_playing, Display.noteFull(midi, s), Display.freqText(freq, comma))
    }

    // --- la pantalla

    private fun clock() = SystemClock.uptimeMillis() / 1000.0

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!framing) return
            tick()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun tick() {
        val now = clock()
        val dt = now - last
        last = now
        val l = listener
        val r = l?.takeIf { it.isTuning() }?.reading ?: Reading()
        showReading(r, dt)
        // el espectro, diez veces por segundo, de las muestras más recientes
        if (s.showSpectrum && l != null && l.isTuning() && now - spectrumTime >= 0.1) {
            spectrumTime = now
            val samples = l.buffer.latest(Display.SPECTRUM_SAMPLES)
            if (samples.size == Display.SPECTRUM_SAMPLES) {
                val rate = l.rate.toDouble()
                val (f, db) = Display.spectrum(samples, rate)
                val named = Display.peaks(samples, rate).map { it.first to Display.peakLabel(it.first, s) }
                spectrum.setData(f, db, named, if (r.active) r.targetFrequency else 0.0)
            }
        }
        l?.error?.let { statusText.text = it }
    }

    private fun showReading(r: Reading, dt: Double) {
        // (la marca del medidor: el nivel que debe alcanzar un sonido, el aprendido si lo hay)
        level.gate = if (r.gate > -200) r.gate else s.minLevel
        level.level = r.level
        val cents = if (r.active) r.cents else null
        needle.setCents(cents, dt)
        strobe.advance(cents, r.strobe)
        trace.add(cents, r.time)
        shown = r
        if (!r.active || r.targetMidi == null) {
            noteText.text = "--"
            noteText.setTextColor(statusText.currentTextColor)
            centsText.text = ""
            infoText.text = getString(R.string.play_a_note)
            styleStrings(null)
            return
        }
        val color = Palette.deviation(r.cents, s.tolerance)
        noteText.text = Display.noteFull(r.targetMidi, s)
        noteText.setTextColor(color)
        centsText.text = getString(R.string.cents_value, Display.centsText(r, comma))
        centsText.setTextColor(color)
        infoText.text = "${Display.freqText(r.frequency, comma)} Hz    →    ${Display.freqText(r.targetFrequency, comma)} Hz"
        styleStrings(r)
    }

    private var styled: Pair<Int?, Int>? = null

    /** The string compared against, bold and framed in its colour; the locked one, also underlined. */
    private fun styleStrings(r: Reading?) {
        val active = r?.string
        val color = if (r != null && active != null) Palette.deviation(r.cents, s.tolerance) else 0
        val key = active to color
        if (key == styled && r != null) return
        styled = key
        for ((i, b) in stringButtons.withIndex()) {
            val on = i == active
            b.setTypeface(null, if (on || i == s.string) Typeface.BOLD else Typeface.NORMAL)
            b.setTextColor(if (on) color else statusText.currentTextColor)
            b.isSelected = i == s.string
            b.alpha = if (s.string == null || i == s.string) 1f else 0.6f
        }
    }
}
