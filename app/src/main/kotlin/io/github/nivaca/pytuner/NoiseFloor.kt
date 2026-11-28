// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El ruido de fondo del cuarto, aprendido mientras no suena nada, y la puerta
 * que deja pasar solo lo que lo supera, como noise.py de py-tuner.
 *
 * Como el nivel de fondo de Strobie (Davorin Šego): el piso sigue el nivel, en
 * dB, mientras no suena nada más fuerte; cuando algo sobresale, solo sube muy
 * despacio, para alcanzar un cuarto que se volvió más ruidoso; y mientras
 * suena una nota no sube nunca (una nota sostenida, o un seno, se volverían el
 * fondo), solo baja; ni mientras se apaga la cola de una nota, que sigue
 * bajando aunque ya no se lea (el piso la aprendería y cerraría la puerta
 * sobre ella). Un sonido cuenta si queda GATE_DB sobre ese piso. Hasta
 * conocer el fondo (LEARN_S de silencio), la puerta no cierra nada.
 */
package io.github.nivaca.pytuner

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

class NoiseFloor {
    companion object {
        // Something this far over the floor is playing: the floor doesn't learn it (it only creeps toward it)
        const val PLAY_DB = 6.0
        // A sound must stand this far over the floor to be analysed
        const val GATE_DB = 10.0
        // Seconds of background the floor needs before it gates anything
        const val LEARN_S = 0.5
        // Con qué constante de tiempo sigue el piso al nivel (sin nada sonando) y con cuál se arrastra hacia un sonido
        const val FOLLOW_S = 1.0
        const val CREEP_S = 20.0
        // A note counts this long after its last detection: its fading tail is not background
        const val PITCH_HOLD_S = 0.5
        // After a note, its tail counts as long as the level keeps reaching new lows: until none for this long
        const val TAIL_S = 0.5
        // and never longer than this after the note's last detection (a level that wanders in the noise is not a tail)
        const val TAIL_MAX_S = 8.0
    }

    /** The background level of the room, in dBFS, or null while it is not known. */
    var floor: Double? = null
        private set
    private var learned = 0.0
    private var lastPitch = Double.NEGATIVE_INFINITY
    private var lastTime: Double? = null
    // el nivel más bajo desde la última nota, y cuándo se alcanzó (mientras siga bajando, es su cola)
    private var tailLow = Double.NEGATIVE_INFINITY
    private var tailTime = Double.NEGATIVE_INFINITY

    /** Takes the LEVEL (dBFS) of the frame at NOW, and whether it had a PITCH. */
    fun update(level: Double, pitch: Boolean, now: Double) {
        val dt = lastTime?.let { min(0.2, max(0.0, now - it)) } ?: 0.025
        lastTime = now
        val lv = max(level, -140.0)
        if (pitch) lastPitch = now
        val f = floor
        if (pitch || now - lastPitch < PITCH_HOLD_S) {
            // Mientras suena (o se apaga) una nota, el piso solo baja: lo que se oye no es fondo.
            if (f != null && lv < f) floor = lv
            tailLow = lv
            tailTime = now
            return
        }
        if (lv < tailLow - 0.1) {
            tailLow = lv
            tailTime = now
        }
        if (now - tailTime < TAIL_S && now - lastPitch < TAIL_MAX_S) {
            // La cola de la nota, que sigue bajando: tampoco es fondo.
            if (f != null && lv < f) floor = lv
            return
        }
        // (acabada la cola, el piso vuelve a seguir al nivel)
        tailLow = Double.NEGATIVE_INFINITY
        if (f == null) {
            floor = lv
            learned = dt
            return
        }
        val tau = if (lv - f > PLAY_DB) CREEP_S else FOLLOW_S
        floor = f + (lv - f) * (1 - exp(-dt / tau))
        learned += dt
    }

    /** The level a sound must reach (dBFS), or null while the floor is not known yet. */
    fun gate(): Double? {
        val f = floor ?: return null
        if (learned < LEARN_S) return null
        return f + GATE_DB
    }

    fun reset() {
        floor = null
        learned = 0.0
        lastPitch = Double.NEGATIVE_INFINITY
        lastTime = null
        tailLow = Double.NEGATIVE_INFINITY
        tailTime = Double.NEGATIVE_INFINITY
    }
}
