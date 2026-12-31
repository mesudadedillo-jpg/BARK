#!/bin/bash
# Solo las pruebas de documentos, en el emulador o teléfono conectado. Con argumentos: nombres de métodos. CLASE=PruebaPresentar corre las de presentar y archivos pesados.
cd "$(dirname "$0")/.."
adb install -r -g app/build/outputs/apk/debug/app-debug.apk && adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed; adb logcat -G 8M; adb logcat -c
C=mx.digipyme.bark.${CLASE:-PruebaDocumentos}; [ -n "$1" ] && C=$(printf "$C#%s," "$@" | sed 's/,$//')
adb logcat -s BarkDoc:V BarkPrueba:V AndroidRuntime:E DEBUG:F & L=$!
timeout 1300 adb shell am instrument -w -r -e class $C mx.digipyme.bark.test/androidx.test.runner.AndroidJUnitRunner | tee salida.txt | grep -v "^INSTRUMENTATION_STATUS"
kill $L 2>/dev/null
rm -rf fotos; timeout 120 adb pull /sdcard/Android/data/mx.digipyme.bark/files/fotos fotos >/dev/null || true
grep -q "OK (" salida.txt
