"""Abre el Bark que dejó instalar.ps1, como lo haría la persona, y toma fotos de la pantalla de Windows."""

import json
import subprocess
import sys
import time
import winreg as w
from pathlib import Path

from PIL import ImageGrab

base, salida = Path(sys.argv[1]), Path(sys.argv[2])
salida.mkdir(exist_ok=True)
bien = True


def revisa(que, ok, detalle=""):
    global bien
    bien &= bool(ok)
    print("INSTALADO", "bien " if ok else "MAL  ", que, detalle, flush=True)


def foto(nombre):
    ImageGrab.grab().save(salida / f"{nombre}.png")


py = base / ".venv/Scripts/pythonw.exe"
revisa("quedó la versión", json.loads((base / "version.json").read_text(encoding="utf-8"))["version"] == "0.9.9")
revisa("tiene su propio Python", py.is_file())
r = subprocess.run([str(py.with_name("python.exe")), "-B", "-c", "import main; from interfaz import ui; from escritorio import servidor; print('importa')"], cwd=base, capture_output=True, text=True)
revisa("carga completo", "importa" in r.stdout, r.stderr[-900:])

# clic derecho › Abrir con Bark, con la orden que quedó en el registro
with w.OpenKey(w.HKEY_CURRENT_USER, r"Software\Classes\*\shell\Bark\command") as k:
    orden = w.QueryValueEx(k, "")[0]
doc = Path("android/app/src/androidTest/assets/documentos/base.docx").resolve()
subprocess.Popen(orden.replace("%1", str(doc)), cwd=doc.parent)
estado = None
for _ in range(60):
    time.sleep(.5)
    estado = next(iter((base / "bd_memoria").rglob("servidor.json")), None) or next(iter((base / "bd_memoria/escritorio").glob("*.json")), None)
    if estado:
        break
time.sleep(9)
revisa("«Abrir con Bark» levanta el editor", estado, str(estado))
foto("60-abrir-con-bark")

p = subprocess.Popen([str(py), "-B", str(base / "iniciar_bark.pyw")], cwd=base)
time.sleep(28)
revisa("Bark abre y sigue abierto", p.poll() is None, (base / "bd_memoria/registros/bark_error.log").read_text(encoding="utf-8")[-900:] if (base / "bd_memoria/registros/bark_error.log").is_file() else "")
foto("61-bark")
p.kill()
sys.exit(0 if bien else 1)
