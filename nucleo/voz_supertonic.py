"""
voz_supertonic.py
Voces naturales sin internet con Supertonic 3, usando solo ONNX Runtime (firmado por Microsoft).

Trae 10 voces (M1-M5 de hombre, F1-F5 de mujer) y permite mezclarlas: «M3+M1» es una voz nueva
a medio camino, y «M3*0.7+M2*0.3» controla cuánto pone cada una.

Modelo: Supertonic 3 int8 (Supertone Inc.), empaquetado por sherpa-onnx. El código de ejemplo de
Supertone es MIT; el modelo es OpenRAIL-M: permite uso comercial con los usos prohibidos que lista
su licencia (entre ellos, hacerse pasar por alguien). Se instala con:
    python descargar_modelo.py --sin-internet
"""

from __future__ import annotations

import json
import os
import re
import threading
import time
from unicodedata import normalize

import numpy as np

from config import config

ARCHIVOS = ("duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx",
            "vocoder.int8.onnx", "tts.json", "unicode_indexer.bin", "voice.bin")
# Orden en que vienen dentro de voice.bin.
VOCES = ("F1", "F2", "F3", "F4", "F5", "M1", "M2", "M3", "M4", "M5")
DESCRIPCIONES = {
    "M1": "hombre, animado", "M2": "hombre, grave y serio", "M3": "hombre, tono de locutor",
    "M4": "hombre, suave y joven", "M5": "hombre, cálido y tranquilo",
    "F1": "mujer, serena", "F2": "mujer, alegre", "F3": "mujer, tono de locutora",
    "F4": "mujer, segura y expresiva", "F5": "mujer, amable y suave",
}

_motor = None
_bloqueo = threading.Lock()


def carpeta() -> str:
    return os.path.join(config.CARPETA_MODELOS, "supertonic")


def instalado() -> bool:
    return all(os.path.isfile(os.path.join(carpeta(), nombre)) for nombre in ARCHIVOS)


def interpretar_voz(nombre: str) -> list[tuple[str, float]]:
    """«M3» → [(M3, 1)]; «M3+M1» → mitad y mitad; «M3*0.7+M2*0.3» → con pesos. ValueError si no existe."""
    partes = []
    for trozo in re.split(r"\s*\+\s*", (nombre or "").strip().upper()):
        coincidencia = re.fullmatch(r"([MF][1-5])(?:\s*\*\s*(\d*\.?\d+))?", trozo)
        if not coincidencia:
            raise ValueError(f"No conozco la voz «{nombre}». Usa M1 a M5, F1 a F5 o una mezcla como M3+M1.")
        partes.append((coincidencia.group(1), float(coincidencia.group(2) or 1.0)))
    total = sum(peso for _, peso in partes)
    if total <= 0:
        raise ValueError("Los pesos de la mezcla deben sumar más de cero.")
    return [(voz, peso / total) for voz, peso in partes]


def _leer_estilos(ruta: str) -> tuple[np.ndarray, np.ndarray]:
    with open(ruta, "rb") as archivo:
        datos = archivo.read()
    formas = np.frombuffer(datos[:48], dtype="<i8")
    forma_ttl, forma_dp = tuple(formas[:3]), tuple(formas[3:])
    valores = np.frombuffer(datos[48:], dtype="<f4")
    corte = int(np.prod(forma_ttl))
    return valores[:corte].reshape(forma_ttl), valores[corte:].reshape(forma_dp)


def limpiar(texto: str, idioma: str = "es") -> str:
    texto = normalize("NFKD", texto)
    for origen, destino in (("–", "-"), ("—", "-"), ("“", '"'), ("”", '"'), ("«", '"'), ("»", '"'),
                            ("‘", "'"), ("’", "'"), ("_", " "), ("@", " arroba ")):
        texto = texto.replace(origen, destino)
    texto = re.sub(r"[\[\]|/#`\\→←♥☆♡©]", " ", texto)
    texto = re.sub(r"\s+([,.!?;:])", r"\1", texto)
    texto = re.sub(r"\s+", " ", texto).strip()
    if not re.search(r"[.!?;:,'\")…]$", texto):
        texto += "."
    return f"<{idioma}>{texto}</{idioma}>"


class Supertonic:
    def __init__(self, ruta: str, hilos: int = 2):
        import onnxruntime as ort
        opciones = ort.SessionOptions()
        opciones.intra_op_num_threads = hilos
        opciones.add_session_config_entry("session.intra_op.allow_spinning", "0")

        def abrir(nombre):
            return ort.InferenceSession(os.path.join(ruta, nombre), opciones, providers=["CPUExecutionProvider"])

        self._duracion, self._texto, self._vector, self._vocoder = (abrir(n) for n in ARCHIVOS[:4])
        with open(os.path.join(ruta, "tts.json"), encoding="utf-8") as archivo:
            cfg = json.load(archivo)
        self.frecuencia = int(cfg["ae"]["sample_rate"])
        self._bloque = int(cfg["ae"]["base_chunk_size"]) * int(cfg["ttl"]["chunk_compress_factor"])
        self._dimension = int(cfg["ttl"]["latent_dim"]) * int(cfg["ttl"]["chunk_compress_factor"])
        self._indices = np.fromfile(os.path.join(ruta, "unicode_indexer.bin"), dtype="<i4")
        self._estilo_ttl, self._estilo_dp = _leer_estilos(os.path.join(ruta, "voice.bin"))

    def _estilo(self, voz: str) -> tuple[np.ndarray, np.ndarray]:
        partes = [(VOCES.index(nombre), peso) for nombre, peso in interpretar_voz(voz)]
        ttl = sum(self._estilo_ttl[i] * peso for i, peso in partes)
        dp = sum(self._estilo_dp[i] * peso for i, peso in partes)
        return ttl[None].astype(np.float32), dp[None].astype(np.float32)

    def sintetizar(self, texto: str, voz: str = "M3", velocidad: float = 1.0, pasos: int = 8,
                   semilla: int | None = None) -> np.ndarray:
        """Texto → audio float32 a ``self.frecuencia``."""
        codigos = [ord(c) for c in limpiar(texto) if ord(c) < len(self._indices)]
        ids = self._indices[codigos]
        ids = ids[ids >= 0].astype(np.int64)[None]  # un símbolo desconocido se omite, no rompe la frase
        mascara = np.ones((1, 1, ids.shape[1]), dtype=np.float32)
        ttl, dp = self._estilo(voz)
        segundos = float(np.ravel(self._duracion.run(None, {"text_ids": ids, "style_dp": dp, "text_mask": mascara})[0])[0])
        segundos = max(0.2, segundos / max(0.5, min(2.0, velocidad)))
        contexto = self._texto.run(None, {"text_ids": ids, "style_ttl": ttl, "text_mask": mascara})[0]
        largo = max(1, int((segundos * self.frecuencia + self._bloque - 1) // self._bloque))
        latente = np.random.default_rng(semilla).standard_normal((1, self._dimension, largo)).astype(np.float32)
        mascara_latente = np.ones((1, 1, largo), dtype=np.float32)
        total = np.array([pasos], dtype=np.float32)
        for paso in range(pasos):
            latente = self._vector.run(None, {
                "noisy_latent": latente, "text_emb": contexto, "style_ttl": ttl, "text_mask": mascara,
                "latent_mask": mascara_latente, "current_step": np.array([paso], dtype=np.float32), "total_step": total,
            })[0]
        audio = np.ravel(self._vocoder.run(None, {"latent": latente})[0])
        return audio[:int(segundos * self.frecuencia)]


def cargar() -> Supertonic:
    global _motor
    with _bloqueo:
        if _motor is None:
            if not instalado():
                raise FileNotFoundError("Faltan las voces nuevas. Ejecuta: python descargar_modelo.py --sin-internet")
            _motor = Supertonic(carpeta(), hilos=max(1, min(4, config.HILOS_CPU)))
        return _motor


#: Segundos de trabajo por paso para hacer un segundo de voz en esta PC: se aprende sola.
_ritmo = 0.0


def _pasos(rapida: bool) -> int:
    """Menos pasos en la primera frase, y en todas si la PC no alcanza a hacer la voz más rápido de lo que suena."""
    pasos = min(5, config.VOZ_PASOS) if rapida else config.VOZ_PASOS
    while pasos > 3 and _ritmo * pasos > (0.55 if rapida else 0.75):
        pasos -= 1
    return pasos


def sintetizar(frase: str, voz: str | None = None, rapida: bool = False) -> tuple[np.ndarray, int]:
    """Frase → (audio int16 mono, frecuencia)."""
    global _ritmo
    motor, pasos, inicio = cargar(), _pasos(rapida), time.perf_counter()
    audio = motor.sintetizar(frase, voz or config.VOZ_SUPERTONIC, config.VOZ_VELOCIDAD, pasos)
    dura = len(audio) / motor.frecuencia
    if dura > 1:
        nuevo = (time.perf_counter() - inicio) / dura / pasos
        _ritmo = nuevo if not _ritmo else _ritmo * 0.7 + nuevo * 0.3
    pico = float(np.max(np.abs(audio))) if len(audio) else 0.0
    if pico > 0:
        audio = audio * min(4.0, 0.85 / pico)
    return (np.clip(audio, -1, 1) * 32767).astype(np.int16), motor.frecuencia
