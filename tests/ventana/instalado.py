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

# el instalador como lo ve la persona, en su propia ventana de PowerShell
consola = subprocess.Popen(["conhost.exe", "powershell", "-NoProfile", "-NoExit", "-Command", "Get-Content -Raw -Encoding UTF8 instalar.ps1 | Invoke-Expression"], creationflags=0x10)
time.sleep(6)
foto("58-instalador")
time.sleep(24)
foto("59-instalador-listo")
consola.kill()

# la pastilla de «siempre atento», con sus colores
pildora = subprocess.Popen([str(py), "-B", "-c", """
import threading, types
from interfaz.pildora import Pildora
m = types.SimpleNamespace(salir=threading.Event(), silenciado=threading.Event(), silenciar=lambda si: None, terminar=lambda: None)
p = Pildora(m)
for i, e in enumerate(('atento', 'capturando', 'pensando', 'hablando', 'silenciado')):
    p.raiz.after(1 + i * 3000, lambda e=e: p.mostrar_estado(e))
p.ejecutar()
"""], cwd=base)
time.sleep(4)
tiras = []
for _ in range(5):
    g = ImageGrab.grab()
    tiras.append(g.crop((g.width - 460, g.height - 150, g.width, g.height - 60)))
    time.sleep(3)
revisa("la pastilla sigue viva", pildora.poll() is None)
pildora.kill()
junta = tiras[0].resize((920, 900))
for i, t in enumerate(tiras):
    junta.paste(t.resize((920, 180)), (0, 180 * i))
junta.save(salida / "57-pastilla.png")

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

# Ctrl + Alt + B sobre otro programa y sobre una página
import ctypes
import tempfile
sys.path.insert(0, str(Path(".").resolve()))
from nucleo import mirada

u, casa = ctypes.windll.user32, Path(tempfile.mkdtemp())
(casa / "t.txt").write_text("Hola maestro, nesesito un dia mas para la tarea.", encoding="utf-8")
otro = subprocess.Popen(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", "tests/ventana/programa.ps1", str(casa / "t.txt"), str(Path("tests/muestras/qr_pagina.png").resolve()), str(casa / "o")])
for _ in range(200):
    if (casa / "o.hwnd").is_file():
        break
    time.sleep(.1)
time.sleep(1)
hwnd = int((casa / "o.hwnd").read_text())


def llama():
    mirada._teclas(0x11, 0x12, 0x42)
    t = time.monotonic()
    while time.monotonic() - t < 25:
        h = mirada.buscar_ventana("Bark encima")
        if h and u.IsWindowVisible(h):
            return h, time.monotonic() - t
        time.sleep(.05)
    return 0, 0


mirada.al_frente(hwnd)
time.sleep(.5)
h, t = llama()
time.sleep(4)
revisa("Ctrl+Alt+B saca a Bark encima", h, f"{t:.1f} s")
if h:
    revisa("queda sobre las demás", u.GetWindowLongW(h, -20) & 8 and mirada.ventana_actual() == h, f"{mirada.titulo_de(mirada.ventana_actual())} {mirada.rectangulo(h)}")
    revisa("la ventana de trabajo sigue siendo la otra", mirada.ventana_de_trabajo() == hwnd, mirada.titulo_de(mirada.ventana_de_trabajo()))
foto("62-encima")
mirada._teclas(0x1B)
time.sleep(1.5)
foto("62b-tras-esc")
revisa("Esc la esconde y regresa al programa", h and not u.IsWindowVisible(h) and mirada.ventana_actual() == hwnd, mirada.titulo_de(mirada.ventana_actual()))

# corregir de verdad: se llama, se escribe la orden y se acepta con el teclado
h, _ = llama()
time.sleep(1.5)
from escritorio.__main__ import ESTADO  # noqa: E402
import requests
d = json.loads((base / "bd_memoria/escritorio" / ESTADO).read_text(encoding="utf-8"))
r = requests.post(f"http://127.0.0.1:{d['puerto']}/{d['clave']}/pedir", json={"que": "e:pega", "datos": {"texto": "Hola maestro, necesito un día más."}}, timeout=20)
time.sleep(1)
sale = casa / "o"
revisa("Reemplazar escribe en el programa", sale.is_file() and sale.read_text(encoding="utf-8").strip() == "Hola maestro, necesito un día más.", r.text[:200] + (sale.read_text(encoding="utf-8")[:120] if sale.is_file() else ""))

pagina = casa / "p.html"
pagina.write_text("<meta charset=utf-8><title>Noticia</title><h1>Reforestarán el parque</h1><p>" + "El sábado 10 de enero plantarán doscientos árboles en el parque de la ciudad. " * 6 + "</p><a href='https://www.upt.edu.mx'>Más en www.upt.edu.mx/noticias</a><p>Informes: 775 123 4567 o hola@ejemplo.org", encoding="utf-8")
edge = next(x for x in (r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe", r"C:\Program Files\Microsoft\Edge\Application\msedge.exe") if Path(x).is_file())
subprocess.Popen([edge, f"--user-data-dir={casa / 'edge'}", "--no-first-run", "--window-size=1000,700", pagina.as_uri()])
time.sleep(8)
w2 = mirada.ventana_actual()
m = mirada.mirar(w2)
t = time.monotonic()
texto = mirada.leer(m)
revisa("lee una página de Edge", "doscientos árboles" in texto, f"{time.monotonic() - t:.2f} s, {len(texto)} letras, {m.titulo!r} {m.pagina!r} {texto[:200]!r}")
print("INSTALADO hallazgos", mirada.hallazgos(texto))
h2, t = llama()
time.sleep(3)
revisa("vuelve a salir sobre la página", h2 and h2 == h, f"{t:.2f} s")
foto("63-encima-pagina")
otro.kill()

# presentar: la hoja tapa toda la pantalla de Windows, también la barra de tareas, y Esc deja todo como estaba
subprocess.Popen(orden.replace("%1", str(Path("tests/muestras/fieles/diapositivas.pptx").resolve())), cwd=base)
v, t = 0, time.monotonic()
while time.monotonic() - t < 30 and not v:
    time.sleep(.5)
    v = next((x for x in (mirada.ventana_actual(), mirada.buscar_ventana("diapositivas.pptx")) if x and "diapositivas" in mirada.titulo_de(x)), 0)
time.sleep(4)
mirada.al_frente(v)
time.sleep(.6)
foto("66-antes-de-presentar")
antes, W, H = mirada.rectangulo(v), u.GetSystemMetrics(0), u.GetSystemMetrics(1)
mirada._teclas(0x74)  # F5
time.sleep(3)
foto("67-presentando")


def duena(x, y):
    from ctypes import wintypes as W2
    u.WindowFromPoint.argtypes, u.WindowFromPoint.restype = [W2.POINT], W2.HWND
    return u.GetAncestor(u.WindowFromPoint(W2.POINT(x, y)), 2)


puntos = [(3, 3), (W - 4, 3), (W // 2, 2), (3, H - 4), (W // 2, H - 3), (W - 4, H - 4), (W // 2, H // 2), (W - 200, 200), (W - 200, H - 120)]
revisa("al presentar no queda nada a la vista, ni la barra de tareas", v and all(duena(*q) == v for q in puntos), f"{[mirada.titulo_de(duena(*q)) for q in puntos]} {mirada.rectangulo(v)} {W}x{H}")
revisa("la agranda Bark, no el navegador con su letrero", mirada.rectangulo(v)[1] < 0, str(mirada.rectangulo(v)))
una = ImageGrab.grab()
orilla = {una.getpixel(q)[:3] for q in puntos[:3] + puntos[3:]}
mirada._teclas(0x27)  # flecha derecha
time.sleep(1.2)
dos = ImageGrab.grab()
revisa("la flecha derecha avanza", una.resize((64, 36)).tobytes() != dos.resize((64, 36)).tobytes(), str(orilla))
u.SetCursorPos(W // 2, H // 2)
u.mouse_event(8, 0, 0, 0, 0)
u.mouse_event(16, 0, 0, 0, 0)
time.sleep(1)
foto("68-menu-presentando")
mirada._teclas(0x1B)  # cierra el menú
time.sleep(.5)
mirada._teclas(0x1B)
time.sleep(2)
foto("69-despues-de-presentar")
revisa("Esc regresa la ventana como estaba", mirada.rectangulo(v) == antes and not u.GetWindowLongW(v, -20) & 8, f"{antes} {mirada.rectangulo(v)}")

# una alarma y un aviso de verdad: los pone Bark, los despierta Windows
from datetime import datetime, timedelta
python = str(py.with_name("python.exe"))
quita = subprocess.run([python, "-B", "-c", """
from datetime import datetime, timedelta
from nucleo import dia, reloj
c = datetime.now() + timedelta(seconds=100)
c = c.replace(second=0)
dia.poner_alarma(c.hour * 60 + c.minute, nombre='Escuela', sonido='bark:campana')
dia.poner_aviso(c - timedelta(seconds=15), 'Sacar la ropa de la lavadora')
print('programado', reloj.programar(), c)
"""], cwd=base, capture_output=True, text=True, encoding="utf-8", errors="replace")
revisa("deja la alarma en Windows", "programado True" in quita.stdout, (quita.stdout + quita.stderr)[-700:])
print("INSTALADO tarea", subprocess.run(["schtasks", "/Query", "/TN", "Bark\\Alarmas", "/FO", "LIST"], capture_output=True, text=True, errors="replace").stdout.replace("\n", " | ")[:400])
h, t = 0, time.monotonic()
while time.monotonic() - t < 130 and not h:
    time.sleep(.5)
    h = u.FindWindowW(None, "Bark: alarma")
sono = datetime.now()
time.sleep(4)
revisa("la alarma aparece sola a su hora", h and sono.second < 15, sono.isoformat())
foto("64-alarma")
if h:
    mirada._teclas(0x20)  # cinco minutos más
    time.sleep(3)
    revisa("«5 minutos más» la vuelve a poner", not u.IsWindowVisible(h) and "luego" in (base / "bd_memoria/alarmas.json").read_text(encoding="utf-8"), (base / "bd_memoria/alarmas.json").read_text(encoding="utf-8")[:400])
    foto("65-aviso")

p = subprocess.Popen([str(py), "-B", str(base / "iniciar_bark.pyw")], cwd=base)
time.sleep(28)
revisa("Bark abre y sigue abierto", p.poll() is None, (base / "bd_memoria/registros/bark_error.log").read_text(encoding="utf-8")[-900:] if (base / "bd_memoria/registros/bark_error.log").is_file() else "")
foto("61-bark")
p.kill()
sys.exit(0 if bien else 1)
