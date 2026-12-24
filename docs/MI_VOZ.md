# Que Bark hable con tu voz

Bark puede usar **tu voz** o la de alguien que te dio permiso. No uses la de famosos, locutores ni
programas comerciales (las voces de Loquendo, por ejemplo, tienen dueño).

Hay dos caminos. Empieza por el primero.

| | Clonar (rápido) | Entrenar (lo mejor para uso diario) |
|---|---|---|
| Qué grabas | 10 frases, ~1 minuto | 100 frases, ~10 minutos |
| Cuánto tarda | minutos | horas, con tarjeta gráfica o Google Colab |
| Qué instala | Pocket TTS y PyTorch | nada en tu PC: el resultado es un `.onnx` de Piper |
| Riesgo con Windows | el Control inteligente puede bloquear PyTorch | el mismo que las voces Piper que ya usas |

## 1. Graba tu muestra

Cuarto en silencio, micrófono a un palmo y sin música. Habla con el tono que quieres para Bark: la
voz copia tu manera de hablar, no solo tu timbre.

```
python herramientas/grabar_mi_voz.py
```

Te muestra una frase, la lees y presionas Enter. Te avisa si se oye bajito, si hay ruido o si te
equivocaste. ¿Ya tienes una grabación? `python herramientas/grabar_mi_voz.py --importar mi_audio.wav`

Todo queda en `modelos/voces_clonadas/mi_voz/`, que nunca se sube a GitHub.

## 2. Clonar con Pocket TTS

[Pocket TTS](https://github.com/kyutai-labs/pocket-tts) (Kyutai, pesos CC BY 4.0) habla español y corre
solo con el procesador.

1. Crea una cuenta en huggingface.co y acepta las condiciones en la página de `kyutai/pocket-tts`.
   Piden no clonar a nadie sin su permiso.
2. Instala y entra con tu cuenta:
   ```
   pip install pocket-tts
   hf auth login
   ```
3. Abre Bark, ve a **Ajustes › Voz sin internet** y elige **Clon · mi_voz**.

La primera vez descarga el modelo; después funciona sin internet. Si suena raro, casi siempre es la
grabación: repítela con menos ruido. `BARK_CLON_IDIOMA=spanish_24l` en `.env` usa el modelo grande, que
suena mejor y es más lento.

Para volver a la voz de siempre, elige **M3** en el mismo menú.

## 3. Entrenar tu voz Piper

1. Graba las 100 frases: `python herramientas/grabar_mi_voz.py --completo`. Puedes hacerlo en varios días.
2. En un equipo con tarjeta NVIDIA o en Google Colab sigue la
   [guía de entrenamiento de Piper](https://github.com/OHF-Voice/piper1-gpl/blob/main/docs/TRAINING.md).
   Tu grabación ya está en su formato:
   ```
   python3 -m piper_tts.train fit \
     --data.voice_name mi_voz \
     --data.csv_path mi_voz/metadata.csv \
     --data.audio_dir mi_voz/wav/ \
     --model.sample_rate 22050 \
     --data.espeak_voice es-419 \
     --data.cache_dir cache/ \
     --data.config_path mi_voz.onnx.json \
     --data.batch_size 16 \
     --model.warmstart_ckpt es_ES-davefx-medium.ckpt
   ```
   Arranca desde una voz `medium` en español (los `.ckpt` están en
   huggingface.co/datasets/rhasspy/piper-checkpoints): con pocas frases es lo que la hace sonar bien.
3. Exporta a ONNX como indica esa guía y copia `mi_voz.onnx` y `mi_voz.onnx.json` a `modelos/piper/`.
   Aparece sola en el menú de voces.

## Sin grabar nada: mezcla voces

Las voces nuevas se pueden combinar. En `.env`:

```
BARK_VOZ_SUPERTONIC=M3+M1          # mitad locutor, mitad animado
BARK_VOZ_SUPERTONIC=M3*0.7+M2*0.3  # locutor, un poco más grave
```
