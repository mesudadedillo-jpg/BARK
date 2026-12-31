#!/bin/bash
# Instala Bark en el emulador (o teléfono) conectado y corre la prueba de punta a punta.
# Va por grupos para correrlos a la vez: «documentos» (el editor), «presentar» (presentar, archivos pesados y texto en imagen), «pantallas» (recorrido), «encima» (Bark encima de otras apps), «medios» (audio, video, fotos, música y tiempos) «version» (actualizarse sola) y «general» (lo demás). Sin nada, todo.
set -e
cd "$(dirname "$0")/.."
# Si algo sale mal y el teléfono sigue contestando, falló una prueba; si no contesta, se apagó el emulador.
alSalir() { local r=$?; if [ $r != 0 ] && [ "$(timeout 20 adb shell echo vivo 2>/dev/null | tr -d '\r')" = vivo ]; then touch fallo_de_prueba; fi; exit $r; }
trap alSalir EXIT
if [ "$1" = version ]; then timeout 1100 bash herramientas/probar_version.sh app/build/version/vieja.apk app/build/version/nueva.apk; exit; fi
if [ "$1" = documentos ]; then bash herramientas/probar_documentos.sh; exit; fi
if [ "$1" = presentar ]; then CLASE=PruebaPresentar bash herramientas/probar_documentos.sh; exit; fi
MENOS=(); [ "$1" = general ] && MENOS=(-e notClass mx.digipyme.bark.PruebaDocumentos,mx.digipyme.bark.PruebaPresentar,mx.digipyme.bark.PruebaPantallas,mx.digipyme.bark.PruebaEncima,mx.digipyme.bark.PruebaMedios,mx.digipyme.bark.PruebaMusica,mx.digipyme.bark.PruebaOptimizar,mx.digipyme.bark.PruebaTiempos)
if [ "$1" = pantallas ] || [ "$1" = encima ] || [ "$1" = medios ]; then
  P=mx.digipyme.bark; case $1 in pantallas) C=$P.PruebaPantallas;; encima) C=$P.PruebaEncima;; *) C=$P.PruebaMedios,$P.PruebaMusica,$P.PruebaOptimizar,$P.PruebaTiempos;; esac
  for a in app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk; do adb install -r -g $a; done; adb logcat -c
  timeout 900 adb shell am instrument -w -r -e class $C mx.digipyme.bark.test/androidx.test.runner.AndroidJUnitRunner | tee salida.txt
  timeout 60 adb logcat -d -s Bark:V BarkPrueba:V BarkTiempo:V AndroidRuntime:E DEBUG:F | tail -260
  rm -rf fotos; timeout 120 adb pull /sdcard/Android/data/mx.digipyme.bark/files/fotos fotos || true
  grep -q "OK (" salida.txt; exit
fi
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
timeout 1200 adb shell am instrument -w -r -e bajar si "${MENOS[@]}" mx.digipyme.bark.test/androidx.test.runner.AndroidJUnitRunner | tee salida.txt
# «Acceso a todos los archivos» solo se puede dar desde fuera, y reinicia la app.
timeout 60 adb shell appops set --uid mx.digipyme.bark MANAGE_EXTERNAL_STORAGE allow
timeout 400 adb shell am instrument -w -r -e class mx.digipyme.bark.PruebaLimpieza mx.digipyme.bark.test/androidx.test.runner.AndroidJUnitRunner | tee salida2.txt
timeout 60 adb logcat -d -s Bark:V BarkPrueba:V BarkModelo:V BarkMedida:V BarkTiempo:V AndroidRuntime:E DEBUG:F | tail -260
rm -rf fotos; timeout 120 adb pull /sdcard/Android/data/mx.digipyme.bark/files/fotos fotos || true
grep -q "OK (" salida.txt && grep -q "OK (" salida2.txt
