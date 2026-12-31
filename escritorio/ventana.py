"""Abre las páginas de Bark en su propia ventana, sin barra de direcciones, y hace los PDF con el mismo navegador."""

from __future__ import annotations

import os
import shutil
import subprocess
import sys
import tempfile
import time
import webbrowser
from pathlib import Path

from escritorio import rutas

SIN_VENTANA = getattr(subprocess, "CREATE_NO_WINDOW", 0)
_encontrado: str | None | bool = False


def _de_registro(nombre: str) -> str | None:
    try:
        import winreg
    except ImportError:
        return None
    for raiz in (winreg.HKEY_CURRENT_USER, winreg.HKEY_LOCAL_MACHINE):
        try:
            with winreg.OpenKey(raiz, rf"SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\{nombre}") as clave:
                ruta = winreg.QueryValueEx(clave, "")[0].strip('"')
                if os.path.isfile(ruta):
                    return ruta
        except OSError:
            continue
    return None


def navegador() -> str | None:
    """Edge (viene con Windows) y, si no está, Chrome, Brave o Chromium."""
    global _encontrado
    if _encontrado is not False:
        return _encontrado
    pedido = os.environ.get("BARK_NAVEGADOR")
    if pedido and os.path.isfile(pedido):
        _encontrado = pedido
        return pedido
    if sys.platform == "win32":
        programas = [os.environ.get(v, "") for v in ("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA")]
        for exe, resto in (("msedge.exe", r"Microsoft\Edge\Application\msedge.exe"), ("chrome.exe", r"Google\Chrome\Application\chrome.exe"),
                           ("brave.exe", r"BraveSoftware\Brave-Browser\Application\brave.exe")):
            for ruta in [_de_registro(exe), *(os.path.join(p, resto) for p in programas if p)]:
                if ruta and os.path.isfile(ruta):
                    _encontrado = ruta
                    return ruta
    else:
        for exe in ("microsoft-edge", "google-chrome", "chromium", "chromium-browser"):
            if shutil.which(exe):
                _encontrado = shutil.which(exe)
                return _encontrado
    _encontrado = None
    return None


def _cabe(ancho: int, alto: int) -> tuple[int, int, int, int]:
    """(x, y, ancho, alto) al centro de lo que deja libre la barra de tareas, sin salirse en pantallas chicas."""
    try:
        import ctypes
        from ctypes import wintypes
        r = wintypes.RECT()
        ctypes.windll.user32.SystemParametersInfoW(0x30, 0, ctypes.byref(r), 0)  # SPI_GETWORKAREA
        w, h = r.right - r.left, r.bottom - r.top
        if w < 300 or h < 300:
            raise ValueError
        ancho, alto = min(ancho, w), min(alto, h)
        return r.left + (w - ancho) // 2, r.top + (h - alto) // 2, ancho, alto
    except Exception:  # noqa: BLE001
        return 60, 30, ancho, alto


def abrir(url: str, ancho: int = 1320, alto: int = 860) -> bool:
    """True si quedó en su ventana; False si tocó usar el navegador normal."""
    if os.environ.get("BARK_SIN_VENTANA"):
        return True
    exe = navegador()
    if not exe:
        webbrowser.open(url)
        return False
    perfil = rutas.datos("navegador")
    x, y, ancho, alto = _cabe(ancho, alto)
    try:
        subprocess.Popen([exe, f"--app={url}", f"--user-data-dir={perfil}", f"--window-size={ancho},{alto}", f"--window-position={x},{y}", "--no-first-run",
                          "--no-default-browser-check", "--force-dark-mode", "--disable-sync", "--disable-extensions", "--disable-background-mode",
                          "--disable-features=Translate,msEdgeSidebarV2,msUndersideButton,msHubApps"],
                         stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=SIN_VENTANA)
        return True
    except OSError:
        webbrowser.open(url)
        return False


def a_pdf(url: str, destino: Path, espera: float = 90) -> None:
    """Imprime una página a PDF con texto de verdad, sin que se vea nada."""
    exe = navegador()
    if not exe:
        raise RuntimeError("Para hacer el PDF necesito Microsoft Edge o Chrome, y no encontré ninguno.")
    perfil = tempfile.mkdtemp(prefix="bark_pdf_")
    try:
        orden = [exe, "--headless=new", "--disable-gpu", f"--user-data-dir={perfil}", "--no-first-run", "--no-default-browser-check", "--disable-extensions",
                 "--no-pdf-header-footer", "--print-to-pdf-no-header", "--run-all-compositor-stages-before-draw", "--virtual-time-budget=20000", f"--print-to-pdf={destino}"]
        if sys.platform != "win32":
            orden.append("--no-sandbox")
        proceso = subprocess.Popen([*orden, url], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=SIN_VENTANA)
        limite = time.monotonic() + espera
        # En Windows msedge.exe puede regresar antes de terminar de escribir: se espera a que el archivo deje de crecer.
        antes, quieto = -1, 0
        while time.monotonic() < limite:
            tam = destino.stat().st_size if destino.exists() else 0
            if tam and tam == antes:
                quieto += 1
                if quieto >= 3 and _termina_bien(destino):
                    break
            else:
                quieto = 0
            antes = tam
            time.sleep(0.12)
        else:
            raise RuntimeError("El PDF tardó demasiado en hacerse. Intenta otra vez.")
        try:
            proceso.wait(5)
        except subprocess.TimeoutExpired:
            proceso.kill()
    finally:
        for _ in range(5):
            shutil.rmtree(perfil, ignore_errors=True)
            if not os.path.exists(perfil):
                break
            time.sleep(0.3)


def _termina_bien(ruta: Path) -> bool:
    try:
        with open(ruta, "rb") as f:
            f.seek(-min(1024, ruta.stat().st_size), 2)
            return b"%%EOF" in f.read()
    except OSError:
        return False
