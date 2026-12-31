import ctypes, subprocess, sys, time
from ctypes import wintypes as W
from pathlib import Path
sys.path.insert(0, '.')
from PIL import ImageGrab
from nucleo import mirada
u = ctypes.windll.user32; S = Path('salida'); S.mkdir(exist_ok=True)
def foto(n): ImageGrab.grab().save(S / f'{n}.png')
log = open('escr.log', 'w')
subprocess.Popen([sys.executable, '-m', 'escritorio', str(Path('tests/muestras/fieles/diapositivas.pptx').resolve())], stdout=log, stderr=log)
v = 0
for _ in range(80):
    time.sleep(.5); v = mirada.buscar_ventana('diapositivas.pptx')
    if v: break
time.sleep(4)
print('ventana', v, mirada.titulo_de(v), mirada.rectangulo(v), 'zoom', u.IsZoomed(v), u.GetSystemMetrics(0), u.GetSystemMetrics(1), 'maxtrack', u.GetSystemMetrics(59), u.GetSystemMetrics(60))
def hijos(h):
    r = []
    @ctypes.WINFUNCTYPE(W.BOOL, W.HWND, W.LPARAM)
    def ve(x, _):
        n = ctypes.create_unicode_buffer(60); u.GetClassNameW(W.HWND(x), n, 60); r.append((n.value, bool(u.IsWindowVisible(W.HWND(x))), mirada.rectangulo(x))); return True
    u.EnumChildWindows(W.HWND(h), ve, 0); return r
print(hijos(v))
for flags in (0x0460, 0x0060):
    for alto in (800, 900):
        ok = mirada._u.SetWindowPos(v, W.HWND(-1), -8, -40, 1040, alto, flags); time.sleep(.4)
        print(hex(flags), alto, 'ok', ok, mirada.rectangulo(v), hijos(v))
mirada._u.SetWindowPos(v, W.HWND(-2), 0, 0, 900, 700, 0x60); time.sleep(.5)
print('presentar', mirada.presentar(v), mirada.rectangulo(v), hijos(v)); time.sleep(1); foto('p1')
