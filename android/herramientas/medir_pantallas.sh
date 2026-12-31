#!/bin/bash
# Cuánto tarda en abrir cada pantalla y qué tan parejo se desliza, en dos versiones y en el mismo teléfono, por turnos.
# Uso: medir_pantallas.sh antes=viejo.apk ahora=nuevo.apk   (necesita adb root: solo en emulador)
set -u; P=mx.digipyme.bark; R=/tmp/medidas.tsv; : > $R
adb root >/dev/null; sleep 3; adb wait-for-device; adb shell settings put global hide_error_dialogs 1
PANT="ui.MainActivity ui.AjustesActivity ui.BuscarActivity ui.NotasActivity ui.GuiaActivity musica.MusicaActivity limpieza.LimpiarActivity documentos.DocumentosActivity medios.MediosActivity medios.FotosActivity conectores.ConectoresActivity"
abre() { timeout 40 adb shell am start -W -n $P/$P.$1 2>/dev/null | tr -d '\r' | awk -F': ' '/^TotalTime/{print $2}'; }
for vuelta in 1 2; do for par in "$@"; do
  v=${par%%=*}; apk=${par#*=}; adb uninstall $P >/dev/null 2>&1; adb install -g "$apk" >/dev/null || exit 1
  adb shell "mkdir -p /data/data/$P/shared_prefs; echo '<map><boolean name=\"bienvenida\" value=\"true\" /><boolean name=\"atento\" value=\"false\" /></map>' > /data/data/$P/shared_prefs/bark.xml; U=\$(stat -c %u /data/data/$P); chown -R \$U:\$U /data/data/$P/shared_prefs; restorecon -R /data/data/$P" >/dev/null 2>&1
  adb shell cmd package compile -m speed -f $P >/dev/null; abre ui.MainActivity >/dev/null; sleep 4
  for i in 1 2 3 4 5 6; do adb shell am force-stop $P; sleep 1; echo -e "$v\ten frío\t$(abre ui.MainActivity)" >> $R; sleep 1; done
  for a in $PANT; do for i in 1 2 3 4; do adb shell input keyevent HOME; sleep 0.5; [ $a = ui.MainActivity ] || abre ui.MainActivity >/dev/null; sleep 0.4; t=$(abre $a); [ -n "$t" ] && echo -e "$v\t$a\t$t" >> $R; adb shell input keyevent BACK; sleep 0.3; done; done
  # Deslizar la principal y Ajustes.
  for a in ui.MainActivity ui.AjustesActivity; do adb shell am force-stop $P; abre $a >/dev/null; sleep 2; adb shell dumpsys gfxinfo $P reset >/dev/null
    for i in 1 2 3 4 5; do adb shell input swipe 500 1500 500 600 180; sleep 0.4; adb shell input swipe 500 600 500 1500 180; sleep 0.4; done
    adb shell dumpsys gfxinfo $P | tr -d '\r' | awk -v v=$v -v a=$a -F': ' '/^50th percentile/{sub("ms","",$2);print v"\tdeslizar 50% "a"\t"$2} /^90th percentile/{sub("ms","",$2);print v"\tdeslizar 90% "a"\t"$2}' >> $R; done
  adb shell am force-stop $P; abre ui.MainActivity >/dev/null; sleep 5; echo -e "$v\tmemoria MB\t$(adb shell dumpsys meminfo $P | awk '/TOTAL PSS/{print int($3/1024);exit}')" >> $R
  C0=$(adb shell "cat /proc/\$(pidof $P)/stat" | awk '{print $14+$15}'); sleep 10; C1=$(adb shell "cat /proc/\$(pidof $P)/stat" | awk '{print $14+$15}'); echo -e "$v\tprocesador quieto %\t$((C1-C0))0" | awk -F'\t' '{print $1"\t"$2"\t"$3/100}' >> $R
done; done
python3 - $R <<'P'
import sys,statistics as s,collections
d=collections.OrderedDict()
for l in open(sys.argv[1]):
    v,q,t=l.rstrip('\n').split('\t')
    try: d.setdefault(q,{}).setdefault(v,[]).append(float(t))
    except ValueError: pass
print('MEDIDAS (mediana; entre paréntesis, cuántas)')
for q,x in d.items(): print(f'{q:38s}','  '.join(f'{v}: {s.median(l):.0f} ({len(l)}) {sorted(l)}' for v,l in x.items()))
P
