"""
descargas.py
Descarga del modelo local y de las voces Piper recomendadas para este equipo.
Quien llama (la interfaz o descargar_modelo.py) pide permiso antes: aquí solo se descarga.
"""

from __future__ import annotations

import os
from typing import Callable

from config import config, hardware

Progreso = Callable[[str], None]


def _sin_progreso(_texto: str) -> None:
    pass


def descargar_modelo(modelo: hardware.ModeloLocal | None = None, progreso: Progreso = _sin_progreso) -> str:
    """Descarga el .gguf a modelos/ (reanuda descargas interrumpidas) y devuelve su ruta."""
    modelo = modelo or config.MODELO_RECOMENDADO
    try:
        from huggingface_hub import hf_hub_download
    except ImportError as error:
        raise RuntimeError("Falta huggingface_hub. Ejecuta:  pip install huggingface_hub") from error
    destino = os.path.join(config.CARPETA_MODELOS, modelo.archivo)
    if os.path.isfile(destino):
        progreso(f"{modelo.nombre} ya estaba descargado.")
        return destino
    os.makedirs(config.CARPETA_MODELOS, exist_ok=True)
    progreso(f"Descargando {modelo.nombre} ({modelo.tamano_gb:.1f} GB) desde {modelo.repo}…")
    ruta = hf_hub_download(repo_id=modelo.repo, filename=modelo.archivo, local_dir=config.CARPETA_MODELOS)
    progreso(f"Listo: {os.path.basename(ruta)}. Reinicia Bark para usarlo.")
    return ruta


def voz_instalada(voz: hardware.VozPiper) -> bool:
    carpeta = os.path.join(config.CARPETA_MODELOS, "piper")
    return all(os.path.isfile(os.path.join(carpeta, voz.archivo + extra)) for extra in ("", ".json"))


def descargar_voz(voz: hardware.VozPiper, progreso: Progreso = _sin_progreso) -> str:
    """Descarga el .onnx y su .onnx.json a modelos/piper (primero a .part, luego se renombra)."""
    from nucleo.proveedores import _sesion_red
    carpeta = os.path.join(config.CARPETA_MODELOS, "piper")
    os.makedirs(carpeta, exist_ok=True)
    if voz_instalada(voz):
        progreso(f"La voz {voz.clave} ya estaba instalada.")
        return os.path.join(carpeta, voz.archivo)
    progreso(f"Descargando voz {voz.clave} (~{voz.tamano_mb} MB)…")
    for extra in (".json", ""):  # el .json primero: sin él la voz no carga
        destino = os.path.join(carpeta, voz.archivo + extra)
        parcial = destino + ".part"
        with _sesion_red().get(voz.url + extra, stream=True, timeout=30) as respuesta:
            respuesta.raise_for_status()
            with open(parcial, "wb") as archivo:
                for trozo in respuesta.iter_content(1 << 20):
                    archivo.write(trozo)
        os.replace(parcial, destino)
    progreso(f"Voz {voz.clave} instalada.")
    return os.path.join(carpeta, voz.archivo)


def voces_por_descargar() -> list[hardware.VozPiper]:
    return [v for v in hardware.voces_recomendadas(config.EQUIPO) if not voz_instalada(v)]


# ============================================================
# Paquetes para funcionar sin internet (voz y oído)
# ============================================================

_SHERPA = "https://github.com/k2-fsa/sherpa-onnx/releases/download"


class Paquete:
    def __init__(self, nombre: str, url: str, sha256: str, mb: int, carpeta: str, archivos: tuple[str, ...], licencia: str):
        self.nombre, self.url, self.sha256, self.mb = nombre, url, sha256, mb
        self.carpeta, self.archivos, self.licencia = carpeta, archivos, licencia

    @property
    def destino(self) -> str:
        return os.path.join(config.CARPETA_MODELOS, self.carpeta)

    def instalado(self) -> bool:
        return all(os.path.isfile(os.path.join(self.destino, a)) for a in self.archivos)


def paquetes_sin_internet() -> list[Paquete]:
    from nucleo import voz_supertonic
    return [
        Paquete("Voces naturales (Supertonic 3)",
                f"{_SHERPA}/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2",
                "82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427", 100, "supertonic",
                voz_supertonic.ARCHIVOS + ("LICENSE",), "modelo OpenRAIL-M, código MIT"),
        Paquete("Oído en español (NVIDIA FastConformer)",
                f"{_SHERPA}/asr-models/sherpa-onnx-nemo-fast-conformer-ctc-es-1424-int8.tar.bz2",
                "75053ea480a95eb9df7831cf085e016dbde34fb99d017a85faec964bef395b6f", 100, "escucha",
                ("model.int8.onnx", "tokens.txt"), "CC BY 4.0"),
    ]


def descargar_paquete(paquete: Paquete, progreso: Progreso = _sin_progreso) -> str:
    """Baja el paquete, comprueba que llegó intacto y extrae solo los archivos conocidos."""
    import hashlib
    import tarfile
    from nucleo.proveedores import _sesion_red
    if paquete.instalado():
        progreso(f"{paquete.nombre}: ya estaba instalado.")
        return paquete.destino
    os.makedirs(paquete.destino, exist_ok=True)
    parcial = os.path.join(paquete.destino, "descarga.part")
    progreso(f"{paquete.nombre}: descargando ~{paquete.mb} MB…")
    huella = hashlib.sha256()
    try:
        with _sesion_red().get(paquete.url, stream=True, timeout=30) as respuesta:
            respuesta.raise_for_status()
            total = int(respuesta.headers.get("Content-Length") or 0)
            recibido, aviso = 0, 0
            with open(parcial, "wb") as archivo:
                for trozo in respuesta.iter_content(1 << 20):
                    archivo.write(trozo)
                    huella.update(trozo)
                    recibido += len(trozo)
                    if total and recibido * 4 // total > aviso:
                        aviso = recibido * 4 // total
                        progreso(f"{paquete.nombre}: {aviso * 25} %")
        if huella.hexdigest() != paquete.sha256:
            raise RuntimeError(f"{paquete.nombre} llegó dañado. Vuelve a intentarlo.")
        faltan = set(paquete.archivos)
        with tarfile.open(parcial, "r:bz2") as tar:
            for miembro in tar:
                nombre = os.path.basename(miembro.name)
                if not miembro.isfile() or nombre not in faltan:
                    continue
                destino = os.path.join(paquete.destino, nombre)
                with tar.extractfile(miembro) as origen, open(destino + ".part", "wb") as salida:
                    while trozo := origen.read(1 << 20):
                        salida.write(trozo)
                os.replace(destino + ".part", destino)
                faltan.discard(nombre)
        if faltan:
            raise RuntimeError(f"Al paquete {paquete.nombre} le faltan archivos: {', '.join(sorted(faltan))}")
    finally:
        if os.path.isfile(parcial):
            os.remove(parcial)
    progreso(f"{paquete.nombre}: listo ({paquete.licencia}).")
    return paquete.destino


def estrenar_voz_local() -> None:
    """Deja la voz nueva como la de Bark también en el chat (antes mandaba la de Gemini)."""
    from nucleo import permisos
    config.guardar_en_env({"BARK_VOZ": "local"})
    config.MODO_VOZ = "local"
    permisos.guardar_preferencia("motor_voz", "local")
    permisos.guardar_preferencia("gemini_live", False)
