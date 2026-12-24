"""
inicio_windows.py
Arranque opcional de Bark con Windows, en modo «siempre atento».

Usa la clave Run del usuario actual: no pide permisos de administrador, aparece en
Administrador de tareas › Aplicaciones de arranque y se quita desde ahí o desde Bark.
"""

from __future__ import annotations

import os
import sys

from config import config

NOMBRE = "Bark"
_CLAVE = r"Software\Microsoft\Windows\CurrentVersion\Run"


def comando() -> str:
    interprete = sys.executable
    silencioso = os.path.join(os.path.dirname(interprete), "pythonw.exe")
    if os.path.isfile(silencioso):
        interprete = silencioso  # sin ventana negra
    return f'"{interprete}" -B "{os.path.join(config.CARPETA_BASE, "iniciar_bark.pyw")}" --atento'


def activado() -> bool:
    if sys.platform != "win32":
        return False
    import winreg
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, _CLAVE) as clave:
            return bool(winreg.QueryValueEx(clave, NOMBRE)[0])
    except OSError:
        return False


def activar(encender: bool) -> str:
    if sys.platform != "win32":
        return "El arranque automático solo existe en Windows."
    import winreg
    try:
        with winreg.CreateKeyEx(winreg.HKEY_CURRENT_USER, _CLAVE, 0, winreg.KEY_SET_VALUE) as clave:
            if encender:
                winreg.SetValueEx(clave, NOMBRE, 0, winreg.REG_SZ, comando())
                return "Listo: Bark se quedará atento cada vez que enciendas la PC."
            try:
                winreg.DeleteValue(clave, NOMBRE)
            except FileNotFoundError:
                pass
            return "Bark ya no arrancará con Windows."
    except OSError as error:
        return f"No pude cambiar el arranque: {error}"
