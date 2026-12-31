"""Lo que Bark dibuja fuera de sus páginas (la pastilla, los avisos y la alarma): nítido, con esquinas suaves y callado mientras presentas."""

from __future__ import annotations

import ctypes
import json
import os
import sys
import time

from config import config

FONDO, PANEL, ALTO, LINEA, VIO, TEXTO, SUAVE = "#05070d", "#101829", "#1c2740", "#38d6ff", "#8b7bff", "#eef4ff", "#93a4c4"
_RUTA = os.path.join(config.CARPETA_BD, "presentando.json")


def nitido() -> None:
    """Llamarlo antes de crear la primera ventana del hilo: sin esto Windows la estira como foto en pantallas al 125 % o 150 %."""
    if sys.platform != "win32":
        return
    try:
        f = ctypes.windll.user32.SetThreadDpiAwarenessContext
        f.restype, f.argtypes = ctypes.c_void_p, [ctypes.c_void_p]
        f(ctypes.c_void_p(-2))
    except (AttributeError, OSError):
        pass


def escala(ventana) -> float:
    return max(1.0, ventana.winfo_fpixels("1i") / 96)


def redondear(ventana, borde: str = "#33466b") -> None:
    """Esquinas redondas y borde delgado de Windows 11. En Windows 10 queda recta."""
    if sys.platform != "win32":
        return
    try:
        ventana.update_idletasks()
        h = ctypes.windll.user32.GetParent(ventana.winfo_id()) or ventana.winfo_id()
        for que, valor in ((33, 2), (34, int(borde[5:7] + borde[3:5] + borde[1:3], 16))):
            v = ctypes.c_int(valor)
            ctypes.windll.dwmapi.DwmSetWindowAttribute(ctypes.c_void_p(h), que, ctypes.byref(v), 4)
    except (AttributeError, OSError):
        pass


# ------------------------------------------------------------ mientras se presenta no sale nada encima
def presentando(hwnd: int | None = None) -> bool:
    """Con un número anota la ventana que presenta, con 0 lo borra y sin nada dice si alguien está presentando."""
    try:
        if hwnd:
            os.makedirs(config.CARPETA_BD, exist_ok=True)
            with open(_RUTA, "w", encoding="utf-8") as f:
                json.dump({"hwnd": hwnd, "cuando": time.time()}, f)
            return True
        if hwnd == 0:
            os.unlink(_RUTA)
            return False
        with open(_RUTA, encoding="utf-8") as f:
            d = json.load(f)
        return time.time() - d["cuando"] < 6 * 3600 and bool(sys.platform == "win32" and ctypes.windll.user32.IsWindow(ctypes.c_void_p(int(d["hwnd"]))))
    except (OSError, ValueError, KeyError, TypeError):
        return False


def esperar_presentacion() -> bool:
    """Espera a que termine la presentación. True si hubo que esperar."""
    if not presentando():
        return False
    while presentando():
        time.sleep(2)
    time.sleep(1)
    return True
