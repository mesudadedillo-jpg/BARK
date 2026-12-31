"""La página de limpieza: enseña, y borra solo lo que la persona marcó y confirmó ahí."""

from __future__ import annotations

import base64
import io
import os
import re
import subprocess
import threading
import time

from escritorio.archivero import Falla
from nucleo import limpieza as L

TOPE = 500


def poner(s) -> None:
    hace = lambda nombre: lambda f: s.manejadores.setdefault(nombre, f) and f
    #: Lo que se ha enseñado: fuera de aquí no se borra nada, pida lo que pida la página.
    visto: dict[str, L.Cosa] = {}
    e: dict = {"todo": [], "cuando": 0.0, "donde": {}, "basura": {}, "grupos": None, "turno": 0}
    cerrojo = threading.Lock()

    def todo(refresca: bool = False) -> list[L.Cosa]:
        with cerrojo:
            if refresca or not e["cuando"] or time.monotonic() - e["cuando"] > 600:
                e["donde"] = L.carpetas()
                e["todo"], e["cuando"], e["grupos"] = L.recorrer(e["donde"].values()), time.monotonic(), None
            return e["todo"]

    def ficha(c: L.Cosa, **mas) -> dict:
        visto[os.path.normcase(c.ruta)] = c
        return {"ruta": c.ruta, "nombre": c.nombre, "peso": c.tamano, "fecha": int(c.fecha), "tipo": c.tipo, "carpeta": os.path.basename(os.path.dirname(c.ruta)), "donde": os.path.dirname(c.ruta), **mas}

    @hace("l:estado")
    def estado(v, d, _):
        m = L.medidas()
        return {**m, "revision": L.revisar(m)}

    @hace("l:listas")
    def listas(v, d, _):
        l = todo(bool(d.get("refresca")))
        r = []
        for k, (titulo, nota) in L.LISTAS.items():
            x = L.lista(k, l, e["donde"])
            if x or k == "repetidos":
                r.append({"id": k, "titulo": titulo, "nota": nota, "cuantos": len(x), "peso": sum(c.tamano for c in x)})
        return {"listas": r, "archivos": len(l), "peso": sum(c.tamano for c in l)}

    @hace("l:lista")
    def lista(v, d, parte):
        k = str(d.get("cual"))
        if k not in L.LISTAS:
            raise Falla("No conozco esa lista.")
        l = todo()
        titulo, nota = L.LISTAS[k]
        if k == "repetidos":
            e["turno"] += 1
            yo, ultimo = e["turno"], [-1]

            def avance(n):
                if n != ultimo[0]:
                    ultimo[0] = n
                    parte(n)
            if e["grupos"] is None:
                g = L.repetidos(l, e["donde"], avance, lambda: e["turno"] == yo and not s.apagar.is_set())
                if e["turno"] == yo:
                    e["grupos"] = g
            else:
                g = e["grupos"]
            filas = [ficha(c, grupo=i, marcado=j > 0) for i, x in enumerate(g[:200]) for j, c in enumerate(x)]
            return {"titulo": titulo, "nota": nota if filas else "", "filas": filas, "total": sum(len(x) for x in g), "peso": sum(x[0].tamano * (len(x) - 1) for x in g)}
        x = L.lista(k, l, e["donde"])
        return {"titulo": titulo, "nota": nota, "filas": [ficha(c) for c in x[:TOPE]], "total": len(x), "peso": sum(c.tamano for c in x)}

    @hace("decir:l:para")
    def para(v, d, _):
        e["turno"] += 1

    @hace("l:borra")
    def borra(v, d, _):
        """A la Papelera, y solo lo que se enseñó y sigue igual que cuando se enseñó."""
        van, cambio = [], 0
        for r in d.get("rutas") or []:
            c = visto.get(os.path.normcase(str(r)))
            try:
                if c and os.path.getsize(c.ruta) == c.tamano:
                    van.append(c)
                    continue
            except OSError:
                pass
            cambio += 1
        idos = {os.path.normcase(r) for r in L.a_la_papelera([c.ruta for c in van])}
        with cerrojo:
            e["todo"] = [c for c in e["todo"] if os.path.normcase(c.ruta) not in idos]
            if e["grupos"]:
                e["grupos"] = [y for y in ([c for c in x if os.path.normcase(c.ruta) not in idos] for x in e["grupos"]) if len(y) > 1]
        return {"idos": [c.ruta for c in van if os.path.normcase(c.ruta) in idos], "peso": sum(c.tamano for c in van if os.path.normcase(c.ruta) in idos), "quedan": len(van) - len(idos) + cambio}

    @hace("l:basura")
    def basura(v, d, _):
        l = L.basura()
        e["basura"] = {x["id"]: x for x in l}
        return {"basura": [{k: x[k] for k in ("id", "titulo", "nota", "peso", "listo")} | {"cuantos": len(x["archivos"])} for x in l]}

    @hace("l:tira")
    def tira(v, d, _):
        n = sum(L.borrar_basura(e["basura"][k]) for k in d.get("cuales") or [] if k in e["basura"] and e["basura"][k]["listo"])
        return {"peso": n}

    @hace("l:mini")
    def mini(v, d, _):
        c = visto.get(os.path.normcase(str(d.get("ruta"))))
        if not c or c.tipo != "foto" or c.tamano > 80_000_000:
            return {}
        from PIL import Image, ImageOps
        try:
            with Image.open(c.ruta) as i:
                i.draft("RGB", (160, 160))
                i = ImageOps.exif_transpose(i).convert("RGB")
                i.thumbnail((96, 96))
                b = io.BytesIO()
                i.save(b, "JPEG", quality=70)
            return {"img": "data:image/jpeg;base64," + base64.b64encode(b.getvalue()).decode()}
        except Exception:  # noqa: BLE001 - formato que Pillow no abre
            return {}

    @hace("l:ver")
    def ver(v, d, _):
        c = visto.get(os.path.normcase(str(d.get("ruta"))))
        if not c or not os.path.isfile(c.ruta):
            raise Falla("Ese archivo ya no está.")
        if d.get("carpeta"):
            if L.ES_WINDOWS:
                subprocess.Popen(f'explorer.exe /select,"{c.ruta}"')
        elif c.ext in (".exe", ".msi", ".msix", ".bat", ".cmd", ".ps1", ".vbs", ".js", ".lnk", ".scr"):
            raise Falla("Es un programa: no lo abro desde aquí. Puedes ver su carpeta.")
        else:
            s.abrir_archivo(c.ruta)
        return {}

    @hace("l:arranque")
    def arranque(v, d, _):
        from acciones import comandos
        if not L.ES_WINDOWS:
            return {"lista": []}
        if d.get("id"):
            x = next((x for x in comandos.obtener_elementos_inicio(False) if x["id"] == d["id"]), None)
            if not x:
                raise Falla("Ese programa ya no está en la lista.")
            dice = comandos._cambiar_elemento_inicio(x, bool(d.get("activo")))
            comandos._cache_inicio = None
            if not dice.startswith(("Reactivé", "Desactivé")):
                raise Falla(dice)
        return {"lista": [{"id": x["id"], "nombre": re.sub(r"\s*\{[0-9A-Fa-f-]{30,}\}$", "", x["nombre"]), "origen": x["origen"], "activo": x["activo"]} for x in sorted(comandos.obtener_elementos_inicio(False), key=lambda x: (not x["activo"], x["nombre"].lower()))]}

    @hace("l:cierra")
    def cierra(v, d, _):
        return {"bien": L.cerrar(str(d.get("exe") or ""))}

    @hace("l:suelta")
    def suelta(v, d, _):
        antes = L.medidas()["ram_libre"]
        L.soltar_modelo()
        time.sleep(2)
        ya = L.medidas()["ram_libre"]
        return {"dice": f"Listo. La memoria libre pasó de {L.peso(antes)} a {L.peso(ya)}." if ya - antes > 100e6 else f"Listo, pero la memoria libre casi no cambió: hay {L.peso(ya)}."}

    ABRE = {"papelera": "shell:RecycleBinFolder", "ahorro": "ms-settings:batterysaver", "apps": "ms-settings:appsfeatures", "seguridad": "windowsdefender:", "windows": "ms-settings:storagesense", "efectos": "ms-settings:easeofaccess-visualeffects"}

    @hace("l:abre")
    def abre(v, d, _):
        u = ABRE.get(str(d.get("que")))
        if u and L.ES_WINDOWS:
            os.startfile(u) if u.startswith(("ms-", "windows")) else subprocess.Popen(["explorer.exe", u])
        return {}
