// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El ruido de fondo del cuarto, aprendido mientras no suena nada, y la puerta
 * que deja pasar solo lo que lo supera, como noise.py de py-tuner.
 *
 * Como el nivel de fondo de Strobie (Davorin Šego): el piso sigue el nivel, en
 * dB, mientras no suena nada más fuerte; cuando algo sobresale, solo sube muy
 * despacio, para alcanzar un cuarto que se volvió más ruidoso; y mientras
 * suena una nota no sube nunca (una nota sostenida, o un seno, se volverían el
 * fondo), solo baja. Un sonido cuenta si queda unos dB sobre ese piso (GATE_DB, o los de la configuración). Hasta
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
        const val GATE_DB = 6.0
        // Seconds of background the floor needs before it gates anything
        const val LEARN_S = 0.5
        // Con qué constante de tiempo sigue el piso al nivel (sin nada sonando) y con cuál se arrastra hacia un sonido
        const val FOLLOW_S = 1.0
        const val CREEP_S = 20.0
        // A note counts this long after its last detection: its fading tail is not background
        const val PITCH_HOLD_S = 0.5
    }

    /** The background level of the room, in dBFS, or null while it is not known. */
    var floor: Double? = null
        private set
    private var learned = 0.0
    private var lastPitch = Double.NEGATIVE_INFINITY
    private var lastTime: Double? = null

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
            return
        }
        if (f == null) {
            floor = lv
            learned = dt
            return
        }
        val tau = if (lv - f > PLAY_DB) CREEP_S else FOLLOW_S
        floor = f + (lv - f) * (1 - exp(-dt / tau))
        learned += dt
    }

    /** The level a sound must reach (dBFS), MARGIN dB over the floor, or null while the floor is not known yet. */
    fun gate(margin: Double = GATE_DB): Double? {
        val f = floor ?: return null
        if (learned < LEARN_S) return null
        return f + margin
    }

    fun reset() {
        floor = null
        learned = 0.0
        lastPitch = Double.NEGATIVE_INFINITY
        lastTime = null
    }
}
