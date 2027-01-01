"""Lo que Bark repite se guarda ya hablado: la segunda vez que dice una frase suena al instante.

Solo se guarda lo que de verdad se repite, en esta PC (bd_memoria/voz) y con un límite de espacio. Nada con claves ni números largos.
"""

from __future__ import annotations

import hashlib
import os
import re
import threading

import numpy as np

from config import config

LIMITE = 60 * 1024 * 1024
LARGO = 170
_candado = threading.Lock()
_NO = re.compile(r"\d[\d\s-]{3,}|contraseñ|clave|\bnip\b|\bpin\b|token|c[oó]digo", re.I)
_vistas: set[str] | None = None


def _carpeta() -> str:
    return os.path.join(config.CARPETA_BD, "voz")


def _clave(frase: str) -> str | None:
    if len(frase) > LARGO or _NO.search(frase):
        return None
    voz = f"{config.VOZ_LOCAL}|{config.VOZ_SUPERTONIC}|{config.VOZ_VELOCIDAD}|{config.RUTA_MODELO_TTS if config.VOZ_LOCAL == 'piper' else ''}"
    return hashlib.sha256(f"{voz}|{' '.join(frase.split())}".encode()).hexdigest()[:32]


def dame(frase: str) -> tuple[np.ndarray, int] | None:
    k = _clave(frase)
    if not k or config.VOZ_LOCAL == "clon":
        return None
    ruta = os.path.join(_carpeta(), k + ".voz")
    try:
        with open(ruta, "rb") as a:
            hz = int.from_bytes(a.read(4), "little")
            audio = np.frombuffer(a.read(), dtype="<i2")
        os.utime(ruta)  # lo más usado es lo último que se borra
        return (audio, hz) if 8000 <= hz <= 48000 and len(audio) else None
    except (OSError, ValueError):
        return None


def guarda(frase: str, audio: np.ndarray, hz: int, ya: bool = False) -> None:
    """La primera vez solo se apunta; la segunda se guarda. ya: guardarla desde la primera."""
    global _vistas
    k = _clave(frase)
    if not k or config.VOZ_LOCAL == "clon":
        return
    with _candado:
        try:
            carpeta = _carpeta()
            os.makedirs(carpeta, exist_ok=True)
            lista = os.path.join(carpeta, "vistas.txt")
            if _vistas is None:
                try:
                    with open(lista, encoding="ascii") as a:
                        _vistas = set(a.read().split()[-4000:])
                except (OSError, ValueError):
                    _vistas = set()
            if not ya and k not in _vistas:
                _vistas.add(k)
                with open(lista, "a", encoding="ascii") as a:
                    a.write(k + "\n")
                if os.path.getsize(lista) > 400_000:
                    with open(lista, "w", encoding="ascii") as a:
                        a.write("\n".join(list(_vistas)[-4000:]) + "\n")
                return
            ruta = os.path.join(carpeta, k + ".voz")
            with open(ruta + ".tmp", "wb") as a:
                a.write(int(hz).to_bytes(4, "little") + audio.astype("<i2").tobytes())
            os.replace(ruta + ".tmp", ruta)
            _recorta(carpeta)
        except OSError:
            pass  # sin espacio o sin permiso: se sintetiza cada vez, como antes


def _recorta(carpeta: str) -> None:
    hay = [(e.stat().st_mtime, e.stat().st_size, e.path) for e in os.scandir(carpeta) if e.name.endswith(".voz")]
    sobra = sum(x[1] for x in hay) - LIMITE
    for _, peso, ruta in sorted(hay):
        if sobra <= 0:
            return
        os.remove(ruta)
        sobra -= peso
