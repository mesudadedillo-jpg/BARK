"""python -m escritorio [archivo | --pagina nombre | --encima] — abre el editor o una herramienta de Bark.

Solo hay un servidor: si ya está abierto, se le pide que abra otra ventana.
"""

from __future__ import annotations

import json
import os
import sys
import time

from nucleo import aplicar

if __name__ == "__main__":
    aplicar.al_abrir()  # una versión ya bajada se instala antes de cargar lo demás

import requests  # noqa: E402

from escritorio import rutas  # noqa: E402

ESTADO = "escritorio.json"


def _estado():
    return rutas.datos() / ESTADO


def pedir_a_otro(orden: dict) -> bool:
    """Si ya hay un Bark de escritorio abierto le pasa el pedido. Regresa si lo atendió."""
    try:
        d = json.loads(_estado().read_text(encoding="utf-8"))
        with requests.Session() as s:
            s.trust_env = False
            r = s.post(f"http://127.0.0.1:{int(d['puerto'])}/{d['clave']}/ctl", json={"que": "abrir", "datos": orden}, timeout=4)
        return r.status_code == 200 and "error" not in r.json()
    except (OSError, ValueError, KeyError, TypeError, requests.RequestException):
        return False


def pedir_al_abierto(que: str, datos: dict) -> dict | None:
    """Le pregunta algo al Bark de escritorio que ya está abierto. None si no hay."""
    try:
        d = json.loads(_estado().read_text(encoding="utf-8"))
        with requests.Session() as s:
            s.trust_env = False
            r = s.post(f"http://127.0.0.1:{int(d['puerto'])}/{d['clave']}/ctl", json={"que": "pedir", "datos": {"que": que, "datos": datos}}, timeout=15).json()
        return None if "error" in r else r
    except (OSError, ValueError, KeyError, TypeError, requests.RequestException):
        return None


def crear():
    from escritorio import archivos, centro, dia, editor, encima, limpieza, medios
    from escritorio.servidor import Servidor
    s = Servidor()
    editor.poner(s)
    centro.poner(s)
    limpieza.poner(s)
    dia.poner(s)
    medios.poner(s)
    archivos.poner(s)
    s.encima = encima.Encima(s)
    s.manejadores["ctl:abrir"] = lambda v, d, _: abrir(s, d)
    s.manejadores["ctl:pedir"] = lambda v, d, parte: s.manejadores[d["que"]](v, d.get("datos") or {}, parte) if d.get("que") in ("m:inicio", "m:para", "m:cancela") else {}
    return s


def abrir(s, d: dict) -> None:
    if "encima" in d:
        s.encima.aparecer(int(d["encima"] or 0), str(d.get("accion") or ""), str(d.get("con") or ""))
    elif d.get("pagina"):
        from escritorio.centro import abrir_pagina
        v = abrir_pagina(s, str(d["pagina"]))
        if v and d.get("datos"):
            for r in d["datos"].get("rutas") or []:
                v.permitir(r)
            v.avisar("datos", **d["datos"])
    elif d.get("archivo"):
        s.abrir_archivo(str(d["archivo"]), str(d.get("orden") or ""))
    else:
        v = s.ventana()
        v.avisar(str(d.get("que") or "inicio"), **(d.get("datos") or {}))


def registrar(s):
    """Desde ahora los pedidos de otras ventanas llegan a este servidor, si no hay otro atendiendo. Regresa cómo dejar de hacerlo."""
    estado = _estado()
    if pedir_al_abierto("vivo", {}) is None:
        temporal = estado.with_suffix(".nuevo")
        temporal.write_text(json.dumps({"puerto": s.puerto, "clave": s.clave, "pid": os.getpid()}), encoding="utf-8")
        os.replace(temporal, estado)

    def soltar() -> None:
        try:
            if json.loads(estado.read_text(encoding="utf-8")).get("pid") == os.getpid():
                estado.unlink()
        except (OSError, ValueError):
            pass
    return soltar


def principal(args: list[str]) -> int:
    orden: dict = {}
    if args[:1] == ["--pagina"] and len(args) > 1:
        orden = {"pagina": args[1], "datos": json.loads(args[3]) if args[2:3] == ["--datos"] else {}}
    elif args[:1] == ["--encima"]:
        from nucleo import mirada
        orden = {"encima": int(args[1]) if len(args) > 1 and args[1].isdigit() else mirada.ventana_de_trabajo(), "accion": args[2] if len(args) > 2 else "", "con": args[3] if len(args) > 3 else ""}
        mirada.ceder_turno()
    elif args[:1] == ["--que"] and len(args) > 1:
        orden = {"que": args[1], "datos": json.loads(args[2]) if len(args) > 2 else {}}
    elif args and args[0]:
        orden = {"archivo": os.path.abspath(args[0]), "orden": " ".join(args[1:])}
    if pedir_a_otro(orden):
        return 0
    s = crear()
    s.arrancar()
    soltar = registrar(s)
    from nucleo import mirada
    mirada.atajo(lambda: s.encima.aparecer(mirada.ventana_de_trabajo()))
    abrir(s, orden)
    try:
        while s.vivas() and not s.apagar.is_set():
            time.sleep(1)
    except KeyboardInterrupt:
        pass
    finally:
        soltar()
        s.cerrar()
    return 0


if __name__ == "__main__":
    if sys.platform == "win32" and sys.stdout is None:  # con pythonw no hay consola
        sys.stdout = sys.stderr = open(os.devnull, "w", encoding="utf-8")
    raise SystemExit(principal(sys.argv[1:]))
