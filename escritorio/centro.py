"""Las ventanas de Bark que no son el editor: herramientas, Spotify, respuestas, voz y actualizaciones."""

from __future__ import annotations

import json
import os
import subprocess
import sys
import threading
import time

from config import config
from escritorio import ia_texto, rutas
from escritorio.archivero import Falla
from nucleo import actualizador, aplicar

PAGINAS = {"inicio": (1080, 760), "spotify": (440, 780), "respuestas": (980, 760), "voz": (760, 720), "actualizaciones": (760, 680), "guia": (880, 760), "limpieza": (1040, 780), "dia": (1080, 800), "medios": (1160, 820), "archivos": (1120, 820)}
#: Otras formas de pedir cada una, por voz o en la línea de comandos.
OTROS = {"herramientas": "inicio", "centro": "inicio", "musica": "spotify", "música": "spotify", "version": "actualizaciones", "ayuda": "guia", "notas": "dia/notas", "alarmas": "dia/alarmas", "transcripciones": "medios", "subtitulos": "medios", "taller": "archivos"}


def abrir_pagina(s, nombre: str, **_):
    nombre = OTROS.get(nombre, nombre)
    if nombre == "encima":
        from nucleo import mirada
        return s.encima.aparecer(mirada.ventana_de_trabajo())
    base = nombre.split("/")[0]
    if base not in PAGINAS:
        nombre = base = "inicio"
    return s.ventana("centro/index.html#" + nombre, tamano=PAGINAS[base])


def _version() -> str:
    return actualizador.actual().get("version", "")


def _atento() -> dict:
    from nucleo import inicio_windows
    try:
        from nucleo.servicio import RUTA_PID, _pid_sigue_activo
        with open(RUTA_PID, encoding="utf-8") as f:
            activo = _pid_sigue_activo(int(f.read().strip()))
    except Exception:
        activo = False
    from nucleo import enlaces
    return {"activo": activo, "arranque": inicio_windows.activado(), "explorador": enlaces.activado()}


def _python() -> str:
    candidato = os.path.join(os.path.dirname(sys.executable), "pythonw.exe")
    return candidato if os.path.isfile(candidato) else sys.executable


def _lanzar(*args: str) -> None:
    subprocess.Popen([_python(), "-B", *args], cwd=config.CARPETA_BASE, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))


def poner(s) -> None:
    hace = lambda nombre: lambda f: s.manejadores.setdefault(nombre, f) and f
    musica: dict = {}

    def control():
        from nucleo import spotify
        if "c" not in musica:
            musica["c"] = spotify.Control()
        musica["c"].iniciar()
        return musica["c"]

    s.al_cerrar.append(lambda: musica["c"].cerrar() if "c" in musica else None)

    # ------------------------------------------------------------ herramientas
    @hace("c:inicio")
    def inicio(v, d, _):
        try:
            dijo = json.loads((aplicar.lista() / "dijo.json").read_text(encoding="utf-8"))
            (aplicar.lista() / "dijo.json").unlink()
        except (OSError, ValueError):
            dijo = None
        return {"version": _version(), "atento": _atento(), "recientes": s.archivos.recientes()[:6], "dijo": dijo, "pendiente": bool(aplicar.pendiente())}

    @hace("c:ia")
    def ia(v, d, _):
        return ia_texto.datos()

    @hace("c:abrir")
    def abrir(v, d, _):
        if d.get("pagina"):
            abrir_pagina(s, str(d["pagina"]))
        elif d.get("reciente") is not None:
            r = next((x for x in s.archivos.recientes() if x["uri"] == d["reciente"]), None)
            if not r:
                raise Falla("Ese archivo ya no está donde lo dejaste.")
            s.abrir_archivo(r["uri"])
        else:
            nueva = s.ventana()
            nueva.avisar(str(d.get("que") or "inicio"), **(d.get("datos") or {}))

    @hace("c:bark")
    def bark(v, d, _):
        _lanzar(os.path.join(config.CARPETA_BASE, "iniciar_bark.pyw"))

    @hace("c:atento")
    def atento(v, d, _):
        from nucleo import inicio_windows, servicio
        if "explorador" in d:
            from nucleo import enlaces
            return {"dice": enlaces.activar() if d["explorador"] else enlaces.quitar(), **_atento()}
        if "arranque" in d:
            return {"dice": inicio_windows.activar(bool(d["arranque"])), **_atento()}
        if d.get("encender"):
            dice = servicio.iniciar_en_segundo_plano()
            for _i in range(20):
                time.sleep(0.25)
                if _atento()["activo"]:
                    break
            return {"dice": dice, **_atento()}
        return {"dice": "Para apagarlo haz clic derecho en su pastilla, o di «Bark, apágate».", **_atento()}

    # ------------------------------------------------------------ Spotify
    @hace("c:spotify")
    def spotify_(v, d, _):
        from nucleo import medios, spotify
        c = control()
        e = c.estado
        r = {"disponible": c.disponible, "instalado": spotify.instalado(), "suena": None}
        if e:
            clave = f"{e['titulo']}|{e['artista']}"
            r["suena"] = {**{k: e[k] for k in ("titulo", "artista", "album", "reproduciendo", "duracion", "mezclar", "repetir")}, "posicion": medios.posicion_actual(e), "clave": clave}
            if d.get("tengo") != clave:
                r["suena"]["portada"] = c.portada()
        return r

    @hace("c:orden")
    def orden(v, d, _):
        from nucleo import medios, spotify
        o = str(d.get("orden"))
        if o in ("subir", "bajar", "silenciar"):
            medios.tecla(o)
            return {"bien": True}
        if o not in spotify.ORDENES:
            raise Falla("No sé hacer eso.")
        valor = d.get("valor")
        valor = "" if valor is None else str(round(float(valor), 2)) if o == "ir" else "1" if o == "mezclar" and valor else "0" if o == "mezclar" else str(valor) if valor in ("None", "Track", "List") else ""
        return {"bien": control().ordenar(o, valor)}

    @hace("c:spotify_abrir")
    def spotify_abrir(v, d, _):
        from nucleo import spotify
        return {"app": spotify.abrir({"favoritas": "spotify:collection:tracks"}.get(str(d.get("que")), "spotify:"))}

    @hace("c:buscar")
    def buscar(v, d, _):
        import requests
        from nucleo import spotify
        q = " ".join(str(d.get("q") or "").split())
        if not q:
            return {"lista": []}
        try:
            return {"lista": spotify.buscar(q)}
        except (requests.RequestException, ValueError) as error:
            raise Falla("No pude buscar: revisa tu internet.") from error

    @hace("c:poner")
    def poner_(v, d, _):
        from nucleo import spotify
        t, a = str(d.get("titulo") or "")[:120], str(d.get("artista") or "")[:80]
        dice = spotify.poner(t, a, control())
        ruta = rutas.datos() / "spotify.json"
        try:
            l = [x for x in json.loads(ruta.read_text(encoding="utf-8")) if (x["titulo"], x["artista"]) != (t, a)]
        except (OSError, ValueError, KeyError, TypeError):
            l = []
        ruta.write_text(json.dumps([{"titulo": t, "artista": a}, *l][:12], ensure_ascii=False), encoding="utf-8")
        return {"dice": dice}

    @hace("c:puestas")
    def puestas(v, d, _):
        try:
            return {"lista": json.loads((rutas.datos() / "spotify.json").read_text(encoding="utf-8"))}
        except (OSError, ValueError):
            return {"lista": []}

    # ------------------------------------------------------------ respuestas y voz
    @hace("c:respuestas")
    def respuestas_(v, d, _):
        from nucleo import respuestas
        r = respuestas.cargar()
        return {"mias": respuestas.mias(), "temas": [{"id": t.nombre, "cuando": t.dichos[:6], "di": t.textos} for t in r.temas.values() if t.textos and t.dichos and not t.nombre.startswith("mia_")],
                "grabadas": len(_clips())}

    def _clips():
        from nucleo import clips
        return clips.cargar()

    @hace("c:contesta")
    def contesta(v, d, _):
        """Qué diría Bark, sin ejecutar ninguna orden."""
        from nucleo import cerebro
        t = str(d.get("texto") or "")[:200]
        accion = cerebro._accion_directa(t)
        dice = cerebro._respuesta_directa(t) or (None if accion else cerebro._respuesta_sabida(t))
        return {"dice": dice, "orden": bool(accion and not dice)}

    @hace("c:oir")
    def oir(v, d, _):
        from nucleo import voz_local
        try:
            voz_local.hablar_local(str(d.get("texto") or "")[:500], literal=True)
        except Exception as error:
            raise Falla("Esa frase no está grabada y todavía no tienes mi voz instalada. Se baja en la página de Voz.") from error
        return {}

    @hace("decir:c:callar")
    def callar(v, d, _):
        from nucleo import voz_local
        voz_local.detener_voz()

    @hace("c:ensenar")
    def ensenar(v, d, _):
        from nucleo import respuestas
        try:
            return respuestas.ensenar(str(d.get("cuando") or ""), str(d.get("di") or ""))
        except ValueError as error:
            raise Falla(str(error)) from error

    @hace("c:olvidar")
    def olvidar(v, d, _):
        from nucleo import respuestas
        return {"bien": respuestas.olvidar(str(d.get("id") or ""))}

    @hace("c:voz")
    def voz(v, d, _):
        from nucleo import voz_local, voz_supertonic
        return {"voces": [{"id": n, "d": voz_supertonic.DESCRIPCIONES.get(n, "")} for n in voz_supertonic.VOCES], "elegida": config.VOZ_SUPERTONIC, "motor": config.VOZ_LOCAL,
                "instalada": voz_supertonic.instalado(), "alguna": voz_local._hay_motor(), "grabadas": len(_clips()), "usa": config.VOZ_GRABADA, "nube": config.MODO_VOZ}

    @hace("c:voz_pon")
    def voz_pon(v, d, _):
        from config.config import guardar_en_env
        from nucleo import voz_local, voz_supertonic
        cambios = {}
        if d.get("voz") in voz_supertonic.VOCES:
            config.VOZ_SUPERTONIC, config.VOZ_LOCAL = d["voz"], "supertonic"
            cambios.update(BARK_VOZ_SUPERTONIC=d["voz"], BARK_VOZ_LOCAL="supertonic")
        if "grabadas" in d:
            config.VOZ_GRABADA = bool(d["grabadas"])
            cambios["BARK_VOZ_GRABADA"] = "1" if d["grabadas"] else "0"
        if cambios:
            guardar_en_env(cambios)
            voz_local.reiniciar()
        return voz(v, {}, None)

    @hace("c:voz_baja")
    def voz_baja(v, d, _):
        """La descarga se ve en su propia ventana negra: dice cuánto pesa y pregunta antes de empezar."""
        if sys.platform != "win32":
            raise Falla("Esto solo se hace en Windows.")
        py = os.path.join(os.path.dirname(sys.executable), "python.exe")
        subprocess.Popen(["cmd", "/k", py if os.path.isfile(py) else sys.executable, os.path.join(config.CARPETA_BASE, "descargar_modelo.py"), "--sin-internet"],
                         cwd=config.CARPETA_BASE, creationflags=0x00000010)
        return {}

    # ------------------------------------------------------------ versiones
    @hace("c:version")
    def version(v, d, _):
        a = actualizador.actual()
        return {"actual": a.get("version", ""), "fecha": a.get("fecha", ""), "novedades": a.get("novedades") or [], "pendiente": (aplicar.pendiente() or {}).get("version")}

    @hace("c:revisar")
    def revisar(v, d, _):
        try:
            return actualizador.revisar()
        except actualizador.Problema as error:
            raise Falla(str(error)) from error

    @hace("c:bajar")
    def bajar(v, d, parte):
        try:
            return actualizador.bajar(lambda a, b: parte(json.dumps([a, b])))
        except actualizador.Problema as error:
            raise Falla(str(error)) from error

    @hace("c:reiniciar")
    def reiniciar(v, d, _):
        """Cierra estas ventanas, instala lo pendiente y vuelve a abrir la página de actualizaciones."""
        _lanzar(os.path.join(config.CARPETA_BASE, "nucleo", "aplicar.py"), str(os.getpid()), "-B", "-m", "escritorio", "--pagina", "actualizaciones")
        threading.Timer(0.8, s.apagar.set).start()
