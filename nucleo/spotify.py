"""Manejar Spotify desde Bark: qué suena, pausar, cambiar, adelantar, y poner una canción por su nombre.

No pide cuenta ni claves. Lee y manda por los controles multimedia de Windows, solo a la sesión de Spotify (no a un
video que esté sonando en el navegador), y para poner una canción usa el buscador rápido de la propia app.
"""

from __future__ import annotations

import base64
import ctypes
import json
import os
import subprocess
import tempfile
import threading
import time
import webbrowser
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import quote

import requests

from nucleo import medios

_SCRIPT = r"""
$ErrorActionPreference = 'SilentlyContinue'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
  $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Await($op, [Type]$tipo) { $t = $asTask.MakeGenericMethod($tipo).Invoke($null, @($op)); $null = $t.Wait(3000); $t.Result }
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType=WindowsRuntime]
$null = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType=WindowsRuntime]
$mgr = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
if (-not $mgr) { [Console]::Out.WriteLine('{"error":"sin_api"}'); exit }
$entrada = New-Object IO.StreamReader ([Console]::OpenStandardInput())
$lee = $entrada.ReadLineAsync(); $portada = '__PORTADA__'; $ultima = ''; $cuenta = 0
while ($true) {
  $s = $mgr.GetSessions() | Where-Object { $_.SourceAppUserModelId -match 'spotify' } | Select-Object -First 1
  if ($lee.IsCompleted) {
    if ($null -eq $lee.Result) { exit }
    $c, $n = $lee.Result.Trim() -split ' ', 2
    if ($s) {
      switch ($c) {
        'pausa' { $null = Await ($s.TryTogglePlayPauseAsync()) ([bool]) }
        'tocar' { $null = Await ($s.TryPlayAsync()) ([bool]) }
        'parar' { $null = Await ($s.TryPauseAsync()) ([bool]) }
        'siguiente' { $null = Await ($s.TrySkipNextAsync()) ([bool]) }
        'anterior' { $null = Await ($s.TrySkipPreviousAsync()) ([bool]) }
        'ir' { $null = Await ($s.TryChangePlaybackPositionAsync([long]([double]::Parse($n, [Globalization.CultureInfo]::InvariantCulture) * 10000000))) ([bool]) }
        'mezclar' { $null = Await ($s.TryChangeShuffleActiveAsync($n -eq '1')) ([bool]) }
        'repetir' { $null = Await ($s.TryChangeAutoRepeatModeAsync([Windows.Media.MediaPlaybackAutoRepeatMode]$n)) ([bool]) }
      }
      Start-Sleep -Milliseconds 120; $cuenta = 0
    }
    $lee = $entrada.ReadLineAsync()
  }
  if ($cuenta -le 0) {
    $cuenta = 5; $o = @{ titulo = $null }
    if ($s) {
      $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
      $i = $s.GetPlaybackInfo(); $t = $s.GetTimelineProperties(); $k = "$($p.Title)|$($p.Artist)"
      if ($k -ne $ultima) {
        $ultima = $k; Remove-Item $portada
        if ($p.Thumbnail) {
          $f = Await ($p.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
          if ($f) {
            $net = [System.IO.WindowsRuntimeStreamExtensions].GetMethod('AsStreamForRead', [Type[]]@([Windows.Storage.Streams.IInputStream])).Invoke($null, @($f))
            $m = New-Object IO.MemoryStream; $net.CopyTo($m); $net.Dispose()
            if ($m.Length -gt 0) { [IO.File]::WriteAllBytes($portada, $m.ToArray()) }
          }
        }
      }
      $o = @{ titulo = $p.Title; artista = $p.Artist; album = $p.AlbumTitle; app = $s.SourceAppUserModelId; estado = [string]$i.PlaybackStatus;
              posicion = $t.Position.TotalSeconds; duracion = $t.EndTime.TotalSeconds; actualizado = $t.LastUpdatedTime.ToUnixTimeMilliseconds();
              mezclar = $i.IsShuffleActive; repetir = [string]$i.AutoRepeatMode; portada = $(if (Test-Path $portada) { $portada }) }
    } else { $ultima = '' }
    [Console]::Out.WriteLine(($o | ConvertTo-Json -Compress)); [Console]::Out.Flush()
  }
  $cuenta--; Start-Sleep -Milliseconds 160
}
"""
ORDENES = {"pausa", "tocar", "parar", "siguiente", "anterior", "ir", "mezclar", "repetir"}


def interpretar(linea: str) -> dict | None:
    e = medios.interpretar(linea)
    if e:
        d = json.loads(linea)
        e.update(mezclar=bool(d.get("mezclar")), repetir={"Track": "Track", "List": "List"}.get(str(d.get("repetir")), "None"))
    return e


class Control:
    """Mantiene al día lo que suena en Spotify y le manda órdenes."""

    def __init__(self):
        self.estado: dict | None = None
        self.disponible = os.name == "nt"
        self._proceso: subprocess.Popen | None = None
        self._cerrojo = threading.Lock()
        base = os.path.join(tempfile.gettempdir(), f"bark_spotify_{os.getpid()}")
        self._portada, self._script = base + ".img", base + ".ps1"

    def iniciar(self) -> None:
        with self._cerrojo:
            if not self.disponible or self._proceso and self._proceso.poll() is None:
                return
            try:
                with open(self._script, "w", encoding="utf-8-sig") as archivo:
                    archivo.write(_SCRIPT.replace("__PORTADA__", self._portada.replace("'", "''")))
                # Windows PowerShell 5.1: es el que sabe hablar con los controles multimedia.
                self._proceso = subprocess.Popen(
                    ["powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", self._script],
                    stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                    creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0), text=True, encoding="utf-8", errors="replace")
            except OSError:
                self.disponible = False
                return
        threading.Thread(target=self._leer, args=(self._proceso,), name="bark-spotify", daemon=True).start()

    def _leer(self, proceso) -> None:
        for linea in proceso.stdout:
            if '"error"' in linea:
                self.disponible = False
                break
            self.estado = interpretar(linea)
        self.estado = None

    def ordenar(self, orden: str, valor: str = "") -> bool:
        """True si había Spotify a quién mandarle."""
        if orden not in ORDENES:
            return False
        self.iniciar()
        if not self.disponible or not self._proceso or not self.estado:
            return False
        try:
            self._proceso.stdin.write(f"{orden} {valor}".strip() + "\n")
            self._proceso.stdin.flush()
            return True
        except OSError:
            return False

    def portada(self) -> str:
        """La portada como data URI, para enseñarla en la ventana."""
        ruta = (self.estado or {}).get("portada")
        try:
            with open(ruta, "rb") as archivo:
                return _imagen(archivo.read(4_000_000))
        except (OSError, TypeError):
            return ""

    def cerrar(self) -> None:
        with self._cerrojo:
            p, self._proceso = self._proceso, None
        if p and p.poll() is None:
            try:
                p.stdin.close()
                p.wait(2)
            except (OSError, subprocess.TimeoutExpired):
                p.kill()
        for ruta in (self._portada, self._script):
            try:
                os.remove(ruta)
            except OSError:
                pass


def _imagen(datos: bytes) -> str:
    tipo = "png" if datos[:4] == b"\x89PNG" else "jpeg"
    return f"data:image/{tipo};base64,{base64.b64encode(datos).decode()}" if datos else ""


def instalado() -> bool:
    if os.name != "nt":
        return False
    import winreg
    for raiz, ruta in ((winreg.HKEY_CLASSES_ROOT, "spotify"), (winreg.HKEY_CURRENT_USER, r"Software\Classes\spotify")):
        try:
            winreg.CloseKey(winreg.OpenKey(raiz, ruta))
            return True
        except OSError:
            continue
    return False


def abrir(direccion: str = "spotify:") -> bool:
    """Abre la app; si no está instalada, la página web de Spotify."""
    if instalado():
        try:
            os.startfile(direccion)  # type: ignore[attr-defined]
            return True
        except OSError:
            pass
    resto = direccion.removeprefix("spotify:")
    webbrowser.open("https://open.spotify.com/" + ("search/" + resto[7:] if resto.startswith("search:") else "collection/tracks" if resto else ""))
    return False


def _ventana() -> int | None:
    return next((h for h, _, p in medios._ventanas_visibles() if p == "spotify.exe"), None)


def escribir(texto: str) -> None:
    """Escribe con el teclado cualquier letra, también acentos y eñes."""
    from ctypes import wintypes

    class Tecla(ctypes.Structure):
        _fields_ = [("vk", wintypes.WORD), ("scan", wintypes.WORD), ("banderas", wintypes.DWORD), ("tiempo", wintypes.DWORD), ("extra", ctypes.c_size_t)]

    class Union(ctypes.Union):
        _fields_ = [("tecla", Tecla), ("relleno", ctypes.c_ubyte * 32)]

    class Entrada(ctypes.Structure):
        _fields_ = [("tipo", wintypes.DWORD), ("u", Union)]

    crudo = texto.encode("utf-16-le")
    for i in range(0, len(crudo), 2):
        for banderas in (4, 6):  # KEYEVENTF_UNICODE, y al soltar
            e = Entrada(1, Union(tecla=Tecla(0, int.from_bytes(crudo[i:i + 2], "little"), banderas, 0, 0)))
            ctypes.windll.user32.SendInput(1, ctypes.byref(e), ctypes.sizeof(e))
        time.sleep(0.008)


def _atajo(*teclas: int) -> None:
    u = ctypes.windll.user32
    for t in teclas:
        u.keybd_event(t, 0, 0, 0)
    for t in reversed(teclas):
        u.keybd_event(t, 0, 2, 0)


def poner(titulo: str, artista: str = "", control: Control | None = None) -> str:
    """Busca la canción en Spotify y la pone. Dice la verdad: si no pudo comprobar que sonó, lo avisa."""
    pedido = " ".join(f"{titulo} {artista}".split())[:120]
    if not pedido:
        return "¿Qué canción pongo?"
    if not instalado():
        abrir("spotify:search:" + quote(pedido, safe=""))
        return f"No encontré Spotify en esta PC: abrí «{pedido}» en su página."
    ventana = _ventana()
    if not ventana:
        abrir()
        for _ in range(60):
            time.sleep(0.25)
            ventana = _ventana()
            if ventana:
                time.sleep(2.0)  # la app pinta su buscador un poco después que su ventana
                break
    if not ventana or not medios._enfocar(ventana):
        abrir("spotify:search:" + quote(pedido, safe=""))
        return f"Dejé «{pedido}» en el buscador de Spotify. Dale clic para que suene."
    antes = ((control and control.estado) or {}).get("titulo")
    _atajo(0x11, 0x4B)  # Ctrl+K: buscador rápido
    time.sleep(0.5)
    _atajo(0x11, 0x41)
    escribir(pedido)
    time.sleep(1.3)
    _atajo(0x28)
    _atajo(0x0D)
    if control is None:
        return f"Le pedí a Spotify «{pedido}». Si no empezó, dale clic a la primera."
    from nucleo.numeros import plano
    for _ in range(28):
        time.sleep(0.25)
        e = control.estado
        if e and e["reproduciendo"] and (plano(titulo) in plano(e["titulo"]) or plano(e["titulo"]) in plano(pedido)) and (e["titulo"] != antes or not antes):
            return f"Sonando en Spotify: {e['titulo']}, de {e['artista']}."
    return f"La busqué en Spotify, pero no pude comprobar que «{titulo}» empezara. Dale clic en la app."


def buscar(consulta: str, limite: int = 8, portadas: bool = True) -> list[dict]:
    """Canciones que coinciden: [{titulo, artista, album, segundos, imagen}]. Los datos vienen del buscador público de iTunes."""
    r = requests.get("https://itunes.apple.com/search", params={"term": consulta[:100], "entity": "song", "limit": limite, "country": "MX"}, timeout=8)
    r.raise_for_status()
    vistas, l = set(), []
    for x in r.json().get("results", []):
        k = (str(x.get("trackName")).lower(), str(x.get("artistName")).lower())
        if x.get("trackName") and x.get("artistName") and k not in vistas:
            vistas.add(k)
            l.append({"titulo": x["trackName"], "artista": x["artistName"], "album": x.get("collectionName") or "",
                      "segundos": round((x.get("trackTimeMillis") or 0) / 1000), "imagen": x.get("artworkUrl100") or ""})

    def baja(c: dict) -> None:
        u, c["imagen"] = c["imagen"], ""
        if portadas and u.startswith("https://") and u.split("/")[2].endswith(".mzstatic.com"):
            try:
                c["imagen"] = _imagen(requests.get(u, timeout=3).content[:300_000])
            except requests.RequestException:
                pass

    with ThreadPoolExecutor(8) as p:
        list(p.map(baja, l))
    return l
