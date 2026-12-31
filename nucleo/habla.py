"""De un audio de cualquier largo a palabras con su tiempo, párrafos y subtítulos. Lo mismo que hace Bark en Android.

Una palabra es (texto, desde, hasta) en milisegundos. Un bloque (párrafo o letrero) es {"a", "z", "t", "p"}: desde, hasta, texto y
cuándo empieza cada palabra.
"""

from __future__ import annotations

import math
import re
from typing import Callable, Iterable, Iterator

import numpy as np

HZ = 16000
MINIMO, MAXIMO = HZ * 5, HZ * 11
_ANTES = _DESPUES = HZ * 4 // 10
_ANTES_MS = 400
FIN = ".?!…"


# ------------------------------------------------------------ el audio
def cortar(trozos: Iterable[np.ndarray], desde: int = 0) -> Iterator[tuple[int, np.ndarray]]:
    """Pedazos de unos diez segundos, partidos siempre en lo más callado: (en qué milisegundo empieza, audio)."""
    b, v = np.zeros(0, np.float32), HZ // 5
    for x in trozos:
        b = np.concatenate([b, x])
        while len(b) >= MAXIMO:
            mejor, menos = MAXIMO, math.inf
            for i in range(MINIMO, MAXIMO - v + 1, v // 4):
                e = float(np.square(b[i:i + v]).sum()) * (1.15 - 0.15 * (i - MINIMO) / (MAXIMO - MINIMO))  # entre dos silencios parecidos, el de más adelante
                if e < menos:
                    menos, mejor = e, i + v // 2
            yield desde * 1000 // HZ, b[:mejor]
            b, desde = b[mejor:], desde + mejor
    if len(b) > HZ // 10:
        yield desde * 1000 // HZ, b


def preparar(audio: np.ndarray) -> np.ndarray | None:
    """Volumen parejo y un ruido mínimo: con silencio perfecto el dictado inventa palabras. None = no hay nada que oír."""
    pico = float(np.abs(audio).max()) if len(audio) else 0
    if pico < 0.003:
        return None
    x = np.random.default_rng(7).normal(0, 0.002, len(audio) + _ANTES + _DESPUES).astype(np.float32)
    x[_ANTES:_ANTES + len(audio)] += audio * min(0.5 / pico, 12)
    return x


def oir(audio: np.ndarray, inicio: int = 0) -> list[tuple[str, int, int]]:
    """Un pedazo de audio a palabras con su tiempo."""
    from nucleo import transcriptor as T
    x = preparar(audio)
    if x is None:
        return []
    m = T.probabilidades(x).argmax(1)
    vacio = len(T._piezas) if len(T._piezas) and T._piezas[-1] != "<blk>" else len(T._piezas) - 1
    l = [(int(k), n * T.SEGUNDOS_POR_PASO) for n, k in enumerate(m) if k != vacio and (n == 0 or m[n - 1] != k)]
    return palabras([T._piezas[k] for k, _ in l], [t for _, t in l], inicio, audio)


# ------------------------------------------------------------ las palabras
def palabras(pedazos: list[str], tiempos: list[float], inicio: int, audio: np.ndarray) -> list[tuple[str, int, int]]:
    """Une los pedacitos que entrega el dictado y quita las palabras que «oyó» donde no había voz."""
    l: list[list] = []  # texto, inicio, segundo pedazo, fin
    for z, s in zip(pedazos, tiempos):
        ms, nueva, x = int(s * 1000) - _ANTES_MS, z.startswith(("▁", " ")), z.lstrip("▁ ")
        if not x:
            if nueva:
                l.append(["", ms, -1, ms])
            continue
        if not any(c.isalnum() for c in x) and x[0] not in "¿¡" and l:
            if (l[-1][0][-1:] or " ") not in ".,;:?!…":  # el punto llega tarde: no alarga la palabra
                l[-1][0] += x
            continue
        if nueva or not l:
            l.append([x, ms, -1, ms + 80])
        elif not l[-1][0]:
            l[-1] = [x, ms, -1, ms + 80]
        else:
            p = l[-1]
            p[0] += x
            if p[2] < 0:
                p[2] = ms
            p[3] = ms + 80
    largo, paso = len(audio) * 1000 // HZ, HZ // 50
    e = np.sqrt(np.square(audio[:len(audio) // paso * paso].reshape(-1, paso)).mean(1)) if len(audio) >= paso else np.zeros(0)
    piso = max(0.0015, (float(np.sort(e)[len(e) * 95 // 100]) if len(e) else 0) * 0.09)
    r, previo = [], -80
    for i, (t, ini, segundo, fin) in enumerate(l):
        t = limpia(t)
        if not any(c.isalnum() for c in t):
            continue
        # El dictado adelanta hasta un segundo la primera palabra después de una pausa: cuenta si se oye voz antes de la siguiente.
        sigue = l[i + 1][1] if i + 1 < len(l) else 10 ** 12
        tope = max(fin + 160, sigue + 400 if sigue - ini < 2500 else 0)
        d = max(0, (ini - 120) // 20)
        voz = np.flatnonzero(e[d:tope // 20 + 1] >= piso)
        if not len(voz):
            continue
        a = max(segundo - 160 if segundo - ini > 280 else ini, (d + int(voz[0])) * 20, previo + 80)
        a = previo = min(max(a, 0), max(0, largo - 40))
        r.append((t, inicio + a, inicio + min(max(a + 60, fin), largo)))
    return r


_BASE = str.maketrans("áéíóúü", "aeiouu")
_MARCA = re.compile(r"[A-ZÁÉÍÓÚÑ][a-záéíóúñü]{2,}[A-ZÁÉÍÓÚÑ][a-záéíóúñü]{2,}\W*")  # «YouTube», «TikTok»


def limpia(w: str) -> str:
    """«JjóvenE» → «Jóvene», «DIíaS» → «Días»: letras repetidas y mayúsculas sueltas que deja el dictado."""
    base = lambda c: c.lower().translate(_BASE)
    b = ""
    for c in w:
        u = b[-1:]
        if u and u != c and u.isalpha() and c.isalpha() and u.isupper() != c.isupper() and base(u) == base(c):
            if c.islower() and c != base(c) and len(b) > 1:
                b = b[:-1] + c
        else:
            b += c
    letras = [c for c in b if c.isalpha()]
    if len(letras) < 2 or all(c.isupper() for c in letras) or not any(c.isupper() for c in letras[1:]) or _MARCA.fullmatch(b):
        return b
    i = next(i for i, c in enumerate(b) if c.isalpha())
    return b[:i + 1] + b[i + 1:].lower()


_COMUNES = set("el la los las lo un una unos unas y e o u pero que porque de del a al en con por para sin sobre entre como cuando donde si no se me te le les nos mi tu su mis tus sus es son era está están fue hay ha han he "
               "muy más ya también entonces aunque todo toda todos todas este esta esto ese esa eso cada hasta desde ni yo tú él ella ellos usted ustedes qué quién cómo cuál".split())


def coser(antes: list, nuevas: list) -> list:
    """El dictado empieza cada pedazo con mayúscula y a veces sin punto antes: aquí se arregla la costura."""
    if not antes or not nuevas or antes[-1][0][-1] in FIN:
        return antes + nuevas
    u, p = antes[-1], nuevas[0]
    if p[1] - u[2] >= 700 and next(c for c in p[0] if c.isalnum()).isupper():
        return antes[:-1] + [(u[0].rstrip(",;:") + ".", *u[1:])] + nuevas
    return antes + [(p[0].lower(), *p[1:]) if p[0].lower().rstrip(",.") in _COMUNES else p] + nuevas[1:]


# ------------------------------------------------------------ párrafos y letreros
def bloque(p: list) -> dict:
    return {"a": p[0][1], "z": p[-1][2], "t": " ".join(x[0] for x in p), "p": [x[1] for x in p]}


def de_bloque(b: dict) -> list:
    """Si se corrigió el texto y ya no cuadran las palabras, el tiempo se reparte según lo largo de cada una."""
    w = b["t"].split()
    ini = b.get("p") or []
    if len(ini) != len(w):
        total, a, ini = sum(len(x) + 2 for x in w), 0, []
        for x in w:
            ini.append(b["a"] + (b["z"] - b["a"]) * a // total)
            a += len(x) + 2
    return [(t, ini[k], max(ini[k], ini[k + 1] if k + 1 < len(w) else b["z"])) for k, t in enumerate(w)]


def parrafos(p: list) -> list[dict]:
    """Cambia de párrafo en una pausa larga después de un punto, o cuando ya va largo."""
    r, i, letras = [], 0, 0
    for k, x in enumerate(p):
        letras += len(x[0]) + 1
        pausa = p[k + 1][1] - x[2] if k + 1 < len(p) else math.inf
        punto = x[0][-1] in FIN
        if pausa > 2500 or punto and (pausa > 1200 and letras > 60 or letras > 420) or letras > 900:
            r.append(bloque(p[i:k + 1]))
            i, letras = k + 1, 0
    return r


#: letras por renglón, renglones por letrero y cuánto dura el más largo
NORMAL, ANGOSTOS, CORTOS = (34, 2, 5500), (24, 2, 4000), (20, 1, 2200)
_SUELTAS = set("el la los las lo un una unos unas y e o u que de del a al en con por para sin su sus mi mis tu tus se me te nos le les no es muy más como si pero ni".split())


def medida(modelo: str, parado: bool) -> tuple[int, int, int]:
    return CORTOS if modelo in ("resaltado", "grande") else ANGOSTOS if parado else NORMAL


def partir(p: list, m: tuple[int, int, int]) -> list[dict]:
    letras, renglones, maximo = m
    r: list[list] = []
    a: list = []
    suma = lambda l: sum(len(x[0]) + 1 for x in l)
    for i, x in enumerate(p):
        if a:
            u, largo = a[-1], suma(a) + len(x[0])
            lleno = largo > letras * renglones or x[2] - a[0][1] > maximo
            pausa = x[1] - u[2]
            corta = (lleno or pausa > 700 or pausa > 330 and renglones > 1 and len(a) > 2
                     or u[0][-1] in FIN and (renglones == 1 or largo > letras / 2 or bool(r) and r[-1][-1][0][-1] in FIN)
                     or u[0][-1] in ",;:" and largo > letras * renglones * 0.62)
            if corta:
                b: list = []
                if lleno and renglones > 1:  # si se llenó, que no termine en «de», «el» o «que»
                    while len(a) > 3 and len(b) < 2 and a[-1][0].lower() in _SUELTAS:
                        b.insert(0, a.pop())
                r.append(a)
                a = b
        a.append(x)
        if i == len(p) - 1:
            r.append(a)
    i = 1  # una palabra que quedó sola se va con el letrero de antes; si ya no cabe, ese le pasa unas cuantas
    while renglones > 1 and i < len(r):
        z, y = r[i - 1], r[i]
        if len(y) == 1 and y[0][1] - z[-1][2] < 500 and z[-1][0][-1] not in FIN:
            if suma(z) + len(y[0][0]) <= letras * renglones + 6:
                r[i - 1:i + 1] = [z + y]
                continue
            if len(z) > 4:
                k = len(z) - len(z) // 3
                r[i - 1], r[i] = z[:k], z[k:] + y
        i += 1
    return acomodar([bloque(x) for x in r])


def acomodar(l: list[dict]) -> list[dict]:
    """Que ninguno parpadee ni se encime con el siguiente."""
    r = []
    for i, b in enumerate(l):
        sig = l[i + 1]["a"] if i + 1 < len(l) else math.inf
        quiere = max(b["z"] + 250, b["a"] + min(900 + len(b["t"]) * 25, 3500))
        r.append({**b, "z": int(max(b["a"] + 100, min(quiere, sig if sig - quiere < 300 else quiere)))})
    return r


def en_renglones(t: str, letras: int = 42) -> str:
    if len(t) <= letras or "\n" in t:
        return t
    c = min((i for i, x in enumerate(t) if x == " "), key=lambda i: abs(i - len(t) // 2) - (4 if t[i - 1:i] in tuple(",;.") else 0), default=0)
    return t[:c] + "\n" + t[c + 1:] if c else t


def _reloj(ms: int, coma: str) -> str:
    return f"{ms // 3600000:02d}:{ms // 60000 % 60:02d}:{ms // 1000 % 60:02d}{coma}{ms % 1000:03d}"


def srt(l: list[dict]) -> str:
    return "\n".join(f"{i}\n{_reloj(b['a'], ',')} --> {_reloj(b['z'], ',')}\n{en_renglones(b['t'])}\n" for i, b in enumerate(l, 1))


def vtt(l: list[dict]) -> str:
    return "WEBVTT\n\n" + "\n".join(f"{_reloj(b['a'], '.')} --> {_reloj(b['z'], '.')}\n{en_renglones(b['t'])}\n" for b in l)


def minuto(ms: int) -> str:
    s = ms // 1000
    return f"{s // 3600}:{s // 60 % 60:02d}:{s % 60:02d}" if s >= 3600 else f"{s // 60}:{s % 60:02d}"
