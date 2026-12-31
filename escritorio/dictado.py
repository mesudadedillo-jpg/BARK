"""Una frase dicha al micrófono, para dictar o pedir algo en el editor."""

from __future__ import annotations

from escritorio.archivero import Falla


def una_frase(avisa=lambda _: None) -> str:
    try:
        from nucleo import escuchar
        return escuchar.escuchar_frase(al_evento=avisa) or ""
    except Exception as error:  # noqa: BLE001 - falta el micrófono, el permiso o el modelo de voz
        raise Falla(str(error) if type(error).__name__ == "VozNoDisponible" else "No pude usar el micrófono. Revisa que esté conectado y que Windows lo permita.") from error
