# py-tuner para Android 1.5: descripción

## Análisis

py-tuner para Android es un afinador para guitarra, bajo, contrabajo y violín, con un modo cromático para cualquier otro instrumento, en un teléfono Android. Es la versión para Android de py-tuner 0.3.0, el afinador de escritorio de Nicolas Vaughan, hecho el mismo mes, y de él vienen los requisitos.

Debía conservar la precisión de py-tuner, que es su razón de ser: un cuadro de análisis a unas centésimas de cent de la altura verdadera en una cuerda estable, y la nota correcta aunque el micrófono apenas recoja la fundamental de una cuerda grave o la pulsación deje ruido. Para eso tenía que llevar el mismo análisis, no uno parecido. También lo que el usuario ve y elige en py-tuner: los instrumentos y sus afinaciones, el modo cromático, la cuerda fija, el La de referencia de 380 a 480 Hz en décimas de hercio, la aguja lineal o fina, el estroboscopio de verdad en sus dos modos, la historia de la desviación, el espectro con sus picos nombrados, el ruido del cuarto aprendido, las desviaciones de las notas, la transposición, la cejilla, el tono de referencia y los nombres de las notas en tres sistemas. La interfaz debía hacerse para el dedo y hablar inglés y español.

Del escritorio quedan fuera la interfaz de la terminal, la línea de comandos, la lectura de grabaciones WAV y la elección de la tarjeta de sonido y de su canal, que en un teléfono no tienen sentido. A cambio, la app elige cómo toma el sonido del micrófono, y su configuración pasa de ida y vuelta a la de py-tuner.

## Diseño

Cada módulo de py-tuner tiene aquí su archivo de Kotlin, con sus nombres, sus constantes y sus comentarios: `Notes.kt` (las notas y sus nombres), `Instruments.kt` (los instrumentos y las afinaciones), `Pitch.kt` (el detector: el período grueso por el método de McLeod, la elección de la octava por la prominencia de los armónicos y la frecuencia fina de todas las parciales, con la inarmonicidad), `Stabilizer.kt` (la lectura estable), `NoiseFloor.kt` (el ruido del cuarto), `Strobe.kt` (el estroboscopio, que demodula el sonido en cada parcial), `Tuner.kt` (la nota o la cuerda con que se compara), `Display.kt` (las cifras, la escala de la aguja, el espectro y sus picos) y `Tone.kt` (el tono de referencia, una cuerda pulsada sintética). `Fft.kt` hace la transformada de Fourier que en py-tuner hacía numpy.

`Listener.kt` toma el sonido del micrófono en un hilo, en un búfer circular de cuatro segundos, y lo analiza en otro cada 25 ms, como el LiveTuner de py-tuner. `MainActivity.kt` es la ventana, ordenada como la del escritorio; `Views.kt`, sus dibujos (la aguja, el estroboscopio, la historia, el espectro y el nivel), con los colores de py-tuner; `Dialogs.kt`, la configuración, las desviaciones, las afinaciones propias, las licencias y el «Acerca de». `Settings.kt` y `Store.kt` guardan la configuración en las preferencias de la app como el mismo JSON del `settings.json` de py-tuner, con las mismas claves.

Ajustados en un solo cuadro, la altura y la inarmonicidad B se compensan, y la fundamental de una cuerda real se mece unos cents mientras sus parciales altas se quedan quietas. Por eso `StringModel`, en `Pitch.kt`, aprende la cuerda que suena, como en py-tuner: promedia su B, que cada cuadro sostiene luego al sacar la fundamental de todas sus parciales, y pondera cada parcial por V/(V + su varianza alrededor de su propia media), con V un cent al cuadrado.

Una nota que se apagaba se perdía mientras aún se oía: el nivel fijo bajó de -60 a -80 dBFS, y el margen sobre el ruido del cuarto, de 10 a 6 dB, que ahora se ajusta («Sobre el ruido»).

La decisión principal fue dejar Python. Con Chaquopy, como en py-words, el APK habría llevado Python y numpy, unos treinta megabytes por arquitectura; en Kotlin, sin código nativo, pesa menos de 200 KB y corre en cualquier procesador. La ventana usa los controles de Android, sin bibliotecas fuera del sistema.

## Implementación

Sin los textos de `LICENSES/` ni la documentación, el programa tiene 65 archivos propios (código, disposiciones, textos, archivos de compilación, los textos de las tiendas, pruebas y herramientas), con unas 8680 líneas: 3990 de Kotlin en la app, 1360 en sus pruebas y 2090 en las herramientas. Está escrito en Kotlin 2.2, sin código nativo, y se compila con Gradle 9.9 y el complemento de Android 9.5 (que trae Kotlin). Lleva solo la biblioteca estándar de Kotlin. Las herramientas de publicación están en Python.

### Lo que numpy hacía

La transformada es de base 2: una señal real de N muestras se transforma como una compleja de N/2, y las tablas de giros se guardan por tamaño. Donde py-tuner toma el espectro de un cuadro de cualquier largo (la mediana que dice dónde está el ruido), aquí se completa con ceros hasta la potencia de dos siguiente. El ajuste de f0 y B, que numpy hacía por mínimos cuadrados, se hace por Gram-Schmidt sobre sus dos columnas. Los armónicos se refinan en paralelo, uno por núcleo.

### La velocidad

En el Moto g55 del autor, un cuadro del modo cromático tardaba 38 ms, más que los 25 entre cuadro y cuadro. Bajó a 23 ms: el filtro paso alto se completa con los ceros que pide su respuesta y no con tantos como muestras (una transformada de la mitad), las magnitudes se calculan con una raíz y no con `Math.hypot`, el cuartil del fondo se busca por selección y no ordenando, la ganancia del filtro y las ventanas se guardan, y el NSDF del paso grueso se reutiliza. Si un cuadro tarda más de 25 ms, el siguiente empieza en seguida, en lugar de esperar al próximo múltiplo de 25 ms como py-tuner.

### El micrófono

El sonido se pide sin procesar donde el teléfono lo tiene, y si no, el del reconocimiento de voz, que no lleva control de ganancia ni supresión de ruido; la opción Entrada vuelve al micrófono de siempre.

### Lo que se adaptó al dedo

El La de referencia tiene − y + (0,1 Hz, o 1 Hz si se mantienen) y un menú en su valor; la ayuda de cada opción va escrita debajo de ella, y las afinaciones propias, que en py-tuner se escriben en el archivo, tienen un editor de una línea por afinación.

### La respuesta estable

La misma de py-tuner, traducida, para el contrabajo, cuya cuerda empieza alta y baja al apagarse: `Stabilizer.kt` deja fuera el primer medio segundo de cada pulsación (desde su primer ataque) y una nota surgida del silencio sin ataque espera 0,3 s; `Tuner.kt` promedia al menos 1,5 s y, con cuerdas, pide claridad 0,6 en vez de 0,75; la aguja sigue a la lectura con 0,3 s de inercia. Se elige en la configuración y se guarda en el mismo JSON que py-tuner.

### Las notas graves por el micrófono

Por el micrófono de un teléfono, que corta bajo 150 o 200 Hz, la fundamental de una cuerda grave llega débil y mandan las parciales altas, que la rigidez de la cuerda sube y que se apagan primero: el Mi grave del bajo tardaba en leerse y se perdía mientras sonaba. La claridad del período grueso caía bajo 0,75 aunque el período fuera el bueno: ahora se mide también sobre el cuadro con un pasabajos a doce veces la altura hallada (200 Hz al menos), y vale la mayor, pero el período sigue siendo el de toda la banda. La puerta de ruido comparaba el nivel de toda la banda, donde la nota se hunde antes que sus parciales: ahora el nivel se mide solo hasta dos veces la nota más aguda del margen (500 Hz al menos). Una primera versión, que tomaba también el período del cuadro filtrado y no dejaba al piso aprender la cola de una nota, empeoró las grabaciones reales de py-tuner, y se corrigió; py-tuner 0.5.0 tiene el mismo análisis.
### El diapasón

`Fork` (en `Tone.kt`) escribe bloques en un `AudioTrack` desde un hilo propio y guarda la fase entre ellos: su nota cambia sin chasquido. Un bucle fijo, en el Mi 1, quedaría hasta 20 cents lejos. Dos armónicos débiles dejan oír los graves en el altavoz.

## Validación

Hay 98 pruebas en Kotlin, que corren en la JVM, y 20 en Python. Las primeras son las de py-tuner, traducidas: la transformada contra su definición y su inversa; la selección contra el orden; los nombres de las notas y los instrumentos; el detector con las cuerdas al aire de los cuatro instrumentos (cada cuadro a menos de una décima de cent), con ruido, con la fundamental débil o ausente, con un segundo armónico fuerte, con tonos puros, a 44,1 y 96 kHz, con silencio, con ruido y fuera del margen; el afinador con cuerdas desafinadas en cents conocidos, otro La, una cuerda fija, Drop D, desviaciones, cejilla, transposición y un cuarto ruidoso; el estabilizador (también con la respuesta estable, y una cuerda de contrabajo que se asienta, movida menos de la mitad que con la normal), el Mi grave de un bajo oído por el micrófono de un teléfono (leído antes de 0,2 s y casi todo el tiempo mientras se apaga, y el cuarto solo, sin altura), una fundamental que se mece (leída por las parciales quietas) y el modelo de la cuerda, una cuerda que se apaga, leída bajo los -60 dBFS de antes, el margen sobre el ruido, la configuración vieja que toma el nivel nuevo, el pasabajos, el ruido del cuarto, el estroboscopio, la escala de la aguja, el espectro, los textos, el tono y el diapasón (su altura, el cambio de nota sin chasquido, sus subidas y bajadas). Otras comprueban la configuración: los valores que no sirven, el JSON de ida y vuelta, un `settings.json` de py-tuner, el editor de afinaciones, los nombres en español y que las licencias de la app y de los documentos coincidan. Las de Python prueban `tools/zenodo.py`. `tools/test.sh` corre todas a la vez.

Una sola prueba cambió: la media de veinte valores con ruido, que py-tuner pide a menos de una décima de cent, la pasaba allí por la semilla de numpy; aquí pide dos décimas, casi tres errores típicos.

El análisis se corrió también en el teléfono, sin la ventana, para medir su velocidad, y en los cinco casos medidos dio la nota correcta a menos de dos décimas de cent.

## Plataforma

La app pide Android 10 o posterior y un micrófono. No usa internet: el único permiso que pide es el del micrófono, y el sonido no sale del teléfono. Corre en cualquier procesador (ARM o x86, de 32 o de 64 bits), porque no tiene código nativo. La interfaz sigue el tema claro u oscuro del teléfono y su idioma, inglés o español; en Android 13 y posteriores el idioma se elige también en la configuración.

### Licencias

py-tuner para Android es software libre, bajo la Licencia Pública General de GNU, versión 3 o posterior. La biblioteca estándar de Kotlin va bajo la Licencia Apache 2.0, compatible con ella. Los textos de las dos están en `LICENSES/` y en la propia app (menú > Licencias). Las ideas que py-tuner tomó de otros afinadores libres (FMIT, Strobie, Entropy Piano Tuner, Tuneo, pianito, Lingot) están dichas, con sus autores y licencias, en `docs/TERCEROS_es.md`; de ninguno se copió código.

## Ambiente

Fue desarrollado en noviembre de 2026 en Fedora 45, con el SDK de Android de línea de comandos (sin Android Studio; plataforma 36, build-tools 36.1), Java 25 y Gradle 9.9, y medido en un Moto g55 5G con Android 16. El código está en GitHub (https://github.com/nivaca/py-tuner-android); las versiones, con el APK firmado, `SHA256SUMS`, sus firmas de OpenPGP (con la clave de py-tuner) y la clave pública, se publican allí, y también en el repositorio de F-Droid del autor (https://nivaca.codeberg.page/fdroid/repo) y, el código de cada versión, en Zenodo.

Se instala abriendo el APK en el teléfono, con Obtainium o desde ese repositorio de F-Droid. Para compilarlo, con el SDK en `local.properties`: `./gradlew installDebug`; `tools/test.sh` corre las pruebas, y `python3 tools/release.py` publica una versión. La configuración se guarda en las preferencias de la app (`shared_prefs/settings.xml`, con el JSON de py-tuner bajo la clave `settings`), y se borra al desinstalarla.

El autor es Nicolas Vaughan (nicolasvaughan@proton.me).
