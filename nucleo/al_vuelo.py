"""Hablar al vuelo: Bark dice cada frase en cuanto está completa, aunque el modelo siga escribiendo las demás.

Si el modelo tarda, primero suelta un «A ver…» ya grabado. Lo directo (abrir, volumen, la hora) no pasa por aquí: suena igual que siempre.
"""

from __future__ import annotations

import queue
import random
import re
import threading
import time

from nucleo import audio_vivo, fluir

ESPERA, ESPERA_LARGA = 1.3, 9.0
PENSANDO = ("A ver.", "Déjame pensar.", "Déjame ver.", "Mmm, a ver.", "Dame un segundo.")
TARDA = ("Ya casi.", "Sigo pensando.", "Un momento más.")
MAXIMO = 420  # lo demás se lee en pantalla

_ABREVIA = re.compile(r"(?:^|[\s(¿¡])(?:sr|sra|srta|dr|dra|lic|ing|prof|ej|etc|pág|núm|no|av|vs|aprox|máx|mín|tel|[A-ZÁÉÍÓÚÑ])\.$", re.I)
_VINETA = re.compile(r"\s*(?:[-*•]|\d+[.)])\s+|\s*\|")
_FIN = re.compile(r"[.!?…]+[\"»”')*_]*(?=\s)")


class Cortador:
    """Va juntando el texto que llega y entrega las frases que ya se pueden decir."""

    def __init__(self, maximo: int = MAXIMO):
        self._b, self._maximo, self._dicho = "", maximo, 0
        self._vinetas: list[str] = []
        self._inicio = True  # ¿estamos al principio de un renglón?
        self._codigo = self.lleno = False
        self.frases = 0

    def _da(self, r: list[str], t: str) -> None:
        t = t.strip()
        if self.lleno or not re.search(r"\w", t):
            return
        if self._dicho and self._dicho + len(t) > self._maximo:
            r.append("El resto está en pantalla.")
            self.lleno = True
            return
        r.append(t)
        self.frases += 1
        self._dicho += len(t)
        self.lleno = self._dicho > self._maximo

    def _suelta_vinetas(self, r: list[str]) -> None:
        for v in self._vinetas:
            v = _VINETA.sub("", v, count=1).strip()
            self._da(r, v if v[-1:] in ".?!…:;," else v + ".")
        self._vinetas = []

    def mete(self, t: str, fin: bool = False) -> list[str]:
        self._b += t
        r: list[str] = []
        while self._b and not self.lleno:
            if self._codigo:
                i = self._b.find("```")
                if i < 0:
                    self._b = "" if fin else self._b[-2:]
                    break
                self._b, self._codigo = self._b[i + 3:], False
                continue
            if self._inicio:
                self._b = self._b.lstrip("\n\r ")
                if not fin and "\n" not in self._b and len(self._b) < 4:
                    break  # todavía no se sabe si es lista, código o texto
                if self._b.startswith("```"):
                    self._suelta_vinetas(r)
                    self._da(r, "Te dejé el código en pantalla.")
                    self._b, self._codigo = self._b[3:], True
                    continue
                if _VINETA.match(self._b):
                    i = self._b.find("\n")
                    if i < 0 and not fin:
                        break
                    i = len(self._b) if i < 0 else i
                    self._vinetas.append(self._b[:i])
                    self._b = self._b[i + 1:]
                    if len(self._vinetas) >= 4:
                        self._vinetas = []
                        self._da(r, "Te dejé el detalle en pantalla.")
                        self.lleno = True
                    continue
                if not self._b:
                    break
                self._suelta_vinetas(r)
                self._inicio = False
            fin_renglon = self._b.find("\n")
            renglon = self._b if fin_renglon < 0 else self._b[:fin_renglon]
            corte = next((m.end() for m in _FIN.finditer(renglon) if not _ABREVIA.search(renglon[:m.start() + 1])), 0)
            if not corte and "```" in renglon and not renglon.startswith("```"):
                corte = renglon.index("```")
                self._inicio = True
            elif not corte and fin_renglon >= 0:
                corte, self._inicio = fin_renglon + 1, True
            elif not corte and self.frases == 0 and not r:
                # La primera frase es larga: se empieza en su primera coma y así no se espera todo.
                corte = next((m.end() for m in re.finditer(r"[,;:](?=\s)", renglon) if m.start() >= 28), 0)
            if not corte:
                if not fin:
                    break
                corte = len(self._b)
            self._da(r, self._b[:corte])
            self._b = self._b[corte:]
            if not self._inicio and self._b.lstrip(" ").startswith("\n"):
                self._inicio = True
        if fin:
            self._suelta_vinetas(r)
        return r


class AlVuelo:
    """El oyente de ``fluir``. ``termina(respuesta)`` espera a que acabe de hablar."""

    def __init__(self, hablar, sonar=None, al_hablar=None, al_texto=None, voz: bool = True, espera: float = ESPERA):
        """hablar: dice un texto completo. sonar(frases, al_empezar): dice frases conforme llegan."""
        self._hablar, self._sonar, self._espera = hablar, sonar if voz else None, espera
        self._al_hablar, self._al_texto = al_hablar, al_texto
        self._voz = voz
        self._cola: queue.Queue = queue.Queue()
        self._algo, self._cierra = threading.Event(), threading.Event()
        self._corta = Cortador()
        self._hilo: threading.Thread | None = None
        self._habla = False
        self._nacio = time.monotonic()
        self.todo = ""

    # ---- lo que avisa fluir
    def piensa(self) -> None:
        if self._sonar and self._hilo is None:
            self._hilo = threading.Thread(target=self._trabaja, name="bark-al-vuelo", daemon=True)
            self._hilo.start()

    def actua(self) -> None:
        """Va a hacer algo (y quizá a pedir permiso): ya no hay que llenar el silencio."""
        self._cierra.set()
        self._algo.set()
        if self._hilo is not None:
            self._hilo.join(timeout=4)

    def texto(self, t: str) -> None:
        self.todo += t
        if self._al_texto:
            self._al_texto(self.todo)
        if self._sonar and not self._cierra.is_set():
            self._pon(self._corta.mete(t))

    def basta(self) -> bool:
        return bool(self.todo) and self._habla and audio_vivo.interrumpido_desde(self._nacio)

    # ---- voz
    def _pon(self, frases: list[str]) -> None:
        for f in frases:
            if not self._habla:
                self._nacio, self._habla = time.monotonic(), True
            self._cola.put(f)
            self._algo.set()

    def _frases(self):
        """La primera sola, para empezar ya; después, todo lo que se haya juntado."""
        while not audio_vivo.interrumpido_desde(self._nacio):
            try:
                f = self._cola.get(timeout=0.1)
            except queue.Empty:
                continue
            junto = []
            while f is not None:
                junto.append(f)
                if len(junto) == 1 and not getattr(self, "_primera", False):
                    self._primera = True
                    break
                try:
                    f = self._cola.get_nowait()
                except queue.Empty:
                    break
            if junto:
                yield " ".join(junto)
            if f is None:
                return

    def _trabaja(self) -> None:
        from nucleo import voz_local
        try:
            for espera, dichos in ((self._espera, PENSANDO), (ESPERA_LARGA, TARDA)):
                if self._algo.wait(espera):
                    break
                grabados = [d for d in dichos if voz_local.grabada_completa(d)]
                if grabados:
                    voz_local.hablar_local(random.choice(grabados), literal=True)
            self._algo.wait()
            if self._habla and not audio_vivo.interrumpido_desde(self._nacio):
                self._sonar(self._frases(), self._al_hablar)
        except Exception as error:
            print(f"[VOZ] No se pudo decir la respuesta: {error}")

    def calla(self) -> None:
        self._cierra.set()
        self._cola.put(None)
        self._algo.set()

    def termina(self, respuesta: str) -> bool:
        """Dice lo que falte y espera. True si lo interrumpieron."""
        if self._habla:
            self._pon(self._corta.mete("", fin=True))
            self._cola.put(None)
            self._hilo.join()
            resto = respuesta.strip()
            if resto and not resto.startswith(self.todo.strip()[:60]):  # al final contestó otra cosa
                if not audio_vivo.interrumpido_desde(self._nacio):
                    self._hablar(respuesta)
        else:
            self.calla()
            if self._hilo is not None:
                self._hilo.join()
            self._nacio = time.monotonic()
            if self._voz:
                if self._al_hablar:
                    self._al_hablar()
                self._hablar(respuesta)
        return audio_vivo.interrumpido_desde(self._nacio)


def contestar(procesar, orden: str, hablar, sonar=None, al_hablar=None, al_texto=None, al_respuesta=None, voz: bool = True) -> tuple[str, bool]:
    """(respuesta, ¿lo interrumpieron?). Habla mientras piensa si ``sonar`` sabe decir frases sueltas."""
    v = AlVuelo(hablar, sonar, al_hablar, al_texto, voz)
    try:
        with fluir.al(v):
            respuesta = procesar(orden)
    except BaseException:
        v.calla()
        raise
    if al_respuesta:
        al_respuesta(respuesta)
    return respuesta, v.termina(respuesta)
