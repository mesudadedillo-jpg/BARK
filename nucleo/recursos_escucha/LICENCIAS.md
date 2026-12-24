# Modelos incluidos en esta carpeta

| Archivo | Qué hace | Origen y licencia |
|---|---|---|
| `melspectrogram.onnx`, `embedding_model.onnx` | convierten el sonido en huellas | [openWakeWord](https://github.com/dscripka/openWakeWord) v0.5.1; la red de huellas es *speech_embedding* de Google. Apache 2.0 |
| `silero_vad.onnx` | dice si hay voz humana | [Silero VAD](https://github.com/snakers4/silero-vad). MIT |
| `bark_activacion.npz` | reconoce la palabra «Bark» | entrenado para este proyecto con voces sintéticas (ver `docs/ESCUCHA.md`) |

Se descargan aparte, con `python descargar_modelo.py --sin-internet`:

| Modelo | Licencia |
|---|---|
| Voz Supertonic 3 (Supertone) | OpenRAIL-M: uso libre, también comercial, con restricciones de uso responsable |
| Oído NeMo FastConformer CTC español (NVIDIA) | CC BY 4.0: hay que dar crédito a NVIDIA |
