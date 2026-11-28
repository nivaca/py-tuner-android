Software libre que usa py-tuner para Android
============================================

*(English: [THIRD-PARTY.md](THIRD-PARTY.md))*

py-tuner para Android es software libre, bajo la Licencia Pública General de
GNU, versión 3 o posterior (GPL-3.0-or-later). Su código es una traducción a
Kotlin de py-tuner 0.3.0, del mismo autor y bajo la misma licencia. Esta
página dice lo que el APK lleva de otros, los afinadores libres de los que
py-tuner tomó ideas (y con él esta app), y las herramientas que la
compilan, la prueban y la publican. Las licencias van como identificadores
SPDX, tal como las declara cada proyecto.


Lo que lleva el APK
-------------------

| Software | Versión | Licencia | Derechos | Para qué |
|---|---|---|---|---|
| [Biblioteca estándar de Kotlin](https://kotlinlang.org) | 2.2.10 | Apache-2.0 | © JetBrains s.r.o. y colaboradores de Kotlin | El lenguaje de la app |

La Licencia Apache 2.0 permite usarla en un programa bajo la GPL 3. Su texto
completo, y el de la GPL, están en [`LICENSES/`](../LICENSES) y en la app
(menú > Licencias). Todo lo demás que la app usa (el micrófono, la salida de
sonido, la ventana, el JSON de la configuración) es parte de Android.


Lo que aprendió de otros programas
----------------------------------

El análisis es el de py-tuner. py-tuner tomó estas ideas de otros
afinadores libres, cuyo código se leyó, y las escribió de nuevo en Python;
esta app traduce a Kotlin el Python de py-tuner. Ni py-tuner ni esta app
llevan código de estos programas.

| Software | Licencia | Lo que py-tuner, y con él esta app, le debe |
|---|---|---|
| [FMIT](https://github.com/gillesdegottex/fmit) (Free Music Instrument Tuner), de Gilles Degottex | GPL-2.0-or-later (sus bibliotecas, LGPL-2.1-or-later) | La forma del análisis de un afinador: una estimación gruesa que no puede errar por una octava, y luego una fina; y el estudio de dónde se pierde su precisión |
| [Strobie](https://github.com/dsego/strobe-tuner) (strobe-tuner), de Davorin Šego | GPL-3.0 | El estroboscopio movido por la fase de cada parcial, su velocidad escalada a cents y sus franjas que se apagan con el ruido, y sus modos vernier y de armónicos; la prominencia de una parcial sobre su fondo cercano (su pila de armónicos); el paso alto bajo el margen; los ataques como un nivel 1,5 veces su envolvente; una nota nueva que es armónico o subarmónico de la que suena espera más; la nota que se sostiene hasta 10 cents pasada la mitad; las desviaciones de las notas; la historia de la desviación; el piso de ruido aprendido del cuarto, y el espectro con sus picos más fuertes nombrados; la detección bajo un pasabajos, que esta app (desde la versión 1.2, y luego py-tuner 0.5.0) aplica al juzgar la claridad de una nota grave |
| [Entropy Piano Tuner](https://gitlab.com/tp3/Entropy-Piano-Tuner), de Haye Hinrichsen y Christoph Wick | GPL-3.0 | Su estroboscopio, que demodula el sonido en cada parcial buscada con un promedio que se olvida; los pesos negativos del núcleo de su reconocedor de teclas, donde caerían las parciales de una octava errada |
| [Tuneo](https://github.com/DonBraulio/tuneo), de Braulio Ríos | «MIT No-Competition» (MIT con una restricción sobre las tiendas comerciales) | Seguir la nota que suena mientras se apaga, y volver a buscar en todo el margen tras una pulsación; la historia de la desviación que corre; la escala fina de la aguja, un arcotangente, como su indicador. Su licencia añade una restricción que la GPL no admite, así que nada suyo está en py-tuner ni en esta app: solo sus ideas |
| [pianito](https://github.com/4esv/pianito), de Axel Stevens | MIT | Una búsqueda ceñida a las cuerdas cuando se conocen; tonos sintéticos de prueba con ataque, parciales que se apagan y una fundamental débil (las pruebas de aquí los usan); el tono de referencia |
| [Lingot](https://github.com/ibancg/lingot), de Iban Cereijo y Jairo Chapela | GPL-2.0-or-later | Un nivel analizado solo en la banda de las notas (Lingot trabaja solo hasta unas tres veces su frecuencia más aguda): esta app, desde la versión 1.2, y luego py-tuner 0.5.0, miden allí el nivel de la puerta |

Los métodos vienen de la bibliografía: la función de diferencia cuadrada
normalizada de McLeod y Wyvill («A smarter way to find pitch», 2005) y la
inarmonicidad de las cuerdas rígidas, f_n = n·f0·√(1+B·n²) (Fletcher,
1964).

Las herramientas de publicación (`tools/release.py`, `tools/zenodo.py`,
`tools/store_notes.py`, `tools/check_reproducible.py`) y el paso de firma de
la compilación vienen de Slowdown, la versión para Android de py-slowdown,
del mismo autor y bajo la misma licencia.


Herramientas que la compilan y la prueban
-----------------------------------------

| Software | Licencia | Para qué |
|---|---|---|
| [Gradle](https://gradle.org) y su envoltorio (`gradle/wrapper/`, en el código) | Apache-2.0 | Compila la app |
| [Complemento de Android para Gradle](https://developer.android.com/build) y el SDK de Android (build-tools, plataforma 36) | Apache-2.0 (el SDK, bajo la Android Software Development Kit License) | Compila, reduce (R8), firma y comprueba el APK |
| [Compilador de Kotlin](https://kotlinlang.org) | Apache-2.0 | Compila la app |
| [JUnit](https://junit.org/junit4/) 4.13.2 | EPL-1.0 | Las pruebas del código en Kotlin |
| [JSON-java](https://github.com/stleary/JSON-java) (org.json) 20250517 | Dominio público | El JSON de la configuración en las pruebas en la JVM (en Android, el sistema tiene el suyo) |
| [Python](https://www.python.org) | PSF-2.0 | Las herramientas de publicación y sus pruebas |
| [GnuPG](https://gnupg.org) | GPL-3.0-or-later | Firma el APK, `SHA256SUMS` y la etiqueta |
| [gh](https://cli.github.com) y [tea](https://gitea.com/gitea/tea) | MIT | Hacen las versiones en GitHub y en Codeberg |
| [fdroidserver](https://gitlab.com/fdroid/fdroidserver) | AGPL-3.0-or-later | Hace el repositorio de F-Droid propio |
| [Inkscape](https://inkscape.org) | GPL-2.0-or-later | Dibuja el icono de las tiendas a partir de su SVG |
