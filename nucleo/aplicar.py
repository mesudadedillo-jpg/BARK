"""Cambia los archivos de Bark por los de una versión ya bajada y comprobada.

Corre antes que el resto de Bark, así que solo usa la biblioteca de Python. Si algo falla a la mitad regresa todo como
estaba. Nunca toca la memoria, los modelos, los ajustes ni los resultados de la persona.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import sys
import time
from pathlib import Path

BASE = Path(__file__).resolve().parent.parent
#: Carpetas y archivos que son de la persona.
SUYO = re.compile(r"^(?:bd_memoria|modelos|resultados|sandbox|descargas|venv|\.venv|\.git|config/conectores_mcp\.json|(?:.*/)?\.env)(?:/|$)", re.I)


def permitida(ruta: str) -> bool:
    """¿Una versión puede escribir aquí? Solo rutas relativas, dentro de Bark y que no sean de la persona."""
    return bool(ruta) and "\\" not in ruta and ":" not in ruta and not ruta.startswith("/") and ".." not in ruta.split("/") and not SUYO.match(ruta)


def lista(base: Path = BASE) -> Path:
    raiz = Path(os.environ.get("BARK_DATOS_ESCRITORIO") or base / "bd_memoria" / "escritorio")
    return raiz / "actualizacion"


def huella(ruta: Path) -> str:
    h = hashlib.sha256()
    with open(ruta, "rb") as f:
        for trozo in iter(lambda: f.read(1 << 20), b""):
            h.update(trozo)
    return h.hexdigest()


def _sin_cr(ruta: Path) -> str:
    """La huella sin los finales de renglón de Windows, que git agrega solo."""
    return hashlib.sha256(ruta.read_bytes().replace(b"\r\n", b"\n")).hexdigest()


def pendiente(base: Path = BASE) -> dict | None:
    """La versión que ya se bajó completa y espera a instalarse."""
    try:
        d = json.loads((lista(base) / "pendiente.json").read_text(encoding="utf-8"))
        return d if isinstance(d, dict) and d.get("version") else None
    except (OSError, ValueError):
        return None


def aplicar(base: Path = BASE) -> tuple[bool, str]:
    """(cambió algo, qué decir)."""
    carpeta, d = lista(base), pendiente(base)
    if not d:
        return False, ""
    nuevos, antes = carpeta / "nuevo", carpeta / "antes"
    cambios, quitar = d.get("archivos") or {}, [r for r in d.get("quitados") or [] if permitida(r)]
    try:
        for ruta, sha in cambios.items():
            if not permitida(ruta) or huella(nuevos / ruta) != sha:
                raise ValueError(f"el archivo {ruta} no coincide")
    except (OSError, ValueError) as error:
        limpiar(base)
        return False, f"Descarté una actualización incompleta: {error}."
    shutil.rmtree(antes, ignore_errors=True)
    try:  # lo que la persona cambió a mano se guarda aparte y no se borra con la siguiente versión
        instalada = json.loads((base / "version.json").read_text(encoding="utf-8")).get("archivos") or {}
    except (OSError, ValueError, AttributeError):
        instalada = {}
    suyos = carpeta.parent / "tus_cambios" / time.strftime("%Y-%m-%d %H.%M.%S")
    hechos: list[str] = []
    try:
        for ruta in [*cambios, *quitar]:
            destino = base / ruta
            if destino.is_file():
                (antes / ruta).parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(destino, antes / ruta)
                if ruta != "version.json" and (instalada.get(ruta) or [""])[0] not in (huella(destino), _sin_cr(destino)):
                    (suyos / ruta).parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy2(destino, suyos / ruta)
            hechos.append(ruta)
            if ruta in cambios:
                destino.parent.mkdir(parents=True, exist_ok=True)
                temporal = destino.with_name(destino.name + ".nuevo")
                shutil.copy2(nuevos / ruta, temporal)
                _cambiar(temporal, destino)
            elif destino.is_file():
                destino.unlink()
    except OSError as error:
        for ruta in reversed(hechos):
            destino, copia = base / ruta, antes / ruta
            try:
                destino.with_name(destino.name + ".nuevo").unlink(missing_ok=True)
                if copia.is_file():
                    if not destino.is_file() or huella(copia) != huella(destino):
                        shutil.copy2(copia, destino)
                elif destino.is_file() and ruta in cambios:
                    destino.unlink()
            except OSError:
                pass
        return False, f"Cierra todas las ventanas de Bark y vuelve a abrirlo para terminar de actualizar ({error.strerror or error})."
    limpiar(base, copia=False)
    return True, f"Bark quedó en la versión {d['version']}."


def _cambiar(temporal: Path, destino: Path) -> None:
    for intento in range(6):  # el antivirus a veces retiene un archivo un instante
        try:
            os.replace(temporal, destino)
            return
        except PermissionError:
            if intento == 5:
                raise
            time.sleep(0.15 * (intento + 1))


def limpiar(base: Path = BASE, copia: bool = True) -> None:
    c = lista(base)
    (c / "pendiente.json").unlink(missing_ok=True)
    shutil.rmtree(c / "nuevo", ignore_errors=True)
    if copia:
        shutil.rmtree(c / "antes", ignore_errors=True)


def al_abrir() -> None:
    """Lo llaman los lanzadores antes de importar Bark. Nunca impide que abra."""
    try:
        cambio, dice = aplicar()
        if dice:
            c = lista()
            c.mkdir(parents=True, exist_ok=True)
            (c / "dijo.json").write_text(json.dumps({"bien": cambio, "texto": dice, "cuando": time.time()}, ensure_ascii=False), encoding="utf-8")
    except Exception as error:  # noqa: BLE001
        print(f"[ACTUALIZAR] {error}", file=sys.stderr)


if __name__ == "__main__":  # python nucleo/aplicar.py PID argumentos…: espera a que se cierre, instala y vuelve a abrir
    import subprocess
    fin = time.time() + 20
    while time.time() < fin:
        time.sleep(0.4)
        if sys.platform == "win32":
            r = subprocess.run(["tasklist", "/FI", f"PID eq {int(sys.argv[1])}", "/NH"], capture_output=True, text=True, creationflags=0x08000000)
            if sys.argv[1] not in r.stdout:
                break
        elif not os.path.exists(f"/proc/{int(sys.argv[1])}"):
            break
    al_abrir()
    if len(sys.argv) > 2:
        subprocess.Popen([sys.executable, *sys.argv[2:]], cwd=BASE, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
