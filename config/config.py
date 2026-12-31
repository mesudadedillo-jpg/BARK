"""
config.py
Configuraciones globales de Bark.
"""

import os
import shutil
from pathlib import Path

from config import hardware


def _cargar_env_local() -> None:
    """Carga un .env simple sin introducir otra dependencia ni sobrescribir Windows."""
    ruta = Path(__file__).resolve().parent.parent / ".env"
    if not ruta.is_file():
        return
    for linea in ruta.read_text(encoding="utf-8").splitlines():
        linea = linea.strip()
        if linea and not linea.startswith("#") and "=" in linea:
            clave, valor = linea.split("=", 1)
            os.environ.setdefault(clave.strip(), valor.strip().strip('"').strip("'"))


RUTA_ENV = Path(__file__).resolve().parent.parent / ".env"


def guardar_en_env(valores: dict[str, str], ruta: Path | None = None) -> None:
    """Escribe claves en .env sin tocar comentarios ni otras variables, y las aplica a esta sesión.

    Una línea ``CLAVE=...`` existente se reemplaza; si no existe, se agrega al final.
    Un valor vacío deja la clave vacía (desactivada).
    """
    ruta = Path(ruta or RUTA_ENV)
    lineas = ruta.read_text(encoding="utf-8").splitlines() if ruta.is_file() else []
    pendientes = dict(valores)
    for indice, linea in enumerate(lineas):
        limpia = linea.strip()
        if not limpia or limpia.startswith("#") or "=" not in limpia:
            continue
        clave = limpia.split("=", 1)[0].strip()
        if clave in pendientes:
            lineas[indice] = f"{clave}={pendientes.pop(clave)}"
    lineas += [f"{clave}={valor}" for clave, valor in pendientes.items()]
    temporal = ruta.with_suffix(".tmp")
    temporal.write_text("\n".join(lineas) + "\n", encoding="utf-8")
    os.replace(temporal, ruta)  # nunca deja un .env a medio escribir
    for clave, valor in valores.items():
        os.environ[clave] = valor
        if clave in {"GEMINI_API_KEY", "OPENAI_API_KEY"}:
            globals()[clave] = valor  # los proveedores leen config.* en cada llamada


_cargar_env_local()
# --- Carpeta de resultados en el escritorio ---
import pathlib
CARPETA_ESCRITORIO = str(pathlib.Path.home() / "Desktop")
PREFIJO_CARPETA_RESULTADOS = "Resultados_"

# --- Rutas base ---
CARPETA_BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CARPETA_MODELOS = os.path.join(CARPETA_BASE, "modelos")
CARPETA_SANDBOX = os.path.join(CARPETA_BASE, "sandbox")
CARPETA_DESCARGAS = os.path.join(CARPETA_BASE, "descargas")
CARPETA_BD = os.path.join(CARPETA_BASE, "bd_memoria")
RUTA_MEMORIA = os.path.join(CARPETA_BD, "bark.sqlite3")
RUTA_RESPALDO_MEMORIA = os.path.join(CARPETA_BD, "bark.respaldo.sqlite3")
# Conserva los recuerdos ya creados antes del cambio de nombre.
_RUTA_MEMORIA_ANTERIOR = os.path.join(CARPETA_BD, "chet.sqlite3")
if not os.path.exists(RUTA_MEMORIA) and os.path.isfile(_RUTA_MEMORIA_ANTERIOR):
    try:
        shutil.copy2(_RUTA_MEMORIA_ANTERIOR, RUTA_MEMORIA)
    except OSError:
        pass
PALABRA_ACTIVACION = "bark"
# Variantes que Whisper suele transcribir al oír «Bark» en español.
PALABRAS_ACTIVACION = ("bark", "bar", "barc", "park", "bart", "barck")
_RUTA_VOZ_MEXICO = os.path.join(CARPETA_MODELOS, "piper", "es_MX-claude-high.onnx")
RUTA_MODELO_TTS = _RUTA_VOZ_MEXICO if os.path.isfile(_RUTA_VOZ_MEXICO) else os.path.join(CARPETA_MODELOS, "piper", "es_ES-davefx-medium.onnx")
NOMBRE_VOZ_TTS = "Piper México alta calidad" if RUTA_MODELO_TTS == _RUTA_VOZ_MEXICO else "Piper local"
VOZ_VOLUMEN = 0.9
# None usa el micrófono predeterminado de Windows. Puede ser un índice o nombre
# de dispositivo si el usuario necesita forzar otro micrófono.
# None usa el predeterminado; BARK_MIC_DEVICE permite fijar el índice que funcione mejor.
_microfono_configurado = os.getenv("BARK_MIC_DEVICE", "").strip()
DISPOSITIVO_ENTRADA_VOZ = int(_microfono_configurado) if _microfono_configurado.isdigit() else None
VOZ_SILENCIO_FINAL_SEGUNDOS = float(os.getenv("BARK_VOZ_SILENCIO_FINAL", "0.75"))
VOZ_TIEMPO_MAX_FRASE_SEGUNDOS = 12
# Whisper local entiende español natural. "small" es más preciso y puede
# seleccionarse desde la interfaz; se descargará una sola vez al elegirlo.
# Bark incluye el modelo base completo. Usarlo de inicio permite reconocer voz
# sin descargar nada; "small" sigue disponible desde la interfaz o mediante
# BARK_MODELO_WHISPER cuando el usuario ya lo tenga descargado.
_modelo_whisper_predeterminado = "base" if os.path.isfile(os.path.join(CARPETA_MODELOS, "whisper", "base", "model.bin")) else "small"
MODELO_WHISPER = os.getenv("BARK_MODELO_WHISPER", _modelo_whisper_predeterminado).strip()
RUTA_MODELOS_WHISPER = os.path.join(CARPETA_MODELOS, "whisper")
RUTA_MODELO_WHISPER = os.path.join(RUTA_MODELOS_WHISPER, MODELO_WHISPER)
# En algunos controladores de portátil la voz llega con un nivel muy bajo.
# 20 permite usar Bark como dictado; se puede elevar en .env si hay ruido.
VOZ_UMBRAL_RMS = int(os.getenv("BARK_VOZ_UMBRAL_RMS", "20"))
# Conversacional no significa responder a todo lo que oye: un filtro local
# acepta preguntas, órdenes y seguimientos, pero ignora charla ambiental.
ESCUCHA_LIBRE = os.getenv("BARK_ESCUCHA_LIBRE", "1").strip().lower() in {"1", "true", "si", "sí", "on"}
# Estilo Live: hablar por encima de Bark lo interrumpe. Sin cancelación de eco el
# micrófono también oye los altavoces, así que es opcional (ideal con audífonos).
INTERRUMPIR_CON_VOZ = os.getenv("BARK_INTERRUMPIR_VOZ", "0").strip().lower() in {"1", "true", "si", "sí", "on"}
VOZ_UMBRAL_INTERRUPCION = float(os.getenv("BARK_VOZ_UMBRAL_INTERRUPCION", "900"))
VENTANA_CONTEXTO_VOZ_SEGUNDOS = float(os.getenv("BARK_VENTANA_CONTEXTO_VOZ", "45"))
# Piper: length_scale <1 = más rápido. Más variación de tono/ritmo = menos plano y robótico
# (valores de fábrica de Piper: 0.667 y 0.8). Si notas artefactos, bájalos hacia esos valores.
VOZ_RITMO_PIPER = float(os.getenv("BARK_VOZ_RITMO_PIPER", "0.93"))
VOZ_VARIACION_PIPER = float(os.getenv("BARK_VOZ_VARIACION_PIPER", "0.75"))
VOZ_RITMO_VARIABLE_PIPER = float(os.getenv("BARK_VOZ_RITMO_VARIABLE_PIPER", "0.9"))

# --- Voz sin internet ---
# supertonic = voces nuevas (M1-M5, F1-F5 o mezclas como M3+M1); piper = las de antes;
# clon = tu propia voz (ver docs/MI_VOZ.md). Si la elegida no está instalada, Bark usa la que haya.
VOZ_LOCAL = os.getenv("BARK_VOZ_LOCAL", "supertonic").strip().lower()
VOZ_SUPERTONIC = os.getenv("BARK_VOZ_SUPERTONIC", "M3").strip().upper()
# Usa las frases ya grabadas con la voz M3 para contestar al instante (0 = sintetizar siempre).
VOZ_GRABADA = os.getenv("BARK_VOZ_GRABADA", "1").strip() != "0"
VOZ_VELOCIDAD = float(os.getenv("BARK_VOZ_VELOCIDAD", "1.05"))
# Más pasos = más detalle y más lento. 8 es el equilibrio; 5 para equipos modestos.
VOZ_PASOS = max(2, min(20, int(os.getenv("BARK_VOZ_PASOS", "8"))))
VOZ_CLON = os.getenv("BARK_VOZ_CLON", "mi_voz").strip()

# --- Siempre atento (estilo Alexa): espera en silencio hasta oír «Bark» ---
# 0 = usa el umbral que se midió al entrenar (lo normal es cambiar la sensibilidad, no esto).
ATENTO_UMBRAL = float(os.getenv("BARK_ATENTO_UMBRAL", "0"))
# baja = se despierta menos sin querer; alta = falla menos cuando lo llamas de lejos o con ruido.
ATENTO_SENSIBILIDAD = os.getenv("BARK_ATENTO_SENSIBILIDAD", "normal").strip().lower()
# Segundos para contestar sin repetir «Bark» después de cada respuesta (0 = nunca).
ATENTO_SEGUIMIENTO = float(os.getenv("BARK_ATENTO_SEGUIMIENTO", "6"))
ATENTO_VOLUMEN_MINIMO = float(os.getenv("BARK_ATENTO_VOLUMEN_MINIMO", "12"))
# local = la voz sin internet elegida arriba; nube = la misma cadena del chat (gasta tokens).
ATENTO_VOZ = os.getenv("BARK_ATENTO_VOZ", "local").strip().lower()
AVISO_SONORO = os.getenv("BARK_AVISO_SONORO", "1").strip().lower() in {"1", "true", "si", "sí", "on"}
# Quién convierte tu voz en texto: auto (el transcriptor rápido si está instalado), onnx o whisper.
OIDO = os.getenv("BARK_OIDO", "auto").strip().lower()

# --- Cerebro sin internet con Ollama (firmado: Windows no lo bloquea) ---
# auto: Ollama si responde y, si no, llama-cpp. ollama o llama fuerzan uno.
MOTOR_LOCAL = os.getenv("BARK_MOTOR_LOCAL", "auto").strip().lower()
OLLAMA_URL = os.getenv("BARK_OLLAMA_URL", "http://127.0.0.1:11434").strip()
OLLAMA_MODELO = os.getenv("BARK_OLLAMA_MODELO", "").strip()
OLLAMA_MANTENER = os.getenv("BARK_OLLAMA_MANTENER", "10m").strip()  # cuánto queda cargado en RAM
OLLAMA_ESPERA = float(os.getenv("BARK_OLLAMA_ESPERA", "180"))

# --- Modelo LLM local (llama-cpp-python) ---
def _modelos_gguf() -> list[str]:
    """Modelos de lenguaje .gguf en modelos/ (ignora proyectores de visión)."""
    try:
        return sorted(
            os.path.join(CARPETA_MODELOS, f) for f in os.listdir(CARPETA_MODELOS)
            if f.lower().endswith(".gguf") and "mmproj" not in f.lower()
        )
    except OSError:
        return []


def _elegir_modelo_llm() -> str:
    """BARK_MODELO_LLM manda; si no, el adecuado para la RAM de este equipo (ver config/hardware.py)."""
    pedido = os.getenv("BARK_MODELO_LLM", "").strip().strip('"')
    disponibles = _modelos_gguf()
    if pedido and pedido.lower() != "auto":
        ruta = pedido if os.path.isabs(pedido) else os.path.join(CARPETA_MODELOS, pedido)
        if os.path.isfile(ruta):
            return ruta
        # También acepta la clave corta del catálogo: BARK_MODELO_LLM=qwen3-8b
        modelo = hardware.buscar_en_catalogo(pedido)
        if modelo:
            for ruta in disponibles:
                if modelo.coincide(os.path.basename(ruta)):
                    return ruta
    elegido = hardware.elegir_modelo(disponibles)
    return elegido or os.path.join(CARPETA_MODELOS, MODELO_RECOMENDADO.archivo)


EQUIPO = hardware.detectar_equipo()
MODELO_RECOMENDADO = hardware.modelo_recomendado(EQUIPO)
RUTA_MODELO = _elegir_modelo_llm()
NOMBRE_MODELO = os.path.basename(RUTA_MODELO)
# True si el modelo recomendado para este equipo aún no está descargado.
FALTA_MODELO_RECOMENDADO = not any(MODELO_RECOMENDADO.coincide(os.path.basename(r)) for r in _modelos_gguf())
# Si el modelo elegido no carga (llama-cpp antiguo, RAM insuficiente), se prueban
# los demás: primero los que caben en este equipo, del más capaz al más ligero.
RUTAS_MODELO_RESPALDO = sorted(
    (r for r in _modelos_gguf() if r != RUTA_MODELO),
    key=lambda r: (not hardware.cabe_en_equipo(r, EQUIPO), -os.path.getsize(r)),
)


def _entero_env(nombre: str, automatico: int) -> int:
    valor = os.getenv(nombre, "").strip().lower()
    return automatico if valor in {"", "auto"} else int(valor)


# Contexto, hilos y GPU se ajustan solos al equipo; cualquier valor en .env manda.
CONTEXTO_MAX = max(2048, _entero_env("BARK_CONTEXTO_MAX", hardware.contexto_recomendado(RUTA_MODELO, EQUIPO)))
HILOS_CPU = max(1, _entero_env("BARK_HILOS_CPU", hardware.hilos_recomendados(EQUIPO)))
# auto: si llama-cpp tiene soporte de GPU (CUDA/Vulkan), descarga a la VRAM lo que quepa.
# 0 = solo CPU; -1 = todo a la GPU.
_GPU_PEDIDA = os.getenv("BARK_GPU_LAYERS", "auto").strip().lower()
GPU_LAYERS = hardware.capas_gpu_automaticas(RUTA_MODELO, EQUIPO) if _GPU_PEDIDA in {"", "auto"} else int(_GPU_PEDIDA)
GPU_LAYERS_AUTOMATICO = _GPU_PEDIDA in {"", "auto"}
# auto: precarga el modelo local al iniciar solo si no hay claves de nube. 1/0 fuerzan.
PRECALENTAR_MODELO = os.getenv("BARK_PRECALENTAR", "auto").strip().lower()
LOTE_LOCAL = max(64, int(os.getenv("BARK_LOTE_LOCAL", "512")))

# --- Comportamiento del agente (ReAct) ---
MAX_ITERACIONES_DEFAULT = 15   # tope de seguridad, usado si la tarea no da otro valor
TEMPERATURA = 0.3               # bajo = mas predecible, ideal para function calling
# Razonamiento breve: antes de decidir, el modelo escribe un «plan» de 1-2 frases dentro
# del mismo JSON. Ayuda a modelos sin «thinking» (Qwen2.5, GPT-4.1-mini). auto = se
# desactiva solo si el único cerebro es un modelo local que ya piensa (Qwen3, DeepSeek R1).
RAZONAMIENTO = os.getenv("BARK_RAZONAMIENTO", "auto").strip().lower()
# El plan necesita unos tokens más que la respuesta sola.
MAX_TOKENS_RESPUESTA = max(64, int(os.getenv("BARK_MAX_TOKENS", "240")))
MAX_PASOS_ENCADENADOS = max(1, int(os.getenv("BARK_MAX_PASOS", "4")))
MAX_CARACTERES_OBSERVACION = 4_000
# SQLite trabaja en modo WAL para que la UI, la voz y la biblioteca no se
# bloqueen entre sí. El respaldo se actualiza periódicamente con la API de
# SQLite (no es una copia a medias del archivo).
TIEMPO_ESPERA_BD = float(os.getenv("BARK_TIMEOUT_BD", "10"))
RESPALDO_CADA_TURNOS = max(1, int(os.getenv("BARK_RESPALDO_CADA_TURNOS", "10")))

# --- Proveedores en la nube (opcionales; las claves nunca van en el código) ---
# auto: Gemini -> OpenAI -> modelo local. local evita por completo la red.
PROVEEDOR_PREFERIDO = os.getenv("BARK_PROVEEDOR", "auto").strip().lower()
GEMINI_API_KEY = os.getenv("GEMINI_API_KEY", "")
GEMINI_MODELO = os.getenv("GEMINI_MODELO", "gemini-2.5-flash")
OPENAI_API_KEY = os.getenv("OPENAI_API_KEY", "")
OPENAI_MODELO = os.getenv("OPENAI_MODELO", "gpt-4.1-mini")
# auto sigue siempre Gemini -> OpenAI -> Piper. Los otros valores permiten
# forzar un punto de partida, sin dejar al usuario sin respaldo local.
MODO_VOZ = os.getenv("BARK_VOZ", "auto").strip().lower()  # auto, gemini, openai o local
GEMINI_MODELO_TTS = os.getenv("GEMINI_MODELO_TTS", "gemini-3.8-flash-lite-tts")
GEMINI_VOZ = os.getenv("GEMINI_VOZ", "Kore")
OPENAI_MODELO_TTS = os.getenv("OPENAI_MODELO_TTS", "gpt-4o-mini-tts")
OPENAI_VOZ = os.getenv("OPENAI_VOZ", "coral")
TIEMPO_ESPERA_RED = float(os.getenv("BARK_TIMEOUT_RED", "12"))
# La síntesis no debe bloquear el modo de escucha. Si un proveedor no responde,
# Piper toma el turno rápidamente y el proveedor queda en pausa temporal.
TIEMPO_ESPERA_VOZ_NUBE = float(os.getenv("BARK_TIMEOUT_VOZ", "4"))
# Opciones que la interfaz presenta. Se conservan como texto para que se puedan
# actualizar sin cambiar la lógica de audio cuando OpenAI añada voces nuevas.
VOCES_OPENAI = ("alloy", "ash", "ballad", "coral", "echo", "fable", "nova", "onyx", "sage", "shimmer", "verse", "marin", "cedar")
MODELOS_TTS_OPENAI = ("gpt-4o-mini-tts", "gpt-4o-mini-tts-2025-12-15", "tts-1", "tts-1-hd")
MODELOS_TTS_GEMINI = ("gemini-3.8-flash-lite-tts", "gemini-3.8-flash-tts")
# Gemini Live: voz a voz en tiempo real (micrófono en streaming, respuesta con voz e interrupciones).
# auto = se usa si hay GEMINI_API_KEY; 0 = siempre el modo clásico (Whisper + voz de Bark).
GEMINI_MODELO_LIVE = os.getenv("GEMINI_MODELO_LIVE", "gemini-3.8-live")
USAR_GEMINI_LIVE = os.getenv("BARK_GEMINI_LIVE", "auto").strip().lower()
MODELOS_LIVE_GEMINI = ("gemini-3.8-live", "gemini-3.8-live-extended-thinking", "gemini-3.1-flash-live-preview",
                       "gemini-2.5-flash-native-audio-preview-12-2025")
VOCES_GEMINI = ("Kore", "Puck", "Aoede", "Achird", "Achernar", "Algieba", "Autonoe", "Callirrhoe", "Charon", "Despina", "Erinome", "Fenrir", "Gacrux", "Leda", "Orus", "Sulafat", "Zephyr")
