# Registro de cambios

Los cambios de py-tuner para Android, la versión para Android de
[py-tuner](https://github.com/nivaca/py-tuner). El código está en
[GitHub](https://github.com/nivaca/py-tuner-android).

## 1.6 — 2027-01-01

- El repositorio de F-Droid está ahora en
  `https://nicolasvaughan.org/fdroid/repo`, en GitHub Pages; la dirección
  anterior, en Codeberg, ya no se actualiza. La clave es la misma, pero hay
  que volver a añadirlo en F-Droid.
- `tools/zenodo.py` reúne el depósito en `build/zenodo/` y ya no en
  `dist/`, donde queda solo la versión; `upload --resume` termina un
  borrador cuya subida se cortó y sube solo los archivos que faltan.
- El depósito de Zenodo lleva el código de la etiqueta en un `.zip`
  (`py-tuner-android-VERSIÓN-source.zip`, hecho con `git archive`), con su
  firma, un `SHA256SUMS` firmado y la clave pública; antes era un `.tar.gz`.
  `tools/zenodo.py` sigue aceptando un depósito con `.tar.gz`, como los
  borradores de antes.
- El guion de publicación (`tools/release.py`) pone la etiqueta con
  la dirección de la clave de firma como la de quien etiqueta, para que
  GitHub la muestre como verificada.
- La documentación, revisada en español y en inglés, con comillas “ ” en
  español.

## 1.5 — 2026-12-08

- Una lectura más estable y más precisa en cuerdas reales, con el mismo
  análisis de py-tuner. La fundamental de una cuerda real suele mecerse
  unos cents (baten sus dos planos de vibración), mientras sus parciales
  altas se quedan quietas; y ajustadas en un solo cuadro, la altura y la
  inarmonicidad se compensan una con otra. La app aprende ahora, a lo
  largo de los cuadros de la nota que suena, la inarmonicidad de la cuerda
  y cuán estable es cada parcial, y se fía más de las estables. En
  grabaciones reales de guitarra la lectura se mueve un 40 % menos de un
  cuadro al siguiente, sin más notas falsas.
- Una nota que se apaga se lee durante más tiempo. El nivel fijo bajo el
  cual se ignoran los sonidos es ahora -80 dBFS (era -60), y un sonido
  debe sobresalir 6 dB del ruido aprendido del cuarto (eran 10). Ese
  margen es un ajuste nuevo, “Sobre el ruido (dB)”. Una configuración que
  aún tenga el -60 de fábrica toma el nivel nuevo. Una pulsación debe
  pasar ahora la misma puerta, así que un golpe del ruido del cuarto no se
  toma por una.

## 1.4 — 2026-12-01

- El código y las versiones están solo en GitHub; el repositorio de Codeberg
  ya no se mantiene al día (el repositorio de F-Droid sigue donde está).

## 1.3 — 2026-11-29

- Un diapasón, una nota que suena hasta que se detiene: el botón con un
  diapasón lo hace sonar en la nota del tono de referencia (la cuerda fija,
  o la nota que se muestra, o el La 4), y mientras suena una fila deja
  elegir su nota (La, La♯, Si...) y su octava, o moverlo un semitono con ♭
  y ♯. Sigue a otra cuerda fijada, al La de referencia, a las desviaciones
  y a la cejilla sin que el sonido se corte, y tiene dos armónicos débiles,
  para que las cuerdas graves de un contrabajo se oigan en el altavoz del
  teléfono. Calla al salir de la app.
- Los botones del tono y del diapasón son íconos (una negra y un
  diapasón), y la configuración es una rueda dentada en la barra de arriba.

## 1.2 — 2026-11-28

- Las notas graves por el micrófono de un teléfono, como el Mi grave de un
  bajo, se leen enseguida tras pulsar y ya no se pierden mientras se apagan.
  El micrófono deja débil la fundamental de una cuerda grave, y las
  parciales altas de la cuerda, que suben, hacían parecer el sonido menos
  periódico de lo que es: ahora la claridad se juzga otra vez sobre las
  parciales bajas de la altura hallada. El nivel que compara la puerta de
  ruido se mide solo en la banda de las notas, donde el ruido del cuarto es
  menor.
- El medidor de nivel muestra ese nivel en la banda de las notas, que en
  un cuarto ruidoso queda algunos decibelios bajo el de antes.

## 1.1 — 2026-11-27

- Una respuesta estable para el contrabajo, como en py-tuner
  (Configuración > Respuesta): se deja fuera el primer medio segundo de
  cada pulsación mientras la nota sigue en pantalla, la lectura promedia
  al menos 1,5 s, la aguja se mueve más despacio y, con las cuerdas de un
  instrumento, se sigue leyendo la cola débil. La respuesta normal no
  cambia.

## 1.0 — 2026-11-27

La primera versión: py-tuner 0.3.0 en Android.

- El análisis de py-tuner, escrito de nuevo en Kotlin: el período grueso por
  el método de McLeod, la elección de la octava por los armónicos y la
  frecuencia fina a partir de todas las parciales, con la inarmonicidad de
  la cuerda; la lectura estable, los ataques, la nota que se sostiene pasada
  la mitad y el piso de ruido aprendido del cuarto.
- Guitarra, bajo, contrabajo y violín con sus afinaciones, un modo
  cromático, afinaciones propias y una cuerda fijada con su botón.
- La aguja (lineal o fina), el estroboscopio de verdad (vernier o
  armónicos), la historia de la desviación y el espectro con sus picos
  nombrados.
- El La de referencia de 380 a 480 Hz, desviaciones de las notas,
  transposición, cejilla y un tono de referencia.
- El sonido sin procesar donde el teléfono lo permite.
- La configuración de py-tuner, copiada a él e importada de él.
- En inglés y en español.
