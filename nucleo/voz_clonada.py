"""
voz_clonada.py
Tu propia voz para Bark, sin internet, con Pocket TTS de Kyutai (CC BY 4.0, español, solo procesador).

Es opcional y pesa (instala PyTorch): Bark arranca y habla igual sin esto. Los pasos están en
docs/MI_VOZ.md. Cada voz vive en modelos/voces_clonadas/<nombre>/ con:
    muestra.wav          la grabación (la hace herramientas/grabar_mi_voz.py)
    consentimiento.json  quién es y que dio permiso; sin este archivo Bark no usa la voz
    voz.safetensors      la huella ya calculada, para que cargue rápido
"""

from __future__ import annotations

import json
import os
import re
import threading

import numpy as np

from config import config

_modelo = None
_estados: dict[str, object] = {}
_bloqueo = threading.Lock()


def carpeta() -> str:
    return os.path.join(config.CARPETA_MODELOS, "voces_clonadas")


def ruta_voz(nombre: str) -> str:
    limpio = re.sub(r"[^\w-]", "_", nombre.strip())
    if not limpio:
        raise ValueError("Ponle un nombre a la voz.")
    return os.path.join(carpeta(), limpio)


def tiene_permiso(nombre: str) -> bool:
    try:
        with open(os.path.join(ruta_voz(nombre), "consentimiento.json"), encoding="utf-8") as archivo:
            return json.load(archivo).get("autorizo") is True
    except (OSError, ValueError):
        return False


def voces_guardadas() -> list[str]:
    if not os.path.isdir(carpeta()):
        return []
    return sorted(n for n in os.listdir(carpeta())
                  if os.path.isfile(os.path.join(carpeta(), n, "muestra.wav")) and tiene_permiso(n))


def _cargar(nombre: str):
    global _modelo
    if not tiene_permiso(nombre):
        raise PermissionError(f"La voz «{nombre}» no tiene registrado el permiso de su dueño.")
    with _bloqueo:
        if _modelo is None:
            try:
                from pocket_tts import TTSModel
            except ImportError as error:
                raise RuntimeError("Falta Pocket TTS. Sigue docs/MI_VOZ.md.") from error
            _modelo = TTSModel.load_model(language=os.getenv("BARK_CLON_IDIOMA", "spanish"))
        if nombre not in _estados:
            huella = os.path.join(ruta_voz(nombre), "voz.safetensors")
            muestra = os.path.join(ruta_voz(nombre), "muestra.wav")
            vigente = os.path.isfile(huella) and os.path.getmtime(huella) >= os.path.getmtime(muestra)
            _estados[nombre] = _modelo.get_state_for_audio_prompt(huella if vigente else muestra, **({} if vigente else {"truncate": True}))
            if not vigente:
                try:
                    from pocket_tts import export_model_state
                    export_model_state(_estados[nombre], huella)
                except Exception:
                    pass  # solo hace que cargue más lento la próxima vez
        return _modelo, _estados[nombre]


def sintetizar(frase: str) -> tuple[np.ndarray, int]:
    modelo, estado = _cargar(config.VOZ_CLON)
    with _bloqueo:
        audio = modelo.generate_audio(estado, frase)
    audio = np.asarray(audio.detach().cpu().numpy(), dtype=np.float32).ravel()
    return (np.clip(audio, -1, 1) * 32767).astype(np.int16), int(modelo.sample_rate)
