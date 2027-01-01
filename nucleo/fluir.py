"""Lo que va escribiendo el modelo, conforme llega: así Bark empieza a hablar con la primera frase y no al terminar todas.

Quien quiera oír la respuesta a medias se anota con ``with al(oyente):`` alrededor de ``procesar_mensaje``. El oyente recibe
``piensa()`` cuando la pregunta llega al modelo y ``texto(pedazo)`` con cada trozo de lo que de verdad se va a contestar.
"""

from __future__ import annotations

import json
import re
import threading
from contextlib import contextmanager

_local = threading.local()
_INICIO = re.compile(r'"tipo"\s*:\s*"respuesta_final"[^{}]*?"mensaje"\s*:\s*"')


class Lector:
    """Saca el «mensaje» del JSON del modelo mientras todavía se está escribiendo. Las acciones no se leen: se esperan completas."""

    def __init__(self):
        self.crudo, self.dicho, self._desde = "", "", -1

    def lee(self, pedazo: str) -> str:
        """Lo nuevo que ya se puede decir."""
        self.crudo += pedazo
        t = self.crudo
        if "<think>" in t:
            if "</think>" not in t:
                return ""
            t = t.split("</think>")[-1]
        if self._desde < 0:
            m = _INICIO.search(t)
            if not m:
                return ""
            self._desde = m.end()
        fin = re.compile(r'(?:[^"\\]|\\(?:u[0-9a-fA-F]{4}|[^u]))*').match(t, self._desde).end()
        x = t[self._desde:fin]
        x = re.sub(r"\\u[dD][89abAB][0-9a-fA-F]{2}$", "", x)  # media carita: falta su otra mitad
        try:
            todo = json.loads(f'"{x}"', strict=False)
        except ValueError:
            return ""
        nuevo, self.dicho = todo[len(self.dicho):], todo
        return nuevo


@contextmanager
def al(oyente):
    antes, lector = getattr(_local, "oyente", None), getattr(_local, "lector", None)
    _local.oyente, _local.lector = oyente, None
    try:
        yield oyente
    finally:
        _local.oyente, _local.lector = antes, lector


def hay() -> bool:
    return getattr(_local, "oyente", None) is not None


def piensa() -> None:
    """La pregunta ya va al modelo."""
    if hay():
        _local.oyente.piensa()


def actua() -> None:
    """El modelo decidió hacer algo en vez de contestar."""
    if hay():
        _local.oyente.actua()


def empieza() -> None:
    """Empieza una respuesta nueva del modelo."""
    _local.lector = Lector()


def pedazo(t: str) -> None:
    if not t or not hay():
        return
    if getattr(_local, "lector", None) is None:
        empieza()
    nuevo = _local.lector.lee(t)
    if nuevo:
        _local.oyente.texto(nuevo)


def basta() -> bool:
    """¿Ya lo callaron? Entonces no tiene caso seguir escribiendo."""
    return hay() and bool(_local.oyente.basta())


def rescate() -> str | None:
    """Si el modelo se cortó a media respuesta, lo que ya se dijo cuenta como la respuesta: no se vuelve a empezar."""
    l = getattr(_local, "lector", None)
    if l is None or not l.dicho.strip():
        return None
    return json.dumps({"tipo": "respuesta_final", "mensaje": l.dicho.strip()}, ensure_ascii=False)
