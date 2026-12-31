"""Abre en el editor de Bark el archivo que se eligió en el Explorador. Sin archivo abre el editor en su inicio."""

import os
import sys

BASE = os.path.dirname(os.path.abspath(__file__))

if __name__ == "__main__":
    archivos = [os.path.abspath(a) for a in sys.argv[1:]]  # antes de cambiar de carpeta
    os.chdir(BASE)
    sys.path.insert(0, BASE)
    if sys.stdout is None:  # con pythonw no hay consola
        sys.stdout = sys.stderr = open(os.devnull, "w", encoding="utf-8")
    from escritorio.__main__ import principal
    raise SystemExit(principal(archivos[:1]))
