#!/bin/bash
# La versión publicada de antes se actualiza a la última, con el GitHub de verdad. Solo en emulador.
# Uso: probar_publicada.sh 0.12.0
set -u; cd "$(dirname "$0")/.."; P=mx.digipyme.bark; rm -rf fotos; mkdir -p fotos; S=https://github.com/mesudadedillo-jpg/BARK/releases
di() { echo "PUBLICADA: $*"; }; falla() { di "MAL: $*"; adb logcat -d -s Bark:V AndroidRuntime:E | tail -40; exit 1; }
eval "$(sed -n '/^codigo()/,/^abre()/p' herramientas/probar_version.sh)"
curl -sSL -o /tmp/vieja.apk "$S/download/v$1/Bark-$1.apk"; quiero=$(curl -sSL "$S/latest/download/bark.json" | python3 -c "import json,sys; print(json.load(sys.stdin)['codigo'])")
adb root >/dev/null; sleep 3; adb wait-for-device; adb shell settings put global hide_error_dialogs 1; adb uninstall $P >/dev/null 2>&1
adb install -g /tmp/vieja.apk || falla "el emulador no aceptó la versión publicada"
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; di "empieza en $(codigo) y debe llegar a $quiero"
adb shell "mkdir -p /data/data/$P/shared_prefs; echo '<map><boolean name=\"bienvenida\" value=\"true\" /><boolean name=\"atento\" value=\"false\" /></map>' > /data/data/$P/shared_prefs/bark.xml; U=\$(stat -c %u /data/data/$P); chown -R \$U:\$U /data/data/$P/shared_prefs; restorecon -R /data/data/$P"
abre; espera 'Bajo .* de ' 90 || { foto 1_busca; falla "no calculó cuánto baja"; }; foto 1_hay_nueva; grep -o 'text="[^"]*Bajo [^"]*"' /tmp/v.xml; T=$(date +%s); actualiza
for _ in $(seq 60); do [ "$(codigo)" = "$quiero" ] && break; ve; grep -o 'text="[^"]*\(todavía\|ya no está\|cortó\|dañado\|falló\|no aceptó\)[^"]*"' /tmp/v.xml && { foto 2_falla; falla "no se actualizó"; }; toca "Update|Actualizar app" >/dev/null; sleep 1; done
[ "$(codigo)" = "$quiero" ] || { foto 2_falla; falla "sigue en $(codigo)"; }
di "llegó a $(codigo) en $(($(date +%s) - T)) s"; sleep 3; abre; sleep 6; foto 3_ya_nueva; adb logcat -d -s Bark:V | grep versión | tail -3; di "TODO BIEN"
