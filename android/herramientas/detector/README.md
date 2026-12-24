# Cómo se entrenó el detector de «Bark»

Los scripts están aquí como referencia; las grabaciones no, porque pesan varios GB y se pueden volver a generar.

1. **Audio.** Unas 3 300 formas de decir «Bark», «Oye Bark» y «Hola Bark» con voces sintéticas (Supertonic, Piper y Kokoro) a distintas velocidades, y miles de frases sin la palabra, con muchas parecidas a propósito: parque, barco, barca, marca, vaca, Marcos.
2. **`ventanas.py`** recorta ventanas de un segundo y las ensucia: eco de cuarto, ruido, otras voces de fondo, volumen, distorsión de bocina.
3. **`entrenar.py`** entrena una red de 77 mil pesos (JAX, unos minutos en CPU). Las frases que más confunden a una versión entran como ejemplos difíciles en la siguiente.
4. **`exportar.py`** junta las redes en `app/src/main/assets/bark_detector.bin`. La app promedia dos: así falla menos que con cualquiera sola.

`feat.py` calcula los rasgos y tiene que dar lo mismo que `RasgosMel` en `DetectorBark.kt`.

**Límite conocido:** nunca oyó a una persona real. Por eso la app tiene «Ajustar a mi voz», que mide cinco «Bark» tuyos y acomoda la sensibilidad sin guardar el audio.
