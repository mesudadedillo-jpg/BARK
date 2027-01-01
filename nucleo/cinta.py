"""Leer y escribir audio y video con lo que ya trae Windows (Media Foundation), sin instalar nada.

`Sonido` entrega el audio de cualquier archivo en trozos de 16 kHz, sin cargarlo entero. `copiar_con` hace un MP4 nuevo del mismo
video y deja dibujar encima de cada cuadro. El original solo se lee.
"""

from __future__ import annotations

import ctypes
import math
import os
import sys
from ctypes import POINTER, byref, c_int64, c_uint32, c_uint64, c_void_p
from typing import Callable, Iterator

import numpy as np

HZ = 16000


class NoSePuede(Exception):
    """Algo que se le puede decir tal cual a la persona."""


# ------------------------------------------------------------ cambiar la frecuencia
class Remuestreo:
    """Baja o sube la frecuencia conforme llega el audio, con un filtro para que los agudos no ensucien."""

    def __init__(self, de: int, a: int = HZ):
        self.de, self.a = de, a
        g = math.gcd(de, a)
        self.p, self.q = de // g, a // g  # cada salida avanza p/q muestras
        corte = min(1.0, a / de) * 0.94
        self.m = int(12 / corte)
        d = np.arange(-self.m + 1, self.m + 1)[None, :] - np.arange(self.q)[:, None] / self.q
        self.t = (np.sinc(d * corte) * corte * (0.5 + 0.5 * np.cos(np.pi * d / (self.m + 1)))).astype(np.float32)
        self.b = np.zeros(self.m, np.float32)
        self.base, self.k = -self.m, 0

    def pasar(self, x: np.ndarray) -> np.ndarray:
        if self.de == self.a:
            return x
        self.b = np.concatenate([self.b, x])
        tope = self.base + len(self.b) - self.m - 1  # última muestra con todos sus vecinos
        n = tope * self.q // self.p + 1
        if n <= self.k:
            return np.zeros(0, np.float32)
        k = np.arange(self.k, n)
        c = k * self.p // self.q
        v = np.lib.stride_tricks.sliding_window_view(self.b, 2 * self.m)
        r = np.einsum("ij,ij->i", v[c - self.m + 1 - self.base], self.t[k * self.p % self.q])
        self.k = n
        tirar = max(0, n * self.p // self.q - self.m - self.base)
        self.b, self.base = self.b[tirar:], self.base + tirar
        return r

    def fin(self) -> np.ndarray:
        return self.pasar(np.zeros(self.m + 2, np.float32)) if self.de != self.a else np.zeros(0, np.float32)


# ------------------------------------------------------------ Media Foundation
_FIJO = "-0000-0010-8000-00AA00389B71"
MAYOR, SUBTIPO = "48EBA18E-F8C9-4687-BF11-0A74C9F96A8F", "F7E34C9A-42E8-4714-B74B-CB29D72C35E5"
AUDIO, VIDEO = "73647561" + _FIJO, "73646976" + _FIJO
PCM, AAC, H264, NV12 = "00000001" + _FIJO, "00001610" + _FIJO, "34363248" + _FIJO, "3231564E" + _FIJO
CANALES, FRECUENCIA, POR_SEGUNDO, BLOQUE, BITS = ("37E48BF5-645E-4C5B-89DE-ADA9E29B696A", "5FAEEAE7-0290-4C31-9E8A-C534F68D9DBA", "1AAB75C8-CFEF-451C-AB95-AC034B8E1731",
                                                 "322DE230-9EEB-43BD-AB7A-FF412251541D", "F2DEB57F-40FA-4764-AA33-ED4F2D1FF669")
MEDIDA, CUADROS, PIXEL, ENTRELAZADO, BITRATE, GIRO = ("1652C33D-D6B2-4012-B834-72030849A37D", "C459A2E8-3D2C-4E44-B132-FEE5156C7BB0", "C6376A1E-8D0A-4027-BE45-6D9A0AD39BB6",
                                                     "E2724BB8-E676-4806-B4B2-A8D6EFB44CCD", "20332624-FB0D-4D9E-BD0D-CBF6786C102E", "C380465D-2271-428C-9B83-ECEA3B4A85C1")
PASO, DURACION = "644B4E48-1E02-4516-B0EB-C01CA9D49AC6", "6C990D33-BB8E-477A-8598-0D5D96FCD88A"
PROCESA, TARJETA = "0F81DA2C-B537-4672-A8B2-A681B17307A3", "A634A91C-822B-41B9-A494-4DE4643612B0"
CUALQUIERA, PRIMER_AUDIO, PRIMER_VIDEO, FUENTE = 0xFFFFFFFE, 0xFFFFFFFD, 0xFFFFFFFC, 0xFFFFFFFF
_FINAL, _CAMBIO = 2, 0x20
_P, _U = c_void_p, c_uint32

if sys.platform == "win32":
    from nucleo.mirada import _guid, _pide

    _mf, _rw, _ole = ctypes.windll.mfplat, ctypes.windll.mfreadwrite, ctypes.windll.ole32
    for _f in (_mf.MFStartup, _mf.MFCreateMediaType, _mf.MFCreateAttributes, _mf.MFCreateSample, _mf.MFCreateMemoryBuffer, _rw.MFCreateSourceReaderFromURL, _rw.MFCreateSinkWriterFromURL):
        _f.restype = ctypes.HRESULT
    _rw.MFCreateSourceReaderFromURL.argtypes = [ctypes.c_wchar_p, _P, POINTER(_P)]
    _rw.MFCreateSinkWriterFromURL.argtypes = [ctypes.c_wchar_p, _P, _P, POINTER(_P)]


class _Variante(ctypes.Structure):
    _fields_ = [("tipo", ctypes.c_ushort), ("_1", ctypes.c_ushort), ("_2", ctypes.c_ushort), ("_3", ctypes.c_ushort), ("n", c_int64), ("_4", c_int64)]


class _Cosa:
    """Un objeto de Windows que se suelta solo."""

    def __init__(self, p=None):
        self.p = p if p is not None else _P()

    def pide(self, i: int, *a, t=()):
        return _pide(self.p, i, *a, tipos=t)

    def __del__(self):
        try:
            if self.p:
                _pide(self.p, 2)
        except Exception:  # noqa: BLE001 - al cerrar el programa
            pass

    # atributos
    def entero(self, k: str, si_no: int = 0) -> int:
        v = _U()
        try:
            self.pide(7, byref(_guid(k)), byref(v), t=(_P, _P))
        except OSError:
            return si_no
        return v.value

    def par(self, k: str) -> tuple[int, int]:
        v = c_uint64()
        try:
            self.pide(8, byref(_guid(k)), byref(v), t=(_P, _P))
        except OSError:
            return 0, 0
        return v.value >> 32, v.value & 0xFFFFFFFF

    def es(self, k: str, valor: str) -> bool:
        g = _guid(valor)
        try:
            self.pide(10, byref(_guid(k)), byref(g), t=(_P, _P))
        except OSError:
            return False
        return bytes(g) == bytes(_guid(valor))

    def poner(self, k: str, v) -> "_Cosa":
        if isinstance(v, str):
            self.pide(24, byref(_guid(k)), byref(_guid(v)), t=(_P, _P))
        elif isinstance(v, tuple):
            self.pide(22, byref(_guid(k)), c_uint64(v[0] << 32 | v[1]), t=(_P, c_uint64))
        else:
            self.pide(21, byref(_guid(k)), _U(v & 0xFFFFFFFF), t=(_P, _U))
        return self


_lista = False


def _empezar() -> None:
    global _lista
    if sys.platform != "win32":
        raise NoSePuede("Esto solo funciona en Windows.")
    try:
        _ole.CoInitializeEx(None, 0)
    except OSError:
        pass
    if not _lista:
        try:
            _mf.MFStartup(0x20070, 0)
        except OSError:
            raise NoSePuede("A este Windows le falta el paquete de medios para abrir audio y video.") from None
        _lista = True


def _tipo(**k) -> _Cosa:
    c = _Cosa()
    _mf.MFCreateMediaType(byref(c.p))
    for n, v in k.items():
        c.poner(globals()[n], v)
    return c


class Lector:
    def __init__(self, ruta: str, video: bool = False):
        _empezar()
        self.ruta = ruta
        a = _Cosa()
        _mf.MFCreateAttributes(byref(a.p), 2)
        a.poner(TARJETA, 1)
        if video:
            a.poner(PROCESA, 1)
        self.r = _Cosa()
        try:
            _rw.MFCreateSourceReaderFromURL(ruta, a.p, byref(self.r.p))
        except OSError as e:
            raise NoSePuede("Windows no pudo abrir ese archivo. Puede estar dañado o en un formato que no conoce.") from e
        v = _Variante()
        try:
            self.r.pide(12, _U(FUENTE), byref(_guid(DURACION)), byref(v), t=(_U, _P, _P))
        except OSError:
            pass
        self.ms = v.n // 10000

    def elige(self, cual: int, si: bool = True) -> None:
        self.r.pide(4, _U(cual), int(si), t=(_U, ctypes.c_int))

    def nativo(self, cual: int) -> _Cosa | None:
        c = _Cosa()
        try:
            self.r.pide(5, _U(cual), _U(0), byref(c.p), t=(_U, _U, _P))
        except OSError:
            return None
        return c

    def pide_tipo(self, cual: int, tipo: _Cosa) -> _Cosa:
        self.r.pide(7, _U(cual), None, tipo.p, t=(_U, _P, _P))
        return self.tipo(cual)

    def tipo(self, cual: int) -> _Cosa:
        c = _Cosa()
        self.r.pide(6, _U(cual), byref(c.p), t=(_U, _P))
        return c

    def ir(self, ms: int) -> None:
        v = _Variante(20, 0, 0, 0, ms * 10000, 0)
        self.r.pide(8, byref(_guid("00000000-0000-0000-0000-000000000000")), byref(v), t=(_P, _P))

    def lee(self, cual: int = CUALQUIERA):
        """(pista, banderas, tiempo en 100 ns, muestra o None)"""
        i, f, t, m = _U(), _U(), c_int64(), _Cosa()
        self.r.pide(9, _U(cual), _U(0), byref(i), byref(f), byref(t), byref(m.p), t=(_U, _U, _P, _P, _P, _P))
        return i.value, f.value, t.value, m if m.p else None


def _bytes(muestra: _Cosa) -> np.ndarray:
    b, p, n = _Cosa(), _P(), _U()
    muestra.pide(41, byref(b.p), t=(_P,))
    b.pide(3, byref(p), None, byref(n), t=(_P, _P, _P))
    try:
        return np.ctypeslib.as_array(ctypes.cast(p, POINTER(ctypes.c_ubyte)), (n.value,)).copy()
    finally:
        b.pide(4)


def _muestra(dato: np.ndarray, t: int, dura: int) -> _Cosa:
    b, p, m = _Cosa(), _P(), _Cosa()
    _mf.MFCreateMemoryBuffer(_U(dato.nbytes), byref(b.p))
    b.pide(3, byref(p), None, None, t=(_P, _P, _P))
    ctypes.memmove(p, dato.ctypes.data, dato.nbytes)
    b.pide(4)
    b.pide(6, _U(dato.nbytes), t=(_U,))
    _mf.MFCreateSample(byref(m.p))
    m.pide(42, b.p, t=(_P,))
    m.pide(36, c_int64(t), t=(c_int64,))
    m.pide(38, c_int64(dura), t=(c_int64,))
    return m


class Sonido:
    """El audio de un archivo (también el de un video), en trozos de 16 kHz."""

    def __init__(self, ruta: str):
        self.l = Lector(ruta)
        self.ms = self.l.ms
        if self.l.nativo(PRIMER_AUDIO) is None:
            raise NoSePuede("Ese video no tiene sonido." if self.l.nativo(PRIMER_VIDEO) else "Ese archivo no tiene sonido.")
        self.l.elige(CUALQUIERA, False)
        self.l.elige(PRIMER_AUDIO)
        try:
            t = self.l.pide_tipo(PRIMER_AUDIO, _tipo(MAYOR=AUDIO, SUBTIPO=PCM, BITS=16))
        except OSError as e:
            raise NoSePuede("Windows no conoce el sonido de ese archivo.") from e
        self.canales, self.hz = t.entero(CANALES, 1), t.entero(FRECUENCIA, HZ)

    def trozos(self, desde: int = 0) -> Iterator[np.ndarray]:
        if desde:
            self.l.ir(desde)
        r, junta, n, salta = Remuestreo(self.hz), [], 0, None
        while True:
            _, f, t, m = self.l.lee(PRIMER_AUDIO)
            if f & _CAMBIO:  # hay archivos que dicen una frecuencia y al abrir el primer trozo es otra
                n2 = self.l.tipo(PRIMER_AUDIO)
                if (n2.entero(FRECUENCIA, self.hz), n2.entero(CANALES, 1)) != (self.hz, self.canales):
                    if junta:
                        yield r.pasar(np.concatenate(junta))
                        junta, n = [], 0
                    self.hz, self.canales = n2.entero(FRECUENCIA, self.hz), n2.entero(CANALES, 1)
                    r = Remuestreo(self.hz)
            if m:
                x = _bytes(m).view(np.int16).astype(np.float32).reshape(-1, self.canales).mean(1) / 32768
                if salta is None:  # al brincar cae en el cuadro de antes: lo que sobra se tira
                    salta = max(0, (desde * 10000 - t) * self.hz // 10_000_000) if desde else 0
                x, salta = x[salta:], max(0, salta - len(x))
                junta.append(x)
                n += len(x)
            fin = bool(f & (_FINAL | 1))
            if n >= self.hz or fin and n:
                yield r.pasar(np.concatenate(junta))
                junta, n = [], 0
            if fin:
                yield r.fin()
                return


class Escritor:
    """Un MP4 (H.264 con AAC). `video` = (ancho, alto, cuadros, bits por segundo); `audio` = (Hz, canales) para comprimirlo, o el tipo original para pasarlo igual."""

    def __init__(self, ruta: str, video: tuple | None, audio=None):
        _empezar()
        a = _Cosa()
        _mf.MFCreateAttributes(byref(a.p), 1)
        a.poner(TARJETA, 1)
        self.w = _Cosa()
        _rw.MFCreateSinkWriterFromURL(ruta, None, a.p, byref(self.w.p))
        self.v = self.a = None
        if video:
            an, al, fps, bits = video
            igual = {"MAYOR": VIDEO, "MEDIDA": (an, al), "CUADROS": fps, "PIXEL": (1, 1), "ENTRELAZADO": 2}
            self.v = self._pista(_tipo(SUBTIPO=H264, BITRATE=bits, **igual), _tipo(SUBTIPO=NV12, PASO=an, **igual))
        if isinstance(audio, _Cosa):
            self.a = self._pista(audio, audio)
        elif audio:
            hz, c = audio
            self.a = self._pista(_tipo(MAYOR=AUDIO, SUBTIPO=AAC, FRECUENCIA=hz, CANALES=c, BITS=16, POR_SEGUNDO=20000 if c == 2 else 16000), _tipo(MAYOR=AUDIO, SUBTIPO=PCM, FRECUENCIA=hz, CANALES=c, BITS=16, BLOQUE=2 * c, POR_SEGUNDO=2 * c * hz))
        self.w.pide(5)

    def _pista(self, sale: _Cosa, entra: _Cosa) -> int:
        i = _U()
        self.w.pide(3, sale.p, byref(i), t=(_P, _P))
        self.w.pide(4, i, entra.p, None, t=(_U, _P, _P))
        return i.value

    def pon(self, pista: int, m: _Cosa) -> None:
        self.w.pide(6, _U(pista), m.p, t=(_U, _P))

    def cierra(self) -> None:
        self.w.pide(11)


def _audio_para_copiar(l: Lector):
    """Deja la pista de audio lista: igual si ya es AAC, o en PCM para comprimirla. None si no tiene sonido."""
    na = l.nativo(PRIMER_AUDIO)
    if na is None:
        return None
    l.elige(PRIMER_AUDIO)
    if na.es(SUBTIPO, AAC):
        return na
    hz = na.entero(FRECUENCIA)
    hz, c = hz if hz in (44100, 48000) else 48000, min(2, na.entero(CANALES, 2))
    try:
        l.pide_tipo(PRIMER_AUDIO, _tipo(MAYOR=AUDIO, SUBTIPO=PCM, BITS=16, FRECUENCIA=hz, CANALES=c, BLOQUE=2 * c, POR_SEGUNDO=2 * c * hz))
    except OSError as e:
        raise NoSePuede("Windows no conoce el sonido de ese video.") from e
    return hz, c


def sacar_audio(origen: str, destino: str, avance: Callable[[int], bool] = lambda _: True, desde: int = 0, hasta: int = 0) -> None:
    """El sonido de un video en un .m4a. Casi todos traen AAC, y ese se copia tal cual: suena idéntico. desde, hasta: solo ese trozo, en ms."""
    l = Lector(origen)
    l.elige(CUALQUIERA, False)
    audio = _audio_para_copiar(l)
    if audio is None:
        raise NoSePuede("Ese video no tiene sonido.")
    e, cero = Escritor(destino, None, audio), None
    if desde:
        l.ir(desde)
    while True:
        _, f, cuando, m = l.lee(PRIMER_AUDIO)
        if hasta and m and cuando >= hasta * 10000:
            break
        if m and cuando >= desde * 10000:
            cero = cuando if cero is None else cero
            m.pide(36, c_int64(cuando - cero), t=(c_int64,))
            e.pon(e.a, m)
            if not avance((cuando - cero) // 10000):
                raise NoSePuede("Cancelado.")
        if f & 1:
            raise NoSePuede("Ese video está dañado y Windows no pudo leerlo completo.")
        if f & _FINAL:
            break
    e.cierra()


def girar(y: np.ndarray, uv: np.ndarray, grados: int) -> tuple[np.ndarray, np.ndarray]:
    """Endereza un cuadro grabado con el teléfono de lado. `grados`: cuánto hay que girarlo como las manecillas."""
    k = -(grados // 90) % 4
    return (np.rot90(y, k), np.rot90(uv, k)) if k else (y, uv)


def copiar_con(origen: str, destino: str, dibuja: Callable[[int, np.ndarray, np.ndarray], None], avance: Callable[[int], bool] = lambda _: True, desde: int = 0, hasta: int = 0) -> None:
    """Hace `destino` igual a `origen` con lo que `dibuja(ms, y, uv)` ponga en cada cuadro (y: alto×ancho; uv: la mitad ×2). `avance(ms)` False = cancelar. desde, hasta: solo ese trozo, en ms."""
    l = Lector(origen, True)
    nat = l.nativo(PRIMER_VIDEO)
    if nat is None:
        raise NoSePuede("Ese archivo no tiene video.")
    an, al = nat.par(MEDIDA)
    num, den = nat.par(CUADROS)
    if not num or not den or num / den > 121:
        num, den = 30, 1
    giro = nat.entero(GIRO) % 360
    l.elige(CUALQUIERA, False)
    l.elige(PRIMER_VIDEO)
    try:
        t = l.pide_tipo(PRIMER_VIDEO, _tipo(MAYOR=VIDEO, SUBTIPO=NV12))
    except OSError as e:
        raise NoSePuede("A Windows le falta con qué abrir ese video. Suele pasar con los HEVC (H.265) del teléfono: instala «Extensiones de vídeo HEVC» desde Microsoft Store, o grábalo en H.264.") from e
    ta, th = t.par(MEDIDA)
    if giro in (90, 270) and (ta, th) != (an, al) and ta < th != (an < al):  # Windows ya lo enderezó
        an, al, giro = al, an, 0
    an, al = min(an, ta) & ~1, min(al, th) & ~1
    so, tope = nat.entero(BITRATE), an * al * num / den
    bits = int(min(max(so * 1.3, tope * 0.05, 600_000), max(tope * 0.2, 4_000_000), 40_000_000))
    audio = _audio_para_copiar(l)
    sa, sl = (al, an) if giro in (90, 270) else (an, al)
    e = Escritor(destino, (sa, sl, (num, den), bits), audio)
    abiertas = 1 + (audio is not None)
    pista_v, cero, dura, acabadas = None, desde * 10000 or None, int(10_000_000 * den / num), set()
    if desde:
        l.ir(desde)
    while abiertas:
        i, f, cuando, m = l.lee()
        if f & 1:
            raise NoSePuede("Ese video está dañado y Windows no pudo leerlo completo.")
        if (f & _FINAL or hasta and m is not None and cuando >= hasta * 10000) and i not in acabadas:
            acabadas.add(i)
            abiertas -= 1
        if f & _CAMBIO and i == pista_v:
            ta, th = l.tipo(PRIMER_VIDEO).par(MEDIDA)
        if m is None:
            continue
        if pista_v is None:
            pista_v = next(k for k in range(16) if (n := l.nativo(k)) is not None and n.es(MAYOR, VIDEO))
        if i in acabadas or cuando < desde * 10000:  # Windows empieza un poco antes, en el último cuadro completo
            continue
        if cero is None:
            cero = cuando
        if i != pista_v:
            if cuando >= cero:
                m.pide(36, c_int64(cuando - cero), t=(c_int64,))
                e.pon(e.a, m)
            continue
        x = _bytes(m)
        paso = x.size * 2 // (3 * th)
        y, uv = girar(x[:paso * th].reshape(th, paso)[:al, :an], x[paso * th:paso * th * 3 // 2].reshape(th // 2, paso)[:al // 2, :an].reshape(al // 2, an // 2, 2), giro)
        y, uv = np.ascontiguousarray(y), np.ascontiguousarray(uv)
        ms = max(0, cuando - cero) // 10000
        dibuja(ms, y, uv)
        e.pon(e.v, _muestra(np.concatenate([y.ravel(), uv.ravel()]), max(0, cuando - cero), dura))
        if not avance(ms):
            del e
            os.unlink(destino)
            raise NoSePuede("Cancelado.")
    e.cierra()


# ------------------------------------------------------------ dibujar encima
def preparar_capa(rgba: np.ndarray, x: int, y: int, ancho: int, alto: int) -> tuple:
    """Un dibujo con transparencia, listo para ponerlo muchas veces sobre cuadros NV12."""
    h, w = rgba.shape[:2]
    x0, y0 = max(0, x) & ~1, max(0, y) & ~1
    lienzo = np.zeros(((min(alto, y + h) - y0 + 1) // 2 * 2, (min(ancho, x + w) - x0 + 1) // 2 * 2, 4), np.float32)
    lienzo = lienzo[:alto - y0, :ancho - x0]
    corte = rgba[max(0, -y):, max(0, -x):][:lienzo.shape[0] - max(0, y - y0), :lienzo.shape[1] - max(0, x - x0)]
    lienzo[max(0, y - y0):max(0, y - y0) + corte.shape[0], max(0, x - x0):max(0, x - x0) + corte.shape[1]] = corte
    a = lienzo[..., 3:] / 255
    kr, kb = (0.2126, 0.0722) if max(ancho, alto) > 1000 else (0.299, 0.114)
    r, g, b = (lienzo[..., i] for i in range(3))
    luz = kr * r + (1 - kr - kb) * g + kb * b
    u, v = (b - luz) / (2 * (1 - kb)), (r - luz) / (2 * (1 - kr))
    mitad = lambda m: m.reshape(m.shape[0] // 2, 2, m.shape[1] // 2, 2, -1).mean((1, 3))
    a2 = mitad(a)
    uv = mitad(np.stack([u, v], -1) * a) * (224 / 255) + 128 * a2
    return y0, x0, ((16 + luz * (219 / 255)) * a[..., 0]).astype(np.float32), 1 - a[..., 0], uv, 1 - a2


def poner_capa(c: tuple, y: np.ndarray, uv: np.ndarray) -> None:
    y0, x0, py, qy, puv, quv = c
    z = y[y0:y0 + py.shape[0], x0:x0 + py.shape[1]]
    z[:] = z * qy + py + 0.5
    z = uv[y0 // 2:y0 // 2 + puv.shape[0], x0 // 2:x0 // 2 + puv.shape[1]]
    z[:] = z * quv + puv + 0.5
