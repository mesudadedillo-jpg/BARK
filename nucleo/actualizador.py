"""Versiones de Bark para la PC: revisa si hay una nueva, baja solo lo que cambió y la deja lista para instalar.

La lista de cada versión es version.json, en la raíz del repositorio público: trae la huella de cada archivo. No usa
Releases porque el Bark de Android lee ahí su propia lista. De la persona no se manda nada.
"""

from __future__ import annotations

import json
import os
import re
import shutil
import subprocess
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import requests

from nucleo import aplicar

REPO = "mesudadedillo-jpg/BARK"
#: Primero la rama principal; mientras lo de PC no se publique ahí, la suya.
RAMAS = tuple(r for r in os.getenv("BARK_RAMAS", "main,bark-pc").split(",") if re.fullmatch(r"[\w.\-/]+", r))
CRUDO = "https://raw.githubusercontent.com/{repo}/{ref}/{ruta}"
BASE = aplicar.BASE
_cerrojo = threading.Lock()


class Problema(RuntimeError):
    pass


def numero(v: str) -> tuple[int, ...]:
    return tuple(int(x) for x in re.findall(r"\d+", str(v))[:4]) or (0,)


def actual(base: Path = BASE) -> dict:
    try:
        d = json.loads((base / "version.json").read_text(encoding="utf-8"))
        return d if isinstance(d, dict) else {}
    except (OSError, ValueError):
        return {}


def _bajar(url: str, tope: int, espera: float = 20) -> bytes | None:
    r = requests.get(url, timeout=espera, headers={"User-Agent": "Bark-PC", "Cache-Control": "no-cache"}, stream=True)
    if r.status_code == 404:
        return None
    r.raise_for_status()
    partes, n = [], 0
    for x in r.iter_content(1 << 16):
        n += len(x)
        if n > tope:
            raise Problema("La descarga es más grande de lo que debería.")
        partes.append(x)
    return b"".join(partes)


def _commit(rama: str) -> str:
    """El commit exacto de la rama, para que la lista y los archivos sean de la misma versión."""
    try:
        r = requests.get(f"https://api.github.com/repos/{REPO}/commits/{rama}", timeout=10, headers={"Accept": "application/vnd.github.sha", "User-Agent": "Bark-PC"})
        if r.ok and re.fullmatch(r"[0-9a-f]{40}", r.text.strip()):
            return r.text.strip()
    except requests.RequestException:
        pass
    return rama


def valida(d) -> bool:
    return (isinstance(d, dict) and bool(re.fullmatch(r"\d+(\.\d+){1,3}", str(d.get("version")))) and isinstance(d.get("archivos"), dict) and d["archivos"]
            and all(aplicar.permitida(r) and isinstance(x, list) and re.fullmatch(r"[0-9a-f]{64}", str(x[0])) and int(x[1]) >= 0 for r, x in d["archivos"].items()))


def ultima() -> dict:
    """La versión más nueva publicada."""
    mejor = None
    try:
        for rama in RAMAS:
            crudo = _bajar(CRUDO.format(repo=REPO, ref=rama, ruta="version.json"), 3_000_000)
            if not crudo:
                continue
            d = json.loads(crudo)
            if not valida(d):
                raise Problema("La lista de la versión nueva está mal hecha. No cambié nada.")
            if mejor is None or numero(d["version"]) > numero(mejor["version"]):
                mejor = {**d, "rama": rama}
    except requests.RequestException as error:
        raise Problema("No pude revisar: no hay internet o GitHub no contesta.") from error
    except ValueError as error:
        raise Problema("No entendí la lista de la versión nueva. No cambié nada.") from error
    if mejor is None:
        raise Problema("Todavía no hay versiones publicadas para la PC.")
    return mejor


def revisar(base: Path = BASE) -> dict:
    """{actual, nueva, hay, novedades, peso, lista}."""
    a, n = actual(base), ultima()
    hay = numero(n["version"]) > numero(a.get("version", "0"))
    faltan = _faltan(n, base) if hay else {}
    listo = aplicar.pendiente(base)
    return {"actual": a.get("version", "0"), "nueva": n["version"], "hay": hay, "novedades": n.get("novedades") or [], "fecha": n.get("fecha", ""),
            "peso": sum(int(n["archivos"][r][1]) for r in faltan), "cuantos": len(faltan), "lista": bool(listo and listo["version"] == n["version"]), "git": (base / ".git").exists()}


def _faltan(n: dict, base: Path) -> dict[str, str]:
    r = {}
    for ruta, (sha, peso, *_) in n["archivos"].items():
        f = base / ruta
        try:
            if f.stat().st_size == peso and aplicar.huella(f) == sha:
                continue
        except OSError:
            pass
        r[ruta] = sha
    return r


def bajar(avance=lambda hechos, total: None, base: Path = BASE) -> dict:
    """Baja lo que cambió, revisa cada archivo y lo deja pendiente. No cambia nada todavía."""
    with _cerrojo:
        if (base / ".git").exists() and (r := _con_git(base)):
            return r
        n = ultima()
        a = actual(base)
        if numero(n["version"]) <= numero(a.get("version", "0")):
            return {"version": n["version"], "ya": True}
        aplicar.limpiar(base)
        carpeta = aplicar.lista(base)
        faltan, ref = _faltan(n, base), _commit(n["rama"])
        total, hechos, cerrojo = sum(int(n["archivos"][r][1]) for r in faltan) or 1, [0], threading.Lock()
        if shutil.disk_usage(base).free < total * 3 + 50_000_000:
            raise Problema("No hay espacio en el disco para la versión nueva.")

        def uno(ruta: str) -> None:
            sha, peso = n["archivos"][ruta][:2]
            for intento in range(3):
                try:
                    datos = _bajar(CRUDO.format(repo=REPO, ref=ref, ruta=requests.utils.quote(ruta)), int(peso) + 4096, 40)
                    break
                except requests.RequestException:
                    if intento == 2:
                        raise
                    time.sleep(1 + intento * 2)
            import hashlib
            if datos is None or hashlib.sha256(datos).hexdigest() != sha:
                raise Problema("Un archivo llegó dañado. No cambié nada; intenta en un rato.")
            destino = carpeta / "nuevo" / ruta
            destino.parent.mkdir(parents=True, exist_ok=True)
            destino.write_bytes(datos)
            with cerrojo:
                hechos[0] += len(datos)
                avance(hechos[0], total)

        try:
            with ThreadPoolExecutor(6) as p:
                list(p.map(uno, faltan))
        except requests.RequestException as error:
            aplicar.limpiar(base)
            raise Problema("Se cortó la descarga. No cambié nada; intenta otra vez.") from error
        except Problema:
            aplicar.limpiar(base)
            raise
        # version.json va al final de la lista: es lo que dice qué versión quedó puesta
        crudo = _bajar(CRUDO.format(repo=REPO, ref=ref, ruta="version.json"), 4_000_000)
        if not crudo or json.loads(crudo).get("version") != n["version"]:
            aplicar.limpiar(base)
            raise Problema("La versión cambió mientras la bajaba. Intenta otra vez.")
        (carpeta / "nuevo").mkdir(parents=True, exist_ok=True)
        (carpeta / "nuevo" / "version.json").write_bytes(crudo)
        faltan["version.json"] = aplicar.huella(carpeta / "nuevo" / "version.json")
        viejos = [r for r in (a.get("archivos") or {}) if r not in n["archivos"] and aplicar.permitida(r)]
        temporal = carpeta / "pendiente.tmp"
        temporal.write_text(json.dumps({"version": n["version"], "archivos": faltan, "quitados": viejos}, ensure_ascii=False), encoding="utf-8")
        os.replace(temporal, carpeta / "pendiente.json")
        return {"version": n["version"], "ya": False}


def _con_git(base: Path) -> dict | None:
    """Si la carpeta es un clon limpio se actualiza con git. Si no se puede sin mezclar cambios, None: se baja como en cualquier PC."""
    def git(*a: str) -> subprocess.CompletedProcess:
        return subprocess.run(["git", "-C", str(base), *a], capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=180,
                              creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    antes = actual(base).get("version", "0")
    try:
        if git("status", "--porcelain", "--untracked-files=no").stdout.strip() or git("pull", "--ff-only").returncode:
            return None
    except (OSError, subprocess.TimeoutExpired):
        return None
    ahora = actual(base).get("version", "0")
    return {"version": ahora, "ya": ahora == antes, "git": True} if numero(ahora) >= numero(ultima()["version"]) else None
