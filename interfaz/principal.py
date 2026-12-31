"""La ventana de Bark: una página en su propia ventana, nítida con cualquier escala de Windows.

La lógica (voz, chat, permisos, ajustes) sigue siendo la de VentanaBark; aquí solo cambia quién la dibuja. Tk se queda
sin ventana, llevando los turnos de los hilos, y todo lo que antes pintaba ahora se le avisa a la página.
"""

from __future__ import annotations

import json
import os
import re
import threading
import time
import tkinter as tk
import uuid

from acciones import comandos
from config import config
from interfaz.hud import ESTADOS
from interfaz.ui import AUTOMATICO_MIC, VentanaBark, permisos
from nucleo import audio_vivo, gemini_live, medios
from nucleo.bd_manager import biblioteca_conversaciones, buscar_recuerdos, estadisticas_biblioteca
from nucleo.escuchar import modelos_whisper_disponibles, nombre_voz_local, voces_locales_disponibles

PAGINA, TAMANO = "centro/index.html#bark", (1360, 860)
ESTADO = "principal.json"


class _Nada:
    """Ocupa el lugar de un control que ya no se dibuja."""

    def __getattr__(self, _):
        return lambda *a, **k: None


class _Campo:
    """El renglón donde se escribe, sin ventana: VentanaBark lo llena, lo lee y lo bloquea mientras piensa."""

    def __init__(self, avisa):
        self.t, self.estado, self.avisa = "", "normal", avisa

    def get(self):
        return self.t

    def delete(self, *_):
        self.t = ""

    def insert(self, _, t):
        self.t = t

    def cget(self, _):
        return self.estado

    def config(self, state=None, **_):
        if state and state != self.estado:
            self.estado = state
            self.avisa()

    configure = config

    def focus_force(self):
        pass

    focus_set = focus_force


class _Boton:
    """Un botón cuyo texto cambia con lo que pasa: la página recibe el aviso."""

    def __init__(self, avisa, texto=""):
        self.avisa, self.texto, self.estado = avisa, texto, "normal"

    def config(self, text=None, state=None, **_):
        antes = self.texto, self.estado
        self.texto, self.estado = text if text is not None else self.texto, state or self.estado
        if antes != (self.texto, self.estado):
            self.avisa()


class _Orbe(_Nada):
    def __init__(self, avisa):
        self._avisa, self.usuario, self.bark = avisa, "", ""

    def fijar_subtitulos(self, usuario=None, bark=None):
        self.usuario = self.usuario if usuario is None else usuario
        self.bark = self.bark if bark is None else bark
        self._avisa("subtitulos", usuario=self.usuario[-400:], bark=self.bark[-900:])


class VentanaPagina(VentanaBark):
    def __init__(self, servidor):
        self.s, self.v = servidor, None
        self.registro: list[dict] = []
        self.preguntas: dict[str, tk.StringVar] = {}
        self.pruebas: dict[str, str] = {}
        self._visto, self._ultimo_nivel, self._sistema, self._medio_dicho = 0.0, None, None, None
        super().__init__()
        poner(self)

    # ------------------------------------------------------------ lo que antes se dibujaba
    def avisa(self, que: str, **d) -> None:
        if self.v:
            self.v.avisar("b:" + que, **d)

    def _construir(self):
        self.raiz.withdraw()
        self._ajustes_abiertos, self._placeholder_activo = False, False
        self._campos: dict = {}
        self.campo = _Campo(lambda: self.avisa("ocupado", si=self.campo.estado == "disabled"))
        self.orbe = _Orbe(self.avisa)
        self.boton_voz = _Boton(self._avisa_voz)
        self.boton_vision = _Boton(self._avisa_opciones)
        self.boton_modelo = _Boton(self._avisa_opciones)
        self._agregar("Bark", "Listo. Escríbeme aquí o toca el orbe para hablar. Funciono aunque no tengas internet.", "bark")

    def _integrar_con_windows(self):
        pass

    def _dibujar_encabezado(self):
        self.avisa("estado", **self._estado())

    def _nada(self, *_, **__):
        pass

    _dibujar_pie = _pista = _tic_reloj = _enfocar_campo = _refrescar_claves_extra = _marcar_campos_vacios = _nada

    def _estado(self) -> dict:
        _, etiqueta, pista = ESTADOS.get(self.estado, ESTADOS["en espera"])
        return {"estado": self.estado, "etiqueta": etiqueta.capitalize(), "pista": pista}

    def _cambiar_estado(self, estado):
        self.estado = estado
        self._dibujar_encabezado()

    def _voz(self) -> dict:
        return {"activa": self._voz_activa(), "espera": self.boton_voz.estado == "disabled"}

    def _avisa_voz(self):
        # el hilo de voz termina un instante después de avisar: se mira dos veces
        for ms in (0, 400):
            self.raiz.after(ms, lambda: self.avisa("voz", **self._voz()))

    def _avisa_opciones(self):
        self.avisa("opciones", **self._opciones())

    _refrescar_motores = _refrescar_nucleo = lambda self: self.v and self._avisa_opciones()

    def _agregar(self, autor, texto, etiqueta):
        d = {"autor": autor, "texto": str(texto), "de": etiqueta, "hora": time.strftime("%H:%M")}
        self.registro = [*self.registro[-300:], d]
        self.conteo_mensajes += 1
        self.avisa("linea", **d)
        if etiqueta == "usuario":
            self.orbe.fijar_subtitulos(texto, "")
        elif etiqueta == "bark":
            self.orbe.fijar_subtitulos(bark=texto)

    def _limpiar_chat(self):
        self.registro, self.conteo_mensajes = [], 0
        self.orbe.fijar_subtitulos("", "")
        self.avisa("limpio")
        self.avisa("dice", texto="Limpié la conversación. Lo que recuerdo de ti sigue guardado.")

    # ------------------------------------------------------------ preguntas
    def _preguntar(self, titulo: str, texto: str) -> bool:
        if not self.v or not self.v.conectada:
            return super()._preguntar(titulo, texto)
        clave, r = uuid.uuid4().hex, tk.StringVar()
        self.preguntas[clave] = r
        self.avisa("pregunta", id=clave, titulo=titulo, texto=texto)
        self.raiz.wait_variable(r)
        self.preguntas.pop(clave, None)
        return r.get() == "si"

    # ------------------------------------------------------------ datos en vivo
    def _animar(self):
        if self.sesion_live and self.sesion_live.activa:
            nuevo = self.sesion_live.estado()
            if nuevo != self.estado:
                self._cambiar_estado(nuevo)
        if self.estado in ("escuchando", "hablando"):
            self.avisa("nivel", n=round(self._nivel_objetivo(), 3))
        self._vigilar()
        self.raiz.after(66, self._animar)

    def _vigilar(self) -> None:
        """Cerrar la ventana cierra a Bark; si hay un documento abierto, espera a que lo cierres."""
        ahora = time.monotonic()
        if self.s.apagar.is_set() and not getattr(self, "_cerrando", False):
            return self._cerrar()
        if getattr(self, "_cerrando", False) or not self.v:
            return
        if self.v.conectada:
            self._visto = ahora
        elif self._visto and ahora - max(self._visto, self.v.ultima) > 5:
            self._cerrar()
        elif not self._visto and ahora - self.v.nacio > 60:
            self.fallo = True
            self._cerrar()

    def _tic_sistema(self):
        try:
            d = self.telemetria.leer()
        except Exception:  # noqa: BLE001
            d = None
        if d:
            self._historial_cpu = [*getattr(self, "_historial_cpu", []), round(d["cpu"])][-60:]
            self._sistema = {**{k: d[k] for k in ("cpu", "ram", "ram_usada", "ram_total", "bateria", "corriente")}, "historia": self._historial_cpu}
            self.avisa("sistema", **self._sistema)
        self.raiz.after(2000, self._tic_sistema)

    def _medio(self) -> dict:
        e = self.medios.estado
        if not e:
            return {"hay": False, "disponible": self.medios.disponible}
        return {"hay": True, "titulo": e["titulo"], "artista": e["artista"] or e["album"], "app": e["app"], "suena": self._reproduciendo(), "duracion": e["duracion"],
                "posicion": round(medios.posicion_actual(e), 1), "portada": self._portada(e.get("portada"))}

    def _portada(self, ruta) -> str:
        if not ruta or not os.path.isfile(ruta):
            return ""
        self.v.permitir(ruta)
        from escritorio.servidor import direccion_media
        return f"{direccion_media(ruta)}&t={int(os.path.getmtime(ruta))}"

    def _tic_medios(self):
        if self.v:
            d = self._medio()
            clave = {k: x for k, x in d.items() if k != "posicion"}, int(d.get("posicion", 0) // 10)
            if clave != self._medio_dicho:
                self._medio_dicho = clave
                self.avisa("medio", **d)
        self.raiz.after(500, self._tic_medios)

    def _actualizar_clima(self, programar=True):
        def trabajo():
            try:
                from conectores.informacion import clima_datos
                datos = clima_datos(os.getenv("BARK_CIUDAD", ""))
            except Exception:  # noqa: BLE001
                datos = None
            try:
                self.raiz.after(0, lambda: self._mostrar_clima(datos))
            except (tk.TclError, RuntimeError):
                pass
        threading.Thread(target=trabajo, name="bark-clima", daemon=True).start()
        if programar:
            self.raiz.after(15 * 60 * 1000, self._actualizar_clima)

    def _mostrar_clima(self, datos):
        self._clima = datos or self._clima
        self.avisa("clima", datos=self._clima)

    # ------------------------------------------------------------ ajustes
    def _opciones(self) -> dict:
        nube = [n for n, clave in (("Gemini", config.GEMINI_API_KEY), ("ChatGPT", config.OPENAI_API_KEY)) if clave]
        local = os.path.splitext(config.NOMBRE_MODELO)[0][:30]
        falta = config.MODELO_RECOMENDADO if config.FALTA_MODELO_RECOMENDADO else None
        motor = self.motor_voz.get()
        lista = lambda valor, l: {"valor": valor, "lista": list(dict.fromkeys([*l, valor])) if valor else list(l)}
        return {
            "si": {"siempre_atento": self.siempre_atento.get(), "gemini_live": self.usar_gemini_live.get(), "interrumpir": self.interrumpir_voz.get(), "leer": self.leer_respuestas.get(),
                   "libre": self.escucha_libre.get(), "arranque": self.arranque_windows.get()},
            "elige": {"motor": lista(motor, ("auto", "gemini", "openai", "local")), "microfono": lista(self.microfono.get(), self.dispositivos_mic), "whisper": lista(self.modelo_escucha.get(), modelos_whisper_disponibles()),
                      "gemini_modelo": lista(self.modelo_gemini.get(), config.MODELOS_TTS_GEMINI), "gemini_voz": lista(self.voz_gemini.get(), config.VOCES_GEMINI), "live_modelo": lista(self.modelo_live.get(), config.MODELOS_LIVE_GEMINI),
                      "openai_modelo": lista(self.modelo_tts.get(), config.MODELOS_TTS_OPENAI), "openai_voz": lista(self.voz_nube.get(), config.VOCES_OPENAI),
                      "voz_local": lista(self.voz_seleccionada.get(), voces_locales_disponibles())},
            "puede_live": bool(gemini_live.disponible()), "vision": self.vision.activa, "vision_texto": self.boton_vision.texto,
            "cerebro": f"{local} · sin internet" if config.PROVEEDOR_PREFERIDO == "local" or not nube else " → ".join([*nube, local]),
            "voz": f"Gemini Live · {config.GEMINI_VOZ}" if self.usar_gemini_live.get() else {"auto": "Gemini, OpenAI o local" if nube else nombre_voz_local(), "gemini": f"Gemini · {config.GEMINI_VOZ}", "openai": f"OpenAI · {config.OPENAI_VOZ}"}.get(motor, nombre_voz_local()),
            "oido": self._nombre_oido(), "microfono": self.microfono.get().split("·", 1)[-1].strip()[:40], "equipo": self._texto_equipo(), "nube": nube,
            "modelo": {"nombre": falta.nombre, "gb": falta.tamano_gb, "texto": self.boton_modelo.texto, "ocupado": self.boton_modelo.estado == "disabled"} if falta else None,
        }

    def _claves(self) -> list[dict]:
        """Qué claves hay, nunca su valor: a la página solo le llega si están guardadas."""
        l = [{"clave": c, "t": t, "secreta": s, "enlace": e} for c, t, s, e in (
            ("GEMINI_API_KEY", "Gemini: voz, Live y respuestas", True, "https://aistudio.google.com/apikey"),
            ("OPENAI_API_KEY", "OpenAI: respaldo", True, "https://platform.openai.com/api-keys"),
            ("GITHUB_TOKEN", "GitHub: opcional, para conectores", True, "https://github.com/settings/tokens"))]
        try:
            from conectores import creador, mcp
            enlaces = {v: url for receta in creador.CATALOGO.values() for v, url in receta.get("claves", {}).items()}
            l += [{"clave": v, "t": v.replace("_", " ").capitalize() + " (conector)", "secreta": True, "enlace": enlaces.get(v)}
                  for v in mcp.variables_requeridas() if v not in {"USERPROFILE", "BARK_CIUDAD", *(x["clave"] for x in l)}]
        except Exception:  # noqa: BLE001
            pass
        return [{**x, "hay": bool(os.getenv(x["clave"], "").strip()), "prueba": self.pruebas.get(x["clave"], "")} for x in l]

    def guardar_claves(self, valores: dict) -> str:
        conocidas = {x["clave"] for x in self._claves()}
        valores = {k: str(v).strip() for k, v in valores.items() if k in conocidas and v is not None}
        if any(re.search(r"\s", v) for v in valores.values()):
            return "Esa clave tiene espacios en medio. Cópiala otra vez."
        try:
            config.guardar_en_env(valores)
        except OSError as error:
            return f"No pude guardarla: {error}"
        if not gemini_live.disponible():
            self.usar_gemini_live.set(False)
        for k in valores:
            self.pruebas[k] = "probando" if valores[k] and k in ("GEMINI_API_KEY", "OPENAI_API_KEY") else ""
        self._avisa_opciones()

        def probar():
            from nucleo.proveedores import diagnosticar_proveedores
            try:
                r = diagnosticar_proveedores()
            except Exception:  # noqa: BLE001
                r = {}
            self.raiz.after(0, lambda: self._mostrar_prueba_claves(r))
        threading.Thread(target=probar, name="bark-probar-claves", daemon=True).start()
        return "Guardado en tu PC. Ya quedó activo."

    def _mostrar_prueba_claves(self, resultado):
        for nombre, clave in (("gemini", "GEMINI_API_KEY"), ("openai", "OPENAI_API_KEY")):
            t = resultado.get(nombre, "")
            self.pruebas[clave] = "" if "sin clave" in t else "Funciona" if t == "HTTP 200" else "La rechazaron" if t in {"HTTP 400", "HTTP 401", "HTTP 403"} else "Funciona, pero ya no tiene saldo" if t == "HTTP 429" else "No pude probarla: revisa tu internet"
        self.avisa("claves", lista=self._claves())

    def _refrescar_voces(self):
        self._agregar("Sistema", "Ya tienes las voces nuevas. Elige una en Ajustes, en «Voz sin internet».", "sistema")
        self._avisa_opciones()

    # ------------------------------------------------------------ cerrar
    def _cerrar(self):
        if getattr(self, "_cerrando", False):
            return
        for r in list(self.preguntas.values()):
            r.set("no")
        olvidar_estado()
        self._cerrando = True
        self._apagar_motores()
        clave, limite = self.v.clave if self.v else "", time.monotonic() + 12 * 3600

        def espera():
            self.s.ventanas.pop(clave, None)
            if self.s.apagar.is_set() or getattr(self, "fallo", False) or not self.s.vivas() or time.monotonic() > limite:
                return self.raiz.destroy()
            self.raiz.after(1000, espera)
        self.raiz.after(300, espera)


def poner(b: VentanaPagina) -> None:
    """Lo que la página puede pedir. Todo lo que toca a Tk pasa a su hilo."""
    from escritorio.archivero import Falla
    s = b.s

    def hace(nombre):
        def con(f):
            s.manejadores["b:" + nombre] = f
            return f
        return con

    def en_tk(f, espera: float = 6):
        listo, r = threading.Event(), {}

        def corre():
            try:
                r["d"] = f()
            except Exception as error:  # noqa: BLE001
                r["error"] = error
            listo.set()
        b.raiz.after(0, corre)
        listo.wait(espera)  # una pregunta deja el pedido a medias: la página sigue y lo demás llega por avisos
        if "error" in r:
            raise r["error"]
        return r.get("d")

    @hace("todo")
    def todo(v, d, _):
        def junta():
            b.v = v if v.clave else b.v
            return {**b._estado(), "voz": b._voz(), "registro": b.registro[-120:], "clima": b._clima, "sistema": b._sistema, "medio": b._medio(), "opciones": b._opciones(), "ocupado": b.campo.estado == "disabled",
                    "nombre": str(permisos.preferencia("nombre") or "")}
        return en_tk(junta)

    @hace("manda")
    def manda(v, d, _):
        t = str(d.get("texto") or "").strip()[:8000]
        if t:
            en_tk(lambda: b._enviar_consulta(t))
        return {}

    @hace("orbe")
    def orbe(v, d, _):
        en_tk(b._tocar_orbe, 0.2)

    @hace("voz")
    def voz(v, d, _):
        def cambia():
            if "activa" not in d or bool(d["activa"]) != b._voz_activa():
                b._alternar_voz()
        en_tk(cambia, 0.2)

    @hace("interrumpe")
    def interrumpe(v, d, _):
        en_tk(b._interrumpir)

    @hace("responde")
    def responde(v, d, _):
        r = b.preguntas.get(str(d.get("id")))
        if r:
            b.raiz.after(0, lambda: r.set("si" if d.get("si") else "no"))

    SI = {"siempre_atento": (b.siempre_atento, b._cambiar_siempre_atento), "gemini_live": (b.usar_gemini_live, b._cambiar_gemini_live), "interrumpir": (b.interrumpir_voz, b._cambiar_interrupcion),
          "leer": (b.leer_respuestas, b._cambiar_lectura), "libre": (b.escucha_libre, b._cambiar_escucha_libre), "arranque": (b.arranque_windows, b._cambiar_arranque)}
    ELIGE = {"motor": (b.motor_voz, b._cambiar_motor_voz), "microfono": (b.microfono, b._cambiar_microfono), "whisper": (b.modelo_escucha, b._cambiar_modelo_escucha), "gemini_modelo": (b.modelo_gemini, b._cambiar_voz_gemini),
             "gemini_voz": (b.voz_gemini, b._cambiar_voz_gemini), "live_modelo": (b.modelo_live, b._cambiar_modelo_live), "openai_modelo": (b.modelo_tts, b._cambiar_voz_nube), "openai_voz": (b.voz_nube, b._cambiar_voz_nube),
             "voz_local": (b.voz_seleccionada, b._cambiar_voz)}

    @hace("pon")
    def pon(v, d, _):
        """Un ajuste. Lo que la lógica diría en el chat se regresa para enseñarlo junto al ajuste."""
        k, valor = str(d.get("que")), d.get("valor")

        def cambia():
            dicho = []
            b._agregar = lambda autor, texto, etiqueta: dicho.append(texto)
            try:
                if k in SI:
                    SI[k][0].set(bool(valor))
                    SI[k][1]()
                elif k in ELIGE and valor in b._opciones()["elige"][k]["lista"]:
                    ELIGE[k][0].set(valor)
                    ELIGE[k][1](valor)
                else:
                    raise Falla("No conozco ese ajuste.")
            finally:
                del b._agregar
            b._avisa_opciones()
            return {"dice": " ".join(dicho), "opciones": b._opciones()}
        return en_tk(cambia) or {}

    HACE = {"microfono": b._probar_microfono, "voces": b._descargar_voces, "modelo": b._descargar_modelo, "vision": b._alternar_vision, "fondo": b._segundo_plano, "diagnostico": b._diagnostico,
            "limpiar": b._limpiar_chat, "accesos": b._crear_accesos_directos}

    @hace("hace")
    def hacer(v, d, _):
        f = HACE.get(str(d.get("que")))
        if not f:
            raise Falla("No sé hacer eso.")
        en_tk(f, 0.3)

    @hace("reiniciar")
    def reiniciar(v, d, _):
        from escritorio import centro
        centro._lanzar(os.path.join(config.CARPETA_BASE, "nucleo", "aplicar.py"), str(os.getpid()), "-B", os.path.join(config.CARPETA_BASE, "iniciar_bark.pyw"))
        threading.Timer(0.8, s.apagar.set).start()
        return {"bien": True}
    s.manejadores["c:reiniciar"] = reiniciar

    @hace("ciudad")
    def ciudad(v, d, _):
        t = " ".join(str(d.get("ciudad") or "").split())[:80]
        if t:
            from conectores.informacion import clima_datos
            try:
                datos = clima_datos(t)
            except Exception:  # noqa: BLE001
                datos = None
            if not datos:
                raise Falla(f"No encontré «{t}». Prueba con el nombre del municipio.")
            permisos.guardar_preferencia("ciudad", t)
            try:
                config.guardar_en_env({"BARK_CIUDAD": t})
            except OSError:
                os.environ["BARK_CIUDAD"] = t
            en_tk(lambda: b._mostrar_clima(datos))
        return {"ciudad": os.getenv("BARK_CIUDAD", "") or (b._clima or {}).get("ciudad", "")}

    @hace("medio")
    def medio(v, d, _):
        o = str(d.get("orden"))
        if o == "reproducir":
            def toca():
                if b.medios.estado:
                    medios.tecla("reproducir")
                    b._play_forzado = (not b._reproduciendo(), time.monotonic() + 3.0)
            en_tk(toca)
        elif o in ("anterior", "siguiente", "subir", "bajar"):
            medios.tecla(o)
        elif o == "opciones":
            e = b.medios.estado
            return {"lista": [{"id": a, "t": t} for a, t in medios.opciones_ventana(e)] if e else []}
        elif o == "ventana" and b.medios.estado:
            return {"dice": medios.ajustar_ventana_reproductor(b.medios.estado, str(d.get("valor")))}
        return {}
    b._play_forzado = None

    @hace("claves")
    def claves(v, d, _):
        if "valores" in d:
            dice = en_tk(lambda: b.guardar_claves(d["valores"]))
            return {"dice": dice, "lista": b._claves()}
        return {"lista": b._claves()}

    @hace("enlace")
    def enlace(v, d, _):
        """Solo abre las páginas de claves que Bark ya conoce."""
        u = next((x["enlace"] for x in b._claves() if x["clave"] == d.get("clave")), None)
        if u:
            import webbrowser
            webbrowser.open(u)

    @hace("permisos")
    def permisos_(v, d, _):
        k = str(d.get("que") or "")
        if k in ("microfono", "camara"):
            permisos.guardar_consentimiento(k, bool(d.get("valor")))
        elif k == "detectar":
            en_tk(lambda: (b.microfono.set(AUTOMATICO_MIC), b._cambiar_microfono(AUTOMATICO_MIC)))
        elif k in ("microphone", "webcam"):
            permisos.abrir_ajustes_privacidad(k)
        elif k == "grabacion":
            permisos.abrir_ajustes_grabacion()
        return {"texto": permisos.resumen(), "microfono": permisos.consentimiento("microfono") is True, "camara": permisos.consentimiento("camara") is True}

    @hace("conectores")
    def conectores(v, d, _):
        from conectores import REGISTRO, mcp
        if d.get("recargar"):
            mcp.conectar_todo()
        if d.get("configurar"):
            import shutil
            if not os.path.exists(mcp.RUTA_CONFIG):
                shutil.copyfile(os.path.join(os.path.dirname(mcp.RUTA_CONFIG), "conectores_mcp.example.json"), mcp.RUTA_CONFIG)
            os.startfile(mcp.RUTA_CONFIG)
        q = str(d.get("busca") or "").strip()
        if q:
            return {"halladas": [{"firma": h.firma(), "d": h.descripcion} for h in REGISTRO.buscar(q, limite=15, solo_disponibles=False)]}
        return {"lista": sorted(REGISTRO.estado(), key=lambda c: (not c["disponible"], c["origen"] != "integrado", c["nombre"])), "herramientas": len(REGISTRO.herramientas),
                "errores": [f"{m}: {e}" for m, e in REGISTRO.errores_carga.items()]}

    @hace("biblioteca")
    def biblioteca(v, d, _):
        periodo = d.get("periodo") if d.get("periodo") in ("hoy", "semana", "todo") else "hoy"
        turnos = biblioteca_conversaciones(periodo, str(d.get("busca") or ""), limite=300)
        return {"lista": [{"cuando": str(t["creado_en"]), "tu": t["usuario"], "bark": t["chet"]} for t in turnos], **estadisticas_biblioteca()}

    @hace("memoria")
    def memoria(v, d, _):
        return {"lista": [{"c": r["categoria"], "t": r["contenido"]} for r in buscar_recuerdos(str(d.get("busca") or ""), limite=100, incluir_sensibles=True)]}

    @hace("optimiza")
    def optimiza(v, d, _):
        return {"texto": comandos.resumen_optimizacion()}


# ---------------------------------------------------------------- arranque
def _ruta_estado():
    from escritorio import rutas
    return rutas.datos() / ESTADO


def olvidar_estado() -> None:
    try:
        if json.loads(_ruta_estado().read_text(encoding="utf-8")).get("pid") == os.getpid():
            _ruta_estado().unlink()
    except (OSError, ValueError):
        pass


def ya_abierto() -> bool:
    """Si Bark ya está abierto, lo trae al frente en vez de abrir otro."""
    import requests
    try:
        d = json.loads(_ruta_estado().read_text(encoding="utf-8"))
        with requests.Session() as sesion:
            sesion.trust_env = False
            r = sesion.post(f"http://127.0.0.1:{int(d['puerto'])}/{d['clave']}/ctl", json={"que": "al_frente", "datos": {}}, timeout=4)
        return r.status_code == 200 and "error" not in r.json()
    except (OSError, ValueError, KeyError, TypeError, requests.RequestException):
        return False


def nitido() -> None:
    """Lo poco que Tk todavía dibuja en este hilo (avisos de Windows) sale a la resolución real de la pantalla."""
    try:
        import ctypes
        f = ctypes.windll.user32.SetThreadDpiAwarenessContext
        f.restype, f.argtypes = ctypes.c_void_p, [ctypes.c_void_p]
        f(ctypes.c_void_p(-2))
    except (AttributeError, OSError):
        pass


def crear(mostrar: bool = True) -> VentanaPagina:
    from escritorio import __main__ as escritorio
    s = escritorio.crear()
    s.arrancar()
    b = VentanaPagina(s)
    s.soltar = escritorio.registrar(s)
    b.v = s.ventana(PAGINA, mostrar=mostrar, tamano=TAMANO)
    s.manejadores["ctl:al_frente"] = lambda v, d, _: _al_frente(b)
    ruta = _ruta_estado()
    temporal = ruta.with_suffix(".nuevo")
    temporal.write_text(json.dumps({"puerto": s.puerto, "clave": s.clave, "pid": os.getpid()}), encoding="utf-8")
    os.replace(temporal, ruta)
    return b


def _al_frente(b: VentanaPagina) -> dict:
    from nucleo import mirada
    h = mirada.buscar_ventana("Bark", exacto=True)
    if h and b.v.conectada:
        mirada.al_frente(h)
        return {}
    return {"error": "sin ventana"}


def iniciar() -> bool:
    """True si la página llevó a Bark hasta que se cerró. False: no hay navegador y toca la ventana de respaldo."""
    from escritorio import ventana
    if not ventana.navegador():
        return False
    if ya_abierto():
        return True
    nitido()
    b = crear()
    try:
        b.ejecutar()
    finally:
        olvidar_estado()
        b.s.soltar()
        b.s.cerrar()
        audio_vivo.interrumpir()
    return not getattr(b, "fallo", False)
