# Registro de cambios

Los cambios de py-tuner para Android, la versión para Android de
[py-tuner](https://github.com/nivaca/py-tuner). El código está en
[GitHub](https://github.com/nivaca/py-tuner-android) y en
[Codeberg](https://codeberg.org/nivaca/py-tuner-android).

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
