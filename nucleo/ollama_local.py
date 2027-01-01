"""
ollama_local.py
Cerebro sin internet a través de Ollama.

El Control inteligente de aplicaciones de Windows bloquea llama.dll porque no lleva firma.
Ollama es un programa aparte con ejecutables y librerías firmados por «Ollama Inc.»; Bark solo le
habla por HTTP en este mismo equipo (127.0.0.1), así que no carga ninguna librería sin firma.

Los modelos «cloud» de Ollama se ignoran a propósito: esto debe funcionar con la red apagada.
"""

from __future__ import annotations

import json
import os
import shutil
import subprocess
import sys
import time

import requests

from config import config, hardware
from nucleo import fluir

# Mismo criterio que el catálogo de hardware.py, con los nombres de la biblioteca de Ollama.
ETIQUETAS = {
    "qwen3-1.7b": "qwen3:1.7b",
    "qwen2.5-3b": "qwen2.5:3b",
    "qwen3-4b": "qwen3:4b-instruct",
    "qwen3-8b": "qwen3:8b",
    "qwen3-30b-a3b": "qwen3:30b-instruct",
    "deepseek-r1-32b": "deepseek-r1:32b",
}
NOMBRE_IMPORTADO = "bark-local"
DESCARGA = "https://ollama.com/download/windows"

_sin_pensar_no_admitido: set[str] = set()
_estado = (0.0, None)
_ultimo_arranque = 0.0


class OllamaNoDisponible(RuntimeError):
    pass


def _sesion() -> requests.Session:
    sesion = requests.Session()
    sesion.trust_env = False  # un proxy del sistema no debe meterse con 127.0.0.1
    return sesion


def _url(ruta: str) -> str:
    return config.OLLAMA_URL.rstrip("/") + ruta


def modelos(refrescar: bool = False) -> list[dict] | None:
    """Modelos locales instalados en Ollama; None si Ollama no responde. Se recuerda 10 s."""
    global _estado
    ahora = time.monotonic()
    if not refrescar and _estado[1] is not None and ahora - _estado[0] < 10:
        return _estado[1]
    try:
        with _sesion() as sesion:
            respuesta = sesion.get(_url("/api/tags"), timeout=(0.6, 3))
        respuesta.raise_for_status()
        lista = [m for m in respuesta.json().get("models") or []
                 if not m.get("remote_host") and not m.get("remote_model") and "cloud" not in m.get("name", "").split(":")[-1]]
    except (requests.RequestException, ValueError, AttributeError):
        _estado = (0.0, None)
        return None
    _estado = (ahora, lista)
    return lista


def etiqueta_recomendada(equipo: hardware.Equipo | None = None) -> str:
    return ETIQUETAS[hardware.modelo_recomendado(equipo).clave]


def elegir_modelo(disponibles: list[dict], equipo: hardware.Equipo | None = None) -> str | None:
    """BARK_OLLAMA_MODELO manda; si no, el recomendado; si no, el más grande que quepa en la RAM."""
    equipo = equipo or hardware.detectar_equipo()
    nombres = {m["name"]: m for m in disponibles if m.get("name")}
    # Los modelos de huellas de texto no conversan.
    nombres = {n: m for n, m in nombres.items() if "embed" not in n.lower()}
    pedido = config.OLLAMA_MODELO
    for candidato in filter(None, (pedido, etiqueta_recomendada(equipo), NOMBRE_IMPORTADO)):
        for nombre in nombres:
            if nombre == candidato or nombre == f"{candidato}:latest" or nombre.removesuffix(":latest") == candidato:
                return nombre
    if not nombres:
        return None
    limite = (equipo.ram_total_gb + 0.8 - 4.0) * 1024 ** 3
    caben = {n: m for n, m in nombres.items() if (m.get("size") or 0) <= limite}
    if caben:
        return max(caben, key=lambda n: caben[n].get("size") or 0)
    return min(nombres, key=lambda n: nombres[n].get("size") or 0)


def ejecutable() -> str | None:
    """Ruta de ollama.exe, esté o no en el PATH."""
    encontrado = shutil.which("ollama")
    if encontrado:
        return encontrado
    ruta = os.path.join(os.environ.get("LOCALAPPDATA", ""), "Programs", "Ollama", "ollama.exe")
    return ruta if os.path.isfile(ruta) else None


def arrancar(espera: float = 8.0) -> bool:
    """Enciende Ollama si está instalado y apagado. True si quedó respondiendo."""
    global _ultimo_arranque
    if modelos(refrescar=True) is not None:
        return True
    programa = ejecutable()
    if not programa or time.monotonic() - _ultimo_arranque < 60 and _ultimo_arranque:
        return False
    _ultimo_arranque = time.monotonic()
    try:
        subprocess.Popen([programa, "serve"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                         creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    except OSError:
        return False
    limite = time.monotonic() + espera
    while time.monotonic() < limite:
        if modelos(refrescar=True) is not None:
            return True
        time.sleep(0.4)
    return False


def disponible() -> bool:
    """True si hay al menos un modelo local listo para responder ahora mismo."""
    if config.MOTOR_LOCAL == "llama":
        return False
    return bool(elegir_modelo(modelos() or []))


def _pedir_fluido(cuerpo: dict) -> dict:
    """Igual que _pedir, pero entrega cada pedazo en cuanto el modelo lo escribe."""
    texto = ""
    with _sesion() as sesion:
        try:
            with sesion.post(_url("/api/chat"), json=cuerpo | {"stream": True}, stream=True, timeout=(1.5, config.OLLAMA_ESPERA)) as r:
                if r.status_code != 200:
                    raise OllamaNoDisponible(r.text[:300] or f"Ollama respondió {r.status_code}")
                for linea in r.iter_lines():
                    dato = json.loads(linea) if linea else {}
                    if dato.get("error"):
                        raise OllamaNoDisponible(str(dato["error"]))
                    nuevo = (dato.get("message") or {}).get("content") or ""
                    texto += nuevo
                    fluir.pedazo(nuevo)
                    if fluir.basta():
                        break
        except (requests.RequestException, ValueError) as error:
            if not fluir.rescate():
                raise OllamaNoDisponible(f"Ollama no respondió: {type(error).__name__}") from error
    return {"message": {"content": texto}}


def _pedir(cuerpo: dict) -> dict:
    if fluir.hay():
        return _pedir_fluido(cuerpo)
    with _sesion() as sesion:
        try:
            # Con el modelo frío la primera respuesta incluye cargarlo del disco.
            respuesta = sesion.post(_url("/api/chat"), json=cuerpo, timeout=(1.5, config.OLLAMA_ESPERA))
        except requests.RequestException as error:
            raise OllamaNoDisponible(f"Ollama no respondió: {type(error).__name__}") from error
    try:
        datos = respuesta.json()
    except ValueError as error:
        raise OllamaNoDisponible("Ollama devolvió una respuesta ilegible.") from error
    if respuesta.status_code != 200 or datos.get("error"):
        raise OllamaNoDisponible(str(datos.get("error") or f"Ollama respondió {respuesta.status_code}"))
    return datos


def responder(mensajes: list[dict], max_tokens: int | None = None, en_json: bool = True) -> str:
    """Respuesta del modelo local; siempre pide JSON porque así decide Bark sus acciones."""
    lista = modelos()
    if lista is None and arrancar():
        lista = modelos()
    if lista is None:
        raise OllamaNoDisponible("Ollama no está encendido o no está instalado.")
    modelo = elegir_modelo(lista)
    if not modelo:
        raise OllamaNoDisponible(f"Ollama no tiene modelos descargados. Ejecuta: ollama pull {etiqueta_recomendada()}")
    cuerpo = {
        "model": modelo, "messages": mensajes, "stream": False, "keep_alive": config.OLLAMA_MANTENER,
        "options": {"temperature": config.TEMPERATURA, "num_ctx": max(4096, config.CONTEXTO_MAX),
                    "num_predict": max_tokens or config.MAX_TOKENS_RESPUESTA},
    }
    if en_json:
        cuerpo["format"] = "json"
    if modelo not in _sin_pensar_no_admitido:
        cuerpo["think"] = False  # Qwen3 y DeepSeek «piensan en voz alta»: aquí solo retrasa la voz
    try:
        datos = _pedir(cuerpo)
    except OllamaNoDisponible as error:
        if "think" not in cuerpo or "think" not in str(error).lower():
            raise
        _sin_pensar_no_admitido.add(modelo)
        cuerpo.pop("think")
        datos = _pedir(cuerpo)
    return ((datos.get("message") or {}).get("content") or "").strip()


def precalentar(sistema: str) -> None:
    """Carga el modelo y deja leídas las instrucciones fijas para que la primera orden no espere."""
    responder([{"role": "system", "content": sistema}, {"role": "user", "content": "hola"}], max_tokens=1, en_json=False)


def importar_gguf(ruta: str, progreso=print) -> str:
    """Registra en Ollama un .gguf que Bark ya tenía en modelos/: evita descargarlo otra vez."""
    programa = ejecutable()
    if not programa:
        raise OllamaNoDisponible(f"Instala Ollama primero: {DESCARGA}")
    if not os.path.isfile(ruta):
        raise FileNotFoundError(ruta)
    receta = os.path.join(config.CARPETA_BD, "Modelfile.bark")
    os.makedirs(config.CARPETA_BD, exist_ok=True)
    with open(receta, "w", encoding="utf-8") as archivo:
        archivo.write('FROM "' + os.path.abspath(ruta).replace(os.sep, "/") + '"\n')
    progreso(f"Registrando {os.path.basename(ruta)} en Ollama…")
    resultado = subprocess.run([programa, "create", NOMBRE_IMPORTADO, "-f", receta], capture_output=True, text=True,
                               encoding="utf-8", errors="replace", creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    if resultado.returncode != 0:
        raise OllamaNoDisponible((resultado.stderr or resultado.stdout or "falló «ollama create»").strip()[-300:])
    modelos(refrescar=True)
    return NOMBRE_IMPORTADO


def resumen() -> str:
    lista = modelos(refrescar=True)
    if lista is None:
        if ejecutable():
            return "Ollama está instalado pero apagado; Bark lo enciende cuando lo necesita."
        return f"Ollama no está instalado. Descárgalo de {DESCARGA} (no pide permisos de administrador)."
    modelo = elegir_modelo(lista)
    if not modelo:
        return f"Ollama está encendido, sin modelos. Ejecuta: ollama pull {etiqueta_recomendada()}"
    return f"Ollama listo con {modelo}: Bark puede razonar sin internet."


if __name__ == "__main__":
    print(resumen())
    sys.exit(0)
