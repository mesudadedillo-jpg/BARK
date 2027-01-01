#!/bin/bash
# Bark se actualiza de verdad, de una versión a la siguiente, con un sitio de versiones en esta computadora. Solo en emulador.
# Uso: probar_version.sh vieja.apk nueva.apk   (la nueva es la 0.15.0, código 16)
set -u; cd "$(dirname "$0")/.."; P=mx.digipyme.bark; W=/tmp/sitio; rm -rf fotos; mkdir -p fotos; mal=0
di() { echo "VERSION: $*"; }; falla() { di "MAL: $*"; mal=1; }
B=$(ls -d "$ANDROID_HOME"/build-tools/* | tail -1)
arma() { mkdir -p "$W/$1/releases/latest/download" "$W/$1/releases/download/v0.15.0"; python3 herramientas/publicar.py "$2" "$W/$1/x" 16 0.15.0; mv "$W/$1/x/bark.json" "$W/$1/releases/latest/download/"; mv "$W/$1/x/Bark-0.15.0.apk" "$W/$1/releases/download/v0.15.0/"; }
rm -rf $W; arma bueno "$2"; mkdir -p $W/nada
# A medias: ya está el aviso, pero el archivo todavía no, como cuando se publica antes de acabar de subir.
arma medias "$2"; mv "$W/medias/releases/download/v0.15.0/Bark-0.15.0.apk" /tmp/tarde.apk
# Dañado: el aviso es el bueno, pero el archivo llega con otra cosa adentro.
arma danado "$2"; python3 -c "
f=open('$W/danado/releases/download/v0.15.0/Bark-0.15.0.apk','r+b'); f.seek(0,2); n=f.tell(); f.seek(0); b=bytearray(f.read(4096)); f.seek(0); f.write(bytes(x^255 for x in b)); f.seek(n-70000); b=f.read(70000); f.seek(n-70000); f.write(bytes(x^255 for x in b))"
# De otro autor: bien hecho, pero firmado con otra llave.
keytool -genkeypair -keystore /tmp/otra.jks -storepass android -keypass android -alias x -keyalg RSA -keysize 2048 -validity 100 -dname CN=Otro 2>/dev/null
"$B/apksigner" sign --ks /tmp/otra.jks --ks-pass pass:android --out /tmp/otra.apk "$2"; arma otro /tmp/otra.apk
cat > /tmp/sirve.py <<'P'
import http.server,os,re,sys
os.chdir('/tmp/sitio')
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def do_GET(s):
        f='.'+s.path
        if '..' in f or not os.path.isfile(f): s.send_response(404); s.send_header('Content-Length','0'); s.end_headers(); return
        n=os.path.getsize(f); r=re.match(r'bytes=(\d+)-(\d+)',s.headers.get('Range') or ''); a,b=(int(r[1]),min(int(r[2]),n-1)) if r else (0,n-1)
        s.send_response(206 if r else 200); s.send_header('Content-Length',str(b-a+1)); r and s.send_header('Content-Range',f'bytes {a}-{b}/{n}'); s.end_headers()
        with open(f,'rb') as x: x.seek(a); s.wfile.write(x.read(b-a+1))
        print('SIRVE',s.path,b-a+1,flush=True)
    def log_message(s,*a): pass
http.server.ThreadingHTTPServer(('127.0.0.1',8099),H).serve_forever()
P
python3 /tmp/sirve.py > /tmp/sirve.log 2>&1 & S=$!; trap 'kill $S' EXIT
adb root >/dev/null; sleep 3; adb wait-for-device; adb shell settings put global hide_error_dialogs 1; adb reverse tcp:8099 tcp:8099
adb uninstall $P >/dev/null 2>&1; adb install -g "$1" || exit 1
codigo() { adb shell dumpsys package $P | tr -d '\r' | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -1; }
pref() { adb shell cat /data/data/$P/shared_prefs/bark.xml | tr -d '\r'; }
sitio() { adb shell am force-stop $P; adb shell "mkdir -p /data/data/$P/shared_prefs; echo '<map><boolean name=\"bienvenida\" value=\"true\" /><boolean name=\"atento\" value=\"false\" /><string name=\"nombre\">Prueba</string><string name=\"version_sitio\">http://127.0.0.1:8099/$1</string></map>' > /data/data/$P/shared_prefs/bark.xml; U=\$(stat -c %u /data/data/$P); chown -R \$U:\$U /data/data/$P/shared_prefs; restorecon -R /data/data/$P" >/dev/null 2>&1; }
foto() { adb exec-out screencap -p > "fotos/$1.jpg"; }
# Si el inicio del emulador se atora y tapa la pantalla con su aviso, se le da «Wait»; si fuera Bark, la prueba falla.
ve() { adb shell uiautomator dump /sdcard/v.xml >/dev/null 2>&1; adb shell cat /sdcard/v.xml | tr -d '\r' > /tmp/v.xml; if grep -q "isn&apos;t responding\|isn't responding" /tmp/v.xml && ! grep -q "Bark isn" /tmp/v.xml; then toca Wait; sleep 1; fi; }
hay() { ve; grep -q "$1" /tmp/v.xml; }
espera() { local f=$(($(date +%s) + $2)); while [ "$(date +%s)" -lt $f ]; do hay "$1" && return 0; sleep 0.5; done; return 1; }
toca() { python3 - "$1" <<'P'
import re,subprocess,sys
t=open('/tmp/v.xml',encoding='utf-8').read()
for n in re.findall(r'<node [^>]*>',t):
    if re.search(r' text="(?:%s)"'%sys.argv[1],n):
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); subprocess.run(['adb','shell','input','tap',str((a[0]+a[2])//2),str((a[1]+a[3])//2)]); sys.exit(0)
sys.exit(1)
P
}
# A veces el emulador entra por red de datos: Bark pregunta antes de gastarlos.
# Al saber cuánto baja, el renglón crece y mueve el botón: se espera a eso para no tocar donde ya no está.
actualiza() { espera 'Bajo .* de ' 30; sleep 1; ve; toca Actualizar; for _ in 1 2 3; do sleep 1; ve; if grep -q "Bajar con datos" /tmp/v.xml; then foto 9_con_datos; toca "Bajar con datos"; di "preguntó por los datos"; return; fi; grep -q 'text="Actualizar"' /tmp/v.xml || return; done; }
abre() { adb shell am start -n $P/$P.ui.AjustesActivity --es ir version >/dev/null; }

di "empieza en $(codigo)"
sitio nada; abre; espera "Es la más nueva" 25 || falla "sin versión publicada no lo dijo"; foto 1_al_dia
sitio bueno; abre; espera "Dar permiso" 40 || falla "no pidió permiso"; sleep 1; foto 2_permiso
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow

sitio medias; abre; espera 'text="Actualizar"' 60 || falla "no ofreció la que está a medias"; actualiza; espera "todavía no está completa" 60 || falla "no dijo que faltaba el archivo"; foto 2b_a_medias; [ "$(codigo)" = 15 ] || falla "instaló la que está a medias"
sitio danado; abre; espera 'text="Actualizar"' 60 || falla "no ofreció la dañada"; actualiza; espera "dañado" 60 || falla "no dijo que llegó dañada"; foto 3_danada; [ "$(codigo)" = 15 ] || falla "instaló la dañada"
sitio otro; abre; espera 'text="Actualizar"' 60 || falla "no ofreció la de otra firma"; actualiza; sleep 2
for _ in $(seq 20); do ve; grep -q "no aceptó\|no pudo instalarla\|No se instaló\|bloqueó" /tmp/v.xml && break; toca "Update|Actualizar app" >/dev/null; sleep 1; done; foto 4_otra_firma; grep -q "no aceptó\|no pudo instalarla\|bloqueó" /tmp/v.xml || falla "no explicó la de otra firma"; [ "$(codigo)" = 15 ] || falla "instaló la de otra firma"

# Android pide confirmar si la app intentó instalarse otra vez hace menos de 30 segundos; pasado ese rato debe entrar sola.
sleep 35
sitio bueno; : > /tmp/sirve.log; abre; espera 'Bajo .* de ' 60 || falla "no calculó cuánto baja"; espera 'text="Actualizar"' 5; foto 5_hay_nueva; ventana=no; T=$(date +%s); actualiza
for _ in $(seq 20); do foto 6_bajando; [ "$(codigo)" = 16 ] && break; ve; [ "$(codigo)" = 16 ] && break; toca "Update|Actualizar app" >/dev/null && ventana=si; sleep 1; done
[ "$(codigo)" = 16 ] && di "actualizada a $(codigo) en $(($(date +%s) - T)) s, ventana de Android: $ventana" && { [ $ventana = no ] || falla "Android pidió confirmar"; } || falla "sigue en $(codigo)"
di "bajó $(awk '/\.apk/{s+=$3}END{printf "%.1f", s/1e6}' /tmp/sirve.log) MB de $(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$2")/1e6}") MB"
pref | grep -q '"nombre">Prueba<' && di "los ajustes siguen" || falla "se perdieron los ajustes"
sleep 4; adb shell dumpsys notification --noredact | grep -q "Bark ya es la versión 0.15.0" && di "avisó que ya es la nueva" || falla "no avisó"
adb shell cmd statusbar expand-notifications; sleep 2; foto 7_aviso; adb shell cmd statusbar collapse; abre; espera "Qué trae la 0.15.0" 25 || falla "no abre bien la nueva"; foto 8_ya_nueva
adb logcat -d -s Bark:V AndroidRuntime:E | tail -60; cat /tmp/sirve.log | tail -12
[ $mal = 0 ] && di "TODO BIEN"; exit $mal
