#!/bin/bash
# Instala Bark en el emulador (o teléfono) conectado y corre la prueba de punta a punta.
# Con «general» corre todo menos el editor de documentos y el recorrido de pantallas; con «documentos» o «pantallas», solo eso. Sin nada, todo.
set -e
cd "$(dirname "$0")/.."
[ "$1" = documentos ] && exec bash herramientas/probar_documentos.sh
MENOS=(); [ "$1" = general ] && MENOS=(-e notClass mx.digipyme.bark.PruebaDocumentos,mx.digipyme.bark.PruebaPantallas)
if [ "$1" = pantallas ]; then
  for a in app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk; do adb install -r -g $a; done; adb logcat -c
  adb shell am instrument -w -r -e class mx.digipyme.bark.PruebaPantallas mx.digipyme.bark.test/androidx.test.runner.AndroidJUnitRunner | tee salida.txt
  adb logcat -d -s Bark:V BarkPrueba:V AndroidRuntime:E DEBUG:F | tail -260
  rm -rf fotos; adb pull /sdcard/Android/data/mx.digipyme.bark/files/fotos fotos || true
  exec grep -q "OK (" salida.txt
fi
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w -r -e bajar si "${MENOS[@]}" mx.digipyme.bark.test/androidx.test.runner.AndroidJUnitRunner | tee salida.txt
# «Acceso a todos los archivos» solo se puede dar desde fuera, y reinicia la app.
adb shell appops set --uid mx.digipyme.bark MANAGE_EXTERNAL_STORAGE allow
adb shell am instrument -w -r -e class mx.digipyme.bark.PruebaLimpieza mx.digipyme.bark.test/androidx.test.runner.AndroidJUnitRunner | tee salida2.txt
adb logcat -d -s Bark:V BarkPrueba:V BarkModelo:V BarkMedida:V BarkTiempo:V AndroidRuntime:E DEBUG:F | tail -260
rm -rf fotos; adb pull /sdcard/Android/data/mx.digipyme.bark/files/fotos fotos || true
grep -q "OK (" salida.txt && grep -q "OK (" salida2.txt
