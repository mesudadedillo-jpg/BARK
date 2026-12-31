"""Dónde vive cada cosa. Lo que es de la persona va siempre en bd_memoria y en Documentos, nunca en el código."""

from __future__ import annotations

import os
import sys
from pathlib import Path

from config import config

AQUI = Path(__file__).resolve().parent
BASE = Path(config.CARPETA_BASE)
#: El editor se comparte con Bark para Android; lo propio de la PC se encima desde web/editor.
EDITOR = BASE / "android" / "app" / "src" / "main" / "assets" / "documentos"
ASSETS_ANDROID = EDITOR.parent
ENCIMA = AQUI / "web" / "editor"
CENTRO = AQUI / "web" / "centro"


def datos(*partes: str) -> Path:
    """Carpeta de datos del escritorio; BARK_DATOS_ESCRITORIO la cambia en las pruebas."""
    raiz = Path(os.environ.get("BARK_DATOS_ESCRITORIO") or os.path.join(config.CARPETA_BD, "escritorio"))
    destino = raiz.joinpath(*partes)
    destino.mkdir(parents=True, exist_ok=True)
    return destino


def _conocida(guid: str) -> str | None:
    """Carpeta conocida de Windows: respeta OneDrive y las que la persona movió de lugar."""
    if sys.platform != "win32":
        return None
    import ctypes
    from ctypes import wintypes
    from uuid import UUID

    class GUID(ctypes.Structure):
        _fields_ = [("a", wintypes.DWORD), ("b", wintypes.WORD), ("c", wintypes.WORD), ("d", ctypes.c_ubyte * 8)]

    crudo = GUID.from_buffer_copy(UUID(guid).bytes_le)
    puntero = ctypes.c_wchar_p()
    try:
        if ctypes.windll.shell32.SHGetKnownFolderPath(ctypes.byref(crudo), 0, None, ctypes.byref(puntero)) == 0:
            return puntero.value
    except OSError:
        pass
    return None


def documentos() -> Path:
    """Documentos › Bark, donde quedan las copias."""
    base = os.environ.get("BARK_DOCUMENTOS") or _conocida("FDD39AD0-238F-46AF-ADB4-6C85480369C7") or os.path.join(os.path.expanduser("~"), "Documents")
    destino = Path(base) / "Bark"
    destino.mkdir(parents=True, exist_ok=True)
    return destino
