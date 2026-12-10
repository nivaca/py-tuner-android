py-tuner para Android
=====================

Un afinador preciso para guitarra, bajo, contrabajo y violín, con un modo
cromático para todo lo demás. Muestra una aguja y un estroboscopio de
verdad, la historia de la desviación en los últimos segundos y, si se pide,
el espectro con sus picos más claros nombrados. Es la versión para Android
de [py-tuner](https://github.com/nivaca/py-tuner): el mismo análisis, escrito
de nuevo en Kotlin, y la misma configuración.

*Read in English: [README.md](README.md).*

Con una cuerda estable, un solo cuadro de análisis cae a unas centésimas de
cent de la altura verdadera, como en py-tuner: la fundamental sale de todos
los armónicos de la cuerda, con su inarmonicidad, así que funciona aunque el
micrófono pequeño del teléfono apenas recoja la fundamental de una cuerda
grave, y distingue la nota de su octava, de su duodécima y del ruido de la
pulsación.


Capturas de pantalla
--------------------

<p>
<a href="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="200" alt="Un A2 afinado, en modo cromático"></a>
<a href="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="200" alt="La cuerda A2 de una guitarra, 31 cents alta"></a>
</p>


Instalación
-----------

Pide Android 10 o posterior, y un micrófono; no pide nada más (no usa
internet). El APK firmado de cada versión está en las
[publicaciones de GitHub](https://github.com/nivaca/py-tuner-android/releases).

[![Obtenerlo con Obtainium](docs/img/badge_obtainium.png)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.nivaca.pytuner%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fnivaca%2Fpy-tuner-android%22%2C%22author%22%3A%22nivaca%22%2C%22name%22%3A%22py-tuner%22%7D)

Con [Obtainium](https://github.com/ImranR98/Obtainium) el teléfono instala la
versión más nueva y después cada nueva sobre la anterior. La insignia añade
la app a Obtainium con un toque, si Obtainium está instalado (el enlace pasa
por la página de redirección del propio Obtainium, que tiene analítica); sin
ella, se añade a mano en Obtainium con la dirección
`https://github.com/nivaca/py-tuner-android`.

También está en mi propio repositorio de F-Droid, con los mismos APK
firmados, de modo que cada uno actualiza al otro: en F-Droid (o Droid-ify,
Neo Store), añada el repositorio `https://nivaca.codeberg.page/fdroid/repo`,
cuya clave tiene la huella
`E930B855E234BD2DE4F083D454DA0195549005D91A89309F9A3E5510D71E2E46`; la página
<https://nivaca.codeberg.page/fdroid/> lo añade con un toque.


Qué hace
--------

- Guitarra, bajo, contrabajo y violín, con sus afinaciones de siempre y
  otras (Drop D, DADGAD y las abiertas; el bajo de cinco y de seis cuerdas;
  la afinación solista y el Si y el Do graves del contrabajo; dos
  scordature del violín), y un modo cromático, el de partida. Se pueden
  añadir afinaciones propias (menú > Mis afinaciones).
- La cuerda con que se compara es la más cercana, o la que se fija con su
  botón (otro toque la suelta).
- El La de referencia, de 380 a 480 Hz, en décimas de hercio: − y + lo
  mueven 0,1 Hz (mantenidos, 1 Hz), y un toque en su valor da los de
  siempre (415, 432, 440, 442, 443 Hz...) o cualquier otro.
- Una aguja con la zona afinada en verde, un estroboscopio de verdad, o
  ambos. Cada banda del estroboscopio sigue la fase de una parcial de la
  cuerda: en el modo vernier, la parcial más clara a una, dos y cuatro veces
  la velocidad; en el de armónicos, las parciales 1, 2 y 3, cada una donde
  la pone la inarmonicidad de la cuerda.
- La historia de la desviación en los últimos diez segundos, y el espectro
  con sus picos más claros nombrados.
- La aguja en escala lineal o fina, en la que los últimos cents se abren.
- Una respuesta estable para el contrabajo, cuya altura se mueve mientras
  suena: sin el ataque de cada pulsación, con un promedio más largo y una
  aguja más lenta.
- Se ignoran los sonidos que no sobresalen 6 dB del ruido del cuarto,
  aprendido mientras no suena nada (se puede cambiar).
- Desviaciones de unos cents para cualquier nota (menú > Desviaciones de las
  notas), los nombres transpuestos para un instrumento transpositor, una
  cejilla y un tono de referencia (el botón de la negra: la cuerda fija, o la
  nota que se muestra, o el La 4).
- Un diapasón (el botón del diapasón): la misma nota suena hasta que se
  detiene, y mientras suena una fila deja elegir su nota (La, La♯, Si...) y
  su octava, o moverlo un semitono con ♭ y ♯. Sigue a otra cuerda fijada,
  al La de referencia, a las desviaciones y a la cejilla sin cortarse.
- Los nombres de las notas en inglés, latino (Do Re Mi) o alemán (con H y
  B), con sostenidos, bemoles o ambos (F♯/G♭).
- El sonido se toma sin procesar donde el teléfono lo permite, sin el
  control de ganancia ni la supresión de ruido que los teléfonos aplican a
  la voz.
- La configuración es la de py-tuner, con los mismos nombres y valores:
  Configuración > Copiar como configuración de py-tuner la deja en el
  portapapeles como el `settings.json` de py-tuner, e Importar de py-tuner
  lee ese archivo pegado.
- En inglés y en español, según el teléfono (o según se elija en la
  configuración, en Android 13 y posteriores).

Lo que py-tuner tiene y esta versión no: la interfaz de la terminal, la
línea de comandos, la lectura de grabaciones WAV y la elección de la tarjeta
de sonido y de su canal (el teléfono tiene su micrófono).


Compilación
-----------

Hace falta un JDK (17 o posterior) y el SDK de Android con la plataforma 36;
no hay código nativo. La ruta del SDK va en `local.properties`
(`sdk.dir=/home/yo/Android/Sdk`), o en `ANDROID_HOME`. Con el teléfono
conectado y la depuración por USB activada:

    ./gradlew installDebug
    adb shell am start -n io.github.nivaca.pytuner/.MainActivity

`tools/test.sh` corre todas las pruebas a la vez: las del código en Kotlin,
en la JVM (el análisis medido contra cuerdas sintéticas de altura conocida,
como en py-tuner), y las de las herramientas de publicación, en Python.


Versiones y firmas
------------------

`./gradlew assembleRelease` hace el APK de la versión, reducido con R8, y lo
copia a `dist/py-tuner-android-VERSIÓN.apk`, en lugar de los anteriores. Solo
sale firmado si existe el archivo `keystore.properties` en la raíz del
proyecto, con las claves `storeFile`, `storePassword`, `keyAlias` y
`keyPassword`; la clave y ese archivo no están en git. Sin ellos, el APK sale
sin firmar, como en el servidor de compilación de F-Droid.

La copia de `dist/` también va firmada con OpenPGP, como
`dist/py-tuner-android-VERSIÓN.apk.asc`, cuando gpg tiene la clave secreta
del proyecto (la misma de py-tuner; su mitad pública es
[GPG-KEY-py-tuner-android.asc](GPG-KEY-py-tuner-android.asc)). La variable
`PY_TUNER_GPG_KEY` nombra otra clave; sin la clave, la compilación lo dice y
deja solo la firma de Android. Para comprobar una versión:

    gpg --import GPG-KEY-py-tuner-android.asc
    gpg --verify py-tuner-android-VERSIÓN.apk.asc py-tuner-android-VERSIÓN.apk
    gpg --verify SHA256SUMS.asc SHA256SUMS && sha256sum -c SHA256SUMS
    apksigner verify --print-certs py-tuner-android-VERSIÓN.apk

El SHA-256 del certificado de Android es
`b47f1f0ba9b3ce683542e176a417b2819d94270f39c71f2f2c5938e713144120`.

Una versión nueva se publica con una orden, después de escribir lo nuevo
bajo `## Unreleased` en `CHANGELOG.md` y `## Sin publicar` en
`CHANGELOG_es.md`:

    python3 tools/release.py [--version X.Y] [--dry-run] [--yes]

Primero corre todas las pruebas, y se detiene si una falla. Sube
`versionCode` y `versionName` (de 1.0 a 1.1, salvo que `--version` diga
otra; la primera vez publica la versión escrita en `app/build.gradle.kts`),
pone en esas dos secciones la versión y la fecha de hoy, pone la versión en
`docs/` y escribe las notas para las tiendas. Confirma los cambios (`vX.Y`),
firma la etiqueta y compila el APK firmado desde ella, como pide F-Droid; si
la compilación falla, deshace la confirmación y la etiqueta. Escribe
`dist/SHA256SUMS` y su firma `SHA256SUMS.asc`, y comprueba cada firma, y la
de la etiqueta, como lo haría un usuario, solo con la clave pública; si una
falla, no se publica nada. Después sube `main` y la etiqueta a `origin`
(GitHub), crea allí la versión con el APK,
`SHA256SUMS`, sus `.asc` y la clave pública, con notas tomadas del registro
de cambios, pone el APK en mi repositorio de F-Droid y publica el código de
la etiqueta en Zenodo. Pregunta antes de cambiar nada, y `--dry-run` solo
dice lo que haría. Necesita `gh`, `gpg` con la clave del proyecto, un
`main` limpio y `keystore.properties`. Si se detiene después de etiquetar,
correrlo otra vez publica lo que falte.


F-Droid
-------

La descripción, el icono, las capturas y las notas de cada versión para
F-Droid están en `fastlane/metadata/android/` (en inglés y en español;
las capturas, en inglés). La receta de
compilación para el repositorio de F-Droid es
`fdroid/io.github.nivaca.pytuner.yml`: compila la etiqueta `vVERSIÓN` desde
la carpeta `app` y encuentra las versiones nuevas por sus etiquetas.
`tools/check_reproducible.py [VERSIÓN]` comprueba, como lo haría F-Droid,
que la etiqueta vuelve a dar el APK de la versión, salvo la firma.


Documentación
-------------

- Cómo se hizo: [docs/DESCRIPCIÓN_es.md](docs/DESCRIPCIÓN_es.md) (en inglés,
  [docs/DESCRIPTION.md](docs/DESCRIPTION.md)).
- El software libre que usa, y lo que aprendió de otros afinadores libres:
  [docs/TERCEROS_es.md](docs/TERCEROS_es.md).
- Los cambios de cada versión: [CHANGELOG_es.md](CHANGELOG_es.md).
- Cómo se usa el afinador: el manual de py-tuner,
  [MANUAL_es.pdf](https://github.com/nivaca/py-tuner/blob/main/docs/MANUAL_es.pdf),
  cuenta las mismas pantallas y la misma configuración.


Licencia
--------

py-tuner para Android es software libre: puede redistribuirlo y modificarlo
según los términos de la Licencia Pública General de GNU publicada por la
Free Software Foundation, en su versión 3 o (a su elección) cualquier
versión posterior (`GPL-3.0-or-later`; véase [LICENSE](LICENSE)).

El APK lleva también la [biblioteca estándar de
Kotlin](https://kotlinlang.org) 2.2.10, © JetBrains y colaboradores, bajo la
Licencia Apache 2.0. Los textos completos de las dos licencias están en
[`LICENSES/`](LICENSES), y en la propia app (menú > Licencias).

Nicolas Vaughan, nicolasvaughan@proton.me
