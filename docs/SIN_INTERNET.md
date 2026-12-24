# Bark sin internet y siempre atento

Con esto Bark se queda esperando a que digas **«Bark»**, te entiende, piensa y contesta sin internet
y sin gastar tokens.

## Actualizar tu instalación

Tu `.env`, tu memoria (`bd_memoria/`) y tus modelos (`modelos/`) no están en GitHub, así que nada de
esto los toca. Cierra Bark, abre PowerShell en la carpeta del proyecto y sigue los pasos:

1. Trae la versión nueva:
   ```
   git fetch origin
   git switch siempre-atento
   ```
   Si Git dice que tienes cambios sin guardar, corre `git stash` y repite. Cuando la rama ya esté unida,
   usa `git switch main` y `git pull`.
2. Instala lo que falta (si usas un entorno virtual, actívalo antes):
   ```
   pip install onnxruntime sounddevice numpy
   ```
3. Descarga la voz y el oído (unos 200 MB, una sola vez):
   ```
   python descargar_modelo.py --sin-internet
   ```
4. Instala [Ollama](https://ollama.com/download) y baja un modelo:
   ```
   ollama pull qwen3:4b-instruct
   ```
   ¿Ya tenías un `.gguf` en `modelos/`? El paso 3, si lo repites con Ollama instalado, te ofrece usar
   ese y no descargas nada. Si tu PC tiene 8 GB de RAM o menos, baja mejor `qwen3:1.7b`.
5. Arranca:
   ```
   python main.py --atento
   ```

Si tienes clave de Gemini en `.env`, Bark la sigue usando para pensar cuando hay internet. Para que nunca
gaste tokens, pon `BARK_PROVEEDOR=local` en `.env`.

Para regresar a la versión anterior: `git switch main`.

## Cómo se usa

- Di **«Bark»**, espera el tono y pide. O todo seguido: «Bark, abre YouTube».
- Después de contestar te escucha 6 segundos más, por si quieres seguir sin repetir su nombre.
- **«Bark»** mientras habla lo interrumpe.
- «Bark, deja de escuchar» o un clic en la píldora cierran el micrófono de verdad. Otro clic lo abre.

La píldora flotante te dice siempre cómo está:

| Dice | Qué pasa |
|---|---|
| Bark · atento (verde) | espera su nombre; no transcribe ni guarda nada |
| Te escucho… (azul) | oyó «Bark» y está tomando tu petición |
| Pensando… / Hablando (amarillo, morado) | está trabajando en la respuesta |
| Micrófono apagado (rojo) | no oye nada hasta que des clic |

También se activa desde la ventana, en **Siempre atento**. En **⚙ Ajustes** está **Quedarse atento al
encender la PC**, que viene apagado. Por comando: `python main.py --arrancar-con-windows` y `--no-arrancar-con-windows`.

## Qué funciona sin internet

| Funciona | Necesita internet |
|---|---|
| Despertar con «Bark», entenderte y hablar | Clima, noticias, tipo de cambio, Wikipedia |
| Abrir programas, volumen, brillo, ventanas, archivos | Buscar en la web, YouTube, Spotify en línea |
| Hora, alarmas, notas, pendientes, agenda, memoria | Gemini y OpenAI |
| Preguntas y charla, con Ollama | Descargar modelos la primera vez |

## Por qué cambió el motor

El **Control inteligente de aplicaciones** de Windows bloquea bibliotecas sin firma y sin reputación, y
eso le pasaba a `llama-cpp-python`. Lo nuevo evita ese problema así:

- **Voz, oído y activación** usan solo `onnxruntime`, que trae la firma de Microsoft, y `numpy`.
- **El cerebro** es Ollama, un programa aparte que viene firmado. Bark le habla por `127.0.0.1`; nada
  sale de tu PC. Bark ignora los modelos «cloud» de Ollama.

`numpy` y el módulo del micrófono (`sounddevice`) no vienen firmados, pero son muy conocidos y Bark ya los usa
en tu equipo. Si Windows bloquea algo, el aviso dice el nombre del archivo: ese dato basta para resolverlo.
No hace falta apagar la protección.

## Cambiar la voz

En la ventana, **Voz sin internet**; o en `.env`:

```
BARK_VOZ_SUPERTONIC=M3        # M1 a M5 hombres, F1 a F5 mujeres
BARK_VOZ_SUPERTONIC=M3*0.7+M2*0.3   # mezcla para una voz propia
BARK_VOZ_VELOCIDAD=1.05
```

Para usar tu propia voz: [MI_VOZ.md](MI_VOZ.md). Cuánto acierta la escucha y cómo ajustarla:
[ESCUCHA.md](ESCUCHA.md).
