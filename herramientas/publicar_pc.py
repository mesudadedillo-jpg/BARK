"""Escribe version.json para una versión de la PC: python herramientas/publicar_pc.py 1.0.1 "Qué cambió" "Otra cosa"

Con la lista ya subida a la rama, cada Bark de PC la ve en su página de Actualizaciones. No hace Releases.
"""
import hashlib, json, os, re, subprocess, sys
from datetime import date
from pathlib import Path

BASE = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(BASE))
from nucleo import aplicar  # noqa: E402

ANDROID = "android/app/src/main/assets/"
FUERA = re.compile(r"^(?:tests/|android/|\.github/|herramientas/|\.gitignore$|version\.json$|resultados/|bd_memoria/|modelos/)")


def van(rutas):
    """Lo que un Bark de PC necesita: el programa y las piezas de Android que comparte."""
    return sorted(r for r in rutas if aplicar.permitida(r) and (not FUERA.match(r) or r.startswith(ANDROID + "documentos/") or r in {ANDROID + x for x in ("clips.bin", "respuestas.txt", "saber.txt")}))


def main():
    rutas = subprocess.run(["git", "-C", str(BASE), "ls-files", "-z"], capture_output=True, check=True).stdout.decode().split("\0")
    archivos = {}
    for r in van(x for x in rutas if x):
        datos = subprocess.run(["git", "-C", str(BASE), "show", ":" + r], capture_output=True, check=True).stdout  # lo que quedará en GitHub, no la copia local
        archivos[r] = [hashlib.sha256(datos).hexdigest(), len(datos)]
    d = {"version": sys.argv[1], "fecha": str(date.today()), "novedades": sys.argv[2:], "archivos": archivos}
    (BASE / "version.json").write_text(json.dumps(d, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(d["version"], len(archivos), "archivos,", round(sum(x[1] for x in archivos.values()) / 1e6, 1), "MB")


if __name__ == "__main__": main()
