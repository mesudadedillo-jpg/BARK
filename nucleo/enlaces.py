"""«Abrir con Bark» en el Explorador de Windows.

Solo escribe en la parte del registro que es de la persona (HKEY_CURRENT_USER) y nunca cambia con qué programa se abre
un archivo al darle doble clic: Bark se suma a la lista. Todo se quita con quitar().
"""

from __future__ import annotations

import os
import sys

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLASES = r"Software\Classes"
ID = "Bark.Archivo"
MENU = r"*\shell\Bark"
EXTENSIONES = ("docx", "doc", "odt", "rtf", "xlsx", "xls", "ods", "csv", "pptx", "ppt", "odp", "pdf", "txt", "md", "json", "xml", "yml", "ini", "log", "html", "css", "js", "ts",
               "py", "java", "kt", "c", "cpp", "cs", "php", "sql", "png", "jpg", "jpeg", "webp", "gif", "bmp", "zip", "epub")


def _pythonw() -> str:
    candidato = os.path.join(os.path.dirname(sys.executable), "pythonw.exe")
    return candidato if os.path.isfile(candidato) else sys.executable


def comando(base: str = BASE, python: str = "") -> str:
    return f'"{python or _pythonw()}" -B "{os.path.join(base, "abrir_con_bark.pyw")}" "%1"'


def _avisar_a_windows() -> None:
    try:
        import ctypes
        ctypes.windll.shell32.SHChangeNotify(0x08000000, 0, None, None)  # el Explorador vuelve a leer la lista
    except Exception:  # noqa: BLE001
        pass


def activar(base: str = BASE, python: str = "") -> str:
    if sys.platform != "win32":
        return "Esto solo existe en Windows."
    import winreg as w
    icono = os.path.join(base, "interfaz", "recursos", "bark.ico")

    def pon(ruta: str, nombre: str, valor: str) -> None:
        with w.CreateKeyEx(w.HKEY_CURRENT_USER, rf"{CLASES}\{ruta}") as k:
            w.SetValueEx(k, nombre, 0, w.REG_SZ, valor)

    pon(ID, "", "Archivo")
    pon(ID, "FriendlyAppName", "Bark")
    pon(rf"{ID}\DefaultIcon", "", f"{icono},0")
    pon(rf"{ID}\Application", "ApplicationName", "Bark")
    pon(rf"{ID}\Application", "ApplicationIcon", f"{icono},0")
    pon(rf"{ID}\shell\open\command", "", comando(base, python))
    pon(MENU, "", "Abrir con Bark")
    pon(MENU, "Icon", f"{icono},0")
    pon(rf"{MENU}\command", "", comando(base, python))
    for e in EXTENSIONES:
        pon(rf".{e}\OpenWithProgids", ID, "")
    _avisar_a_windows()
    return "Listo. Da clic derecho en un archivo y elige «Abrir con Bark». En Windows 11 está en «Mostrar más opciones»."


def activado() -> bool:
    if sys.platform != "win32":
        return False
    import winreg as w
    try:
        with w.OpenKey(w.HKEY_CURRENT_USER, rf"{CLASES}\{MENU}\command") as k:
            return "abrir_con_bark.pyw" in w.QueryValueEx(k, "")[0]
    except OSError:
        return False


def quitar() -> str:
    if sys.platform != "win32":
        return "Esto solo existe en Windows."
    import winreg as w

    def fuera(ruta: str) -> None:  # DeleteKey no borra llaves con hijas
        try:
            with w.OpenKey(w.HKEY_CURRENT_USER, rf"{CLASES}\{ruta}", 0, w.KEY_READ | w.KEY_WRITE) as k:
                while True:
                    try:
                        hija = w.EnumKey(k, 0)
                    except OSError:
                        break
                    fuera(rf"{ruta}\{hija}")
            w.DeleteKey(w.HKEY_CURRENT_USER, rf"{CLASES}\{ruta}")
        except OSError:
            pass

    fuera(MENU)
    fuera(ID)
    for e in EXTENSIONES:
        try:
            with w.OpenKey(w.HKEY_CURRENT_USER, rf"{CLASES}\.{e}\OpenWithProgids", 0, w.KEY_SET_VALUE) as k:
                w.DeleteValue(k, ID)
        except OSError:
            pass
    _avisar_a_windows()
    return "Quité «Abrir con Bark» del Explorador."
