"""Saludos, plática corta, chistes y datos ya escritos: contestan al instante, sin modelo y sin internet.

El texto se comparte con Bark para Android (assets/respuestas.txt) y encima va lo propio de la PC
(escritorio/datos/respuestas_pc.txt): un tema con el mismo nombre cambia sus respuestas, y uno nuevo se agrega.
Cada una viene ya grabada (ver nucleo/clips.py).
"""

from __future__ import annotations

import os
import random
import re
import threading

from config import config
from nucleo.numeros import parecido, plano, sin_acentos

ASSETS = os.path.join(config.CARPETA_BASE, "android", "app", "src", "main", "assets")
DATOS_PC = os.path.join(config.CARPETA_BASE, "escritorio", "datos")
_RELLENO = re.compile(r"^(?:(?:oye|bueno|pues|a ver|mira|ey|este|eh|por favor|porfa|y|ah|ay|quiero que me|quiero que|puedes|me puedes|podrias) )+")
_RELLENO_FIN = re.compile(r"(?: (?:bark|por favor|porfa|amigo|wey|guey|we|carnal|bro|pues|eh|si|hoy|ahora|ahorita|tu))+$")


def _sencillo(t: str) -> str:
    """«holaaa» → «hola»."""
    return re.sub(r"([a-zñ])\1+", r"\1", t)


class Tema:
    def __init__(self, nombre: str):
        self.nombre, self.dichos, self.patrones, self.textos, self.especial, self._turno = nombre, [], [], [], "", -1

    def decir(self) -> str:
        """La siguiente respuesta, sin repetir la anterior."""
        self._turno = random.randrange(len(self.textos)) if self._turno < 0 else (self._turno + 1) % len(self.textos)
        return self.textos[self._turno]


def leer(lineas) -> dict[str, Tema]:
    temas: dict[str, Tema] = {}
    tema = None
    for cruda in lineas:
        l = cruda.strip()
        if not l or l[0] == "#":
            continue
        resto = l[1:].strip()
        if l[0] == "@":
            tema = temas.setdefault(resto, Tema(resto))
        elif tema is None:
            continue
        elif l[0] == "?":
            tema.dichos += [p for p in (plano(x) for x in resto.split("|")) if p]
        elif l[0] == "~":
            tema.patrones.append(re.compile(sin_acentos(resto)))
        elif l[0] == ">":
            tema.textos.append(resto)
        elif l[0] == "=":
            tema.especial = resto
    return temas


class Respuestas:
    def __init__(self, base, encima=()):
        self.temas = leer(base)
        propios = leer(encima)
        for nombre, t in propios.items():
            v = self.temas.get(nombre)
            if v is None:
                self.temas[nombre] = t
                continue
            v.textos, v.especial = t.textos or v.textos, t.especial or v.especial
            v.dichos += t.dichos
        self.temas = {k: t for k, t in self.temas.items() if t.especial != "quitar"}
        self._exactos: dict[str, Tema] = {}
        for t in sorted(self.temas.values(), key=lambda t: (not t.nombre.startswith("mia_"), t.nombre not in propios)):  # lo que enseñó la persona manda; luego, lo de la PC
            for d in t.dichos:
                self._exactos.setdefault(d, t)
                self._exactos.setdefault(_sencillo(d), t)

    def todas(self) -> list[str]:
        return [x for t in self.temas.values() for x in t.textos]

    def urgente(self, dicho: str) -> Tema | None:
        """Temas serios (una crisis, una emergencia): van antes que cualquier otra cosa."""
        t = plano(dicho)
        return next((x for x in self.temas.values() if any(p.fullmatch(t) for p in x.patrones)), None)

    def exacta(self, dicho: str) -> Tema | None:
        t = plano(dicho)
        limpio = _RELLENO_FIN.sub("", _RELLENO.sub("", t)) or t
        return self._exactos.get(t) or self._exactos.get(limpio) or self._exactos.get(_sencillo(limpio))

    def buscar(self, dicho: str) -> Tema | None:
        hallado = self.urgente(dicho) or self.exacta(dicho)
        if hallado:
            return hallado
        t = _RELLENO_FIN.sub("", _RELLENO.sub("", plano(dicho))) or plano(dicho)
        if not 5 <= len(t) <= 70:
            return None
        mejor, p = None, 0.86 if len(t) < 9 else 0.83  # el dictado se equivoca en una letra o dos
        for x in self.temas.values():
            for d in x.dichos:
                if abs(len(d) - len(t)) > 4 or len(d) < 5:
                    continue
                q = parecido(t, d)
                if q > p:
                    mejor, p = x, q
        return mejor


_unico: Respuestas | None = None
_marca = None
_cerrojo = threading.Lock()


def _lineas(ruta: str) -> list[str]:
    try:
        with open(ruta, encoding="utf-8") as archivo:
            return archivo.read().splitlines()
    except OSError:
        return []


def ruta_mias() -> str:
    """Las que enseñó la persona: van con su memoria, no con el programa."""
    return os.path.join(os.environ.get("BARK_DATOS_ESCRITORIO") or os.path.join(config.CARPETA_BD, "escritorio"), "respuestas_mias.txt")


def cargar() -> Respuestas:
    global _unico, _marca
    try:
        marca = os.stat(ruta_mias()).st_mtime_ns
    except OSError:
        marca = 0
    with _cerrojo:
        if _unico is None or marca != _marca:  # otra ventana de Bark pudo enseñarle algo
            _unico = Respuestas(_lineas(os.path.join(ASSETS, "respuestas.txt")),
                                _lineas(os.path.join(DATOS_PC, "respuestas_pc.txt")) + _lineas(ruta_mias()))
            _marca = marca
        return _unico


def mias() -> list[dict]:
    return [{"id": k, "cuando": t.dichos, "di": t.textos} for k, t in leer(_lineas(ruta_mias())).items()]


def _guardar_mias(lista: list[dict]) -> None:
    ruta = ruta_mias()
    os.makedirs(os.path.dirname(ruta), exist_ok=True)
    with open(ruta + ".nuevo", "w", encoding="utf-8") as f:
        f.write("# Respuestas que le enseñaste a Bark. Se cambian en su ventana de Respuestas.\n")
        for x in lista:
            f.write(f"\n@{x['id']}\n? {' | '.join(x['cuando'])}\n" + "".join(f"> {t}\n" for t in x["di"]))
    os.replace(ruta + ".nuevo", ruta)


def ensenar(cuando: str, di: str) -> dict:
    """«Cuando te diga X, contesta Y». Si ya había una para eso, la cambia."""
    dichos = [d for d in (plano(x) for x in re.split(r"[|\n]", cuando)) if d]
    textos = [" ".join(x.split())[:400] for x in di.split("\n") if x.strip()]
    if not dichos or not textos:
        raise ValueError("Falta qué me vas a decir o qué contesto.")
    lista = [x for x in mias() if not set(x["cuando"]) & set(dichos)]
    n = 1 + max([int(x["id"][4:]) for x in lista if x["id"][4:].isdigit()] or [0])
    nueva = {"id": f"mia_{n}", "cuando": dichos[:12], "di": textos[:8]}
    _guardar_mias([*lista, nueva])
    return nueva


def olvidar(clave: str) -> bool:
    lista = mias()
    quedan = [x for x in lista if x["id"] != clave]
    if len(quedan) != len(lista):
        _guardar_mias(quedan)
    return len(quedan) != len(lista)
