"""Las ventanas de Bark: el editor de archivos, Imagen a PDF, Spotify, respuestas y actualizaciones."""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys

from conectores import similitud
from conectores.registro import REGISTRO
from config import config

R = REGISTRO
R.conector("ventanas", "Editor y ventanas de Bark", "Editor de Word, Excel, PowerPoint, PDF, imágenes y código; Imagen a PDF; control de Spotify; respuestas y versiones.")

EXTENSIONES = {
    "pdf": ("pdf",), "word": ("docx", "doc", "docm", "odt", "rtf"), "excel": ("xlsx", "xls", "xlsm", "csv", "ods"),
    "powerpoint": ("pptx", "ppt", "ppsx", "odp"), "presentacion": ("pptx", "ppt", "ppsx", "odp"), "diapositivas": ("pptx", "ppt", "ppsx", "odp"),
    "imagen": ("jpg", "jpeg", "png", "webp", "gif", "bmp"), "foto": ("jpg", "jpeg", "png", "webp"), "video": ("mp4", "mkv", "webm", "mov", "avi"), "audio": ("mp3", "wav", "m4a", "ogg", "opus", "flac"),
    "documento": ("docx", "doc", "pdf", "pptx", "xlsx", "txt", "md", "odt", "rtf"), "archivo": (),
}


def _lanzar(*args: str, orden: dict) -> None:
    from escritorio.__main__ import pedir_a_otro
    if pedir_a_otro(orden):
        return
    py = os.path.join(os.path.dirname(sys.executable), "pythonw.exe")
    subprocess.Popen([py if os.path.isfile(py) else sys.executable, "-B", "-m", "escritorio", *args], cwd=config.CARPETA_BASE,
                     creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))


def encima(hwnd: int = 0, accion: str = "", con: str = "") -> None:
    """Bark sobre el programa que se está usando. Se fija cuál es antes de abrir nada."""
    from nucleo import mirada
    hwnd = hwnd or mirada.ventana_de_trabajo()
    mirada.ceder_turno()
    _lanzar("--encima", str(hwnd), accion, con, orden={"encima": hwnd, "accion": accion, "con": con})


def _pagina(nombre: str, **datos) -> None:
    _lanzar("--pagina", nombre, *(["--datos", json.dumps(datos)] if datos else []), orden={"pagina": nombre, "datos": datos})


def _que(que: str, **datos) -> None:
    _lanzar("--que", que, json.dumps(datos), orden={"que": que, "datos": datos})


@R.herramienta("ventanas", "Abre el editor de archivos de Bark (Word, Excel, PowerPoint, PDF, imágenes, código)", alias=("editor", "abrir_documentos"),
               palabras=("editor", "documentos", "editar"))
def abrir_editor() -> str:
    _que("inicio")
    return "Aquí está el editor."


@R.herramienta("ventanas", "Junta fotos en un PDF: recorta la hoja, la endereza y deja el fondo blanco", alias=("imagen_a_pdf", "fotos_a_pdf", "escanear"),
               palabras=("imagen", "foto", "pdf", "escanea", "escaner"))
def imagenes_a_pdf() -> str:
    _que("fotos")
    return "Elige tus fotos y las hago PDF."


@R.herramienta("ventanas", "Busca un archivo de la persona por su nombre y lo abre en el editor de Bark; tipo = pdf, word, excel, powerpoint, imagen o vacío",
               alias=("abrir_documento", "abrir_pdf", "abrir_word"), palabras=("abre", "pdf", "word", "excel", "documento", "archivo", "editor"))
def abrir_en_editor(nombre: str, tipo: str = "") -> str:
    nombre = nombre.strip().strip("\"'")
    if os.path.isfile(nombre):
        hallados = [nombre]
    else:
        ext = EXTENSIONES.get(tipo, ())
        hallados = [r for _, r in similitud.buscar_por_nombre(nombre) if os.path.isfile(r) and (not ext or r.rsplit(".", 1)[-1].lower() in ext)]
    if not hallados:
        return f"No encontré archivos parecidos a «{nombre}»."
    if len(hallados) > 1:
        from acciones import comandos
        comandos._ultimos_archivos_encontrados = hallados[:8]
        exactos = [r for r in hallados if os.path.splitext(os.path.basename(r))[0].lower() == nombre.lower()]
        if len(exactos) != 1:
            return "Encontré estas opciones. Di “abre la primera” o indica el nombre:\n" + "\n".join(f"{i}. {os.path.basename(r)}  —  {os.path.dirname(r)}" for i, r in enumerate(hallados[:8], 1))
        hallados = exactos
    _lanzar(hallados[0], orden={"archivo": os.path.abspath(hallados[0])})
    return f"Abro tu archivo {os.path.basename(hallados[0])}."


@R.herramienta("ventanas", "Abre la ventana para manejar Spotify", palabras=("spotify", "ventana", "musica", "control"))
def ventana_spotify() -> str:
    _pagina("spotify")
    return "Aquí está la ventana de Spotify."


@R.herramienta("ventanas", "Abre el centro de herramientas de Bark", palabras=("herramientas", "centro"))
def centro_de_herramientas() -> str:
    _pagina("inicio")
    return "Aquí está mi centro de herramientas."


@R.herramienta("ventanas", "Abre las respuestas ya hechas, para verlas o enseñar nuevas", palabras=("respuestas", "ensenar"))
def ver_respuestas() -> str:
    _pagina("respuestas")
    return "Aquí están mis respuestas."


@R.herramienta("ventanas", "Revisa si hay una versión nueva de Bark y abre su página", alias=("actualizate",), palabras=("actualiza", "version", "bark"))
def actualizar_bark() -> str:
    from nucleo import actualizador
    try:
        r = actualizador.revisar()
    except actualizador.Problema as error:
        return str(error)
    if not r["hay"]:
        return "Ya tienes la última versión."
    _pagina("actualizaciones")
    return f"Hay una versión nueva: la {r['nueva']}. Te abro la página para instalarla."


@R.herramienta("ventanas", "Le enseña a Bark una respuesta: cuando la persona diga algo, contesta lo que pidió", palabras=("cuando", "diga", "responde", "ensenar"))
def ensenar_respuesta(cuando: str, di: str) -> str:
    from nucleo import respuestas
    try:
        x = respuestas.ensenar(cuando, di)
    except ValueError as error:
        return str(error)
    return f"Listo. Cuando me digas «{x['cuando'][0]}» contesto «{x['di'][0]}»."


_ABRE = r"(?:abre|abreme|muestra|muestrame|edita|editame|quiero ver|quiero editar)"


def orden(mensaje: str, texto: str, original):
    """«Abre el PDF tarea», «ventana de Spotify»… → (herramienta, parámetros) o None. texto ya viene sin acentos."""
    if re.fullmatch(rf"(?:{_ABRE} )?(?:el |mi |tu )?editor(?: de (?:archivos|documentos|texto|bark))?", texto):
        return "abrir_editor", {}
    if re.fullmatch(rf"(?:{_ABRE} |pon )?(?:la |el |mi )?(?:ventana|control|controles|panel|mini) (?:de |para )?(?:manejar )?spotify", texto):
        return "ventana_spotify", {}
    if re.fullmatch(rf"(?:{_ABRE} )?(?:el |tu |tus |las |mis )?(?:centro de herramientas|herramientas(?: de bark)?)", texto):
        return "centro_de_herramientas", {}
    if re.fullmatch(rf"(?:{_ABRE} )?(?:tus |mis |las )?respuestas(?: hechas)?|quiero ensenarte(?: una respuesta| algo)?", texto):
        return "ver_respuestas", {}
    if re.fullmatch(r"actualizate|actualiza(?:r)? (?:a )?bark|(?:busca|revisa si hay|hay) (?:una )?(?:version nueva|nueva version|actualizacion(?:es)? de bark)(?: de bark)?", texto):
        return "actualizar_bark", {}
    if re.fullmatch(r"(?:(?:quiero |necesito )?(?:abre|haz|hazme|convierte|convertir|pasa|pasar|junta|juntar|vuelve|volver)\s+)?(?:(?:las|los|mis|unas|estas|una|la) )?(?:imagen|imagenes|foto|fotos)(?: que tome)? (?:a|en) (?:un )?pdf"
                    r"|escanea(?:r)?(?: (?:un|una|el|la|mi|mis|unas|esta|este) (?:documento|hoja|hojas|tarea|apuntes|libreta|foto))?|(?:abre )?(?:el )?escaner", texto):
        return "imagenes_a_pdf", {}
    m = re.fullmatch(r"cuando (?:yo )?(?:te )?(?:diga|digo) (.+?),? (?:responde(?:me)?|contesta(?:me)?|di(?:me)?|tu dices|tu di) (.+)", texto)
    if m:
        limpia = lambda t: t.strip(" ,.:;«»“”\"'")
        return "ensenar_respuesta", {"cuando": limpia(original(mensaje, texto, m, 1)), "di": limpia(original(mensaje, texto, m, 2)).capitalize()}
    tipos = "|".join(EXTENSIONES)
    m = re.fullmatch(rf"{_ABRE} (?:el |la |mi |un |una )?({tipos})(?: (?:de|del|llamad[oa]|que se llama|sobre))? (.+?)(?: (?:en|con) (?:el |tu )?(?:editor|bark))?", texto)
    if m and not re.search(r"\b(?:en|con) (?:google|chrome|word|excel|powerpoint|edge|drive)$", texto) and not (m[1] == "archivo" and re.fullmatch(r"\d+|(?:la |el )?(?:primer[oa]?|segund[oa])", m[2])):
        return "abrir_en_editor", {"nombre": original(mensaje, texto, m, 2), "tipo": m[1]}
    m = re.fullmatch(rf"{_ABRE} (.+?) (?:en|con) (?:el |tu )editor(?: de bark)?", texto)
    if m:
        return "abrir_en_editor", {"nombre": original(mensaje, texto, m, 1), "tipo": ""}
    return None
