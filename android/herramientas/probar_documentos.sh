#!/bin/bash
# Solo las pruebas de documentos, en el emulador o teléfono conectado. Con argumentos: nombres de métodos.
cd "$(dirname "$0")/.."
adb install -r -g app/build/outputs/apk/debug/app-debug.apk && adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb shell settings put global hide_error_dialogs 1; adb logcat -G 8M; adb logcat -c
C=mx.digipyme.bark.PruebaDocumentos; [ -n "$1" ] && C=$(printf "$C#%s," "$@" | sed 's/,$//')
timeout 840 adb shell am instrument -w -r -e class $C mx.digipyme.bark.test/androidx.test.runner.AndroidJUnitRunner | tee salida.txt | grep -v "^INSTRUMENTATION_STATUS"
adb logcat -d -s BarkDoc:V BarkPrueba:V AndroidRuntime:E DEBUG:F chromium:E | cut -c1-1800 | tail -400
rm -rf fotos; adb pull /sdcard/Android/data/mx.digipyme.bark/files/fotos fotos >/dev/null || true
grep -q "OK (" salida.txt
