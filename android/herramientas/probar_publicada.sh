#!/bin/bash
# La app, tal como sale, contra la versión que está publicada en GitHub. Solo en emulador.
# Uso: probar_publicada.sh igual.apk vieja.apk 0.12.0   (igual: el mismo código que la publicada; vieja: uno menos)
# Las dos van firmadas con la llave de pruebas, así que al final Android debe rechazar la publicada por ser de otra firma:
# eso solo pasa si bajó de GitHub, se armó completa y dio la misma huella.
set -u; cd "$(dirname "$0")/.."; P=mx.digipyme.bark; V=$3; rm -rf fotos; mkdir -p fotos; mal=0
di() { echo "PUBLICADA: $*"; }; falla() { di "MAL: $*"; mal=1; }
source <(sed -n '/^codigo()/,/^abre()/p' herramientas/probar_version.sh)
limpia() { adb uninstall $P >/dev/null 2>&1; adb install -g "$1" || exit 1; adb shell "mkdir -p /data/data/$P/shared_prefs; echo '<map><boolean name=\"bienvenida\" value=\"true\" /><boolean name=\"atento\" value=\"false\" /></map>' > /data/data/$P/shared_prefs/bark.xml; U=\$(stat -c %u /data/data/$P); chown -R \$U:\$U /data/data/$P/shared_prefs; restorecon -R /data/data/$P"; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; }
adb root >/dev/null; sleep 3; adb wait-for-device; adb shell settings put global hide_error_dialogs 1; adb logcat -c

limpia "$1"; di "instalada la $(codigo)"; abre; espera "Es la más nueva" 40 && di "dice que ya es la más nueva" || falla "no dijo que es la más nueva"; foto 1_igual
limpia "$2"; N=$(codigo); di "instalada la $N"; abre; espera "Hay una versión nueva: $V" 40 && di "encontró la $V" || falla "no encontró la $V"
espera 'Bajo .* de ' 60; grep -o 'text="[^"]*Bajo [^"]*' /tmp/v.xml | cut -c7-; foto 2_hay_nueva
T=$(date +%s); actualiza
for _ in $(seq 60); do ve; grep -q "no aceptó\|no pudo instalarla\|bloqueó\|dañado\|No pude\|sin internet" /tmp/v.xml && break; toca "Update|Actualizar app" >/dev/null; sleep 2; done; foto 3_final
di "terminó en $(($(date +%s) - T)) s"; adb logcat -d -s Bark:V AndroidRuntime:E | tail -30
adb logcat -d -s Bark:V | grep -q "INSTALL_FAILED_UPDATE_INCOMPATIBLE" && di "bajó completa de GitHub y con la huella correcta; Android la rechazó por la firma, como debe" || falla "no llegó hasta la instalación"
[ "$(codigo)" = "$N" ] || falla "cambió de versión"
[ $mal = 0 ] && di "TODO BIEN"; exit $mal
