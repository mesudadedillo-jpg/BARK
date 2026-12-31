"""Hace sonar las alarmas y enseña los avisos a su hora, aunque Bark esté cerrado.

Lo despierta el Programador de tareas de Windows (dos tareas en la carpeta «Bark»: Alarmas, que también saca a la PC de la suspensión,
y Avisos). Cada vez que algo cambia se vuelven a escribir con lo que sigue; si ya no hay nada, se quitan.

    python -m nucleo.reloj                 lo que toque en este momento
    python -m nucleo.reloj --aviso TEXTO   un aviso ahora
    python -m nucleo.reloj --prueba SONIDO la pantalla de la alarma, para verla
"""

from __future__ import annotations

import ctypes
import json
import math
import os
import subprocess
import sys
import tempfile
import threading
import time
from datetime import datetime, timedelta
from xml.sax.saxutils import escape

from config import config
from nucleo import dia, pantalla

ES_WINDOWS = sys.platform == "win32"
_SIN_VENTANA = getattr(subprocess, "CREATE_NO_WINDOW", 0)
SONIDOS = os.path.join(config.CARPETA_BASE, "escritorio", "datos", "sonidos")
#: Después de tanto, ya no suena: se avisa que se pasó.
TARDE = 10 * 60
FONDO, PANEL, LINEA, TEXTO, SUAVE = pantalla.FONDO, pantalla.PANEL, pantalla.LINEA, pantalla.TEXTO, pantalla.SUAVE


# ------------------------------------------------------------ la cita con Windows
def _xml(cuando: list[datetime], despierta: bool) -> str:
    py = os.path.join(os.path.dirname(sys.executable), "pythonw.exe")
    veces = "".join(f"<TimeTrigger><StartBoundary>{c.isoformat(timespec='seconds')}</StartBoundary><Enabled>true</Enabled></TimeTrigger>" for c in sorted(set(cuando))[:40])
    return ('<?xml version="1.0" encoding="UTF-16"?><Task version="1.3" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task"><RegistrationInfo><Description>Hace sonar tus alarmas y avisos de Bark.</Description></RegistrationInfo>'
            f'<Triggers>{veces}</Triggers><Principals><Principal id="A"><LogonType>InteractiveToken</LogonType><RunLevel>LeastPrivilege</RunLevel></Principal></Principals>'
            "<Settings><MultipleInstancesPolicy>Parallel</MultipleInstancesPolicy><DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries><StopIfGoingOnBatteries>false</StopIfGoingOnBatteries><StartWhenAvailable>true</StartWhenAvailable>"
            f"<WakeToRun>{str(despierta).lower()}</WakeToRun><ExecutionTimeLimit>PT2H</ExecutionTimeLimit><Priority>4</Priority></Settings>"
            f'<Actions Context="A"><Exec><Command>{escape(py if os.path.isfile(py) else sys.executable)}</Command><Arguments>-B -m nucleo.reloj</Arguments><WorkingDirectory>{escape(config.CARPETA_BASE)}</WorkingDirectory></Exec></Actions></Task>')


def programar() -> bool:
    """Deja en Windows lo que sigue. False si no se pudo (entonces solo suena con Bark abierto)."""
    if not ES_WINDOWS or os.environ.get("BARK_SIN_TAREAS"):
        return False
    sigue, bien = dia.siguientes(datetime.now()), True
    for nombre, cuando, despierta in (("Alarmas", [c for c, de, _ in sigue if de == "alarma"], True), ("Avisos", [c for c, de, _ in sigue if de != "alarma"], False)):
        tn = f"Bark\\{nombre}"
        if not cuando:
            subprocess.run(["schtasks", "/Delete", "/TN", tn, "/F"], capture_output=True, creationflags=_SIN_VENTANA, timeout=30)
            continue
        f, ruta = tempfile.mkstemp(".xml", "bark_")
        try:
            with os.fdopen(f, "w", encoding="utf-16") as a:
                a.write(_xml(cuando, despierta))
            r = subprocess.run(["schtasks", "/Create", "/TN", tn, "/XML", ruta, "/F"], capture_output=True, creationflags=_SIN_VENTANA, timeout=30)
            if r.returncode:
                print(f"[RELOJ] {nombre}: {r.stderr.decode('mbcs', 'replace').strip()}")
                bien = False
        finally:
            os.unlink(ruta)
    return bien


_espera: threading.Timer | None = None


def cambio() -> None:
    """Algo cambió en el día: se vuelve a programar en un momento, una sola vez aunque cambien muchas cosas."""
    global _espera
    if _espera:
        _espera.cancel()
    _espera = threading.Timer(0.4, programar)
    _espera.start()


# ------------------------------------------------------------ qué toca
def vencidos(ahora: datetime | None = None) -> list[dict]:
    """[{de, id, titulo, texto, cuando, tarde}] lo que tocaba desde la última vez. Lo saca de la lista: solo sale una vez."""
    ahora = ahora or datetime.now()
    ruta = os.path.join(config.CARPETA_BD, "reloj.json")
    try:
        with open(ruta, encoding="utf-8") as f:
            hasta = max(datetime.fromisoformat(json.load(f)["hasta"]), ahora - timedelta(days=2))
    except (OSError, ValueError, KeyError, TypeError):
        hasta = ahora - timedelta(minutes=2)
    if hasta >= ahora:
        hasta = ahora - timedelta(seconds=1)
    r, vistos = [], set()
    for cuando, de, id_ in dia.siguientes(hasta, 400):
        if cuando > ahora + timedelta(seconds=2) or (de, id_) in vistos:
            continue
        vistos.add((de, id_))
        tarde = (ahora - cuando).total_seconds() > TARDE
        x = {"de": de, "id": id_, "cuando": cuando, "tarde": tarde}
        if de == "alarma":
            a = next(a for a in dia.ALARMAS.leer() if a["id"] == id_)
            dia.cambiar(dia.ALARMAS, id_, luego=[o for o in a.get("luego", []) if datetime.fromisoformat(o) > ahora], activa=bool(a["dias"]) or bool(a.get("fecha") and dia.proxima(a, ahora)))
            x.update(titulo=a["nombre"] or "Alarma", texto="", sonido=a["sonido"])
        elif de == "aviso":
            a = next(a for a in dia.AVISOS.leer() if a["id"] == id_)
            dia.quitar(dia.AVISOS, id_)
            x.update(titulo="Recordatorio", texto=a["texto"])
        elif de == "plan":
            x.update(titulo="Toca en tu plan", texto=next(p for p in dia.PASOS.leer() if p["id"] == id_)["texto"])
        else:
            from conectores.productividad import EVENTOS
            x.update(titulo="En 10 minutos", texto=next(e for e in EVENTOS.leer() if e["id"] == id_)["titulo"])
        r.append(x)
    os.makedirs(os.path.dirname(ruta), exist_ok=True)
    with open(ruta, "w", encoding="utf-8") as f:
        json.dump({"hasta": ahora.isoformat()}, f)
    return r


class _Turno:
    """Dos avisos a la misma hora abren dos procesos: solo uno saca lo que toca."""
    def __enter__(self):
        self.h = None
        if ES_WINDOWS:
            ctypes.windll.kernel32.CreateMutexW.restype = ctypes.c_void_p
            self.h = ctypes.windll.kernel32.CreateMutexW(None, False, "Local\\BarkReloj")
            ctypes.windll.kernel32.WaitForSingleObject(ctypes.c_void_p(self.h), 15000)

    def __exit__(self, *_):
        if self.h:
            ctypes.windll.kernel32.ReleaseMutex(ctypes.c_void_p(self.h))
            ctypes.windll.kernel32.CloseHandle(ctypes.c_void_p(self.h))


# ------------------------------------------------------------ que se oiga
def ruta_sonido(s: str) -> str:
    """El archivo de «bark:campana» o de una canción suya; si ya no está, el de siempre."""
    f = os.path.join(SONIDOS, s.removeprefix("bark:") + ".wav") if s.startswith("bark:") else s
    return f if os.path.isfile(f) else os.path.join(SONIDOS, "amanecer.wav")


class Volumen:
    """El volumen general de Windows, para que una alarma no se quede callada por estar en silencio. Al terminar regresa a como estaba."""

    def __init__(self):
        self.o = None
        try:
            from nucleo.mirada import _guid, _objeto, _pide, _o, _P
            self._pide = _pide
            try:
                _o.CoInitializeEx(None, 0)
            except OSError:
                pass
            e = _P()
            _o.CoCreateInstance(ctypes.byref(_guid("BCDE0395-E52F-467C-8E3D-C4579291692E")), None, 23, ctypes.byref(_guid("A95664D2-9614-4F35-A746-DE8DB63617E6")), ctypes.byref(e))
            d = _objeto(e, 4, 0, 1, tipos=(ctypes.c_int, ctypes.c_int))
            self.o = _objeto(d, 3, ctypes.byref(_guid("5CDF2C82-841E-4546-9722-0CF74078229A")), 23, None, tipos=(_P, ctypes.c_uint32, _P))
            v, m = ctypes.c_float(), ctypes.c_int()
            _pide(self.o, 9, ctypes.byref(v), tipos=(_P,))
            _pide(self.o, 15, ctypes.byref(m), tipos=(_P,))
            self.antes = v.value, m.value
        except Exception as error:  # noqa: BLE001 - sin bocinas
            print(f"[RELOJ] volumen: {error}")
            self.o = None

    def _pon(self, v: float, mudo: int) -> None:
        self._pide(self.o, 7, ctypes.c_float(v), None, tipos=(ctypes.c_float, ctypes.c_void_p))
        self._pide(self.o, 14, mudo, None, tipos=(ctypes.c_int, ctypes.c_void_p))

    def subir(self, minimo: float = 0.4) -> None:
        if self.o and (self.antes[1] or self.antes[0] < minimo):
            self._pon(max(minimo, self.antes[0]), 0)

    def regresar(self) -> None:
        if self.o and (self.antes[1] or self.antes[0] < 0.4):
            self._pon(*self.antes)


class Sonido:
    """Repite un archivo y empieza quedito. MCI toca mp3, wav y wma; si no puede, winsound repite el de Bark."""

    def __init__(self, archivo: str, repite: bool = True, sube: float = 30):
        self.vivo, self.archivo, self.repite, self.sube = True, archivo, repite, sube
        self.toca = ""  # con qué está sonando, para las pruebas
        self.h = threading.Thread(target=self._corre, daemon=True)
        self.h.start()

    def _corre(self) -> None:
        import winsound
        mci = lambda o: ctypes.windll.winmm.mciSendStringW(o, None, 0, None)
        v = Volumen()
        try:
            if self.repite:
                v.subir()
            if mci(f'open "{self.archivo}" type mpegvideo alias bark') == 0 and mci("setaudio bark volume to 150") == 0 and mci("play bark" + (" repeat" if self.repite else "")) == 0:
                self.toca, t = "mci", time.monotonic()
                while self.vivo:
                    n = min(1.0, 0.15 + (time.monotonic() - t) / self.sube) if self.sube else 1
                    mci(f"setaudio bark volume to {int(n * 1000)}")
                    time.sleep(0.3)
            else:
                f = self.archivo if self.archivo.lower().endswith(".wav") else ruta_sonido("bark:amanecer")
                self.toca = "winsound"
                winsound.PlaySound(f, winsound.SND_FILENAME | winsound.SND_ASYNC | (winsound.SND_LOOP if self.repite else 0))
                while self.vivo:
                    time.sleep(0.2)
                winsound.PlaySound(None, 0)
        except Exception as error:  # noqa: BLE001
            print(f"[RELOJ] sonido: {error}")
        finally:
            mci("close bark")
            if self.repite:
                v.regresar()

    def callar(self) -> None:
        self.vivo = False
        self.h.join(2)


# ------------------------------------------------------------ lo que se ve
def _abrir_dia() -> None:
    from conectores import ventanas
    threading.Thread(target=lambda: ventanas._pagina("dia"), daemon=True).start()


class Tarjetas:
    """Avisos en una esquina, uno sobre otro, sin quitarle el teclado a lo que estés haciendo."""

    def __init__(self, tk, raiz, al_vaciar):
        self.tk, self.raiz, self.vacia, self.l = tk, raiz, al_vaciar, []

    def poner(self, titulo: str, texto: str, botones, dura: int = 0) -> None:
        from tkinter import font
        tk = self.tk
        k = pantalla.escala(self.raiz)
        fondo = pantalla.ALTO
        w = tk.Toplevel(self.raiz, bg=fondo)
        w.overrideredirect(True)
        w.attributes("-topmost", True)
        pantalla.hacer_placa(w, int(13 * k), fondo)
        d = tk.Frame(w, bg=fondo)
        d.pack(fill="both", expand=True, padx=int(20 * k), pady=int(16 * k))
        arriba = tk.Frame(d, bg=fondo)
        arriba.pack(fill="x")
        try:
            from PIL import ImageTk
            w.logo = ImageTk.PhotoImage(pantalla.logo(int(24 * k), fondo=fondo), master=w)
            tk.Label(arriba, image=w.logo, bg=fondo, bd=0).pack(side="left", padx=(0, int(9 * k)))
        except Exception:  # noqa: BLE001 - sin Pillow sale sin logo
            pass
        tk.Label(arriba, text=titulo, bg=fondo, fg=LINEA, font=(pantalla.TECNICA, 11)).pack(side="left")
        cierra = tk.Label(arriba, text="✕", bg=fondo, fg=SUAVE, font=("Segoe UI", 10), cursor="hand2")
        cierra.pack(side="right")
        cierra.bind("<Button-1>", lambda _: self.quitar(w))
        tk.Label(d, text=texto, bg=fondo, fg=TEXTO, font=("Segoe UI", 12), wraplength=int(330 * k), justify="left", anchor="w").pack(fill="x", pady=(int(8 * k), int(14 * k)))
        f = tk.Frame(d, bg=fondo)
        f.pack(fill="x")
        letra = font.Font(root=w, family="Segoe UI Semibold", size=10)
        for i, (t, hace) in enumerate(botones):
            an, al = letra.measure(t) + int(36 * k), int(36 * k)
            b = tk.Canvas(f, width=an, height=al, bg=fondo, highlightthickness=0, bd=0, cursor="hand2")
            pantalla.placa(b, 0, 0, an - 1, al - 1, int(9 * k), LINEA if i == 0 else pantalla.CONTROL, LINEA if i == 0 else pantalla.FUERTE, LINEA, k)
            b.create_text(an / 2, al / 2, text=t, fill=pantalla.TINTA if i == 0 else TEXTO, font=letra)
            b.pack(side="left", padx=(0, int(8 * k)))
            b.bind("<Button-1>", lambda _, h=hace: (h and h(), self.quitar(w)))
        self.l.append(w)
        self.acomodar()
        if dura:
            w.after(dura * 1000, lambda: self.quitar(w))

    def acomodar(self) -> None:
        k = pantalla.escala(self.raiz)
        y, ancho = self.raiz.winfo_screenheight() - int(60 * k), int(380 * k)
        for w in self.l:
            w.update_idletasks()
            y -= w.winfo_reqheight() + int(10 * k)
            w.geometry(f"{max(ancho, w.winfo_reqwidth())}x{w.winfo_reqheight()}+{self.raiz.winfo_screenwidth() - max(ancho, w.winfo_reqwidth()) - int(14 * k)}+{y}")

    def quitar(self, w) -> None:
        if w in self.l:
            self.l.remove(w)
            w.destroy()
            self.acomodar()
            if not self.l:
                self.raiz.after(50, self.vacia)


def _pantalla_alarma(tk, raiz, x: dict, fin) -> None:
    """La hora en grande y dos botones que se atinan con sueño. Enter o Esc la apagan; la barra da cinco minutos."""
    ctypes.windll.kernel32.SetThreadExecutionState(0x80000003)  # que la pantalla prenda y no se apague
    ctypes.windll.user32.mouse_event(1, 1, 0, 0, 0)
    w = tk.Toplevel(raiz, bg=FONDO)
    w.title("Bark: alarma")
    w.attributes("-fullscreen", True)
    w.attributes("-topmost", True)
    c = tk.Canvas(w, bg=FONDO, highlightthickness=0)
    c.pack(fill="both", expand=True)
    son, hecho = Sonido(ruta_sonido(x["sonido"])), []
    empezo = time.monotonic()

    def acaba(que: str) -> None:
        if hecho:
            return
        hecho.append(que)
        son.callar()
        ctypes.windll.kernel32.SetThreadExecutionState(0x80000000)
        if que == "luego":
            a = next((a for a in dia.ALARMAS.leer() if a["id"] == x["id"]), None)
            if a:
                dia.cambiar(dia.ALARMAS, x["id"], luego=[(datetime.now() + timedelta(minutes=5)).isoformat(timespec="seconds")])
        programar()
        w.destroy()
        fin(que)

    def pinta() -> None:
        if hecho:
            return
        an, al, n = c.winfo_width(), c.winfo_height(), datetime.now()
        c.delete("all")
        u = min(an, al) / 100
        x0, y0, t = an / 2, al * .4, time.monotonic()
        r = u * (30 + .8 * abs((t * 0.8) % 2 - 1))
        for i in range(100):  # las marcas y los arcos del logo, girando alrededor de la hora
            g, l = math.radians(i * 3.6 + t * 1.5), u * (1.5 if i % 10 == 0 else .7)
            c.create_line(x0 + math.cos(g) * r * .93, y0 + math.sin(g) * r * .93, x0 + math.cos(g) * (r * .93 - l), y0 + math.sin(g) * (r * .93 - l), fill=LINEA if i % 10 == 0 else pantalla.FUERTE, width=max(1, u * .16))
        c.create_oval(x0 - r, y0 - r, x0 + r, y0 + r, outline=pantalla.BORDE, width=max(1, u * .3))
        for i in range(5):
            c.create_arc(x0 - r, y0 - r, x0 + r, y0 + r, start=(i * 72 - t * 14) % 360, extent=26, style="arc", outline=LINEA, width=u * .75)
            c.create_arc(x0 - r * 1.05, y0 - r * 1.05, x0 + r * 1.05, y0 + r * 1.05, start=(i * 72 + 30 + t * 9) % 360, extent=11, style="arc", outline="#2674FF", width=max(1, u * .3))
        c.create_text(an / 2, al * .37, text=dia.hora(n.hour * 60 + n.minute, True).split(" ", 1)[0], fill=TEXTO, font=(pantalla.TECNICA, -int(u * 18)))
        c.create_text(an / 2, al * .5, text=x["titulo"], fill=LINEA, font=(pantalla.TECNICA, -int(u * 3.6)))
        for i, (t, que, fondo, letra) in enumerate((("5 minutos más", "luego", pantalla.CONTROL, TEXTO), ("Apagar", "apagar", LINEA, pantalla.TINTA))):
            x1, y1, x2, y2 = an / 2 + (i - 1) * u * 42 + u * 2, al * .8, an / 2 + i * u * 42 - u * 2, al * .8 + u * 11
            pantalla.placa(c, x1, y1, x2, y2, u * 2.2, fondo, pantalla.FUERTE if i == 0 else LINEA, LINEA, max(1, u * .16), que)
            c.create_text((x1 + x2) / 2, (y1 + y2) / 2, text=t, fill=letra, font=("Segoe UI Semibold", -int(u * 3.4)), tags=que)
            c.tag_bind(que, "<Button-1>", lambda _, q=que: acaba(q))
        if time.monotonic() - empezo > 600:
            return acaba("sola")
        w.after(60, pinta)

    for t, q in (("<Return>", "apagar"), ("<Escape>", "apagar"), ("<space>", "luego")):
        w.bind(t, lambda _, q=q: acaba(q))
    w.after(80, pinta)
    def al_frente() -> None:
        from nucleo import mirada
        w.lift()
        mirada.al_frente(ctypes.windll.user32.GetAncestor(w.winfo_id(), 2) or w.winfo_id())
        w.focus_force()

    w.after(250, al_frente)


def mostrar(l: list[dict]) -> None:
    """Enseña todo lo que toca y espera a que la persona lo atienda."""
    import tkinter as tk
    if not any(x.get("prueba") for x in l) and pantalla.esperar_presentacion():
        l = [{**x, "tarde": True, "presentaba": True} for x in l]
    pantalla.nitido()
    raiz = tk.Tk()
    raiz.withdraw()
    quedan = [x for x in l if x["de"] == "alarma" and not x["tarde"]]
    t = Tarjetas(tk, raiz, lambda: raiz.destroy() if not quedan else None)
    for x in l:
        if x in quedan:
            continue
        hora = dia.hora(x["cuando"].hour * 60 + x["cuando"].minute, True)
        if x["de"] == "alarma":
            t.poner("Se te pasó una alarma", f"{x['titulo']}, de las {hora}. {'Estabas presentando.' if x.get('presentaba') else 'La PC estaba apagada o suspendida.'}", [("Entendido", None)])
            continue
        luego = lambda x=x: (dia.poner_aviso(datetime.now() + timedelta(minutes=10), x["texto"]), programar())
        listo = (lambda x=x: (dia.cambiar(dia.PASOS, x["id"], hecho=True), programar())) if x["de"] == "plan" else None
        t.poner(x["titulo"] + (f" · era a las {hora}" if x["tarde"] else f" · {hora}"), x["texto"], [("Hecho" if x["de"] == "plan" else "Listo", listo), ("En 10 minutos", luego)], 0 if x["de"] == "aviso" else 90)
    if t.l:
        Sonido(ruta_sonido("bark:campana"), repite=False, sube=0)

    def acabo(que: str, x: dict) -> None:
        quedan.remove(x)
        if que == "sola":
            t.poner("Sonó tu alarma", f"{x['titulo']}, durante diez minutos.", [("Entendido", None)])
        elif que == "apagar" and x["cuando"].hour < 12 and not quedan and not x.get("prueba"):
            t.poner("Buenos días", dia.leer(datetime.now().date(), "hoy"), [("Ver mi día", _abrir_dia), ("Listo", None)], 25)
        if quedan:
            _pantalla_alarma(tk, raiz, quedan[0], lambda q: acabo(q, quedan[0]))
        elif not t.l:
            raiz.destroy()

    if quedan:
        _pantalla_alarma(tk, raiz, quedan[0], lambda q: acabo(q, quedan[0]))
    if quedan or t.l:
        raiz.mainloop()


def avisar_ahora(texto: str) -> None:
    """Un aviso en su propio proceso, para no detener a quien lo pide."""
    py = os.path.join(os.path.dirname(sys.executable), "pythonw.exe")
    subprocess.Popen([py if os.path.isfile(py) else sys.executable, "-B", "-m", "nucleo.reloj", "--aviso", texto], cwd=config.CARPETA_BASE, creationflags=_SIN_VENTANA)


def principal(args: list[str]) -> int:
    if args[:1] == ["--aviso"]:
        mostrar([{"de": "aviso", "id": "", "titulo": "Recordatorio", "texto": " ".join(args[1:]), "cuando": datetime.now(), "tarde": False}])
        return 0
    if args[:1] == ["--prueba"]:
        mostrar([{"de": "alarma", "id": "", "titulo": "Así se ve tu alarma", "sonido": args[1] if len(args) > 1 else "", "cuando": datetime.now(), "tarde": False, "prueba": True}])
        return 0
    with _Turno():
        l = vencidos()
    programar()  # antes de enseñar nada: lo que sigue ya queda puesto
    if l:
        mostrar(l)
    return 0


if __name__ == "__main__":
    if sys.stdout is None:
        sys.stdout = sys.stderr = open(os.devnull, "w", encoding="utf-8")
    raise SystemExit(principal(sys.argv[1:]))
