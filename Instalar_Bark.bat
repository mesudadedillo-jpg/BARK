@echo off
rem Instala o actualiza Bark con los archivos de esta misma carpeta, sin volver a bajarlos.
set "BARK_ORIGEN=%~dp0."
powershell -NoProfile -Command "Get-Content -Raw -Encoding UTF8 -LiteralPath (Join-Path $env:BARK_ORIGEN 'instalar.ps1') | Invoke-Expression"
pause
