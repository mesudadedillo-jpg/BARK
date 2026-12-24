#!/bin/bash
# Instala Bark en el emulador (o teléfono) conectado y corre la prueba de punta a punta.
set -e
cd "$(dirname "$0")/.."
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w -r -e bajar si mx.digipyme.bark.test/androidx.test.runner.AndroidJUnitRunner | tee salida.txt
adb logcat -d -s Bark:V BarkPrueba:V BarkModelo:V BarkMedida:V BarkTiempo:V AndroidRuntime:E DEBUG:F | tail -220
rm -rf fotos; adb pull /sdcard/Android/data/mx.digipyme.bark/files/fotos fotos || true
grep -q "OK (" salida.txt
