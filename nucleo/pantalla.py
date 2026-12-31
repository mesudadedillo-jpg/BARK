"""Lo que Bark dibuja fuera de sus páginas (la pastilla, los avisos y la alarma): nítido, con la forma de las piezas de Bark y callado mientras presentas."""

from __future__ import annotations

import ctypes
import json
import os
import sys
import time

from config import config

# Los colores de la guía de estilo (escritorio/web/editor/estilo/variables.css)
FONDO, PANEL, ALTO, CONTROL, HUECO = "#000000", "#0A0F18", "#101827", "#18233A", "#04070C"
BORDE, FUERTE, METAL = "#22304A", "#3A4E70", "#5A6C8A"
LINEA, PENSANDO, HABLANDO, TINTA = "#00CFFF", "#B66BFF", "#D27BFF", "#00131C"
TEXTO, SUAVE = "#E8F2FB", "#A0B2C7"
TECNICA = "Bahnschrift"  # títulos, estados y números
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


def corte(x1: float, y1: float, x2: float, y2: float, c: float) -> tuple:
    """Los puntos de una placa: cortadas la esquina de arriba a la izquierda y la de abajo a la derecha."""
    return x1 + c, y1, x2, y1, x2, y2 - c, x2 - c, y2, x1, y2, x1, y1 + c


def placa(lienzo, x1: float, y1: float, x2: float, y2: float, c: float, relleno: str = PANEL, orilla: str = BORDE, luz: str = METAL, k: float = 1.0, tags: str = "") -> None:
    """La dibuja en un lienzo de Tk: relleno, orilla fina y un trazo de luz en cada corte."""
    lienzo.create_polygon(*corte(x1, y1, x2, y2, c), fill=relleno, outline=orilla, width=max(1, round(k)), tags=tags)
    g = max(2, round(1.8 * k))
    lienzo.create_line(x1 + c, y1, x1, y1 + c, fill=luz, width=g, tags=tags)
    lienzo.create_line(x2, y2 - c, x2 - c, y2, fill=luz, width=g, tags=tags)


def hacer_placa(ventana, c: int, relleno: str = PANEL, orilla: str = FUERTE):
    """Una ventana sin marco con forma de placa. Regresa la función que le cambia el color de los cortes."""
    import tkinter as tk
    k, luz = escala(ventana), [LINEA]
    lienzo = tk.Canvas(ventana, bg=relleno, highlightthickness=0, bd=0)
    lienzo.place(x=0, y=0, relwidth=1, relheight=1)
    tk.Misc.lower(lienzo)

    def pinta(_=None) -> None:
        an, al = ventana.winfo_width(), ventana.winfo_height()
        if an < 2 * c or al < 2 * c:
            return
        lienzo.delete("all")
        placa(lienzo, 0, 0, an - 1, al - 1, c, relleno, orilla, luz[0], k)
        if sys.platform != "win32":
            return
        try:
            h = ctypes.windll.user32.GetParent(ventana.winfo_id()) or ventana.winfo_id()
            recta = ctypes.c_int(1)  # Windows 11 redondea por su cuenta si no se le dice que no
            ctypes.windll.dwmapi.DwmSetWindowAttribute(ctypes.c_void_p(h), 33, ctypes.byref(recta), 4)
            p = [int(v) for v in corte(0, 0, an, al, c)]
            f = ctypes.windll.gdi32.CreatePolygonRgn
            f.restype = ctypes.c_void_p
            ctypes.windll.user32.SetWindowRgn(ctypes.c_void_p(h), ctypes.c_void_p(f((ctypes.c_long * len(p))(*p), len(p) // 2, 2)), True)
        except (AttributeError, OSError):
            pass

    def color(nuevo: str) -> None:
        luz[0] = nuevo
        pinta()

    lienzo.bind("<Configure>", pinta)
    return color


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
