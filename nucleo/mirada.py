"""Lo que hay en la ventana que la persona está usando: qué programa es, qué texto seleccionó y qué dice.

Usa la accesibilidad de Windows (UI Automation), la misma que leen los lectores de pantalla. Solo mira cuando la persona
llama a Bark, vive en la memoria mientras su ventana está abierta y nunca se guarda. Los campos de contraseña no se leen.
"""

from __future__ import annotations

import ctypes
import os
import re
import sys
import threading
import time
import unicodedata
from dataclasses import dataclass, field

ES_WINDOWS = sys.platform == "win32"

# ------------------------------------------------------------ lo útil dentro de un texto
_ENLACE = re.compile(r"\b(?:https?://[^\s<>«»\"]+|www\.[a-z0-9-]+(?:\.[a-z0-9-]+)+(?:/[^\s<>«»\"]*)?|[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:com|mx|org|net|edu|gob|io|app|dev|tv|ly|me|gl|be)(?:/[^\s<>«»\"]*)?)(?![\w@])", re.I)
_CORREO = re.compile(r"\b[a-z0-9._%+-]+@[a-z0-9-]+(?:\.[a-z0-9-]+)+\b", re.I)
_TELEFONO = re.compile(r"(?<![\d/.,$-])(?:\+?52[ -]?)?(?:1[ -]?)?(?:\(\d{2,3}\)|\d{2,3})[ .-]?\d{3,4}[ .-]?\d{2}[ .-]?\d{2}(?![\d/,-])")
_CODIGO = re.compile(r"(?:c[oó]digo|clave|pin|token|verificaci[oó]n|otp|code)\D{0,60}?\b(\d{3}[ -]?\d{3}|\d{4,8})\b|\b(\d{3}[ -]?\d{3}|\d{4,8})\b\D{0,40}?(?:es tu|is your|es el)", re.I)


def _unicos(l) -> list[str]:
    return list(dict.fromkeys(l))


def hallazgos(t: str) -> dict:
    """{codigo, enlaces, correos, telefonos} de un texto."""
    correos = [m.span() for m in _CORREO.finditer(t)]
    enlaces = [m[0].rstrip(".,);:!?…") for m in _ENLACE.finditer(t) if not any(a <= m.start() < b for a, b in correos)]
    vistos, telefonos = set(), []
    for m in _TELEFONO.finditer(t):
        n = re.sub(r"\D", "", m[0])
        if 10 <= len(n) <= 13 and n[-10:] not in vistos:
            vistos.add(n[-10:])
            telefonos.append(m[0].strip())
    c = _CODIGO.search(t)
    return {"codigo": re.sub(r"\D", "", c[1] or c[2]) if c else "", "enlaces": _unicos(e if "://" in e else "https://" + e for e in enlaces)[:12],
            "correos": _unicos(m[0] for m in _CORREO.finditer(t))[:12], "telefonos": telefonos[:12]}


@dataclass
class Mirada:
    hwnd: int = 0
    titulo: str = ""
    programa: str = ""
    seleccion: str = ""
    texto: str = ""
    editable: bool = False
    clave: bool = False
    pagina: str = ""
    cuadro: str = ""  # lo que hay en el cuadro de texto donde estaba escribiendo
    cuando: float = field(default_factory=time.monotonic)

    @property
    def nombre(self) -> str:
        """«Documento - Word» → Word. Lo que la persona reconoce."""
        n = {"msedge": "Edge", "chrome": "Chrome", "brave": "Brave", "firefox": "Firefox", "winword": "Word", "excel": "Excel", "powerpnt": "PowerPoint", "whatsapp": "WhatsApp", "whatsapp.root": "WhatsApp",
             "code": "Visual Studio Code", "notepad": "Bloc de notas", "explorer": "el Explorador", "discord": "Discord", "spotify": "Spotify", "acrobat": "Acrobat", "telegram": "Telegram", "olk": "Outlook", "outlook": "Outlook"}
        p = self.programa.lower().removesuffix(".exe")
        return n.get(p) or (re.split(r" [-–—|] ", self.titulo)[-1].strip()[:40] if self.titulo else p.capitalize())


# ------------------------------------------------------------ Windows
if ES_WINDOWS:
    from ctypes import wintypes as W
    _u, _k, _o, _a = ctypes.WinDLL("user32", use_last_error=True), ctypes.WinDLL("kernel32", use_last_error=True), ctypes.OleDLL("ole32"), ctypes.WinDLL("oleaut32")
    _P = ctypes.c_void_p
    for f, res, args in ((_u.GetForegroundWindow, W.HWND, []), (_u.GetWindowTextW, ctypes.c_int, [W.HWND, W.LPWSTR, ctypes.c_int]), (_u.GetWindowThreadProcessId, W.DWORD, [W.HWND, _P]),
                         (_u.SetForegroundWindow, W.BOOL, [W.HWND]), (_u.ShowWindow, W.BOOL, [W.HWND, ctypes.c_int]), (_u.IsWindow, W.BOOL, [W.HWND]), (_u.IsIconic, W.BOOL, [W.HWND]), (_u.IsWindowVisible, W.BOOL, [W.HWND]),
                         (_u.SetWindowPos, W.BOOL, [W.HWND, W.HWND, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_int, W.UINT]), (_u.GetWindowRect, W.BOOL, [W.HWND, _P]), (_u.PostMessageW, W.BOOL, [W.HWND, W.UINT, W.WPARAM, W.LPARAM]),
                         (_u.OpenClipboard, W.BOOL, [W.HWND]), (_u.CloseClipboard, W.BOOL, []), (_u.EmptyClipboard, W.BOOL, []), (_u.GetClipboardData, W.HANDLE, [W.UINT]), (_u.SetClipboardData, W.HANDLE, [W.UINT, W.HANDLE]),
                         (_u.IsClipboardFormatAvailable, W.BOOL, [W.UINT]), (_u.CountClipboardFormats, ctypes.c_int, []), (_u.GetClipboardSequenceNumber, W.DWORD, []), (_u.AttachThreadInput, W.BOOL, [W.DWORD, W.DWORD, W.BOOL]),
                         (_k.GlobalAlloc, W.HGLOBAL, [W.UINT, ctypes.c_size_t]), (_k.GlobalLock, _P, [W.HGLOBAL]), (_k.GlobalUnlock, W.BOOL, [W.HGLOBAL]), (_k.GetCurrentThreadId, W.DWORD, []),
                         (_k.OpenProcess, W.HANDLE, [W.DWORD, W.BOOL, W.DWORD]), (_k.CloseHandle, W.BOOL, [W.HANDLE]), (_k.QueryFullProcessImageNameW, W.BOOL, [W.HANDLE, W.DWORD, W.LPWSTR, _P]), (_a.SysFreeString, None, [_P])):
        f.restype, f.argtypes = res, args

    class _GUID(ctypes.Structure):
        _fields_ = [("a", W.DWORD), ("b", W.WORD), ("c", W.WORD), ("d", ctypes.c_ubyte * 8)]

    def _guid(t: str) -> _GUID:
        g = _GUID()
        ctypes.OleDLL("ole32").CLSIDFromString(ctypes.c_wchar_p("{" + t + "}"), ctypes.byref(g))
        return g

    class _VARIANT(ctypes.Structure):
        _fields_ = [("vt", W.WORD), ("r1", W.WORD), ("r2", W.WORD), ("r3", W.WORD), ("valor", ctypes.c_longlong), ("mas", ctypes.c_longlong)]

    def _pide(obj, lugar: int, *args, tipos=()):
        """Llama al método número [lugar] de un objeto COM. Lanza OSError si falla."""
        tabla = ctypes.cast(ctypes.cast(obj, ctypes.POINTER(_P))[0], ctypes.POINTER(_P))
        r = ctypes.WINFUNCTYPE(ctypes.c_long, _P, *tipos)(tabla[lugar])(obj, *args)
        if r < 0:
            raise OSError(r, f"UIA {lugar}")
        return r

    def _objeto(obj, lugar: int, *args, tipos=()):
        r = _P()
        _pide(obj, lugar, *args, ctypes.byref(r), tipos=(*tipos, _P))
        return r if r.value else None

    def _suelta(*l) -> None:
        for o in l:
            if o:
                ctypes.WINFUNCTYPE(W.ULONG, _P)(ctypes.cast(ctypes.cast(o, ctypes.POINTER(_P))[0], ctypes.POINTER(_P))[2])(o)

    def _entero(obj, lugar: int) -> int:
        n = ctypes.c_int()
        _pide(obj, lugar, ctypes.byref(n), tipos=(_P,))
        return n.value

    def _cadena(obj, lugar: int, *args, tipos=()) -> str:
        b = _objeto(obj, lugar, *args, tipos=tipos)
        if not b:
            return ""
        t = ctypes.wstring_at(b)
        _a.SysFreeString(b)
        return t

    _TEXTO, _VALOR, _PULSAR = 10014, 10002, 10000
    NAVEGADORES = ("msedge.exe", "chrome.exe", "brave.exe", "firefox.exe", "opera.exe", "vivaldi.exe")

    def _de_tipo(u, raiz, tipo: int, cuantos: int):
        """Los elementos de una clase de control (50000 botón, 50004 cuadro de texto, 50005 enlace…), uno por uno."""
        cond = _objeto(u, 23, 30003, _VARIANT(vt=3, valor=tipo), tipos=(ctypes.c_int, _VARIANT))
        lista = _objeto(raiz, 6, 4, cond, tipos=(ctypes.c_int, _P))
        for i in range(min(_entero(lista, 3) if lista else 0, cuantos)):
            e = _objeto(lista, 4, i, tipos=(ctypes.c_int,))
            if e:
                yield e
        _suelta(lista, cond)

    def _direccion(u, raiz) -> str:
        """La página que se está viendo: lo que dice la barra de direcciones."""
        for e in _de_tipo(u, raiz, 50004, 3):
            try:
                v = _patron(e, _VALOR)
                x = _cadena(v, 4).strip() if v else ""
                _suelta(v)
            except OSError:
                x = ""
            _suelta(e)
            if re.fullmatch(r"(?:https?://)?[\w-]+(?:\.[\w-]+)+(?::\d+)?(?:[/?#]\S*)?", x):
                return x if "://" in x else "https://" + x
        return ""

    def _del_rango(lista, tope: int) -> str:
        partes = []
        for i in range(min(_entero(lista, 3), 60)):
            r = _objeto(lista, 4, i, tipos=(ctypes.c_int,))
            if r:
                partes.append(_cadena(r, 12, tope, tipos=(ctypes.c_int,)))
                _suelta(r)
        return "\n".join(x for x in partes if x)

    def _patron(e, cual: int):
        try:
            return _objeto(e, 16, cual, tipos=(ctypes.c_int,))
        except OSError:
            return None

    def _uia():
        try:
            _o.CoInitializeEx(None, 0)
        except OSError:
            pass  # este hilo ya lo tenía
        r = _P()
        _o.CoCreateInstance(ctypes.byref(_guid("ff48dba4-60ef-4201-aa87-54103eef594e")), None, 1, ctypes.byref(_guid("30cbe57d-d9d0-452a-ab13-7ac5ac4825ee")), ctypes.byref(r))
        return r

    def _seleccion(m: Mirada) -> None:
        u = _uia()
        e = _objeto(u, 8)
        if e:
            m.clave = bool(_entero(e, 35))
            if not m.clave:
                p = _patron(e, _TEXTO)
                if p:
                    l = _objeto(p, 5)
                    if l:
                        m.seleccion = _del_rango(l, 20000).replace("\r\n", "\n").replace("\r", "\n").strip("\n")
                        _suelta(l)
                    _suelta(p)
                v = _patron(e, _VALOR)
                if v:
                    m.editable = not _entero(v, 5)
                    _suelta(v)
                tipo = _entero(e, 21)
                m.editable = m.editable or tipo == 50004 or tipo == 50030 and m.programa.lower() in ("winword.exe", "notepad.exe", "wordpad.exe")
            _suelta(e)
        _suelta(u)

    def _manda(h: int, que: int, a: int = 0, b=0) -> int:
        """SendMessage que no se queda esperando a un programa trabado."""
        r = ctypes.c_size_t()
        _u.SendMessageTimeoutW(W.HWND(h), que, ctypes.c_size_t(a), b, 2, 400, ctypes.byref(r))
        return r.value

    def _clasico(m: Mirada) -> None:
        """Los cuadros de texto de siempre (Edit y RichEdit) no siempre cuentan su selección: se les pregunta directo."""
        class _GUI(ctypes.Structure):
            _fields_ = [("n", W.DWORD), ("f", W.DWORD), ("activa", W.HWND), ("foco", W.HWND), ("captura", W.HWND), ("menu", W.HWND), ("mueve", W.HWND), ("cursor", W.HWND), ("r", W.RECT)]
        d = _GUI(n=ctypes.sizeof(_GUI))
        _u.GetGUIThreadInfo(_u.GetWindowThreadProcessId(m.hwnd, None), ctypes.byref(d))
        n = ctypes.create_unicode_buffer(80)
        _u.GetClassNameW(W.HWND(d.foco), n, 80)
        clase = n.value.lower()
        if not d.foco or "edit" not in clase:
            return
        estilo = _u.GetWindowLongW(W.HWND(d.foco), -16)
        if "rich" not in clase and estilo & 0x20:  # ES_PASSWORD
            m.clave = True
            return
        m.editable = not estilo & 0x800  # ES_READONLY
        largo = min(_manda(d.foco, 0x0E), 400000)
        b = ctypes.create_unicode_buffer(largo + 2)
        _manda(d.foco, 0x0D, largo + 1, b)
        t = b.value.replace("\r\n", "\n") if "rich" in clase else b.value
        x = _manda(d.foco, 0xB0)  # EM_GETSEL: dónde empieza y dónde acaba
        i, j = x & 0xFFFF, x >> 16 & 0xFFFF
        if i < j and not m.seleccion:
            m.seleccion = t[i:j].replace("\r\n", "\n").replace("\r", "\n").strip("\n")
        m.cuadro = t

    def _todo(m: Mirada) -> None:
        """El texto a la vista. Primero el de documentos y cuadros de texto; si no hay, los letreros de la ventana."""
        u = _uia()
        raiz = _objeto(u, 6, m.hwnd, tipos=(W.HWND,))
        if not raiz:
            return _suelta(u)
        if m.programa.lower() in NAVEGADORES:
            m.pagina = _direccion(u, raiz)
        mejor = ""
        si = _VARIANT(vt=11, valor=0xFFFF)
        cond = _objeto(u, 23, 30040, si, tipos=(ctypes.c_int, _VARIANT))
        lista = _objeto(raiz, 6, 4, cond, tipos=(ctypes.c_int, _P))
        for i in range(min(_entero(lista, 3) if lista else 0, 14)):
            e = _objeto(lista, 4, i, tipos=(ctypes.c_int,))
            try:
                if e and not _entero(e, 35) and (p := _patron(e, _TEXTO)):
                    r = _objeto(p, 6)
                    t = _del_rango(r, 20000) if r else ""
                    if len(t) < 40 and (d := _objeto(p, 7)):
                        t = max(t, _cadena(d, 12, 20000, tipos=(ctypes.c_int,)), key=len)
                        _suelta(d)
                    mejor = max(mejor, t, key=len)
                    _suelta(r, p)
            except OSError:
                pass
            _suelta(e)
        _suelta(lista, cond)
        if len(mejor) < 60:
            cond = _objeto(u, 19)
            lista = _objeto(raiz, 6, 4, cond, tipos=(ctypes.c_int, _P))
            letreros = []
            for i in range(min(_entero(lista, 3) if lista else 0, 700)):
                e = _objeto(lista, 4, i, tipos=(ctypes.c_int,))
                try:
                    if e and not _entero(e, 35):
                        letreros.append(_cadena(e, 23).strip())
                except OSError:
                    pass
                _suelta(e)
            _suelta(lista, cond)
            mejor = max(mejor, "\n".join(x for x in _unicos(letreros) if re.search(r"\w", x) and x != m.titulo), key=len)
        _suelta(raiz, u)
        m.texto = limpio(mejor)

    def _sin_acentos(t: str) -> str:
        return "".join(c for c in unicodedata.normalize("NFD", t.lower()) if not unicodedata.combining(c)).strip()

    def _boton(m: Mirada, que: str, pulsa: bool, r: list) -> None:
        """Busca un botón, enlace, pestaña o menú por su nombre. Con [pulsa] lo oprime."""
        u = _uia()
        raiz = _objeto(u, 6, m.hwnd, tipos=(W.HWND,))
        pedido, mejor, puntos, nombre = _sin_acentos(que), None, 0, ""
        for tipo in (50000, 50005, 50011, 50019, 50002, 50013, 50007):
            for e in _de_tipo(u, raiz, tipo, 250):
                try:
                    n = _cadena(e, 23).strip()
                except OSError:
                    n = ""
                x = _sin_acentos(n)
                p = 0 if not x else 3 if x == pedido else 2 if x.startswith(pedido) else 1 if len(pedido) > 3 and pedido in x and len(x) < 80 else 0
                if p > puntos and _entero(e, 28):  # encendido
                    _suelta(mejor)
                    mejor, puntos, nombre = e, p, n
                else:
                    _suelta(e)
            if puntos == 3:
                break
        if mejor:
            r.append(nombre)
            if pulsa and (p := _patron(mejor, _PULSAR)):
                _pide(p, 3)
                _suelta(p)
                r.append("ya")
            elif pulsa:  # casillas, opciones y pestañas: se seleccionan
                _pide(mejor, 3)
                _teclas(0x20)
                r.append("ya")
        _suelta(mejor, raiz, u)

    def programa_de(hwnd: int) -> str:
        pid = W.DWORD()
        _u.GetWindowThreadProcessId(hwnd, ctypes.byref(pid))
        h = _k.OpenProcess(0x1000, False, pid.value)
        if not h:
            return ""
        b, n = ctypes.create_unicode_buffer(1024), W.DWORD(1024)
        bien = _k.QueryFullProcessImageNameW(h, 0, b, ctypes.byref(n))
        _k.CloseHandle(h)
        return os.path.basename(b.value) if bien else ""

    def titulo_de(hwnd: int) -> str:
        b = ctypes.create_unicode_buffer(400)
        _u.GetWindowTextW(hwnd, b, 400)
        return b.value

    def al_frente(hwnd: int) -> bool:
        """Windows solo deja pasar al frente al programa que la persona está usando: se le pide prestado el turno."""
        if not _u.IsWindow(hwnd):
            return False
        if _u.IsIconic(hwnd):
            _u.ShowWindow(hwnd, 9)
        if _u.SetForegroundWindow(hwnd) and _u.GetForegroundWindow() == hwnd:
            return True
        _u.mouse_event(1, 0, 0, 0, 0)  # un movimiento de cero: Windows deja cambiar de ventana a quien mandó lo último
        otro, yo = _u.GetWindowThreadProcessId(_u.GetForegroundWindow(), None), _k.GetCurrentThreadId()
        _u.AttachThreadInput(yo, otro, True)
        _u.SetForegroundWindow(hwnd)
        _u.AttachThreadInput(yo, otro, False)
        for _ in range(20):
            if _u.GetForegroundWindow() == hwnd:
                return True
            time.sleep(0.02)
        return False

    def _portapapeles() -> str | None:
        """El texto copiado, o None si hay otra cosa (una imagen, archivos)."""
        for _ in range(10):
            if _u.OpenClipboard(None):
                break
            time.sleep(0.02)
        else:
            return None
        try:
            if not _u.IsClipboardFormatAvailable(13):
                return "" if _u.CountClipboardFormats() == 0 else None
            h = _u.GetClipboardData(13)
            p = _k.GlobalLock(h) if h else None
            t = ctypes.wstring_at(p) if p else None
            if p:
                _k.GlobalUnlock(h)
            return t
        finally:
            _u.CloseClipboard()

    def copiar(texto: str) -> bool:
        datos = texto.replace("\r\n", "\n").replace("\n", "\r\n").encode("utf-16-le") + b"\0\0"
        for _ in range(15):
            if _u.OpenClipboard(None):
                break
            time.sleep(0.02)
        else:
            return False
        try:
            _u.EmptyClipboard()
            h = _k.GlobalAlloc(2, len(datos))
            p = _k.GlobalLock(h)
            ctypes.memmove(p, datos, len(datos))
            _k.GlobalUnlock(h)
            return bool(_u.SetClipboardData(13, h))
        finally:
            _u.CloseClipboard()

    def _teclas(*vk: int) -> None:
        for k in vk:
            _u.keybd_event(k, 0, 0, 0)
        for k in reversed(vk):
            _u.keybd_event(k, 0, 2, 0)

    def ventana_actual() -> int:
        return int(_u.GetForegroundWindow() or 0)

    def buscar_ventana(titulo: str, exacto: bool = False) -> int:
        r: list[int] = []

        @ctypes.WINFUNCTYPE(W.BOOL, W.HWND, W.LPARAM)
        def ve(h, _):
            t = titulo_de(h)
            if (t == titulo if exacto else t.startswith(titulo)) and programa_de(h).lower() in ("msedge.exe", "chrome.exe", "brave.exe"):
                r.append(int(h))
            return not r

        _u.EnumWindows(ve, 0)
        return r[0] if r else 0

    def ventana_de_trabajo() -> int:
        """La ventana de la persona: la de adelante o, si esa es de Bark, la que está justo detrás."""
        h, visto = ventana_actual(), 0
        while h and visto < 60:
            n = ctypes.create_unicode_buffer(80)
            _u.GetClassNameW(h, n, 80)
            t = titulo_de(h)
            tapada = ctypes.c_int()
            try:
                ctypes.windll.dwmapi.DwmGetWindowAttribute(W.HWND(h), 14, ctypes.byref(tapada), 4)
            except (OSError, AttributeError):
                pass
            if t and _u.IsWindowVisible(h) and not _u.IsIconic(h) and not tapada.value and not t.startswith("Bark") and not (_u.GetWindowLongW(h, -20) & 0x80) \
                    and n.value not in ("Progman", "WorkerW", "Shell_TrayWnd", "Shell_SecondaryTrayWnd", "Windows.UI.Core.CoreWindow", "TkTopLevel"):
                return int(h)
            h, visto = _u.GetWindow(h, 2), visto + 1
        return 0

    class _nitido:
        """Medidas reales de la pantalla, aunque Windows tenga el texto al 125 % o 150 %."""
        def __enter__(self):
            try:
                _u.SetThreadDpiAwarenessContext.restype, _u.SetThreadDpiAwarenessContext.argtypes = _P, [_P]
                self.antes = _u.SetThreadDpiAwarenessContext(_P(-4))
            except AttributeError:
                self.antes = None

        def __exit__(self, *_):
            if self.antes:
                _u.SetThreadDpiAwarenessContext(_P(self.antes))

    def poner_encima(hwnd: int, junto: int, ancho: int, alto: int) -> None:
        """Abajo a la derecha de la pantalla donde está [junto], sobre todas las demás ventanas."""
        class _MONITOR(ctypes.Structure):
            _fields_ = [("n", W.DWORD), ("todo", W.RECT), ("libre", W.RECT), ("f", W.DWORD)]
        with _nitido():
            _u.MonitorFromWindow.restype = _P
            d = _MONITOR(n=ctypes.sizeof(_MONITOR))
            _u.GetMonitorInfoW(_P(_u.MonitorFromWindow(W.HWND(junto or hwnd), 2)), ctypes.byref(d))
            try:
                escala = _u.GetDpiForWindow(W.HWND(junto or hwnd)) / 96 or 1
            except AttributeError:
                escala = 1
            w, h = min(int(ancho * escala), d.libre.right - d.libre.left), min(int(alto * escala), d.libre.bottom - d.libre.top)
            _u.ShowWindow(hwnd, 9 if _u.IsIconic(hwnd) else 5)
            _u.SetWindowPos(hwnd, W.HWND(-1), d.libre.right - w - int(14 * escala), d.libre.bottom - h - int(12 * escala), w, h, 0x40)
        al_frente(hwnd)

    def presentar(hwnd: int) -> dict | None:
        """La hoja tapa la pantalla completa: la barra de título queda recortada y la de tareas, abajo. Regresa cómo estaba."""
        class _MONITOR(ctypes.Structure):
            _fields_ = [("n", W.DWORD), ("todo", W.RECT), ("libre", W.RECT), ("f", W.DWORD)]
        with _nitido():
            _u.MonitorFromWindow.restype = _P
            grande, q = bool(_u.IsZoomed(hwnd)), W.RECT()
            if grande:  # maximizada no se deja mover
                _u.ShowWindow(hwnd, 9)
                time.sleep(0.25)
            _u.GetWindowRect(hwnd, ctypes.byref(q))
            antes = {"grande": grande, "rect": (q.left, q.top, q.right - q.left, q.bottom - q.top)}
            d = _MONITOR(n=ctypes.sizeof(_MONITOR))
            _u.GetMonitorInfoW(_P(_u.MonitorFromWindow(W.HWND(hwnd), 2)), ctypes.byref(d))
            m, bien = d.todo, False
            for _ in range(4):  # al cambiar de tamaño puede cambiar el grueso de los bordes: se ajusta hasta que cuadra
                _u.GetWindowRect(hwnd, ctypes.byref(q))
                h = _contenido(hwnd)
                if not h:
                    break
                c = W.RECT()
                _u.GetWindowRect(h, ctypes.byref(c))
                if (c.left, c.top, c.right, c.bottom) == (m.left, m.top, m.right, m.bottom):
                    bien = True
                    break
                x, y = m.left - (c.left - q.left), m.top - (c.top - q.top)
                w, a = (m.right - m.left) + (q.right - q.left) - (c.right - c.left), (m.bottom - m.top) + (q.bottom - q.top) - (c.bottom - c.top)
                _u.SetWindowPos(hwnd, W.HWND(-1), x, y, w, a, 0x0460)
                time.sleep(0.15)
            if not bien:
                volver(hwnd, antes)
                return None
            _u.GetWindowRect(hwnd, ctypes.byref(q))
            _g = ctypes.windll.gdi32
            _g.CreateRectRgn.restype = _P
            _u.SetWindowRgn.argtypes = [W.HWND, _P, W.BOOL]
            _u.SetWindowRgn(hwnd, _g.CreateRectRgn(m.left - q.left, m.top - q.top, m.right - q.left, m.bottom - q.top), True)
        al_frente(hwnd)
        sobre_todo(hwnd, True)
        return antes

    def volver(hwnd: int, antes: dict) -> None:
        with _nitido():
            _u.SetWindowRgn.argtypes = [W.HWND, _P, W.BOOL]
            _u.SetWindowRgn(hwnd, None, True)
            _u.SetWindowPos(hwnd, W.HWND(-2), *antes["rect"], 0x0460)
            if antes["grande"]:
                _u.ShowWindow(hwnd, 3)

    def sobre_todo(hwnd: int, si: bool) -> None:
        """La deja arriba de las demás, también de las que siempre van arriba, sin moverla."""
        _u.SetWindowPos(hwnd, W.HWND(-1 if si else -2), 0, 0, 0, 0, 0x13)

    def _contenido(hwnd: int) -> int:
        """La parte de la ventana de Edge donde se dibuja la página, sin su barra de título."""
        r: list[tuple[int, int]] = []

        @ctypes.WINFUNCTYPE(W.BOOL, W.HWND, W.LPARAM)
        def ve(h, _):
            n = ctypes.create_unicode_buffer(60)
            _u.GetClassNameW(h, n, 60)
            if n.value == "Chrome_RenderWidgetHostHWND" and _u.IsWindowVisible(h):
                q = W.RECT()
                _u.GetWindowRect(h, ctypes.byref(q))
                r.append(((q.right - q.left) * (q.bottom - q.top), int(h)))
            return True

        _u.EnumChildWindows(hwnd, ve, 0)
        return max(r)[1] if r else 0

    def esconder(hwnd: int) -> None:
        _u.ShowWindow(hwnd, 0)

    def existe(hwnd: int) -> bool:
        return bool(hwnd and _u.IsWindow(hwnd))

    def ceder_turno() -> None:
        _u.AllowSetForegroundWindow(-1)

    def rectangulo(hwnd: int) -> tuple[int, int, int, int]:
        q = W.RECT()
        _u.GetWindowRect(hwnd, ctypes.byref(q))
        return q.left, q.top, q.right, q.bottom
else:  # para poder probar lo demás en otros sistemas
    def ventana_actual() -> int: return 0
    def ventana_de_trabajo() -> int: return 0
    def al_frente(hwnd: int) -> bool: return False
    def buscar_ventana(titulo: str, exacto: bool = False) -> int: return 0
    def poner_encima(hwnd: int, junto: int, ancho: int, alto: int) -> None: pass
    def esconder(hwnd: int) -> None: pass
    def presentar(hwnd: int) -> dict | None: return None
    def volver(hwnd: int, antes: dict) -> None: pass
    def sobre_todo(hwnd: int, si: bool) -> None: pass
    def existe(hwnd: int) -> bool: return False
    def ceder_turno() -> None: pass
    def copiar(texto: str) -> bool: return False


def limpio(t: str) -> str:
    """Renglones sin adornos ni repetidos seguidos. \ufffc es el hueco que deja una imagen."""
    r: list[str] = []
    for x in re.split(r"[\r\n\v\f]+", t):
        x = re.sub(r"[\s\u200b\u200e\u200f\ufffc\ue000-\uf8ff]+", " ", x).strip()
        if x and re.search(r"\w", x) and (not r or r[-1] != x):
            r.append(x)
    return "\n".join(r)


def _con_tiempo(f, *a, tope: float) -> None:
    """Hay programas que tardan mucho en contestar: se espera poco y se sigue con lo que haya."""
    def corre():
        try:
            f(*a)
        except Exception as error:  # noqa: BLE001 - cada programa contesta a su manera
            print(f"[MIRADA] {f.__name__}: {error}")
    h = threading.Thread(target=corre, daemon=True)
    h.start()
    h.join(tope)


def mirar(hwnd: int = 0, tope: float = 0.9) -> Mirada:
    """Qué ventana es y qué está seleccionado. Rápido: se llama antes de que la ventana de Bark salga encima."""
    if not ES_WINDOWS:
        return Mirada()
    hwnd = hwnd or ventana_actual()
    m = Mirada(hwnd, titulo_de(hwnd), programa_de(hwnd))
    _con_tiempo(_seleccion, m, tope=tope)
    if not m.clave:  # ahora, porque al salir Bark ese programa ya no dice en qué cuadro estaba
        _con_tiempo(_clasico, m, tope=0.6)
    return m


def leer(m: Mirada, tope: float = 3.5) -> str:
    """Todo el texto a la vista en esa ventana. Se pide solo cuando hace falta."""
    if ES_WINDOWS and m.hwnd and not m.texto and not m.clave:
        _con_tiempo(_todo, m, tope=tope)
        if len(m.texto) < 60:
            m.texto = max(m.texto, limpio(m.cuadro), key=len)
    return m.texto


def pegar(m: Mirada, texto: str) -> bool:
    """Pone [texto] donde estaba la selección y deja el portapapeles como estaba, si tenía texto."""
    if not ES_WINDOWS or not m.hwnd:
        return False
    antes = _portapapeles()
    if not copiar(texto) or not al_frente(m.hwnd):
        return False
    time.sleep(0.12)
    if ventana_actual() != m.hwnd:
        return False
    numero = _u.GetClipboardSequenceNumber()
    _teclas(0x11, 0x56)
    if antes:
        def regresa():
            time.sleep(1.5)
            if _u.GetClipboardSequenceNumber() == numero:  # si copió otra cosa mientras tanto, se respeta
                copiar(antes)
        threading.Thread(target=regresa, daemon=True).start()
    return True


def seleccion_copiando(m: Mirada) -> str:
    """Para los programas que no dicen qué hay seleccionado: Ctrl+C y se regresa lo que había. Nunca pisa una imagen o archivos copiados."""
    if not ES_WINDOWS or m.clave:
        return ""
    antes = _portapapeles()
    if antes is None or not al_frente(m.hwnd):
        return ""
    numero = _u.GetClipboardSequenceNumber()
    _teclas(0x11, 0x43)
    for _ in range(25):
        time.sleep(0.02)
        if _u.GetClipboardSequenceNumber() != numero:
            break
    else:
        return ""
    time.sleep(0.05)
    t = _portapapeles() or ""
    copiar(antes) if antes else None
    return t.replace("\r\n", "\n").strip("\n")


def boton(m: Mirada, que: str, pulsa: bool = False) -> str:
    """El nombre completo del botón que más se parece, o "" si no hay. Con [pulsa] además lo oprime."""
    r: list[str] = []
    if ES_WINDOWS and m.hwnd and que.strip():
        if pulsa:
            al_frente(m.hwnd)
        _con_tiempo(_boton, m, que, pulsa, r, tope=5)
    return "" if not r or pulsa and len(r) < 2 else r[0]


def deslizar(m: Mirada, abajo: bool) -> bool:
    if not ES_WINDOWS or not al_frente(m.hwnd):
        return False
    _teclas(0x22 if abajo else 0x21)
    return True


def foto(m: Mirada):
    """La imagen de esa ventana, para leer un código o letras dentro de una imagen."""
    if not ES_WINDOWS:
        return None
    from PIL import ImageGrab
    with _nitido():
        x1, y1, x2, y2 = rectangulo(m.hwnd) if m.hwnd else (0, 0, 0, 0)
        ox, oy = _u.GetSystemMetrics(76), _u.GetSystemMetrics(77)
        todo = ImageGrab.grab(all_screens=True)
    if x2 - x1 < 60 or y2 - y1 < 60:
        return todo
    return todo.crop((max(0, x1 - ox), max(0, y1 - oy), min(todo.width, x2 - ox), min(todo.height, y2 - oy)))


# ------------------------------------------------------------ la tecla
ATAJO = "Ctrl + Alt + B"


def atajo(alTocar) -> None:
    """Ctrl+Alt+B desde cualquier programa mientras este proceso viva. Si otro Bark ya la tiene, espera su turno."""
    if not ES_WINDOWS:
        return

    def vive():
        while not _u.RegisterHotKey(None, 1, 0x4003, 0x42):  # Ctrl+Alt, sin repetir
            time.sleep(4)
        msj = W.MSG()
        while _u.GetMessageW(ctypes.byref(msj), None, 0, 0) > 0:
            if msj.message == 0x312:
                ceder_turno()  # la tecla le da el turno a este proceso: se le pasa al que pone la ventana
                threading.Thread(target=alTocar, daemon=True).start()

    threading.Thread(target=vive, name="bark-atajo", daemon=True).start()
