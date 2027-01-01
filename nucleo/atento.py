"""
atento.py
Bark siempre atento, estilo Alexa: espera en silencio, despierta al oír «Bark», atiende y vuelve a esperar.

    atento → (oye «Bark») → capturando → pensando → hablando → seguimiento breve → atento

Privacidad: mientras espera, el audio solo pasa por una memoria de unos segundos en RAM que se
sobrescribe sola. No se guarda en disco, no se transcribe y no sale a internet. Silenciar a Bark
cierra el micrófono de verdad (Windows apaga su indicador de micrófono).
"""

from __future__ import annotations

import collections
import difflib
import os
import queue
import random
import re
import threading
import time

import numpy as np

from config import config
from nucleo import activacion, audio_vivo, transcriptor
from nucleo.activacion import BLOQUE, FRECUENCIA

SEGUNDOS_BLOQUE = BLOQUE / FRECUENCIA
ESTADOS = ("atento", "capturando", "pensando", "hablando", "silenciado", "apagado")

# Qué tan fácil despierta: «alta» falla menos al llamarlo, «baja» se despierta menos sin querer.
SENSIBILIDAD = {"baja": -2.0, "normal": -4.0, "alta": -6.0}

_DORMIR = {"deja de escuchar", "silenciate", "no escuches", "apaga el microfono", "silencia el microfono", "modo silencio"}
_SALIR = {"salir", "terminar", "apagate", "cierrate", "adios"}
_CALLAR = {"para", "callate", "silencio", "basta", "detente", "alto", "ya", "cancela", "olvidalo", "nada"}


class DetectorHabla:
    """Silero VAD (MIT): probabilidad de que haya voz humana en un bloque."""

    def __init__(self):
        self._sesion = activacion._abrir("silero_vad.onnx")
        self.reiniciar()

    def reiniciar(self) -> None:
        self._h = np.zeros((2, 1, 64), dtype=np.float32)
        self._c = np.zeros((2, 1, 64), dtype=np.float32)
        self._resto = np.zeros(0, dtype=np.float32)

    def __call__(self, bloque: np.ndarray) -> float:
        audio = np.concatenate([self._resto, bloque.astype(np.float32) / 32768.0])
        mayor = 0.0
        usado = len(audio) // 512 * 512
        for i in range(0, usado, 512):
            p, self._h, self._c = self._sesion.run(None, {"x": audio[None, i:i + 512], "h": self._h, "c": self._c})
            mayor = max(mayor, float(p[0, 0]))
        self._resto = audio[usado:]
        return mayor


class Captura:
    """Graba en RAM una frase completa y avisa cuándo terminó."""

    def __init__(self, previo: np.ndarray | None = None, espera: float = 5.0, silencio_final: float = 0.8,
                 maximo: float = 15.0, ya_hablaba: bool = False):
        self.bloques = [previo] if previo is not None and len(previo) else []
        self.espera, self.silencio_final, self.maximo = espera, silencio_final, maximo
        self.hubo_voz = False
        self.ya_hablaba = ya_hablaba
        self.lista = threading.Event()
        self._t = self._ultima_voz = 0.0
        self._seguidos = 0

    def agregar(self, bloque: np.ndarray, voz: float) -> bool:
        """True cuando la frase terminó (o nadie habló)."""
        self.bloques.append(bloque)
        self._t += len(bloque) / FRECUENCIA
        if voz >= 0.5:
            self._seguidos += 1
            self._ultima_voz = self._t
            if self._seguidos >= 2:
                self.hubo_voz = True
        elif voz < 0.35:
            self._seguidos = 0
        if self.hubo_voz:
            fin = self._t - self._ultima_voz >= self.silencio_final
        else:
            # «Bark, …»: si ya venía hablando se espera menos antes de darlo por solo «Bark».
            fin = self._t >= self.espera
        if fin or self._t >= self.maximo:
            self.lista.set()
        return self.lista.is_set()

    def audio(self) -> np.ndarray:
        return np.concatenate(self.bloques) if self.bloques else np.zeros(0, dtype=np.int16)


def _normalizar(texto: str) -> str:
    return " ".join(transcriptor.palabras(texto))


_NOMBRES = {"bark", "barc", "barg", "barq", "bar", "bart", "barck", "park", "var", "vark", "barca", "barco", "marc", "mark"}


def quitar_nombre(texto: str) -> str:
    """«Oye Bark, abre YouTube» → «abre YouTube». Solo se usa cuando el despertar ya está confirmado."""
    trozos = re.findall(r"\S+", texto)
    for i, trozo in enumerate(trozos[:4]):
        limpio = _normalizar(trozo)
        if limpio in _NOMBRES or limpio.startswith("bark"):
            return " ".join(trozos[i + 1:]).lstrip(" ,.;:¡!¿?-") if limpio in _NOMBRES or len(limpio) <= 5 else \
                " ".join(trozos[i:])[4:].lstrip(" ,.;:")
    return texto.strip(" ,.;:")


# Órdenes cortas y muy usadas: si el oído se equivoca en una letra («qué horara es»), se arreglan aquí
# para que respondan al instante sin pasar por el modelo.
_FRECUENTES = ("qué hora es", "qué día es hoy", "qué fecha es hoy", "qué clima hace hoy", "qué clima hace",
               "sube el volumen", "baja el volumen", "pausa la música", "siguiente canción", "deja de escuchar")


def corregir_orden(texto: str) -> str:
    dicho = _normalizar(texto)
    parecidos = [(difflib.SequenceMatcher(None, dicho, _normalizar(f)).ratio(), f) for f in _FRECUENTES]
    parecido, frase = max(parecidos)
    return frase if parecido >= 0.85 else texto


def _aviso(tipo: str) -> np.ndarray:
    """Tonos cortos y suaves: sube al despertar, baja al volver a esperar."""
    notas = {"despierto": (660, 990), "listo": (880, 587), "silencio": (440, 330)}[tipo]
    partes = []
    for nota in notas:
        t = np.arange(int(24000 * 0.07)) / 24000
        partes.append(np.sin(2 * np.pi * nota * t) * np.hanning(len(t)))
    return (np.concatenate(partes) * 0.18 * 32767).astype(np.int16)


def sonar(tipo: str) -> None:
    if not config.AVISO_SONORO:
        return
    try:
        import sounddevice as sd
        sd.play(_aviso(tipo), 24000)
    except Exception:
        pass  # sin altavoz no pasa nada: el aviso visual sigue


def hablar_atento(texto: str) -> None:
    """En este modo Bark usa su voz sin internet: rápida y sin gastar tokens (BARK_ATENTO_VOZ=nube lo cambia)."""
    if config.ATENTO_VOZ == "nube":
        from nucleo.escuchar import hablar
        hablar(texto)
        return
    from nucleo import voz_local
    try:
        voz_local.hablar_local(texto)
    except Exception as error:
        print(f"[VOZ] No se pudo sintetizar la respuesta: {error}")


def hablar_flujo(frases, al_empezar=None) -> None:
    """Lo mismo, con frases que van llegando mientras Bark todavía piensa."""
    if config.ATENTO_VOZ == "nube":
        from nucleo.escuchar import hablar_flujo as nube
        return nube(frases, al_empezar)
    from nucleo import voz_local
    voz_local.hablar_flujo(frases, al_empezar)


class Atento:
    """Motor de escucha continua. Recibe bloques de 80 ms con ``alimentar`` (el micrófono o una prueba)."""

    def __init__(self, procesar_mensaje, hablar=None, transcribir=None, detector=None, detector_habla=None,
                 confirmar=None, al_estado=None, al_transcripcion=None, al_respuesta=None, al_evento=None, al_texto=None):
        hablar = hablar or hablar_atento
        if transcribir is None:
            from nucleo.escuchar import transcribir_audio as transcribir
        self.procesar_mensaje, self._hablar, self._transcribir = procesar_mensaje, hablar, transcribir
        self.detector = detector or activacion.DetectorBark(volumen_minimo=config.ATENTO_VOLUMEN_MINIMO)
        self.habla = detector_habla or DetectorHabla()
        self._confirmar = confirmar or self._confirmar_con_transcriptor
        self.al_estado, self.al_transcripcion = al_estado, al_transcripcion
        self.al_respuesta, self.al_evento, self.al_texto = al_respuesta, al_evento, al_texto
        self.umbral = config.ATENTO_UMBRAL or self.detector.clasificador.umbral
        self.estado = "atento"
        self.salir = threading.Event()
        self.silenciado = threading.Event()
        self._memoria: collections.deque = collections.deque(maxlen=int(2.4 / SEGUNDOS_BLOQUE))
        self._por_confirmar = 0
        self._probabilidades: list[float] = []
        self._descanso = 0
        self._captura: Captura | None = None
        self._captura_es_orden = False
        self._respuesta_actual = ""
        self.despertares = self.descartados = 0

    # ---------------------------------------------------------------- estado
    def _cambiar(self, estado: str) -> None:
        if estado != self.estado:
            self.estado = estado
            if self.al_estado:
                self.al_estado(estado)

    def _decir_evento(self, texto: str) -> None:
        print(f"[ATENTO] {texto}")
        if self.al_evento:
            self.al_evento(texto)

    def silenciar(self, activo: bool = True) -> None:
        """Silencia de verdad: el bucle del micrófono lo cierra mientras esté activo."""
        if activo:
            self.silenciado.set()
            self._captura = None
            self._memoria.clear()
            self.detector.reiniciar()
            self._cambiar("silenciado")
            sonar("silencio")
        else:
            self.silenciado.clear()
            self._cambiar("atento")
            sonar("despierto")

    def terminar(self) -> None:
        self.salir.set()
        audio_vivo.interrumpir()
        if self._captura:
            self._captura.lista.set()

    # ---------------------------------------------------------------- audio
    def _confirmar_con_transcriptor(self, audio: np.ndarray) -> bool:
        """Junta tres opiniones: la red pequeña, si había voz humana y qué tanto lee «Bark» el transcriptor.

        Ninguna basta sola: la red confunde a veces ruidos y sílabas sueltas, y el transcriptor suele
        escribir «Pak» o «Par» cuando alguien dice «Bark». Los números salen de docs/ESCUCHA.md.
        """
        self.habla.reiniciar()
        voces = [self.habla(audio[i:i + BLOQUE]) for i in range(0, len(audio) - BLOQUE + 1, BLOQUE)]
        if max(voces[-14:], default=0.0) < 0.4:
            return False
        p = np.clip(self._probabilidades, 1e-6, 1 - 1e-6)
        red = float(np.mean(np.log(p / (1 - p))))
        minimo = SENSIBILIDAD.get(config.ATENTO_SENSIBILIDAD, SENSIBILIDAD["normal"])
        if not transcriptor.disponible():
            return red > minimo + 7  # sin el transcriptor rápido se le exige más a la red
        puntaje = transcriptor.puntaje_bark(transcriptor.probabilidades(audio.astype(np.float32) / 32768.0))
        return red + 0.5 * max(puntaje, -12.0) > minimo

    def alimentar(self, bloque: np.ndarray) -> None:
        """Procesa 80 ms de audio int16 a 16 kHz."""
        if self.silenciado.is_set() or self.salir.is_set():
            return
        audio_vivo.reportar_bloque("entrada", bloque)
        if self._captura is not None:
            if self._captura.agregar(bloque, self.habla(bloque)):
                captura, self._captura = self._captura, None
                if self._captura_es_orden:
                    self._cambiar("pensando")
                    threading.Thread(target=self._atender, args=(captura,), name="bark-orden", daemon=True).start()
            return
        if self.estado == "pensando":
            return
        self._memoria.append(bloque)
        probabilidad = self.detector.procesar(bloque)
        if self._descanso > 0:
            self._descanso -= 1
            return
        if self._por_confirmar:
            self._probabilidades.append(probabilidad)
            self._por_confirmar -= 1
            if self._por_confirmar == 0:
                self._resolver_despertar()
            return
        umbral = self.umbral
        if self.estado == "hablando":
            # Bark se oye a sí mismo por los altavoces: exige más, y nada si su respuesta trae su nombre.
            if "bark" in self._respuesta_actual.lower():
                return
            umbral = max(umbral, 0.8)
        if probabilidad >= umbral:
            self._probabilidades = [probabilidad]
            self._por_confirmar = 3  # 240 ms más: la «k» y lo que sigue ayudan a distinguir «barco»

    def _resolver_despertar(self) -> None:
        audio = np.concatenate(list(self._memoria))
        self._descanso = 5
        if not self._confirmar(audio):
            self.descartados += 1
            return
        self.despertares += 1
        if self.estado == "hablando":
            audio_vivo.interrumpir()
        sonar("despierto")
        self.habla.reiniciar()
        # Se conserva desde un poco antes del nombre para no perder «Bark, abre…» dicho de corrido.
        previo = audio[-int(1.4 * FRECUENCIA):]
        self._captura_es_orden = True
        self._captura = Captura(previo, espera=1.6, silencio_final=config.VOZ_SILENCIO_FINAL_SEGUNDOS + 0.05,
                                maximo=config.VOZ_TIEMPO_MAX_FRASE_SEGUNDOS)
        self._memoria.clear()
        self._cambiar("capturando")

    # ---------------------------------------------------------------- conversación (hilo aparte)
    def _pedir_frase(self, espera: float) -> str:
        """Escucha una frase más usando el mismo micrófono."""
        captura = Captura(espera=espera, silencio_final=config.VOZ_SILENCIO_FINAL_SEGUNDOS + 0.05,
                          maximo=config.VOZ_TIEMPO_MAX_FRASE_SEGUNDOS)
        self.habla.reiniciar()
        self._captura_es_orden = False
        self._captura = captura
        self._cambiar("capturando")
        while not captura.lista.wait(0.2):
            if self.salir.is_set() or self.silenciado.is_set():
                return ""
        self._cambiar("pensando")
        return self._a_texto(captura) if captura.hubo_voz else ""

    def _a_texto(self, captura: Captura) -> str:
        return (self._transcribir(captura.audio().astype(np.float32) / 32768.0) or "").strip()

    def decir(self, texto: str) -> bool:
        """Habla y permite interrumpir diciendo «Bark». True si lo interrumpieron."""
        inicio = time.monotonic()
        self._respuesta_actual = texto
        self._va_a_hablar()
        try:
            self._hablar(texto)
        finally:
            self._respuesta_actual = ""
        return audio_vivo.interrumpido_desde(inicio)

    def _va_a_hablar(self) -> None:
        self.detector.reiniciar()
        self._memoria.clear()
        self._cambiar("hablando")

    def pedir_permiso(self, descripcion: str) -> bool:
        """Autorización por voz para acciones sensibles, con el micrófono que ya está abierto."""
        from nucleo.escuchar import es_afirmacion
        self.decir(f"Necesito tu permiso para {descripcion}. ¿Lo autorizas? Responde sí o no.")
        for intento in range(2):
            decision = es_afirmacion(self._pedir_frase(6.0))
            if decision is not None:
                self.decir("Autorizado." if decision else "Acción cancelada.")
                self._cambiar("pensando")
                return decision
            if intento == 0:
                self.decir("No te entendí. Di sí para autorizar o no para cancelar.")
        self.decir("No escuché una respuesta clara; la acción se cancela.")
        self._cambiar("pensando")
        return False

    def _atender(self, captura: Captura) -> None:
        try:
            orden = quitar_nombre(self._a_texto(captura))
            if not _normalizar(orden):  # solo dijo «Bark»
                self.decir(random.choice(("¿Sí?", "Dime.", "Te escucho.")))
                orden = quitar_nombre(self._pedir_frase(6.0))
            while _normalizar(orden) and not self.salir.is_set():
                if not self._atender_orden(orden):
                    break
                orden = ""
                if config.ATENTO_SEGUIMIENTO > 0 and self._captura is None:
                    # Como el modo de seguimiento de Alexa: unos segundos para contestar sin repetir su nombre.
                    from nucleo.escuchar import _debe_atender_sin_activacion
                    siguiente = self._pedir_frase(config.ATENTO_SEGUIMIENTO)
                    sin_nombre = quitar_nombre(siguiente)
                    if siguiente and (sin_nombre != siguiente.strip(" ,.;:") or _debe_atender_sin_activacion(siguiente, True)):
                        orden = sin_nombre
        except Exception as error:
            self._decir_evento(f"No pude atender la orden: {error}")
        finally:
            if self._captura is None or not self._captura_es_orden:
                if not (self.salir.is_set() or self.silenciado.is_set()):
                    self._captura = None
                    self.detector.reiniciar()
                    self._memoria.clear()
                    self._cambiar("atento")

    def _atender_orden(self, orden: str) -> bool:
        """Ejecuta una orden. False si la conversación termina aquí."""
        orden = corregir_orden(orden)
        print(f"[OÍDO] {orden}")
        if self.al_transcripcion:
            self.al_transcripcion(orden)
        simple = _normalizar(orden)
        if simple in _DORMIR:
            self.decir("Dejo de escuchar. Tócame cuando me necesites.")
            self.silenciar()
            return False
        if simple in _SALIR:
            self.decir("Hasta luego.")
            self.terminar()
            return False
        if simple in _CALLAR:
            return False
        self._cambiar("pensando")
        from nucleo import al_vuelo

        def texto(t):
            self._respuesta_actual = t
            if self.al_texto:
                self.al_texto(t)

        def contestada(respuesta):
            self._respuesta_actual = respuesta
            print(f"Bark: {respuesta}")
            if self.al_respuesta:
                self.al_respuesta(respuesta)
        try:
            _, interrumpido = al_vuelo.contestar(self.procesar_mensaje, orden, self._hablar, hablar_flujo if self._hablar is hablar_atento else None,
                                                 self._va_a_hablar, texto, contestada)
        finally:
            self._respuesta_actual = ""
        return not interrumpido


# ============================================================
# Micrófono real
# ============================================================

def disponible() -> tuple[bool, str]:
    """(True, "") si Bark puede quedarse atento; si no, qué falta."""
    try:
        import onnxruntime  # noqa: F401
    except Exception as error:
        return False, f"No se pudo cargar onnxruntime: {error}"
    faltan = [n for n in ("melspectrogram.onnx", "embedding_model.onnx", "silero_vad.onnx", "bark_activacion.npz")
              if not os.path.isfile(os.path.join(activacion.RECURSOS, n))]
    if faltan:
        return False, "Faltan archivos de escucha: " + ", ".join(faltan)
    return True, ""


def _bucle_microfono(motor: Atento) -> None:
    from nucleo import escuchar
    fallos = 0
    while not motor.salir.is_set():
        if motor.silenciado.is_set():
            time.sleep(0.15)  # micrófono cerrado
            continue
        cola: queue.Queue = queue.Queue(maxsize=400)

        def callback(indata, *_):
            try:
                cola.put_nowait(bytes(indata))
            except queue.Full:
                pass

        try:
            flujo = escuchar._abrir_flujo_entrada(callback)
        except Exception as error:
            fallos += 1
            if fallos in (1, 10):
                motor._decir_evento(f"No pude abrir el micrófono ({error}). Sigo intentando.")
            motor.salir.wait(min(30, 2 * fallos))
            continue
        fallos = 0
        tasa = int(flujo.samplerate)
        pendiente = np.zeros(0, dtype=np.int16)
        ultimo = time.monotonic()
        with flujo:
            while not (motor.salir.is_set() or motor.silenciado.is_set()):
                try:
                    datos = np.frombuffer(cola.get(timeout=0.5), dtype=np.int16)
                    ultimo = time.monotonic()
                except queue.Empty:
                    if time.monotonic() - ultimo > 4:
                        motor._decir_evento("El micrófono dejó de responder; lo vuelvo a abrir.")
                        break
                    continue
                if tasa != FRECUENCIA:
                    datos = (escuchar.remuestrear(datos.astype(np.float32), tasa, FRECUENCIA)).astype(np.int16)
                pendiente = np.concatenate([pendiente, datos])
                while len(pendiente) >= BLOQUE:
                    motor.alimentar(pendiente[:BLOQUE])
                    pendiente = pendiente[BLOQUE:]


def ejecutar(motor: Atento) -> None:
    """Se queda atento hasta que digan «Bark, salir» o se llame a motor.terminar()."""
    from nucleo import permisos
    if permisos.estado_windows("microphone") == "denegado":
        from nucleo.escuchar import VozNoDisponible
        raise VozNoDisponible(permisos.explicar_bloqueo("microphone"))

    def precargar():
        for funcion in (transcriptor.cargar, _precargar_voz):
            try:
                funcion()
            except Exception:
                pass

    threading.Thread(target=precargar, name="bark-precarga", daemon=True).start()
    if motor.al_estado:
        motor.al_estado(motor.estado)
    motor._decir_evento("Atento: di «Bark» y tu orden. No guardo lo que oigo.")
    try:
        _bucle_microfono(motor)
    finally:
        motor._cambiar("apagado")


def _precargar_voz() -> None:
    from nucleo import voz_local
    voz_local.precargar()
