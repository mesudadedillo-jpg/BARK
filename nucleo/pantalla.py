"""Lo que Bark dibuja fuera de sus páginas (la pastilla, los avisos y la alarma): nítido, con esquinas suaves y callado mientras presentas."""

from __future__ import annotations

import ctypes
import json
import os
import sys
import time

from config import config

FONDO, PANEL, ALTO, LINEA, VIO, TEXTO, SUAVE = "#000000", "#070c13", "#0e1722", "#00cfff", "#b46bff", "#eaf6ff", "#8ea3b8"
TINTA, HILO = "#00131c", "#1c2c3f"  # letra sobre cian y líneas delgadas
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


def redondear(ventana, borde: str = "#1f5f78") -> None:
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


def logo(lado: int, estado: str = "", fondo: str = PANEL):
    """El logo en chico, con el color del estado: cian en reposo, morado al pensar o hablar y apagado sin micrófono. Regresa una imagen de Pillow."""
    from PIL import Image, ImageEnhance
    with Image.open(os.path.join(config.CARPETA_BASE, "interfaz", "recursos", "bark.png")) as i:
        i = i.convert("RGBA")
    alfa, c = i.getchannel("A"), i.convert("RGB")
    if estado in ("pensando", "hablando"):
        _, s, v = c.convert("HSV").split()
        c = Image.merge("HSV", (Image.new("L", c.size, 196 if estado == "pensando" else 205), s, v)).convert("RGB")
    elif estado in ("silenciado", "apagado"):
        c = ImageEnhance.Brightness(ImageEnhance.Color(c).enhance(0)).enhance(.55)
    capa = Image.new("RGB", c.size, fondo)
    capa.paste(c, (0, 0), alfa)
    return capa.resize((lado, lado), Image.LANCZOS)


def corte(x1: float, y1: float, x2: float, y2: float, c: float) -> tuple:
    """Los puntos de una placa con dos esquinas cortadas, como las piezas del logo."""
    return x1 + c, y1, x2, y1, x2, y2 - c, x2 - c, y2, x1, y2, x1, y1 + c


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
