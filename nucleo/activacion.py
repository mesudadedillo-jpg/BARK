"""
activacion.py
Detector de la palabra «Bark»: escucha todo el tiempo gastando casi nada, sin internet.

Cómo trabaja, del paso más barato al más caro:
1. Compuerta de volumen: en silencio no se calcula nada.
2. Red pequeña: cada 80 ms convierte el sonido en una huella (modelo de voz de Google que usa
   openWakeWord, Apache 2.0) y un clasificador propio decide si se parece a «Bark».
3. Confirmación (ver atento.py): solo si el paso 2 avisa, el transcriptor revisa ese par de
   segundos y descarta «barco», «parque», «marca»…

El audio vive en una memoria circular de unos segundos en RAM: nunca se escribe al disco.
Solo usa numpy y onnxruntime (firmado por Microsoft).
"""

from __future__ import annotations

import os

import numpy as np

RECURSOS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "recursos_escucha")
FRECUENCIA = 16000
BLOQUE = 1280           # 80 ms
_TRAMAS = 76            # tramas de espectrograma que mira cada huella (0.76 s)
HUELLAS = 8             # huellas que ve el clasificador


def _abrir(nombre: str):
    import onnxruntime as ort
    opciones = ort.SessionOptions()
    opciones.intra_op_num_threads = 1
    opciones.inter_op_num_threads = 1
    opciones.add_session_config_entry("session.intra_op.allow_spinning", "0")
    return ort.InferenceSession(os.path.join(RECURSOS, nombre), opciones, providers=["CPUExecutionProvider"])


class Huellas:
    """Audio int16 a 16 kHz → huellas de 96 números, una cada 80 ms."""

    def __init__(self):
        self._mel = _abrir("melspectrogram.onnx")
        self._red = _abrir("embedding_model.onnx")

    def espectrograma(self, audio: np.ndarray) -> np.ndarray:
        """480 muestras de margen + n bloques de 80 ms → 8·n tramas.

        El modelo recorta el volumen respecto al máximo de lo que recibe, así que siempre se le
        da de a un bloque: el resultado es idéntico en vivo y al entrenar.
        """
        audio = np.asarray(audio, dtype=np.float32)
        bloques = [self._mel.run(None, {"input": audio[None, i:i + BLOQUE + 480]})[0].reshape(-1, 32)
                   for i in range(0, len(audio) - 480 - BLOQUE + 1, BLOQUE)]
        return np.concatenate(bloques) / 10.0 + 2.0

    def de_espectrograma(self, mel: np.ndarray) -> np.ndarray:
        """Una huella por cada 8 tramas, alineadas al final."""
        cuantas = (len(mel) - _TRAMAS) // 8 + 1
        if cuantas < 1:
            return np.zeros((0, 96), dtype=np.float32)
        inicio = len(mel) - _TRAMAS - 8 * (cuantas - 1)
        lotes = np.stack([mel[inicio + 8 * i:inicio + 8 * i + _TRAMAS] for i in range(cuantas)])
        return self._red.run(None, {"input_1": lotes[..., None].astype(np.float32)})[0].reshape(-1, 96)

    def de_audio(self, audio: np.ndarray) -> np.ndarray:
        return self.de_espectrograma(self.espectrograma(audio))


class Clasificador:
    """Red pequeña guardada en bark_activacion.npz (cómo se entrenó y cuánto acierta: docs/ESCUCHA.md)."""

    def __init__(self, ruta: str | None = None):
        with np.load(ruta or os.path.join(RECURSOS, "bark_activacion.npz")) as datos:
            self.media, self.escala = datos["media"], datos["escala"]
            capas = int(datos["capas"])
            self.pesos = [(datos[f"w{i}"], datos[f"b{i}"]) for i in range(capas)]
            self.umbral = float(datos["umbral"])

    def __call__(self, ventanas: np.ndarray) -> np.ndarray:
        x = (ventanas.reshape(len(ventanas), -1) - self.media) / self.escala
        for numero, (w, b) in enumerate(self.pesos):
            x = x @ w + b
            if numero < len(self.pesos) - 1:
                x = np.maximum(x, 0)
        return 1.0 / (1.0 + np.exp(-np.clip(x[:, 0], -30, 30)))


class DetectorBark:
    """Recibe bloques de 80 ms y devuelve la probabilidad de que acabe de sonar «Bark»."""

    def __init__(self, clasificador: Clasificador | None = None, huellas: Huellas | None = None,
                 volumen_minimo: float = 25.0):
        self.clasificador = clasificador or Clasificador()
        self._huellas = huellas or Huellas()
        self.volumen_minimo = volumen_minimo
        self.reiniciar()

    # Muestras para rehacer HUELLAS huellas desde cero (más el margen del espectrograma).
    _CONTEXTO = 480 + BLOQUE * 17

    def reiniciar(self) -> None:
        self._audio = np.zeros(self._CONTEXTO, dtype=np.int16)
        self._mel = None
        self._recientes = None
        self._silencio = 99
        self.bloques_calculados = 0

    def procesar(self, bloque: np.ndarray) -> float:
        bloque = np.asarray(bloque, dtype=np.int16)
        self._audio = np.concatenate([self._audio, bloque])[-self._CONTEXTO:]
        volumen = float(np.sqrt(np.mean(bloque.astype(np.float32) ** 2)))
        self._silencio = 0 if volumen >= self.volumen_minimo else self._silencio + 1
        if self._silencio > 6:  # medio segundo callado: no se gasta procesador
            self._recientes = None
            return 0.0
        self.bloques_calculados += 1
        if self._recientes is None:  # vuelve el sonido: se rehace el contexto de una vez
            self._mel = self._huellas.espectrograma(self._audio)[-_TRAMAS:]
            self._recientes = self._huellas.de_audio(self._audio)[-HUELLAS:]
        else:
            nuevo = self._huellas.espectrograma(self._audio[-(len(bloque) + 480):])
            self._mel = np.concatenate([self._mel, nuevo])[-_TRAMAS:]
            self._recientes = np.concatenate([self._recientes, self._huellas.de_espectrograma(self._mel)])[-HUELLAS:]
        return float(self.clasificador(self._recientes[None])[0])
