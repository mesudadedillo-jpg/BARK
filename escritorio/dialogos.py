"""Los cuadros de abrir y guardar de Windows, el portapapeles y el Explorador. Sin bibliotecas de más: solo ctypes."""

from __future__ import annotations

import ctypes
import os
import subprocess
import sys
import threading
from pathlib import Path

WINDOWS = sys.platform == "win32"
SIN_VENTANA = getattr(subprocess, "CREATE_NO_WINDOW", 0)
#: En las pruebas se ponen aquí las respuestas que daría la persona.
RESPUESTAS_DE_PRUEBA: list = []

GRUPOS = [
    ("Todos los archivos", "*.*"),
    ("Documentos", "*.docx;*.docm;*.dotx;*.doc;*.pdf;*.rtf;*.odt;*.txt;*.md"),
    ("Hojas de cálculo", "*.xlsx;*.xlsm;*.xls;*.csv;*.tsv;*.ods"),
    ("Presentaciones", "*.pptx;*.ppsx;*.pptm;*.ppt;*.odp"),
    ("Imágenes", "*.png;*.jpg;*.jpeg;*.webp;*.gif;*.bmp;*.svg;*.ico;*.avif"),
    ("Audio y video", "*.mp3;*.m4a;*.wav;*.ogg;*.flac;*.mp4;*.webm;*.mov;*.mkv"),
    ("Código y datos", "*.py;*.js;*.ts;*.java;*.kt;*.html;*.css;*.json;*.xml;*.yml;*.sql;*.c;*.cpp;*.cs;*.php;*.lua;*.ps1;*.sh;*.ini"),
]
POR_MIME = {"image/*": ("Imágenes", "*.png;*.jpg;*.jpeg;*.webp;*.gif;*.bmp;*.avif"), "application/pdf": ("PDF", "*.pdf"),
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document": ("Word", "*.docx;*.docm;*.dotx")}


def _filtro(grupos) -> str:
    return "".join(f"{nombre}\0{patron}\0" for nombre, patron in grupos) + "\0"


def _cuadro(guardar: bool, grupos, nombre: str = "", varios: bool = False, titulo: str = "", carpeta: str = "") -> list[str]:
    from ctypes import wintypes

    class OPENFILENAMEW(ctypes.Structure):
        _fields_ = [("lStructSize", wintypes.DWORD), ("hwndOwner", wintypes.HWND), ("hInstance", wintypes.HINSTANCE),
                    ("lpstrFilter", ctypes.c_void_p), ("lpstrCustomFilter", wintypes.LPWSTR), ("nMaxCustFilter", wintypes.DWORD),
                    ("nFilterIndex", wintypes.DWORD), ("lpstrFile", ctypes.c_void_p), ("nMaxFile", wintypes.DWORD),
                    ("lpstrFileTitle", wintypes.LPWSTR), ("nMaxFileTitle", wintypes.DWORD), ("lpstrInitialDir", wintypes.LPCWSTR),
                    ("lpstrTitle", wintypes.LPCWSTR), ("Flags", wintypes.DWORD), ("nFileOffset", wintypes.WORD), ("nFileExtension", wintypes.WORD),
                    ("lpstrDefExt", wintypes.LPCWSTR), ("lCustData", wintypes.LPARAM), ("lpfnHook", ctypes.c_void_p),
                    ("lpTemplateName", wintypes.LPCWSTR), ("pvReserved", ctypes.c_void_p), ("dwReserved", wintypes.DWORD), ("FlagsEx", wintypes.DWORD)]

    cupo = 65536
    memoria = ctypes.create_unicode_buffer(cupo)
    memoria.value = nombre[:240]
    filtro = ctypes.create_unicode_buffer(_filtro(grupos))
    # OFN_EXPLORER | OFN_NOCHANGEDIR | OFN_HIDEREADONLY | OFN_ENABLESIZING
    banderas = 0x00080000 | 0x00000008 | 0x00000004 | 0x00800000
    banderas |= (0x00000002 | 0x00000800) if guardar else (0x00001000 | 0x00000800 | (0x00000200 if varios else 0))
    usuario = ctypes.windll.user32
    usuario.GetForegroundWindow.restype = wintypes.HWND
    datos = OPENFILENAMEW(lStructSize=ctypes.sizeof(OPENFILENAMEW), hwndOwner=usuario.GetForegroundWindow(),
                          lpstrFilter=ctypes.cast(filtro, ctypes.c_void_p), nFilterIndex=1, lpstrFile=ctypes.cast(memoria, ctypes.c_void_p),
                          nMaxFile=cupo, lpstrTitle=titulo or None, lpstrInitialDir=carpeta or None, Flags=banderas,
                          lpstrDefExt=Path(nombre).suffix[1:] or None if guardar else None)
    funcion = ctypes.windll.comdlg32.GetSaveFileNameW if guardar else ctypes.windll.comdlg32.GetOpenFileNameW
    funcion.argtypes, funcion.restype = [ctypes.c_void_p], wintypes.BOOL
    if not funcion(ctypes.byref(datos)):
        return []
    partes = [p for p in memoria[:cupo].split("\0\0", 1)[0].split("\0") if p]
    return partes if len(partes) < 2 else [os.path.join(partes[0], p) for p in partes[1:]]


def _en_su_hilo(funcion, *a, **k):
    """El cuadro de Windows necesita un hilo con COM propio; así la página sigue contestando mientras está abierto."""
    caja: dict = {}

    def correr():
        try:
            ctypes.windll.ole32.CoInitializeEx(None, 2)
            caja["r"] = funcion(*a, **k)
        except Exception as error:
            caja["e"] = error

    hilo = threading.Thread(target=correr, name="bark-cuadro", daemon=True)
    hilo.start()
    hilo.join()
    if "e" in caja:
        raise caja["e"]
    return caja.get("r")


def elegir(mimes: list[str] | None = None, varios: bool = False, propio: tuple[str, str] | None = None) -> list[str]:
    if RESPUESTAS_DE_PRUEBA:
        return RESPUESTAS_DE_PRUEBA.pop(0)
    if not WINDOWS:
        return []
    grupos = [propio, GRUPOS[0]] if propio else [POR_MIME[m] for m in mimes or [] if m in POR_MIME] + [GRUPOS[0]] if mimes else GRUPOS
    return _en_su_hilo(_cuadro, False, grupos, varios=varios, titulo="Abrir en Bark") or []


def guardar_como(nombre: str, carpeta: str = "") -> str | None:
    if RESPUESTAS_DE_PRUEBA:
        return RESPUESTAS_DE_PRUEBA.pop(0)
    if not WINDOWS:
        return None
    ext = Path(nombre).suffix
    grupos = ([(ext[1:].upper(), f"*{ext}")] if ext else []) + [GRUPOS[0]]
    elegido = _en_su_hilo(_cuadro, True, grupos, nombre=nombre, titulo="Guardar como", carpeta=carpeta)
    return elegido[0] if elegido else None


def mostrar_en_carpeta(ruta: str) -> None:
    if WINDOWS:
        subprocess.Popen(f'explorer /select,"{os.path.normpath(ruta)}"')


def abrir_con_windows(ruta: str) -> None:
    """Lo abre el programa que Windows tenga para ese tipo de archivo."""
    if WINDOWS:
        os.startfile(ruta)  # noqa: S606


def copiar_archivo(ruta: str) -> bool:
    """Pone el archivo en el portapapeles, para pegarlo en WhatsApp, un correo o una carpeta."""
    if not WINDOWS:
        return False
    entorno = {**os.environ, "BARK_RUTA": str(ruta)}
    orden = "Add-Type -AssemblyName System.Windows.Forms; $l=New-Object Collections.Specialized.StringCollection; [void]$l.Add($env:BARK_RUTA); [Windows.Forms.Clipboard]::SetFileDropList($l)"
    r = subprocess.run(["powershell.exe", "-NoProfile", "-NonInteractive", "-STA", "-Command", orden], env=entorno,
                       capture_output=True, timeout=20, creationflags=SIN_VENTANA)
    return r.returncode == 0
