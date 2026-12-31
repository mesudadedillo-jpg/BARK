"""Bark encima de cualquier programa: una ventana chica que sabe qué hay en la que estabas usando.

Lo que ve (texto, selección, imagen) vive en la memoria mientras la ventana está abierta. No se guarda ni se manda a
ningún lado; si algo lo necesita una IA de fuera, la página pregunta antes.
"""

from __future__ import annotations

import os
import re
import threading
import time
import webbrowser

from escritorio.archivero import Falla
from nucleo import mirada

TITULO = "Bark encima"
TAMANO = (440, 640)
#: Escondida se queda lista para salir al instante, y se cierra sola si no se usa.
OLVIDO = 20 * 60


class Encima:
    def __init__(self, s):
        self.s, self.v, self.hwnd = s, None, 0
        self.m = mirada.Mirada()
        self._foto = None
        self._codigos: list | None = None
        self._cerrojo = threading.Lock()
        self._permisos: dict[str, list] = {}
        self._usada = time.monotonic()
        poner(s, self)

    # ------------------------------------------------------------ salir y esconderse
    def aparecer(self, hwnd: int, accion: str = "", con: str = "") -> None:
        with self._cerrojo:
            self._usada = time.monotonic()
            if accion == "quitarse":
                return self.esconder()
            if hwnd and hwnd != self.hwnd:
                self.mirar(hwnd)
            if accion in ("abajo", "arriba") and mirada.deslizar(self.m, accion == "abajo"):
                return None
            datos = {**self.datos(), "accion": accion, "con": con}
            if self.v and self.v.clave in self.s.ventanas and mirada.existe(self.hwnd):
                mirada.poner_encima(self.hwnd, self.m.hwnd, *TAMANO)
                self.v.avisar("encima", **datos)
                return None
            self.v = self.s.ventana("centro/index.html#encima", tamano=TAMANO)
            self.v.avisar("encima", **datos)
            threading.Thread(target=self._subir, args=(self.v,), daemon=True).start()

    def _subir(self, v) -> None:
        """La ventana nueva tarda en existir: en cuanto sale se acomoda sobre las demás."""
        fin = time.monotonic() + 25
        while time.monotonic() < fin and mirada.ES_WINDOWS:
            h = mirada.buscar_ventana(TITULO)
            if h:
                self.hwnd = h
                mirada.poner_encima(h, self.m.hwnd, *TAMANO)
                break
            time.sleep(0.06)
        while v.clave in self.s.ventanas and not self.s.apagar.is_set():
            if time.monotonic() - self._usada > OLVIDO:
                v.avisar("ciao")
                return
            time.sleep(5)

    def esconder(self) -> None:
        if mirada.existe(self.hwnd):
            if mirada.ventana_actual() == self.hwnd and self.m.hwnd:  # primero regresa a donde estaba, para no quedar en ninguna parte
                mirada.al_frente(self.m.hwnd)
            mirada.esconder(self.hwnd)

    # ------------------------------------------------------------ mirar
    def mirar(self, hwnd: int) -> None:
        if mirada.ventana_actual() != hwnd and mirada.al_frente(hwnd):
            time.sleep(0.15)  # que el programa recupere dónde estaba el cursor
        self.m = mirada.mirar(hwnd)
        self._codigos = None
        try:
            self._foto = mirada.foto(self.m)
        except Exception as error:  # noqa: BLE001 - hay ventanas que no se dejan retratar
            print(f"[ENCIMA] sin imagen: {error}")
            self._foto = None

    def datos(self) -> dict:
        m = self.m
        return {"programa": m.nombre, "titulo": m.titulo[:120], "seleccion": m.seleccion[:20000], "editable": m.editable, "clave": m.clave, "hay": bool(m.hwnd)}

    def codigos(self) -> list[dict]:
        if self._codigos is None:
            from nucleo import qr
            try:
                self._codigos = [qr.entender(t) for t, _ in qr.leer(self._foto)] if self._foto else []
            except Exception as error:  # noqa: BLE001
                print(f"[ENCIMA] qr: {error}")
                self._codigos = []
        return self._codigos

    def texto(self, letras: bool = False) -> str:
        """Lo que dice la ventana. Con [letras], si no lo cuenta por las buenas, se lee de la imagen."""
        t = mirada.leer(self.m)
        if len(t) < 40 and letras and self._foto and not self.m.clave:
            from nucleo.letras import SinLector, leer
            try:
                t = max(t, mirada.limpio(leer(self._foto)), key=len)
                self.m.texto = t
            except (SinLector, OSError, ValueError) as error:
                print(f"[ENCIMA] letras: {error}")
        return t

    # ------------------------------------------------------------ permisos de las órdenes
    def permiso(self, descripcion: str) -> bool:
        """Bark pide un permiso a mitad de una orden: lo contesta la página. Sin respuesta es no."""
        v = self.v
        if not v or v.clave not in self.s.ventanas:
            return False
        clave, espera = f"p{time.monotonic_ns()}", [threading.Event(), False]
        self._permisos[clave] = espera
        v.avisar("permiso", id=clave, texto=str(descripcion))
        espera[0].wait(120)
        self._permisos.pop(clave, None)
        return bool(espera[1])


def poner(s, e: Encima) -> None:
    hace = lambda nombre: lambda f: s.manejadores.setdefault(nombre, f) and f

    def usa(f):
        def g(v, d, parte):
            e._usada = time.monotonic()
            return f(v, d, parte)
        return g

    @hace("e:busca")
    @usa
    def busca(v, d, _):
        """Lo útil que hay a la vista, para ofrecerlo en botones."""
        h = threading.Thread(target=e.codigos, daemon=True)
        h.start()
        t = e.texto()
        h.join(4)
        from nucleo import qr
        x = mirada.hallazgos(t)
        return {"letras": len(t), "pagina": e.m.pagina, "espanol": _es_espanol(t[:3000]), "codigos": e._codigos or [], **x, "enlaces": [qr.entender(u) for u in x["enlaces"] if u != e.m.pagina]}

    @hace("e:texto")
    @usa
    def texto(v, d, _):
        t = e.texto(letras=True)
        if not t:
            raise Falla("Ese es un campo de contraseña y no lo leo." if e.m.clave else "No hay texto que pueda leer en esa ventana.")
        return {"texto": t, "pagina": e.m.pagina, "espanol": _es_espanol(t[:3000])}

    @hace("e:codigos")
    @usa
    def codigos(v, d, _):
        return {"codigos": e.codigos()}

    @hace("e:otra")
    @usa
    def otra(v, d, _):
        """Mira otra vez: la persona cambió de programa o seleccionó otra cosa."""
        h = mirada.ventana_de_trabajo()
        if not h:
            raise Falla("No veo ningún programa abierto.")
        e.mirar(h)
        if d.get("copiando") and not e.m.seleccion:
            e.m.seleccion = mirada.seleccion_copiando(e.m)
        if mirada.existe(e.hwnd):
            mirada.al_frente(e.hwnd)
        if d.get("copiando") and not e.m.seleccion:
            raise Falla("Selecciona un texto en tu programa y vuelve a tocar aquí.")
        return e.datos()

    @hace("e:pega")
    @usa
    def pega(v, d, _):
        if not mirada.pegar(e.m, str(d.get("texto") or "")):
            raise Falla("No pude escribir en ese programa. Usa Copiar y pégalo tú.")
        return {"programa": e.m.nombre}

    @hace("e:copia")
    @usa
    def copia(v, d, _):
        if not mirada.copiar(str(d.get("texto") or "")):
            raise Falla("No pude copiarlo. Vuelve a intentar.")
        return {}

    @hace("e:abre")
    @usa
    def abre(v, d, _):
        u = str(d.get("u") or "")
        if not u.lower().startswith(("http://", "https://", "mailto:", "tel:")) or any(c in u for c in "\r\n\0"):
            raise Falla("Eso no se puede abrir.")
        if u.lower().startswith("http"):
            webbrowser.open(u)
        elif hasattr(os, "startfile"):
            try:
                os.startfile(u)
            except OSError as error:
                raise Falla("No tienes un programa para abrir eso.") from error
        return {}

    @hace("e:wifi")
    @usa
    def wifi(v, d, _):
        if hasattr(os, "startfile"):
            os.startfile("ms-availablenetworks:")
        return {}

    @hace("e:boton")
    @usa
    def boton(v, d, _):
        r = mirada.boton(e.m, str(d.get("que") or ""), pulsa=bool(d.get("pulsa")))
        if not r:
            raise Falla("No encontré ese botón.")
        return {"nombre": r}

    @hace("e:desliza")
    @usa
    def desliza(v, d, _):
        mirada.deslizar(e.m, bool(d.get("abajo")))
        return {}

    @hace("e:anota")
    @usa
    def anota(v, d, _):
        from conectores.productividad import crear_nota
        return {"dice": crear_nota(str(d.get("texto") or "")[:4000])}

    @hace("e:pide")
    @usa
    def pide(v, d, _):
        """Una orden escrita o dicha. Primero lo que es de la pantalla; lo demás es lo mismo que decírselo a Bark."""
        from conectores.encima import entender
        from nucleo import cerebro
        t = str(d.get("texto") or "").strip()[:2000]
        r = entender(cerebro._normalizar(t).strip(" .!¿?¡"))
        if r:
            return {"accion": r[0], "con": r[1]}
        cerebro.configurar_solicitador_permiso(e.permiso)
        return {"dice": cerebro.procesar_mensaje(t)}

    @hace("decir:e:permiso")
    def contesta(v, d, _):
        x = e._permisos.get(str(d.get("id")))
        if x:
            x[1] = d.get("si") is True
            x[0].set()

    @hace("decir:e:lee")
    @usa
    def lee(v, d, _):
        from nucleo import voz_local
        voz_local.detener_voz()
        try:
            voz_local.hablar_local(str(d.get("texto") or "")[:12000], literal=True)
        except Exception as error:  # noqa: BLE001
            v.avisar("dice", texto="Para leer necesito mi voz. Se baja en Herramientas › Voz.")
            print(f"[ENCIMA] voz: {error}")
        v.avisar("callado")

    @hace("e:esconde")
    def esconde(v, d, _):
        e.esconder()
        return {}


def _es_espanol(t: str) -> bool:
    p = re.findall(r"[a-záéíóúñü]+", t.lower())
    es = sum(x in _ES for x in p) + sum(any(c in "áéíóúñ" for c in x) for x in p)
    return es >= sum(x in _EN for x in p)


_ES = frozenset("el la los las de que y en un una es por con para se no su al lo como más pero sus le ya o este sí porque esta entre cuando muy sin sobre también me hasta hay donde quien desde todo nos".split())
_EN = frozenset("the of and to in is that it for on with as was at by an be this have from or had not are but what all were when we there can your which their will would about if out up them then she he you".split())
