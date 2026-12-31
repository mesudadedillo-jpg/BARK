"""Quitar o cambiar el fondo, bajar el peso y cambiar el formato de tus fotos, sin internet. Siempre sale un archivo nuevo.

El modelo que separa el fondo es U²-Netp (4.6 MB, Apache-2.0).
"""

from __future__ import annotations

import io
import math
import os
import threading

import numpy as np

from config import config

MODELO = os.path.join(config.CARPETA_BASE, "escritorio", "datos", "fondo.onnx")
FORMATOS = {"JPG": ("JPEG", "jpg"), "PNG": ("PNG", "png"), "WEBP": ("WEBP", "webp")}
COLORES = {"blanco": "#FFFFFF", "negro": "#000000", "azul marino": "#0D2B52", "azul claro": "#90CAF9", "azul": "#1E88E5", "verde limón": "#AEEA00", "verde": "#43A047", "rojo": "#E53935", "amarillo": "#FDD835",
           "naranja": "#FB8C00", "morado": "#8E24AA", "rosa": "#F48FB1", "gris": "#9E9E9E", "beige": "#F5F0E1"}
_L = 320
_sesion = None
_turno = threading.Lock()


class NoSePuede(Exception):
    """Algo que se le puede decir tal cual a la persona."""


def abrir(ruta: str):
    """La foto ya derecha, en RGB o RGBA."""
    from PIL import Image, ImageOps, UnidentifiedImageError
    try:
        i = Image.open(ruta)
        i.load()
    except UnidentifiedImageError:
        raise NoSePuede("No conozco el formato de esa foto." + (" Las HEIC del iPhone ábrelas en Fotos de Windows y guárdalas como JPG." if ruta.lower().endswith((".heic", ".heif")) else "")) from None
    except (OSError, ValueError, Image.DecompressionBombError) as e:
        raise NoSePuede("No pude abrir esa foto. Puede estar dañada.") from e
    datos = dict(i.info)
    i = ImageOps.exif_transpose(i)
    r = i.convert("RGBA" if "A" in i.getbands() or "transparency" in datos else "RGB")
    r.info = {k: datos[k] for k in ("exif", "icc_profile") if k in datos}
    return r


# ------------------------------------------------------------ el fondo
def mascara(foto) -> np.ndarray:
    """Qué tan «al frente» está cada punto, de 0 a 1, a 320×320."""
    global _sesion
    from PIL import Image
    x = np.asarray(foto.convert("RGB").resize((_L, _L), Image.BILINEAR), np.float32)
    x = (x / max(1.0, float(x.max())) - (0.485, 0.456, 0.406)) / (0.229, 0.224, 0.225)
    with _turno:
        if _sesion is None:
            import onnxruntime as ort
            o = ort.SessionOptions()
            o.intra_op_num_threads = max(1, min(4, config.HILOS_CPU))
            _sesion = ort.InferenceSession(MODELO, o, providers=["CPUExecutionProvider"])
        m = _sesion.run([_sesion.get_outputs()[0].name], {_sesion.get_inputs()[0].name: x.astype(np.float32).transpose(2, 0, 1)[None]})[0].reshape(_L, _L)
    a, z = float(m.min()), float(m.max())
    return np.zeros((_L, _L), np.float32) if z - a < 0.05 or z < 0.3 else (m - a) / (z - a)


def caja(x: np.ndarray, r: int) -> np.ndarray:
    """Promedio de los vecinos en un cuadro de lado 2r+1, con sumas corridas."""
    for eje in (0, 1):
        p = [(0, 0)] * x.ndim
        p[eje] = (r + 1, r)
        s = np.cumsum(np.pad(x, p, "edge"), eje, np.float64)
        n = x.shape[eje]
        x = ((np.take(s, range(2 * r + 1, 2 * r + 1 + n), eje) - np.take(s, range(n), eje)) / (2 * r + 1)).astype(np.float32)
    return x


def recortar(foto, m: np.ndarray):
    """La foto recortada, a su tamaño. El borde se afina con la propia foto (filtro guiado) y se le quita el color del fondo que se queda en el pelo."""
    from PIL import Image
    w, h = foto.size
    k = min(1.0, 1024 / max(w, h))
    cw, ch = max(1, round(w * k)), max(1, round(h * k))
    rgb = np.asarray(foto.convert("RGB").resize((cw, ch), Image.BILINEAR), np.float32) / 255
    gris = np.array([0.299, 0.587, 0.114], np.float32)
    g = rgb @ gris
    p = np.clip((np.asarray(Image.fromarray(m.astype(np.float32)).resize((cw, ch), Image.BILINEAR)) - 0.08) / 0.84, 0, 1)
    r = max(1, round(max(cw, ch) / 320))
    mg, mp = caja(g, r), caja(p, r)
    a = (caja(g * p, r) - mg * mp) / (caja(g * g, r) - mg * mg + 1e-4)
    c = caja(mp - a * mg, r)
    a = caja(a, r)
    orilla = lambda v: np.clip((v - 0.1) / 0.8, 0, 1)
    al = orilla(a * g + c)[..., None]
    fr = caja(rgb * al, 7) / (caja(al, 7) + 1e-4)  # color del frente y del fondo cerca de cada punto
    fo = caja(rgb * (1 - al), 7) / (caja(1 - al, 7) + 1e-4)
    grande = lambda x: np.asarray(Image.fromarray(x).resize((w, h), Image.BILINEAR))
    sale = np.empty((h, w, 4), np.uint8)
    todo = np.asarray(foto.convert("RGB"), np.float32) / 255
    ag, cg = grande(a), grande(c)
    A = orilla(ag * (todo @ gris) + cg)
    borde = (A > 0.004) & (A < 0.98)
    sale[..., :3] = (todo * 255 + 0.5).astype(np.uint8)
    A2 = A[borde][:, None]
    F = np.stack([grande(fr[..., q])[borde] for q in range(3)], -1)
    B = np.stack([grande(fo[..., q])[borde] for q in range(3)], -1)
    sale[borde, :3] = (np.clip(F + A2 * (todo[borde] - A2 * F - (1 - A2) * B), 0, 1) * 255).astype(np.uint8)
    sale[..., 3] = np.where(A >= 0.98, 255, np.where(A <= 0.004, 0, A * 255)).astype(np.uint8)
    sale[A <= 0.004] = 0
    return Image.fromarray(sale, "RGBA")


def con_fondo(recorte, original, fondo: str, otra=None):
    """fondo: "" = transparente, "difuminado" o un color como «#FFFFFF». `otra`: una foto para ponerla detrás."""
    from PIL import Image, ImageFilter, ImageOps
    if otra is None and not fondo:
        return recorte
    if otra is not None:
        r = ImageOps.fit(otra.convert("RGB"), recorte.size, Image.LANCZOS)
    elif fondo == "difuminado":
        r = original.convert("RGB").filter(ImageFilter.GaussianBlur(max(recorte.size) / 45))
    else:
        r = Image.new("RGB", recorte.size, fondo)
    r.paste(recorte, (0, 0), recorte)
    return r


# ------------------------------------------------------------ peso y formato
def escalar(i, lado: int):
    from PIL import Image
    m = max(i.size)
    return i if lado <= 0 or m <= lado else i.resize((max(1, round(i.width * lado / m)), max(1, round(i.height * lado / m))), Image.LANCZOS)


def _bytes(i, formato: str, calidad: int, extra: dict) -> bytes:
    from PIL import Image
    if formato == "JPG" and i.mode == "RGBA":
        f = Image.new("RGB", i.size, "white")
        f.paste(i, (0, 0), i)
        i = f
    b = io.BytesIO()
    i.save(b, FORMATOS[formato][0], **({"optimize": True} if formato == "PNG" else {"quality": calidad, "method": 4} if formato == "WEBP" else {"quality": calidad, "optimize": True, "progressive": True}), **extra)
    return b.getvalue()


def comprimir(i, formato: str, bajar: bool = False, tope: int = 0, lado: int = 0, extra: dict | None = None) -> tuple[bytes, int, int]:
    """Con tope de peso: primero baja la calidad hasta donde casi no se nota; si no alcanza, también el tamaño."""
    extra = extra or {}
    i = escalar(i, lado or (3000 if bajar and not tope else 0))
    if tope <= 0:
        return _bytes(i, formato, 80 if bajar else 92, extra), *i.size
    for _ in range(12):
        x = _bytes(i, formato, 92, extra)
        if len(x) <= tope:
            return x, *i.size
        if formato != "PNG":
            a, z, mejor = 55, 91, None
            while a <= z:
                m = (a + z) // 2
                x = _bytes(i, formato, m, extra)
                if len(x) <= tope:
                    mejor, a = x, m + 1
                else:
                    z = m - 1
            if mejor:
                return mejor, *i.size
        i = escalar(i, int(max(i.size) * min(0.88, max(0.4, math.sqrt(tope / len(x))))))
        if max(i.size) < 48:
            break
    raise NoSePuede("No se puede dejar una foto tan ligera sin que se vea mal.")


def _etiquetas(i, sin_lugar: bool) -> dict:
    """La fecha y la cámara se conservan; la ubicación también, salvo que pidas quitarla. Ya va derecha: la marca de girar se quita."""
    from PIL import Image
    r = {"icc_profile": i.info["icc_profile"]} if i.info.get("icc_profile") else {}
    if i.info.get("exif"):
        try:
            e = Image.Exif()
            e.load(i.info["exif"])
            e.pop(0x0112, None)
            if sin_lugar:
                e.pop(0x8825, None)
            r["exif"] = e.tobytes()
        except Exception:  # noqa: BLE001 - etiquetas dañadas
            pass
    return r


def transparente(i) -> bool:
    return i.mode == "RGBA" and i.getchannel("A").getextrema()[0] < 250


def hacer(ruta: str, formato: str = "", fondo: str | None = None, otra: str = "", bajar: bool = False, tope: int = 0, lado: int = 0, sin_lugar: bool = False) -> dict:
    """{datos, ext, ancho, alto, antes, nota}. `fondo` None = no tocarlo."""
    antes, i, nota = os.path.getsize(ruta), abrir(ruta), ""
    info = i.info
    if fondo is not None or otra:
        m = mascara(i)
        if (m > 0.5).mean() < 0.005:
            raise NoSePuede("No encontré a nadie ni nada al frente en esa foto.")
        i = con_fondo(recortar(i, m), i, fondo or "", abrir(otra) if otra else None)
        i.info = info
    ext = os.path.splitext(ruta)[1].lower().lstrip(".")
    original = {"jpg": "JPG", "jpeg": "JPG", "png": "PNG", "webp": "WEBP"}.get(ext, "")
    f = formato
    if not f:
        if fondo == "" and not otra:
            f = "PNG"
        elif fondo is not None or otra:
            f = "JPG"
        elif (bajar or tope) and original in ("PNG", ""):
            f, nota = ("WEBP", "La pasé a WebP para conservar lo transparente.") if transparente(i) else ("JPG", "La pasé a JPG, que pesa menos.")
        else:
            f = original or "JPG"
    extra = _etiquetas(i, sin_lugar)
    datos, w, h = comprimir(i, f, bajar, tope * 98 // 100, lado, extra)
    return {"datos": datos, "ext": FORMATOS[f][1], "ancho": w, "alto": h, "antes": antes, "nota": nota}
