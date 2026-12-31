"""Frases ya grabadas con la voz de Bark: suenan al instante, sin cargar ningún modelo ni trabarse.

«Son las ocho» + «y cuarto» + «de la noche». Lee clips.bin de Android y, encima, clips_pc.bin con lo propio de la PC.
El formato es el mismo (ver voz/Clips.kt y voz/Adpcm.kt); los hace herramientas/voces_pc/grabar.py.
"""

from __future__ import annotations

import mmap
import os
import re
import struct
import threading
from functools import lru_cache

import numpy as np

from nucleo.respuestas import ASSETS, DATOS_PC

MAGIA, HZ = 0x42434C50, 22050
PASOS = [7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408,
         449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630,
         9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767]
_INDICES = (-1, -1, -1, -1, 2, 4, 6, 8)
#: Lo que suma cada código en cada paso, ya calculado: abrir un segundo de voz cuesta unos milisegundos.
_SALTO = [[(-1 if c & 8 else 1) * ((p >> 3) + (p if c & 4 else 0) + (p >> 1 if c & 2 else 0) + (p >> 2 if c & 1 else 0)) for c in range(16)] for p in PASOS]
_SIGUE = [[min(88, max(0, k + _INDICES[c & 7])) for c in range(16)] for k in range(89)]


def abrir_adpcm(datos: bytes, muestras: int) -> np.ndarray:
    v = k = 0
    s = []
    pon = s.append
    for b in datos:
        for c in (b & 15, b >> 4):
            v += _SALTO[k][c]
            v = 32767 if v > 32767 else -32768 if v < -32768 else v
            k = _SIGUE[k][c]
            pon(v)
    return np.array(s[:muestras], dtype=np.int16)


def cerrar_adpcm(s: np.ndarray) -> bytes:
    """int16 → ADPCM. Lo usa la grabadora."""
    r, v, k = bytearray((len(s) + 1) // 2), 0, 0
    for i, x in enumerate(s.tolist()):
        d, p = x - v, PASOS[k]
        c = 8 if d < 0 else 0
        d = abs(d)
        if d >= p:
            c, d = c | 4, d - p
        if d >= p >> 1:
            c, d = c | 2, d - (p >> 1)
        if d >= p >> 2:
            c |= 1
        v = max(-32768, min(32767, v + _SALTO[k][c]))
        k = _SIGUE[k][c]
        r[i >> 1] |= c if i % 2 == 0 else c << 4
    return bytes(r)


def tokens(t: str) -> list[tuple[str, int, int]]:
    """Palabras en minúsculas y signos aparte. Los acentos cuentan: «esta» y «está» no suenan igual."""
    r, i = [], 0
    while i < len(t):
        c = t[i]
        if c.isalnum():
            j = i
            while j < len(t) and (t[j].isalnum() or (t[j] == "'" and j + 1 < len(t) and t[j + 1].isalpha())):
                j += 1
            r.append((t[i:j].lower(), i, j))
            i = j
            continue
        s = {".": ".", "!": ".", "?": "?", ",": ",", ";": ",", ":": ",", "…": ","}.get(c)
        if s and (not r or r[-1][0] not in (".", "?", ",")):  # «…», «?!» y «..» cuentan como un solo signo
            r.append((s, i, i + 1))
        i += 1
    return r


def clave(t: str) -> str:
    return " ".join(x[0] for x in tokens(t))


def empacar(grabadas: dict[str, np.ndarray]) -> bytes:
    """{clave: int16 a 22 050 Hz} → el contenido de un clips.bin."""
    cabeza, cuerpo, p = bytearray(), bytearray(), 0
    for k, s in grabadas.items():
        crudo = k.encode()
        cabeza += struct.pack(">h", len(crudo)) + crudo + struct.pack(">ii", p, len(s))
        datos = cerrar_adpcm(s)
        cuerpo += datos
        p += len(datos)
    return struct.pack(">iii", MAGIA, len(grabadas), 12 + len(cabeza)) + bytes(cabeza) + bytes(cuerpo)


#: Una sola palabra grabada que sí se junta bien con un nombre nuevo.
_SOLAS = {("grabada", x) for x in ("abriendo", "cerré", "pongo", "hola ,", "listo .", "va .")}


class Clips:
    def __init__(self, *rutas: str):
        self._indice: dict[str, tuple[object, int, int]] = {}
        self.largo = 1
        for ruta in rutas:
            try:
                with open(ruta, "rb") as archivo:
                    datos = mmap.mmap(archivo.fileno(), 0, access=mmap.ACCESS_READ)
            except (OSError, ValueError):
                continue
            magia, n, inicio = struct.unpack_from(">iii", datos, 0)
            if magia != MAGIA:
                continue
            p = 12
            for _ in range(n):
                l, = struct.unpack_from(">h", datos, p)
                k = datos[p + 2:p + 2 + l].decode()
                desde, muestras = struct.unpack_from(">ii", datos, p + 2 + l)
                p += 10 + l
                self._indice[k] = (datos, inicio + desde, muestras)
                self.largo = max(self.largo, k.count(" ") + 1)

    def __len__(self) -> int:
        return len(self._indice)

    def __contains__(self, k: str) -> bool:
        return k in self._indice

    @lru_cache(maxsize=160)
    def sonido(self, k: str) -> np.ndarray:
        datos, desde, n = self._indice[k]
        return abrir_adpcm(datos[desde:desde + (n + 1) // 2], n)

    def partir(self, texto: str) -> list[tuple[str, object]]:
        """[('grabada', clave) | ('pausa', ms) | ('libre', texto)]: lo que ya está y lo que hay que sintetizar."""
        t, r, i = tokens(texto), [], 0
        while i < len(t):
            hallada = None
            for j in range(min(len(t), i + self.largo), i, -1):
                k = " ".join(x[0] for x in t[i:j])
                if k in self._indice:
                    hallada = k
                    break
            if hallada is not None:
                r.append(("grabada", hallada))
                i = j
            elif t[i][0] == ",":
                r.append(("pausa", 140))
                i += 1
            elif t[i][0] in (".", "?"):
                r.append(("pausa", 260))
                i += 1
            else:  # lo demás de la frase va completo a la síntesis, para que suene natural
                fin = i
                while fin < len(t) and t[fin][0] not in (".", "?"):
                    fin += 1
                r.append(("libre", texto[t[i][1]:t[fin][2] if fin < len(t) else len(texto)].strip()))
                i = fin + 1
        return r

    def plan(self, texto: str) -> list[tuple[str, object]]:
        """Como partir(), pero una frase con mucho por sintetizar va completa: pegar un «de» grabado al principio se oiría cortado."""
        r = []
        for frase in re.findall(r"[^.?!]+[.?!]*", texto):
            p = self.partir(frase)
            libres = [x[1] for x in p if x[0] == "libre"]
            grabado = sum(x[1].count(" ") + 1 for x in p if x[0] == "grabada")
            if libres and not (sum(len(t.split()) for t in libres) <= 5 and (grabado > 1 or p[0] in _SOLAS)):
                p = [("libre", frase.strip())]
            r += p
        return r

    def completa(self, texto: str) -> bool:
        p = self.partir(texto)
        return any(x[0] == "grabada" for x in p) and all(x[0] != "libre" for x in p)


_unico: Clips | None = None
_cerrojo = threading.Lock()


def cargar() -> Clips:
    global _unico
    with _cerrojo:
        if _unico is None:
            _unico = Clips(os.path.join(ASSETS, "clips.bin"), os.path.join(DATOS_PC, "clips_pc.bin"))
        return _unico


def nivelar(audio: np.ndarray) -> np.ndarray:
    """Deja lo recién sintetizado al mismo volumen que lo grabado."""
    s = audio.astype(np.float32) / 32768
    if not len(s):
        return audio
    e = np.sqrt(np.convolve(s * s, np.ones(2205, np.float32) / 2205, "same"))
    r = float(np.sqrt(np.mean(e[e > e.max() * 0.3] ** 2))) if e.max() > 0 else 0
    return (np.clip(s * min(0.11 / max(r, 1e-4), 0.95 / max(1e-4, float(np.abs(s).max()))), -1, 1) * 32767).astype(np.int16)


def a_hz(audio: np.ndarray, de: int, a: int) -> np.ndarray:
    if de == a or not len(audio):
        return audio
    if de > a:  # quita lo que ya no cabe antes de bajar, para que no silbe
        n = max(3, int(de / a * 6) | 1)
        h = np.sinc((np.arange(n) - n // 2) * a / de) * np.hamming(n)
        audio = np.convolve(audio.astype(np.float32), h / h.sum(), "same")
    x = np.arange(int(len(audio) * a / de)) * (de / a)
    return np.interp(x, np.arange(len(audio)), audio).astype(np.int16)
