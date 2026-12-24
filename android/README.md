# Bark para Android

El mismo Bark de la PC, hecho para el teléfono: dices **«Bark, pon una alarma a las siete»** y lo hace, sin internet.
Es una app nativa en Kotlin, sin librerías de interfaz. No es el programa de Windows empaquetado: comparte la idea (enrutador directo, permiso antes de lo delicado, memoria local, el orbe) y la voz.

## Cómo escucha

```
micrófono ─► ¿hay sonido? ─► detector de «Bark» ─► dictado en español ─► enrutador ─► acción
             (casi gratis)    (dos redes, 0.6 MB)   (FastConformer)       └► modelo local ─► voz
```

1. **En silencio** solo mide el volumen.
2. **Si hay sonido**, dos redes muy chicas buscan la palabra «Bark» en el último segundo. Se entrenaron para este proyecto solo con voces sintéticas (ver `herramientas/detector/`).
3. **Después de «Bark»** graba la orden en memoria, la transcribe y la descarta. Si el detector dudó y el dictado tampoco oyó «Bark», no hace nada.

Nunca escribe audio en disco. Mientras escucha hay una notificación fija con **Apagar** y **Pausar 1 hora**, y un botón para los ajustes rápidos.

## Qué sabe hacer

| | |
|---|---|
| Apps | «abre WhatsApp», también con nombres aproximados («wasap», «yutub») |
| Reloj | alarmas en el reloj del teléfono, temporizadores, recordatorios, «cuánto falta» |
| Teléfono | volumen, linterna, batería, espacio, abrir ajustes |
| Música | pausa, siguiente, «pon Daft Punk en Spotify» |
| Listas | notas, pendientes, «recuerda que…», «¿qué sabes de mí?» |
| Comunicación | deja listos llamadas y WhatsApp; **tú tocas llamar o enviar** 🔒 |
| Otras | cuentas, fecha y hora, búsquedas (esas sí usan internet) |
| Plática | con un modelo que se baja una vez desde Ajustes |

🔒 Pide permiso, por voz o en pantalla: llamadas, mensajes, y borrar notas, recuerdos o avisos. Con el teléfono bloqueado no lee ni toca lo privado.

## Modelos

| Parte | Modelo | Tamaño | Licencia |
|---|---|---|---|
| Palabra «Bark» | propio | 0.6 MB | la de este repositorio |
| Voz / silencio | Silero VAD | 0.6 MB | MIT |
| Dictado | NVIDIA FastConformer CTC es, int8 | 132 MB | CC BY 4.0 |
| Voz | Supertonic 3, int8 (voz M3, la misma de la PC) | 145 MB | OpenRAIL-M |
| Plática (opcional) | Qwen3 1.7B (sugerido), Qwen3.5 0.8B o 2B, Q4_K_M | 0.5 a 1.3 GB | Apache 2.0 |

Los tres primeros y la voz vienen dentro del APK. Corren con [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0) y el modelo de plática con [llama.cpp](https://github.com/ggml-org/llama.cpp) (MIT) en un proceso aparte.

### Qué esperar de la plática

Un modelo que cabe en un teléfono es chico: sirve para charlar y explicar cosas sencillas, pero **inventa datos** (al probarlo se equivocó con Benito Juárez). Por eso las órdenes comunes no pasan por él, y cuando él deduce una acción, Bark dice qué entendió y pregunta antes de hacerla. `herramientas/probar_cerebro.py` compara los modelos con la misma personalidad de la app.

## Compilar

Necesitas Android Studio y Python 3.

```bash
cd android
python herramientas/preparar.py     # baja librerías y modelos (unos 380 MB) y comprueba su SHA-256
```

Abre la carpeta `android/` en Android Studio y ejecuta `app`, o desde la terminal:

```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # pruebas de comprensión y del detector
```

Para el emulador agrega `--emulador` a `preparar.py` y `-Pemulador` a `gradlew`; `herramientas/probar_emulador.sh` corre la prueba de punta a punta. En el emulador no hay modelo de plática, porque llama.cpp solo publica la versión arm64.

## Lo que Android no deja

- **Volver a escuchar solo después de reiniciar.** Desde Android 14 el micrófono se toma con la app a la vista. La excepción es el asistente predeterminado; si Bark no lo es, deja una notificación para volver con un toque.
- **Abrir apps desde atrás**, salvo que Bark sea el asistente predeterminado. Si no, deja una notificación.
- **Oír mientras otra app usa el micrófono** (llamadas, notas de voz): Android le entrega silencio.
- **Escuchar con el chip de bajo consumo** que usan «Ok Google» y Alexa: solo es para apps del fabricante. Bark usa el procesador y gasta más.
- **Cambiar Wi-Fi, Bluetooth, datos o modo avión**, cerrar otras apps o apagar el teléfono.
- **Vivir en paz en Xiaomi, Redmi y POCO**: hay que darle inicio automático y batería sin restricciones. En Ajustes › Que no me cierren están los pasos.

## Estructura

```
android/app/src/main/kotlin/mx/digipyme/bark/
├── audio/      micrófono, detector de «Bark», dictado
├── voz/        voz por frases, con interrupción
├── cerebro/    enrutador, fechas, cuentas, modelo local, descargas
├── acciones/   lo que hace en el teléfono
├── datos/      notas, pendientes, recuerdos (SQLite)
├── servicio/   servicio en primer plano, avisos, asistente, botón rápido
└── ui/         orbe, pantalla principal, ajustes
```
