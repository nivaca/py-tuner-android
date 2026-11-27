// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Los nombres de los instrumentos y de las afinaciones en el idioma de la
 * ventana. Están escritos en inglés (Instruments.kt) y se traducen aquí, con
 * las palabras del archivo de español de py-tuner (locale/es.xml); una
 * afinación propia del usuario se muestra tal como la escribió.
 */
package io.github.nivaca.pytuner

object Names {
    private val SPANISH = mapOf(
        "Chromatic" to "Cromático", "Guitar" to "Guitarra", "Bass" to "Bajo", "Double bass" to "Contrabajo",
        "Violin" to "Violín",
        "Standard" to "Estándar", "Half step down" to "Medio tono abajo", "Whole step down" to "Un tono abajo",
        "Open D" to "Abierta en Re", "Open G" to "Abierta en Sol", "Open E" to "Abierta en Mi",
        "Open C" to "Abierta en Do", "7-string" to "7 cuerdas", "5-string" to "5 cuerdas",
        "5-string high C" to "5 cuerdas con Do agudo", "6-string" to "6 cuerdas", "Orchestral" to "Orquestal",
        "Solo" to "Solista", "5-string (low B)" to "5 cuerdas (Si grave)", "5-string (low C)" to "5 cuerdas (Do grave)",
        "Fifths" to "Por quintas", "Cross (AEAE)" to "Cruzada (La Mi La Mi)",
        "Scordatura GDGD" to "Scordatura Sol Re Sol Re",
    )

    /** ENGLISH in the language LANGUAGE ("es"; anything else stays in English). */
    fun tr(english: String, language: String): String =
        if (language == "es") SPANISH[english] ?: english else english
}
