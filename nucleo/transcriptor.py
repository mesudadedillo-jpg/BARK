"""
transcriptor.py
Reconocimiento de voz en español sin internet usando solo ONNX Runtime.

Por qué existe además de Whisper: las librerías de faster-whisper (ctranslate2, tokenizers, av)
no llevan firma digital, así que el Control inteligente de aplicaciones de Windows puede
bloquearlas igual que bloqueó llama.dll. onnxruntime sí viene firmado por Microsoft.

Modelo: NVIDIA NeMo FastConformer CTC en español (stt_es_fastconformer_hybrid_large_pc, CC BY 4.0),
convertido a ONNX int8 por el proyecto sherpa-onnx. Se instala con:
    python descargar_modelo.py --sin-internet
"""

from __future__ import annotations

import os
import re
import threading
import unicodedata

import numpy as np

from config import config

FRECUENCIA = 16000
_VENTANA, _SALTO, _FFT, _BANDAS = 400, 160, 512, 80
SEGUNDOS_POR_PASO = 0.08  # cada paso del modelo resume 80 ms

_sesion = None
_piezas: list[str] = []
_bloqueo = threading.Lock()


def carpeta() -> str:
    return os.path.join(config.CARPETA_MODELOS, "escucha")


def instalado() -> bool:
    return all(os.path.isfile(os.path.join(carpeta(), n)) for n in ("model.int8.onnx", "tokens.txt"))


def disponible() -> bool:
    if not instalado():
        return False
    try:
        import onnxruntime  # noqa: F401
        return True
    except Exception:
        return False


def cargar():
    global _sesion, _piezas
    with _bloqueo:
        if _sesion is None:
            import onnxruntime as ort
            if not instalado():
                raise FileNotFoundError("Falta el modelo de escucha. Ejecuta: python descargar_modelo.py --sin-internet")
            opciones = ort.SessionOptions()
            opciones.intra_op_num_threads = max(1, min(4, config.HILOS_CPU))
            opciones.add_session_config_entry("session.intra_op.allow_spinning", "0")  # sin gastar CPU en espera
            sesion = ort.InferenceSession(os.path.join(carpeta(), "model.int8.onnx"), opciones,
                                          providers=["CPUExecutionProvider"])
            with open(os.path.join(carpeta(), "tokens.txt"), encoding="utf-8") as archivo:
                _piezas = [linea.rstrip("\n").rsplit(" ", 1)[0] for linea in archivo if linea.strip()]
            _sesion = sesion
        return _sesion


# ============================================================
# Audio → espectrograma (igual que el preprocesador de NeMo)
# ============================================================

def _filtros_mel() -> np.ndarray:
    def a_mel(f):
        f = np.asarray(f, dtype=np.float64)
        return np.where(f < 1000, f / (200 / 3), 15 + np.log(np.maximum(f, 1e-9) / 1000) / (np.log(6.4) / 27))

    def a_hz(m):
        return np.where(m < 15, m * (200 / 3), 1000 * np.exp((m - 15) * (np.log(6.4) / 27)))

    puntos = a_hz(np.linspace(a_mel(0.0), a_mel(FRECUENCIA / 2), _BANDAS + 2))
    frecuencias = np.linspace(0, FRECUENCIA / 2, _FFT // 2 + 1)
    subida = (frecuencias[None] - puntos[:-2, None]) / (puntos[1:-1] - puntos[:-2])[:, None]
    bajada = (puntos[2:, None] - frecuencias[None]) / (puntos[2:] - puntos[1:-1])[:, None]
    filtros = np.maximum(0, np.minimum(subida, bajada))
    return (filtros * (2.0 / (puntos[2:] - puntos[:-2]))[:, None]).astype(np.float32)


_mel = None


def espectrograma(audio: np.ndarray) -> np.ndarray:
    """Audio float32 a 16 kHz → (80, tramas), normalizado por banda."""
    global _mel
    if _mel is None:
        _mel = _filtros_mel()
    audio = np.asarray(audio, dtype=np.float32)
    audio = np.concatenate([audio[:1], audio[1:] - 0.97 * audio[:-1]])
    audio = np.pad(audio, _FFT // 2)
    ventana = np.zeros(_FFT, dtype=np.float32)
    margen = (_FFT - _VENTANA) // 2
    ventana[margen:margen + _VENTANA] = np.hanning(_VENTANA)
    tramas = np.lib.stride_tricks.sliding_window_view(audio, _FFT)[::_SALTO] * ventana
    potencia = np.abs(np.fft.rfft(tramas, _FFT)) ** 2
    mel = np.log(potencia.astype(np.float32) @ _mel.T + 2 ** -24).T
    return (mel - mel.mean(1, keepdims=True)) / (mel.std(1, ddof=1, keepdims=True) + 1e-5)


def probabilidades(audio: np.ndarray) -> np.ndarray:
    """Log-probabilidades (pasos, piezas+1) del audio."""
    rasgos = espectrograma(audio).astype(np.float32)[None]
    return cargar().run(None, {"audio_signal": rasgos, "length": np.array([rasgos.shape[2]], dtype=np.int64)})[0][0]


# ============================================================
# Texto
# ============================================================

def _a_texto(indices) -> str:
    return "".join(_piezas[i] for i in indices).replace("▁", " ").strip()


def decodificar(logprobs: np.ndarray) -> str:
    vacio = logprobs.shape[1] - 1
    mejores = logprobs.argmax(1)
    return _a_texto([int(k) for n, k in enumerate(mejores) if k != vacio and (n == 0 or mejores[n - 1] != k)])


def transcribir(audio: np.ndarray) -> str:
    if len(audio) < FRECUENCIA // 5:
        return ""
    pico = float(np.max(np.abs(audio)))
    if pico < 1e-4:
        return ""
    return decodificar(probabilidades(audio))


def _sin_acentos(texto: str) -> str:
    return "".join(c for c in unicodedata.normalize("NFD", texto.lower()) if unicodedata.category(c) != "Mn")


def palabras(texto: str) -> list[str]:
    return re.findall(r"[a-z0-9ñ]+", _sin_acentos(texto))


# ============================================================
# ¿De verdad dijeron «Bark»?
# ============================================================

# Formas en que el modelo escribe un «Bark» suelto. El nombre es tan corto que a menudo lo oye como
# «Park», «Mark» o «Varg»: se aceptan, porque el detector ya dijo que sonó a «Bark». Lo que esta
# revisión descarta son las palabras largas de verdad: «barco», «parque», «marca», «barquito».
_ESCRITURAS = tuple(
    inicio + final
    for letra in "BPVM"
    for inicio in ((f"▁{letra}a", "r"), (f"▁{letra.lower()}a", "r"), (f"▁{letra}", "ar"), (f"▁{letra.lower()}", "ar"),
                   (f"▁{letra}", "a", "r"), (f"▁{letra.lower()}", "a", "r"), (f"{letra.lower()}a", "r"),
                   (f"▁{letra}a",), (f"▁{letra}", "a"))
    for final in (("k",), ("c",), ("g",), ("ck",))
)
_CASTIGO_SIGUE = 12.0  # la palabra continuaba: era otra
_escrituras_ids: list[list[int]] = []
_empieza_palabra: np.ndarray | None = None


def buscar_bark(logprobs: np.ndarray) -> tuple[float, int]:
    """(puntaje, paso en que termina). Puntaje 0 = «Bark» perfecto; más negativo, menos probable.

    Busca la palabra sobre las probabilidades del transcriptor: compara, paso por paso, el camino
    «B-a-r-k» con lo mejor que el modelo creyó oír ahí, y castiga si la palabra seguía.
    """
    global _empieza_palabra
    if not _escrituras_ids:
        posicion = {pieza: i for i, pieza in enumerate(_piezas)}
        _escrituras_ids.extend([[posicion[p] for p in e] for e in _ESCRITURAS if all(p in posicion for p in e)])
        _empieza_palabra = np.array([p.startswith("▁") or not p.strip("▁")[:1].isalpha() for p in _piezas] + [True])
    vacio = logprobs.shape[1] - 1
    relativo = logprobs - logprobs.max(1, keepdims=True)
    dominante = logprobs.argmax(1)
    castigo = np.zeros(len(logprobs))
    for t in range(len(logprobs)):
        for u in range(t + 1, min(t + 6, len(logprobs))):
            if dominante[u] != vacio and dominante[u] != dominante[t]:
                castigo[t] = 0.0 if _empieza_palabra[dominante[u]] else _CASTIGO_SIGUE
                break
    mejor, paso = -1e9, 0
    for ids in _escrituras_ids:
        n = len(ids)
        pieza = np.full(n, -1e9)   # último sonido emitido: pieza k
        pausa = np.full(n, -1e9)   # pieza k seguida de vacío
        for t, trama in enumerate(relativo):
            nueva = np.empty(n)
            for k in range(n):
                llegada = 0.0 if k == 0 else max(pieza[k - 1], pausa[k - 1])
                nueva[k] = max(pieza[k], llegada) + trama[ids[k]]
            pausa = np.maximum(pausa, pieza) + trama[vacio]
            pieza = nueva
            if pieza[-1] - castigo[t] > mejor:
                mejor, paso = float(pieza[-1] - castigo[t]), t
    return mejor, paso


def puntaje_bark(logprobs: np.ndarray) -> float:
    return buscar_bark(logprobs)[0]
