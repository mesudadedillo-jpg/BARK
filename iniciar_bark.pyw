"""Lanzador silencioso de la interfaz con registro visible de fallos."""

from __future__ import annotations

import faulthandler
import sys
import time
import traceback
from pathlib import Path

# Registros internos junto a la memoria (oculta): «resultados» queda solo para tus documentos.
CARPETA = Path(__file__).resolve().parent / "bd_memoria" / "registros"
CARPETA.mkdir(parents=True, exist_ok=True)
REGISTRO = CARPETA / "bark_inicio.log"


def anotar(texto: str) -> None:
    with open(REGISTRO, "a", encoding="utf-8") as f:
        f.write(f"{time.strftime('%H:%M:%S')} {texto}\n")


def main() -> None:
    REGISTRO.write_text("", encoding="utf-8")
    # Si una DLL nativa tumba el proceso, faulthandler deja el rastro aquí.
    faulthandler.enable(open(CARPETA / "bark_crash.log", "w", encoding="utf-8"))
    anotar(f"Python {sys.version} en {sys.executable}")
    try:
        sys.path.insert(0, str(Path(__file__).resolve().parent))
        from nucleo import aplicar
        aplicar.al_abrir()  # si hay una versión nueva ya bajada, se instala antes de cargar lo demás
        anotar("importando main…")
        from main import main as iniciar
        modo = "--atento" if "--atento" in sys.argv else "--ui"
        anotar(f"main importado; abriendo {modo}")
        sys.argv = [sys.argv[0], modo]
        iniciar()
        anotar("interfaz cerrada normalmente")
    except BaseException:
        detalle = traceback.format_exc()
        anotar(detalle)
        (CARPETA / "bark_error.log").write_text(detalle, encoding="utf-8")
        try:
            from tkinter import messagebox
            messagebox.showerror("Bark · Error de inicio", f"Bark no pudo iniciarse.\n\n{detalle[-600:]}")
        except Exception:
            pass


if __name__ == "__main__":
    main()
