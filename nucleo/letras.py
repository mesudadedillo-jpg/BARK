"""Las letras de una imagen, con el lector que ya trae Windows 10 y 11. Sin internet y sin instalar nada."""

from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile

_GUION = r"""
$ErrorActionPreference='Stop'; [Console]::OutputEncoding=[Text.Encoding]::UTF8
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null=[Windows.Storage.StorageFile,Windows.Storage,ContentType=WindowsRuntime];$null=[Windows.Media.Ocr.OcrEngine,Windows.Foundation,ContentType=WindowsRuntime];$null=[Windows.Graphics.Imaging.BitmapDecoder,Windows.Graphics,ContentType=WindowsRuntime];$null=[Windows.Globalization.Language,Windows.Globalization,ContentType=WindowsRuntime]
$hacer=([System.WindowsRuntimeSystemExtensions].GetMethods()|?{$_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'})[0]
function Espera($t,$r){$x=$hacer.MakeGenericMethod($r).Invoke($null,@($t));$null=$x.Wait(-1);$x.Result}
$m=$null;foreach($l in [Windows.Media.Ocr.OcrEngine]::AvailableRecognizerLanguages){if($l.LanguageTag -like 'es*'){$m=[Windows.Media.Ocr.OcrEngine]::TryCreateFromLanguage($l);break}}
if(-not $m){$m=[Windows.Media.Ocr.OcrEngine]::TryCreateFromUserProfileLanguages()}
if(-not $m){$l=@([Windows.Media.Ocr.OcrEngine]::AvailableRecognizerLanguages);if($l.Count){$m=[Windows.Media.Ocr.OcrEngine]::TryCreateFromLanguage($l[0])}}
if(-not $m){'{"falta":1}';exit}
$a=Espera ([Windows.Storage.StorageFile]::GetFileFromPathAsync($env:BARK_IMAGEN)) ([Windows.Storage.StorageFile])
$s=Espera ($a.OpenAsync(0)) ([Windows.Storage.Streams.IRandomAccessStream])
$d=Espera ([Windows.Graphics.Imaging.BitmapDecoder]::CreateAsync($s)) ([Windows.Graphics.Imaging.BitmapDecoder])
$b=Espera ($d.GetSoftwareBitmapAsync()) ([Windows.Graphics.Imaging.SoftwareBitmap])
$r=Espera ($m.RecognizeAsync($b)) ([Windows.Media.Ocr.OcrResult])
$s.Dispose()
ConvertTo-Json -Compress @{lineas=@($r.Lines|%{$_.Text})}
"""


class SinLector(RuntimeError):
    """Windows no tiene instalado el lector de letras."""


def leer(imagen, tope: float = 20) -> str:
    """El texto de una imagen de PIL, un renglón por línea."""
    if sys.platform != "win32":
        raise SinLector("Esto solo funciona en Windows.")
    imagen = imagen.convert("RGB")
    if max(imagen.size) > 2600:
        imagen.thumbnail((2600, 2600))
    elif max(imagen.size) < 1000:
        imagen = imagen.resize((imagen.width * 2, imagen.height * 2))
    f, ruta = tempfile.mkstemp(".png", "bark_")
    os.close(f)
    try:
        imagen.save(ruta)
        r = subprocess.run(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", "-"], input=_GUION.encode(), capture_output=True, timeout=tope,
                           env={**os.environ, "BARK_IMAGEN": os.path.abspath(ruta)}, creationflags=0x08000000)
        salida = [x for x in r.stdout.decode("utf-8", "replace").splitlines() if x.startswith("{")]
        if not salida:
            raise SinLector(f"No pude leer las letras de la imagen. {r.stderr.decode('utf-8', 'replace')[:300]}")
        d = json.loads(salida[-1])
        if d.get("falta"):
            raise SinLector("Windows no tiene su lector de letras. Se agrega en Configuración › Hora e idioma › Idioma.")
        return "\n".join(x for x in d["lineas"] or [] if x)
    finally:
        try:
            os.unlink(ruta)
        except OSError:
            pass
