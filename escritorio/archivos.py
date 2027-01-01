"""La ventana «Archivos»: lo que necesita el disco. Las obras las hace la página con los motores del editor; aquí se eligen, se guardan copias, se busca y se renombra."""

from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import tempfile
import time
import zipfile
from datetime import datetime
from pathlib import Path

from escritorio import dialogos, rutas
from escritorio.archivero import Falla, limpio


def ficha(ruta: str) -> dict:
    try:
        peso = os.path.getsize(ruta)
    except OSError:
        raise Falla(f"«{os.path.basename(ruta)}» ya no está ahí.") from None
    n = os.path.basename(ruta)
    return {"ruta": ruta, "nombre": n, "ext": os.path.splitext(n)[1][1:].lower(), "peso": peso}


def _libre(destino: Path) -> Path:
    k, base = 1, destino
    while destino.exists():
        destino = base.with_name(f"{base.stem} ({k}){base.suffix}")
        k += 1
    return destino


# ------------------------------------------------------------ ZIP
def comprimir(lista: list[str]) -> Path:
    nombre = (Path(lista[0]).stem if len(lista) == 1 else Path(lista[0]).parent.name or "Archivos") + ".zip"
    destino, usados = _libre(rutas.documentos() / limpio(nombre)), set()
    try:
        with zipfile.ZipFile(destino, "w", zipfile.ZIP_DEFLATED, allowZip64=True) as z:
            for r in lista:
                n, k = os.path.basename(r), 1
                while n.lower() in usados:
                    n = f"{Path(r).stem} ({k}){Path(r).suffix}"
                    k += 1
                usados.add(n.lower())
                z.write(r, n)
    except OSError as e:
        destino.unlink(missing_ok=True)
        raise Falla("No pude hacer el ZIP. Revisa que los archivos no estén abiertos y que haya espacio.") from e
    return destino


def descomprimir(ruta: str) -> tuple[Path, int]:
    """A una carpeta nueva en Documentos › Bark. Nada puede salirse de ella, diga lo que diga el ZIP."""
    try:
        with zipfile.ZipFile(ruta) as z:
            l = [i for i in z.infolist() if not i.is_dir()]
            if any(i.flag_bits & 1 for i in l):
                raise Falla("Ese ZIP tiene contraseña. Ese no lo puedo abrir.")
            if sum(i.file_size for i in l) + 50_000_000 > shutil.disk_usage(rutas.documentos()).free:
                raise Falla("No cabe en tu disco lo que trae ese ZIP.")
            destino = _libre(rutas.documentos() / limpio(Path(ruta).stem))
            destino.mkdir(parents=True)
            for i in l:
                partes = [limpio(p) for p in re.split(r"[\\/]+", i.filename) if p not in ("", ".", "..")]
                if not partes:
                    continue
                f = destino.joinpath(*partes)
                f.parent.mkdir(parents=True, exist_ok=True)
                with z.open(i) as de, open(f, "wb") as a:
                    shutil.copyfileobj(de, a, 1 << 20)
            return destino, len(l)
    except (zipfile.BadZipFile, NotImplementedError, RuntimeError) as e:
        raise Falla("Ese ZIP está dañado o es de un tipo que no conozco.") from e
    except OSError as e:
        raise Falla("No pude descomprimirlo. Revisa el espacio en tu disco.") from e


# ------------------------------------------------------------ renombrar
def nombres(lista: list[str], nombre: str, modo: str) -> list[tuple[str, str]]:
    """[(antes, después)] con rutas completas. Nunca encima de un archivo que ya está."""
    nombre = re.sub(r'[\\/:*?"<>|\x00-\x1f]', " ", nombre).strip(" .")
    if not nombre:
        raise Falla("Escribe el nombre nuevo.")
    ancho, r, usados = len(str(len(lista))), [], {os.path.normcase(x) for x in lista}
    tomados: set[str] = set()
    for i, ruta in enumerate(lista, 1):
        p = Path(ruta)
        if modo == "fecha":
            base = f"{datetime.fromtimestamp(p.stat().st_mtime):%Y-%m-%d} {nombre}"
        elif modo == "antes":
            base = f"{nombre} {p.stem}"
        elif modo == "despues":
            base = f"{p.stem} {nombre}"
        else:
            base = f"{nombre} {i:0{ancho}d}" if len(lista) > 1 else nombre
        k, destino = 1, p.with_name(base + p.suffix)
        while os.path.normcase(destino) in tomados or (destino.exists() and os.path.normcase(destino) not in usados):
            k += 1
            destino = p.with_name(f"{base} ({k}){p.suffix}")
        tomados.add(os.path.normcase(destino))
        r.append((ruta, str(destino)))
    return r


def renombrar(pares: list[tuple[str, str]]) -> None:
    """Todos o ninguno: primero a un nombre de paso, para que «1→2, 2→1» no se encimen; si algo falla, regresa lo hecho."""
    hechos: list[tuple[str, str]] = []
    try:
        paso = [(a, f"{a}.bark{i}") for i, (a, _) in enumerate(pares)]
        for a, t in paso:
            os.rename(a, t)
            hechos.append((a, t))
        for (_, t), (_, z) in zip(paso, pares):
            os.rename(t, z)
            hechos.append((t, z))
    except OSError as e:
        for a, z in reversed(hechos):
            try:
                os.rename(z, a)
            except OSError:
                pass
        raise Falla("No pude renombrarlos: alguno está abierto en otro programa o Windows no me deja. Todos siguen con su nombre.") from e


def _registro() -> Path:
    return rutas.datos("archivos") / "renombrados.json"


def poner(s) -> None:
    hace = lambda nombre: lambda f: s.manejadores.setdefault(nombre, f) and f
    A = s.archivos

    def suyas(v, d) -> list[str]:
        l = [str(x) for x in d.get("rutas") or ([d["ruta"]] if d.get("ruta") else [])]
        if not l or any(not v.puede(x) for x in l):
            raise Falla("Vuelve a elegir el archivo.")
        return l

    def listo(v, r: dict) -> dict:
        v.permitir(r["uri"])
        return {**ficha(r["uri"]), "uri": r["uri"], "lugar": r.get("lugar") or "Documentos › Bark"} if os.path.isfile(r["uri"]) else r

    @hace("a:elige")
    def elige(v, d, _):
        exts = [str(x) for x in d.get("exts") or [] if re.fullmatch(r"[a-z0-9]{1,8}", str(x))]
        l = dialogos.elegir(None, True, ("Los que sirven aquí", ";".join(f"*.{x}" for x in exts)) if exts else None)
        for r in l:
            v.permitir(r)
        return {"lista": [ficha(r) for r in l]}

    @hace("a:fichas")
    def fichas(v, d, _):
        return {"lista": [ficha(r) for r in suyas(v, d)]}

    @hace("a:soltado")
    def soltado(v, d, _):
        """Lo que se arrastra a la ventana llega sin su lugar en el disco: se guarda una copia de trabajo."""
        destino = Path(tempfile.mkdtemp(prefix="bark_archivos_")) / limpio(str(d.get("nombre") or "archivo"))
        shutil.move(str(A.de(str(d["id"]))), destino)
        v.permitir(destino)
        return {"lista": [{**ficha(str(destino)), "copia": True}]}

    @hace("a:caja")
    def caja(v, d, _):
        """Una carpeta para cuando salen muchos archivos de uno solo."""
        c = _libre(rutas.documentos() / limpio(str(d.get("nombre") or "Archivos")))
        c.mkdir()
        v.permitir(c)
        return {"ruta": str(c)}

    @hace("a:guarda")
    def guarda(v, d, _):
        if d.get("caja"):
            if not v.puede(d["caja"]):
                raise Falla("No pude guardar ahí.")
            destino = _libre(Path(d["caja"]) / limpio(str(d.get("nombre") or "archivo")))
            return listo(v, A.en(str(destino), A.de(str(d["id"]))))
        return listo(v, A.copia(A.de(str(d["id"])), limpio(str(d.get("nombre") or "archivo"))))

    @hace("a:abre")
    def abre(v, d, _):
        r = suyas(v, d)[0]
        if os.path.isdir(r):
            dialogos.abrir_con_windows(r)
        elif os.path.splitext(r)[1].lower() in (".mp4", ".m4a", ".mp3", ".wav", ".zip"):
            dialogos.abrir_con_windows(r)
        else:
            s.abrir_archivo(r)

    @hace("a:editor")
    def en_editor(v, d, _):
        s.abrir_archivo(suyas(v, d)[0], {"presentar": "presentar", "firmar": "firma el documento", "buscable": "hazlo buscable", "corregir": "revisa la ortografía"}.get(str(d.get("que")), ""))

    @hace("a:carpeta")
    def carpeta(v, d, _):
        dialogos.mostrar_en_carpeta(suyas(v, d)[0])

    @hace("a:copia")
    def copia(v, d, _):
        return {"bien": dialogos.copiar_archivo(suyas(v, d)[0])}

    @hace("a:zip")
    def zip_(v, d, _):
        r = str(comprimir(suyas(v, d)))
        return listo(v, {"uri": r})

    @hace("a:unzip")
    def unzip(v, d, _):
        c, n = descomprimir(suyas(v, d)[0])
        v.permitir(c)
        return {"ruta": str(c), "uri": str(c), "nombre": c.name, "ext": "", "peso": 0, "lugar": "Documentos › Bark", "dice": f"{n} archivo{'s' if n != 1 else ''}"}

    @hace("a:huella")
    def huella(v, d, _):
        r = []
        for x in suyas(v, d):
            h = hashlib.sha256()
            try:
                with open(x, "rb") as f:
                    while trozo := f.read(1 << 20):
                        h.update(trozo)
            except OSError:
                raise Falla(f"No pude leer «{os.path.basename(x)}».") from None
            r.append({"nombre": os.path.basename(x), "h": h.hexdigest()})
        return {"lista": r}

    @hace("a:busca")
    def busca(v, d, parte):
        from nucleo import leer_todo, limpieza
        q = str(d.get("q") or "").strip()
        if len(q) < 2:
            raise Falla("Escribe qué dice el archivo.")
        donde = {"escritorio": "Escritorio", "documentos": "Documentos", "descargas": "Descargas"}.get(str(d.get("donde")))
        raices = [r for n, r in limpieza.carpetas().items() if (n == donde if donde else n in ("Escritorio", "Documentos", "Descargas"))]
        v.cancelar.clear()
        seguir = lambda: not v.cancelar.is_set()
        todos = sorted((c for c in limpieza.recorrer(raices, seguir) if c.ext in leer_todo.TIPOS), key=lambda c: -c.fecha)
        visto = [0, 0.0]

        def avance(n, total, hallados):
            visto[0] = n + 1
            if time.monotonic() - visto[1] > 0.3:
                visto[1] = time.monotonic()
                parte(f"Revisando {n + 1:,} de {total:,}" + (f" · {hallados} lo {'dicen' if hallados > 1 else 'dice'}" if hallados else ""))
            return seguir()

        r = leer_todo.buscar(q, [c.ruta for c in todos], avance)
        for x in r:
            v.permitir(x["ruta"])
        return {"lista": [{**ficha(x["ruta"]), "trozo": x["trozo"], "carpeta": os.path.basename(os.path.dirname(x["ruta"]))} for x in r if os.path.isfile(x["ruta"])], "vistos": visto[0]}

    @hace("a:nombres")
    def previa(v, d, _):
        return {"lista": [[os.path.basename(a), os.path.basename(z)] for a, z in nombres(suyas(v, d), str(d.get("nombre") or ""), str(d.get("modo") or "num"))]}

    @hace("a:renombra")
    def cambia(v, d, _):
        pares = nombres(suyas(v, d), str(d.get("nombre") or ""), str(d.get("modo") or "num"))
        renombrar(pares)
        for _a, z in pares:
            v.permitir(z)
        _registro().write_text(json.dumps(pares, ensure_ascii=False), encoding="utf-8")
        return {"lista": [ficha(z) for _a, z in pares]}

    @hace("a:deshaz")
    def deshaz(v, d, _):
        try:
            pares = json.loads(_registro().read_text(encoding="utf-8"))
        except (OSError, ValueError):
            raise Falla("No hay nada que deshacer.") from None
        if any(not os.path.isfile(z) for _a, z in pares) or any(os.path.exists(a) and a not in {z for _b, z in pares} for a, _z in pares):
            raise Falla("Esos archivos ya se movieron o cambiaron. No los toqué.")
        renombrar([(z, a) for a, z in pares])
        _registro().unlink(missing_ok=True)
        for a, _z in pares:
            v.permitir(a)
        return {"lista": [ficha(a) for a, _z in pares]}

    @hace("a:corta")
    def corta(v, d, parte):
        from nucleo import cinta
        ruta, de, a = suyas(v, d)[0], int(d["de"]), int(d["a"])
        v.cancelar.clear()
        video = os.path.splitext(ruta)[1].lower() in (".mp4", ".mov", ".mkv", ".webm", ".avi", ".wmv", ".m4v", ".3gp")
        f, temporal = tempfile.mkstemp(".mp4" if video else ".m4a", "bark_corte_")
        os.close(f)
        ultimo = [0.0]

        def avance(ms: int) -> bool:
            if time.monotonic() - ultimo[0] > 0.3:
                ultimo[0] = time.monotonic()
                parte(f"Recortando: {min(99, max(0, ms * 100 // max(1, a - de)))} %")
            return not v.cancelar.is_set()

        try:
            dura = cinta.Lector(ruta).ms
            if dura and de >= dura:
                raise Falla(f"Solo dura {dura // 60000}:{dura // 1000 % 60:02d}.")
            if video:
                cinta.copiar_con(ruta, temporal, lambda *_: None, avance, de, a)
            else:
                cinta.sacar_audio(ruta, temporal, avance, de, a)
            n = f"{Path(ruta).stem} (recorte){'.mp4' if video else '.m4a'}"
            return listo(v, A.copia(Path(temporal), limpio(n)))
        except cinta.NoSePuede as e:
            raise Falla("Cancelado." if str(e) == "Cancelado." else str(e), "cancelado" if str(e) == "Cancelado." else "archivo") from None
        finally:
            try:
                os.unlink(temporal)
            except OSError:
                pass
