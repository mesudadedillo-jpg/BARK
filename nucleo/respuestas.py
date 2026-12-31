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
        for nombre, t in leer(encima).items():
            v = self.temas.get(nombre)
            if v is None:
                self.temas[nombre] = t
                continue
            v.textos, v.especial = t.textos or v.textos, t.especial or v.especial
            v.dichos += t.dichos
        self.temas = {k: t for k, t in self.temas.items() if t.especial != "quitar"}
        self._exactos: dict[str, Tema] = {}
        for t in self.temas.values():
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
_cerrojo = threading.Lock()


def _lineas(ruta: str) -> list[str]:
    try:
        with open(ruta, encoding="utf-8") as archivo:
            return archivo.read().splitlines()
    except OSError:
        return []


def cargar() -> Respuestas:
    global _unico
    with _cerrojo:
        if _unico is None:
            _unico = Respuestas(_lineas(os.path.join(ASSETS, "respuestas.txt")), _lineas(os.path.join(DATOS_PC, "respuestas_pc.txt")))
        return _unico
