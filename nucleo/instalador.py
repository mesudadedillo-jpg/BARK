"""Pone los archivos de una versión en la carpeta de Bark. Lo usa instalar.ps1; solo necesita la biblioteca de Python.

python instalador.py CARPETA_BAJADA CARPETA_DE_BARK

Comprueba cada archivo contra version.json y usa el mismo camino que las actualizaciones: si algo falla regresa todo
como estaba, y la memoria, los modelos, los ajustes y los resultados no se tocan.
"""

from __future__ import annotations

import json
import os
import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from nucleo import aplicar  # noqa: E402


def instalar(origen: Path, base: Path) -> str:
    d = json.loads((origen / "version.json").read_text(encoding="utf-8"))
    try:
        antes = json.loads((base / "version.json").read_text(encoding="utf-8")).get("archivos") or {}
    except (OSError, ValueError, AttributeError):
        antes = {}
    for carpeta in ("bd_memoria", "resultados", "modelos"):
        (base / carpeta).mkdir(parents=True, exist_ok=True)
    aplicar.limpiar(base)
    lista, cambios = aplicar.lista(base), {}
    archivos = {r: x[0] for r, x in d["archivos"].items()}
    for ruta, sha in archivos.items():
        if not aplicar.permitida(ruta) or aplicar.huella(origen / ruta) != sha:
            raise SystemExit(f"La descarga llegó dañada ({ruta}). No cambié nada; intenta otra vez.")
    archivos["version.json"] = aplicar.huella(origen / "version.json")
    for ruta, sha in archivos.items():
        destino = base / ruta
        if destino.is_file() and aplicar.huella(destino) == sha:
            continue
        nuevo = lista / "nuevo" / ruta
        nuevo.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(origen / ruta, nuevo)
        cambios[ruta] = sha
    if not cambios:
        return f"Bark ya estaba en la versión {d['version']}."
    viejos = [r for r in antes if r not in archivos and aplicar.permitida(r)]
    (lista / "pendiente.json").write_text(json.dumps({"version": d["version"], "archivos": cambios, "quitados": viejos}, ensure_ascii=False), encoding="utf-8")
    bien, dice = aplicar.aplicar(base)
    if not bien:
        raise SystemExit(dice)
    return dice


if __name__ == "__main__":
    os.environ.pop("BARK_DATOS_ESCRITORIO", None)
    print(instalar(Path(sys.argv[1]).resolve(), Path(sys.argv[2]).resolve()))
