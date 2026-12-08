// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El afinador propiamente dicho: de las muestras a una lectura completa, como
 * tuner.py de py-tuner.
 *
 * Junta el detector (Pitch.kt), el estabilizador y las notas: decide contra
 * qué nota o cuerda se compara el sonido y cuántos cents se aparta. Tuner
 * trabaja sobre muestras que se le dan (y así se prueba); LiveTuner
 * (Listener.kt) lo hace solo, en un hilo aparte, con el micrófono, y deja la
 * última lectura donde la ventana la recoge.
 */
package io.github.nivaca.pytuner

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** What the tuner shows at one moment.
 *
 * frequency: the steady frequency (Hz; 0.0 when there is no note). raw: the last frame's own estimate.
 * targetMidi, targetFrequency: the note compared against. cents: how far frequency is from it. string: the index
 * of the string compared against (null in chromatic mode). spread: the steadiness (cents). level: input level
 * (dBFS). gate: the level a sound must reach. clarity: periodicity (0..1). inTune: |cents| within the tolerance. */
data class Reading(
    val frequency: Double = 0.0,
    val raw: Double = 0.0,
    val targetMidi: Int? = null,
    val targetFrequency: Double = 0.0,
    val cents: Double = 0.0,
    val string: Int? = null,
    val spread: Double = 0.0,
    val count: Int = 0,
    val span: Double = 0.0,
    val level: Double = Double.NEGATIVE_INFINITY,
    val gate: Double = Double.NEGATIVE_INFINITY,
    val clarity: Double = 0.0,
    val inharmonicity: Double = 0.0,
    val harmonics: Int = 0,
    val strobe: List<Band> = emptyList(),
    val inTune: Boolean = false,
    val time: Double = 0.0,
) {
    val active get() = frequency > 0.0
}

/** The analysis, without any microphone: feed it samples, get readings. */
class Tuner(settings: Settings, val rate: Int) {
    companion object {
        // Cada cuánto se analiza (segundos): 40 lecturas por segundo.
        const val HOP = 0.025
        // The note or string compared against holds this far (semitones) past halfway to the next
        const val HOLD_PAST_HALF = 0.1
        // Semitones searched below the lowest string and above the highest, in an instrument's tuning
        const val STRING_BELOW = 5
        const val STRING_ABOVE = 7
        // A pluck: the level of the newest HOP of sound this many times its envelope, which follows over
        // ONSET_ENVELOPE_S (as Strobie, by Davorin Šego, finds its onsets: 1.5 over 0.3 s)
        const val ONSET_RATIO = 1.5
        const val ONSET_ENVELOPE_S = 0.3
        // La respuesta estable, para el contrabajo: una cuerda grave pulsada empieza alta (tanto más cuanto más
        // fuerte se pulsa) y baja unos cents mientras se asienta, y el arco la mueve un poco. Se deja fuera el
        // ataque de cada pulsación (STEADY_ATTACK segundos desde la primera señal de ataque), se promedia al menos
        // STEADY_WINDOW segundos, y se sigue leyendo la cola de la nota mientras las otras cuerdas resuenan con
        // ella (que le quitan claridad). Esto último, solo con las cuerdas de un instrumento: en el modo
        // cromático, que busca hasta bajo el La más grave, la claridad menor deja pasar el submúltiplo común de
        // dos cuerdas que resuenan (Re2/3 y Sol2/4, cerca de 24,5 Hz).
        const val STEADY_ATTACK = 0.5
        const val STEADY_WINDOW = 1.5
        const val STEADY_CLARITY = 0.6
        // The clarity a frame needs in the normal response (the Detector's own)
        const val NORMAL_CLARITY = 0.75
    }

    lateinit var settings: Settings
        private set
    lateinit var instrument: Instrument
        private set
    var stringMidis: List<Int> = emptyList()
        private set
    lateinit var detector: Detector
        private set
    lateinit var stabilizer: Stabilizer
        private set
    val noise = NoiseFloor()
    // the string sounding, as it is learnt over its frames
    val model = StringModel()
    private var held: Pair<Int, Int?>? = null  // (nota, cuerda) con que se compara ahora
    private var envelope = 0.0
    private var envTime: Double? = null

    init {
        configure(settings)
    }

    /** Toma la nueva configuración (conserva la historia si solo cambió la presentación). */
    fun configure(new: Settings) {
        settings = new.validated()
        val s = settings
        instrument = s.instrumentPreset()
        held = null
        val tuning = if (instrument.tunings.isNotEmpty()) instrument.tuning(s.tuning) else null
        // con cejilla, cada cuerda suena tantos semitonos más alta como el traste
        stringMidis = tuning?.midis?.map { it + s.capo } ?: emptyList()
        var fmin: Double
        var fmax: Double
        if (stringMidis.isNotEmpty()) {
            // Con cuerdas, se busca solo cerca de ellas: de una cuarta bajo la más grave (una cuerda muy floja) a
            // una quinta sobre la más aguda. Lo que queda fuera (el golpe de la pulsación, un submúltiplo de dos
            // cuerdas que resuenan) no puede pasar por una nota. Como el margen ceñido a la cuerda de pianito
            // (Axel Stevens) y de Tuneo (Braulio Ríos).
            fmin = Notes.frequency(stringMidis.min() - STRING_BELOW, s.a4)
            fmax = Notes.frequency(stringMidis.max() + STRING_ABOVE, s.a4)
        } else {
            // Un poco más allá del margen del instrumento, para afinar desde una cuerda muy floja o muy tensa
            fmin = Notes.frequency(instrument.lowest, s.a4) * 0.85
            fmax = Notes.frequency(instrument.highest, s.a4) * 1.1
        }
        fmax = min(fmax, 0.4 * rate)
        val old = if (this::detector.isInitialized) detector else null
        val steady = s.response == "steady"
        val clarity = if (steady && stringMidis.isNotEmpty()) STEADY_CLARITY else NORMAL_CLARITY
        detector = Detector(rate = rate.toDouble(), fmin = fmin, fmax = fmax, periods = s.periods, minLevel = s.minLevel,
            minClarity = clarity)
        if (old == null || old.fmin != fmin || old.fmax != fmax || old.periods != s.periods) {
            stabilizer = Stabilizer()
            // lo aprendido de una cuerda es de esa cuerda: otro instrumento u otro margen empieza de cero
            model.reset()
        }
        stabilizer.window = if (steady) max(s.smoothing, STEADY_WINDOW) else s.smoothing
        stabilizer.attack = if (steady) STEADY_ATTACK else 0.0
    }

    /** Cuántas muestras pide analyze(). */
    val history: Int get() = detector.history

    /** (nota MIDI, índice de la cuerda o null) contra la que se compara FREQ.
     *
     * The note or string held is kept until FREQ is HOLD_PAST_HALF semitones past halfway to the next one (as
     * Strobie, by Davorin Šego, holds its note 10 cents past halfway): a string sitting near the boundary between
     * two doesn't flicker from one to the other. */
    fun target(freq: Double): Pair<Int, Int?> {
        val s = settings
        val m = Notes.midiOf(freq, s.a4)
        val choices = LinkedHashMap<Int, Int?>()
        val h: Pair<Int, Int?>?
        if (stringMidis.isEmpty()) {
            choices[Notes.nearest(freq, s.a4)] = null
            h = held?.takeIf { it.second == null }
            if (h != null) choices[h.first] = null
        } else {
            val locked = s.string
            if (locked != null && locked < stringMidis.size) return stringMidis[locked] to locked
            for (i in stringMidis.indices) choices[stringMidis[i]] = i
            h = held?.takeIf { it.second != null }
        }
        var best = choices.keys.minBy { abs(it - m) }
        if (h != null && best != h.first) {
            val gap = abs(best - h.first)
            if (abs(m - h.first) <= gap / 2.0 + HOLD_PAST_HALF) best = h.first
        }
        held = best to choices[best]
        return best to choices[best]
    }

    /** The reading after the newest SAMPLES (their end is at time NOW, in seconds). */
    fun analyze(samples: DoubleArray, now: Double): Reading {
        // La puerta: el nivel fijo, o el ruido del cuarto aprendido y noiseMargin dB más, el mayor de los dos.
        var gate = settings.minLevel
        val learned = if (settings.learnNoise) noise.gate(settings.noiseMargin) else null
        if (learned != null) gate = max(gate, learned)
        detector.minLevel = gate
        // (a pluck must pass the same gate: with the fixed level low, a bump of the room's noise is no pluck)
        val onset = onset(samples, now, gate)
        // La nota que suena orienta la elección de la octava, salvo justo después de pulsar.
        val prefer = if (stabilizer.recentOnset(now)) null else stabilizer.centreFrequency()
        // La cuerda que suena, como se ha ido aprendiendo: su B y cuánto fiarse de cada parcial
        val heldB = model.inharmonicity(prefer)
        val trust = if (heldB != null) model.trust() else null
        val est = detector.analyze(samples, prefer, heldB, trust)
        model.learn(est, heldB)
        val smooth = stabilizer.push(now, est.frequency, onset)
        noise.update(est.level, est.found || smooth != null, now)
        if (smooth == null) {
            held = null
            return Reading(raw = est.frequency, level = est.level, clarity = est.clarity, time = now, gate = gate)
        }
        val (midi, string) = target(smooth.frequency)
        val target = targetFrequency(midi)
        val c = Notes.cents(smooth.frequency, target)
        return Reading(frequency = smooth.frequency, raw = est.frequency, targetMidi = midi, targetFrequency = target,
            cents = c, string = string, spread = smooth.spread, count = smooth.count, span = smooth.span,
            level = est.level, clarity = est.clarity, inharmonicity = est.inharmonicity, harmonics = est.harmonics,
            inTune = abs(c) <= settings.tolerance, time = now, gate = gate)
    }

    /** The frequency MIDI is tuned to: equal temperament on A4, moved by its note's offset (as Strobie's note
     * offsets, by Davorin Šego). */
    fun targetFrequency(midi: Int): Double {
        val offset = settings.offsets[Notes.OFFSET_NAMES[Math.floorMod(midi, 12)]] ?: 0.0
        return Notes.frequency(midi, settings.a4) * 2.0.pow(offset / 1200)
    }

    /** Whether the newest samples are a pluck: their level jumps ONSET_RATIO over the envelope. */
    internal fun onset(samples: DoubleArray, now: Double, gate: Double = settings.minLevel): Boolean {
        val n = max(1, (HOP * rate).toInt())
        val from = max(0, samples.size - n)
        var sum = 0.0
        for (i in from until samples.size) sum += samples[i] * samples[i]
        val count = samples.size - from
        val amp = if (count > 0) sqrt(sum / count) else 0.0
        val last = envTime
        val env = envelope
        val dt = if (last == null) HOP else max(0.0, now - last)
        val onset = amp > ONSET_RATIO * env && 20 * log10(amp + 1e-12) > gate
        // la envolvente sigue al nivel, más despacio cuanto más largo ONSET_ENVELOPE_S
        val k = if (dt > 0) 1 - exp(-dt / ONSET_ENVELOPE_S) else 1.0
        envelope = env + (amp - env) * k
        envTime = now
        return onset
    }

    /** Lecturas cada HOP segundos a lo largo de una grabación entera. */
    fun analyzeAll(samples: DoubleArray, hop: Double = HOP): List<Reading> {
        val step = max(1, (hop * rate).toInt())
        val out = mutableListOf<Reading>()
        var end = step
        while (end <= samples.size) {
            val start = max(0, end - history)
            out.add(analyze(samples.copyOfRange(start, end), end.toDouble() / rate))
            end += step
        }
        return out
    }
}
