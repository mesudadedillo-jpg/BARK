"""Audio, video y fotos con palabras: «transcribe el último audio», «ponle subtítulos al video de la junta», «quítale el fondo a la última foto»."""

from __future__ import annotations

import os
import re
from datetime import datetime

from conectores.registro import REGISTRO

R = REGISTRO
R.conector("medios", "Audio, video y fotos", "Pasa audio y video a texto, hace subtítulos y arregla fotos: quitar el fondo, bajar el peso y cambiar el formato. Todo en tu PC y siempre en una copia.")

_AUDIO = r"(?:audios?|audio nota|notas? de (?:voz|audio)|mensajes? de voz|grabacion(?:es)?)"
_DICHO = r"(?:clase|junta|reunion|entrevista|conferencia|platica|charla|exposicion|podcast|sesion|conversacion|asesoria|ponencia|leccion)"
_VIDEO = r"(?:videos?|videito|reels?|tiktoks?|clips?|shorts?)"
_FOTO = r"(?:fotos?|imagen(?:es)?|fotografias?|capturas?(?: de pantalla)?|selfies?|logo)"
_ULTIMO = r"(?:ultim[oa]s?|mas (?:reciente|nuev[oa])s?|recientes?)"
_ELIJO = r"(?:yo )?(?:la |lo |el )?(?:elijo|escojo|elegir(?:lo|la)?|escoger(?:lo|la)?|selecciono)(?: yo)?"
_FIN = r"(?: (?:a|en|por|como) (?:texto|escrito|letra|palabras|un texto|documento))"
_COLORES = {"azul marino": "#0D2B52", "azul claro": "#90CAF9", "azul cielo": "#90CAF9", "azul": "#1E88E5", "verde": "#43A047", "rojo": "#E53935", "roja": "#E53935", "blanco": "#FFFFFF", "blanca": "#FFFFFF", "negro": "#000000", "negra": "#000000",
            "amarillo": "#FDD835", "naranja": "#FB8C00", "morado": "#8E24AA", "rosa": "#F48FB1", "gris": "#9E9E9E", "beige": "#F5F0E1", "difuminado": "difuminado", "borroso": "difuminado", "desenfocado": "difuminado", "transparente": ""}
_COLOR = "|".join(sorted(_COLORES, key=len, reverse=True))
_DESEO = re.compile(r"^(?:(?:quiero(?: que)?|quisiera|necesito|me gustaria|ocupo|ayudame a|me ayudas a|me puedes|puedes|podrias|hay que|por favor) )+")
_CLAVE = re.compile(r"transcri|desgrab|texto|audio|grab|peso|comprim|aliger|subtit|fondo|foto|imagen|captura|selfie|nota de voz|\bpng\b|\bjpe?g\b|webp|\bescrito\b|captions?|\bvideo\b.*\b(?:mp3|m4a|musica)\b|\b(?:sonido|musica) (?:de|del|al) .*video")


def _cual(resto: str, cosa: str) -> str | None:
    """Cuál archivo: "ultimo", "ultimo:3", "elegir", "nombre:clase 2". None = no se entiende."""
    x = re.sub(r"^(?:(?:a|de|en|para|con|sobre|al|del) )+", "", resto.strip())
    x = re.sub(r" (?:que (?:tengo|esta|estan)|de|en) (?:mi |la |el )?(?:pc|compu|computadora|descargas|carpeta de descargas|galeria)$", "", x)
    if not x or re.fullmatch(_ELIJO, x) or re.fullmatch(rf"(?:un|una|unos|unas|otro|otra|varios|varias|mis|algunas|algunos)? ?{cosa}", x):
        return "elegir"
    m = re.fullmatch(rf"(?:mis |las |los )?(?:ultim[oa]s (\d{{1,2}})|(\d{{1,2}}) (?:ultim[oa]s|mas recientes))(?: {cosa})?|(?:mis |las |los )?(?:ultim[oa]s) ({cosa})", x)
    if m and (m[1] or m[2]):
        return f"ultimo:{min(40, int(m[1] or m[2]))}"
    if re.fullmatch(rf"(?:(?:el|la|mi|lo|ese|esa|este|esta) )?(?:{_ULTIMO}(?: {cosa})?|{cosa} {_ULTIMO})(?: que (?:baje|descargue|tome|llego|me mandaron|me pasaron|guarde))?|(?:el|la) {cosa} que (?:acabo de|me acaban de) \w+|(?:el|la|este|esta|ese|esa|eso|esto|mi)(?: {cosa})?", x):
        return "ultimo"
    q = re.sub(rf"^(?:(?:el|la|los|las|mi|este|esta|un|una) )?(?:{cosa} |archivo )?(?:(?:que se llama|llamad[oa]|titulad[oa]|con el nombre|de la|del|de) )?", "", x)
    return f"nombre:{q}" if len(q) > 1 and len(q.split()) <= 12 else None


def orden(mensaje: str, texto: str, original):
    if len(texto) > 160 or not _CLAVE.search(texto):
        return None
    return _leer(texto) or (_leer(_DESEO.sub("", texto)) if _DESEO.search(texto) else None)


def _leer(t: str):
    if re.fullmatch(r"(?:cancela|deten|para|ya no hagas) (?:la |los |el )?(?:transcripcion|subtitulos|video con subtitulos)", t):
        return "cancelar_medios", {}
    if re.fullmatch(r"(?:como va|ya termino|ya quedo|cuanto (?:le )?falta)(?: a| con| de| para)? ?(?:la |los |el )?(?:transcripcion|subtitulos|video con subtitulos)", t):
        return "estado_medios", {}
    if re.fullmatch(r"(?:lee(?:me)?|dime|que dice) (?:la |mi )?(?:ultima )?transcripcion", t):
        return "leer_transcripcion", {}
    if re.fullmatch(r"copia(?:me)? (?:la |mi )?(?:ultima )?transcripcion", t):
        return "leer_transcripcion", {"copiar": True}
    if re.fullmatch(r"(?:abre(?:me)?|muestra(?:me)?|ver|ensename) (?:las |mis |la |mi |la ventana de )?(?:ultima )?(?:transcripcion(?:es)?|grabaciones|audio video y fotos|subtitulos)|mis transcripciones", t):
        return "abrir_medios", {}
    if re.fullmatch(rf"(?:graba(?:me)?|grabar|empieza a grabar|ponte a grabar|haz una grabacion)(?: (?:de )?(?:(?:el|la|un|una|esta|este|mi) )?(?:{_AUDIO}|{_DICHO}|voz|lo que digo|lo que digan))(?: .{{0,20}})?", t) and "pantalla" not in t:
        return "grabar_audio", {}
    if re.fullmatch(r"(?:termina|para|deten|finaliza|acaba) (?:de |la )?(?:grabar|grabacion|grabadora)|ya no grabes|deja de grabar", t):
        return "terminar_grabacion", {}
    # solo el sonido
    m = re.fullmatch(rf"(?:saca(?:le|me)?|sacar(?:le)?|extrae(?:le|me)?|extraer(?:le)?|quiero|dame) (?:solo |nomas )?(?:el |la )?(?:audio|sonido|musica) (?:de|del|al|a) (.*\b{_VIDEO}\b.*)", t) or re.fullmatch(rf"(?:convierte(?:me)?|pasa(?:me)?|convertir) (.*\b{_VIDEO}\b.*?) (?:a|en) (?:puro |solo )?(?:audio|mp3|m4a|musica)", t)
    if m:
        c = _cual(m[1], _VIDEO)
        return ("sacar_audio", {"cual": c}) if c else None
    # subtítulos
    s = r"(?:los |unos |sus )?(?:subtitulos?(?: automaticos)?|captions?)"
    m = re.fullmatch(rf"(?:pon(?:le|er|erle)?|agrega(?:le|r)?|haz(?:le|me)?|hacer(?:le)?|crea(?:le|r)?|genera(?:le|r)?|saca(?:le)?|quiero) {s}(?: (.+))?", t) or re.fullmatch(r"subtitula(?:r|me|lo)?(?: (.+))?", t)
    if m:
        c = _cual(re.sub(r" en espanol$", "", m[1] or ""), rf"(?:{_VIDEO}|pelicula)")
        if re.search(r"\b(?:serie|netflix|youtube|tele|disney)\b", t) or c is None:
            return None
        return "hacer_subtitulos", {"cual": c}
    # a texto
    q = rf"(?:{_AUDIO}|{_VIDEO})"
    m = re.fullmatch(rf"(?:transcribe(?:me|lo|la)?|transcribir(?:lo|la)?|desgraba(?:me|r)?)(?:{_FIN})?(?: (.+?))??(?:{_FIN})?", t) or re.fullmatch(r"(?:haz(?:me)?|saca(?:me)?|dame|genera) (?:la |una )?transcripcion(?: (?:de|del|a|al) (.+))?", t)
    resto = m[1] or "" if m else None
    if resto is None:
        m = (re.fullmatch(rf"(?:pasa(?:me|r)?|convierte(?:me)?|convertir|cambia(?:me)?|escribe(?:me)?) (.*?\b{q}\b.*?){_FIN}", t) or re.fullmatch(rf"(?:pasa(?:me|r)?|convierte(?:me)?) (?:a|en|por) (?:texto|escrito) (.*\b{q}\b.*)", t)
             or re.fullmatch(rf"(?:escribe(?:me)?|dime|anota) (?:todo )?lo que (?:dicen?|dijeron|dijo) (?:en )?(.*\b{q}\b.*)", t))
        if not m:
            return None if not (f := _foto(t)) else f
        resto = m[1]
    if re.search(r"\b(?:pdf|word|documento|foto|imagen|hoja|pagina|pantalla)\b", resto):
        return None
    if re.fullmatch(rf"(?:(?:la|una|mi|esta|el) )?{_DICHO}(?: de (?:hoy|ayer))?", resto):
        resto = ""
    c = _cual(resto, q)
    return None if c is None else ("transcribir_audio", {"cual": c, **({"video": True} if re.search(rf"\b{_VIDEO}\b", resto) else {})})


def _foto(t: str):
    if re.search(r" (?:a la mitad|al doble)\b|\d ?(?:%|por ?ciento|por \d)", t):  # eso es su tamaño, no su peso
        return None
    if re.search(rf"\b(?:fondo de (?:pantalla|escritorio|bloqueo)|pdf|documento|word|presentacion|diapositivas?|{_VIDEO}|cancion|musica|a texto)\b", t):
        return None

    def de(que: str, resto: str, **d):
        c = _cual(resto, _FOTO)
        if c is None or c.startswith("nombre:") and not re.search(rf"\b{_FOTO}\b", resto):  # «quita el fondo a Juan» no es un archivo
            return None
        return "arreglar_foto", {"que": que, "cual": c, **d}

    if m := re.fullmatch(r"(?:quita|quitale|quitales|quitar|quitarle|borra|borrale|elimina|eliminale|saca|sacale|recorta|recortale) (?:el |todo el )?fondo(?: (.+))?", t):
        return de("fondo", m[1] or "")
    if m := re.fullmatch(r"(?:deja|dejame|pon|haz|dame|pasa) (.*?) ?(?:sin(?: el)? fondo|con (?:el )?fondo transparente)", t):
        return de("fondo", m[1])
    if m := re.fullmatch(r"(?:difumina|difuminale|desenfoca|desenfocale) (?:el )?fondo(?: (.+))?", t):
        return de("fondo", m[1] or "", color="difuminado")
    if m := re.fullmatch(rf"(?:pon|ponle|cambia|cambiale|dejale|agregale) (?:el |un )?fondo (?:(?:a|de|en|por)(?: uno?)?(?: color)? )?({_COLOR})(?: (.+))?", t):
        return de("fondo", m[2] or "", color=_COLORES[m[1]])
    f = r"(?:formato )?(png|jpg|jpeg|webp)"
    if m := re.fullmatch(rf"(?:convierte(?:me)?|convertir|pasa(?:me)?|cambia(?:me)?|guarda(?:me)?|exporta) (.+?) (?:a|en|como) {f}", t):
        return de("formato", m[1], formato={"png": "PNG", "webp": "WEBP"}.get(m[2], "JPG"))
    tope = re.search(r" (?:(?:que|para que) (?:pesen?|queden?) |a |en |hasta |con )?(?:menos de |menor(?:es)? a |maximo )?(\d+(?:[.,]\d+)?|un|medio) ?(kb|kilos|mb|megas?)$", t)
    if tope:
        n = {"un": 1.0, "medio": 0.5}.get(tope[1]) or float(tope[1].replace(",", "."))
        t = t[:tope.start()]
    m = re.fullmatch(r"(?:baja(?:le|les|r|rle)?|reduce(?:le|les)?|reducir(?:le)?|disminuye(?:le)?|quita(?:le|les)?|aligera(?:le)?) (?:el |de |un poco (?:de |el )?)?(?:peso|tamano|kilos|megas)(?: (.+))?", t) or re.fullmatch(rf"(?:comprime(?:me)?|comprimir|optimiza|aligera|achica) (.*\b{_FOTO}\b.*)", t) \
        or (re.fullmatch(rf"(?:deja(?:me)?|pon) (.*\b{_FOTO}\b.*)", t) if tope else None)
    return de("peso", m[1] or "", **({"tope": int(n * (1_000_000 if tope[2].startswith("m") else 1000))} if tope else {})) if m else None


# ------------------------------------------------------------ hacer
def _busca(cual: str, tipos) -> list[str] | None:
    """Rutas de lo que se pidió. [] = no se encontró; None = lo elige la persona."""
    from escritorio.medios import recientes
    modo, _, dato = cual.partition(":")
    if modo == "elegir":
        return None
    l = recientes(tipos)
    if modo == "ultimo":
        return [c.ruta for c in l[:int(dato or 1)]]
    from nucleo.dia import plano
    limpio = lambda t: re.sub(r"[_\W]+", " ", plano(t)).strip()
    q = limpio(dato)
    bien = [c.ruta for c in l if f" {q} " in f" {limpio(os.path.splitext(c.nombre)[0])} "] or [c.ruta for c in l if all(p in limpio(c.nombre) for p in q.split())]
    return bien[:1]


def _dice(rutas: list[str]) -> str:
    from nucleo import dia
    f = datetime.fromtimestamp(os.path.getmtime(rutas[0]))
    return f"«{os.path.splitext(os.path.basename(rutas[0]))[0]}», de {dia.decir_dia(f.date())}" if len(rutas) == 1 else f"tus últimas {len(rutas)}"


def _pagina(**d) -> None:
    from conectores import ventanas
    ventanas._pagina("medios", **d)


@R.herramienta("medios", "Pasa a texto un audio o video de la PC, sin internet. cual = «ultimo», «elegir» o «nombre:palabras del archivo»; video = True si es un video", alias=("transcribir", "audio_a_texto"), palabras=("transcribe", "transcripcion", "audio"))
def transcribir_audio(cual: str = "elegir", video: bool = False) -> str:
    from escritorio.medios import AUDIO, VIDEO
    l = _busca(cual, VIDEO if video else AUDIO)
    if not l:
        _pagina(elige="video" if video else "audio")
        return "Elige el archivo y empiezo." if l is None else "No encontré ese archivo. Elígelo tú."
    _pagina(rutas=l[:1])
    return f"Voy con {_dice(l[:1])}. Te aviso al terminar."


@R.herramienta("medios", "Hace los subtítulos de un video de la PC para corregirlos y ponerlos en el video. cual = «ultimo», «elegir» o «nombre:palabras»", alias=("subtitular", "subtitulos"), palabras=("subtitulos", "subtitula"))
def hacer_subtitulos(cual: str = "elegir") -> str:
    from escritorio.medios import VIDEO
    l = _busca(cual, VIDEO)
    if not l:
        _pagina(elige="video", sub=True)
        return "Elige el video y empiezo." if l is None else "No encontré ese video. Elígelo tú."
    _pagina(rutas=l[:1], sub=True)
    return f"Voy con {_dice(l[:1])}. Te aviso al terminar."


@R.herramienta("medios", "Saca solo el audio de un video de la PC y lo guarda en M4A. cual = «ultimo», «elegir» o «nombre:palabras»", alias=("audio_de_video", "video_a_audio"), palabras=("audio", "video"))
def sacar_audio(cual: str = "elegir") -> str:
    from escritorio.medios import VIDEO
    l = _busca(cual, VIDEO)
    if not l:
        _pagina(elige="video", saca=True)
        return "Elige el video y empiezo." if l is None else "No encontré ese video. Elígelo tú."
    _pagina(rutas=l[:1], saca=True)
    return f"Voy con {_dice(l[:1])}. Lo guardo en M4A."


@R.herramienta("medios", "Arregla fotos en una copia. que = fondo (color «» transparente, «difuminado» o #RRGGBB), peso (tope en bytes) o formato (JPG, PNG, WEBP). cual = «ultimo», «ultimo:3», «elegir» o «nombre:palabras»",
               alias=("quitar_fondo", "bajar_peso_foto", "convertir_foto"), palabras=("fondo", "foto", "peso", "formato"))
def arreglar_foto(que: str = "fondo", cual: str = "elegir", color: str = "", tope: int = 0, formato: str = "") -> str:
    from escritorio.medios import FOTO
    if formato:
        que = "formato"
    foto = {"que": que, "fondo": color, "tope": int(tope or 0), "formato": formato or "JPG"}
    l = _busca(cual, FOTO)
    if not l:
        _pagina(elige="foto", foto=foto)
        return "Elige la foto y empiezo." if l is None else "No encontré esa foto. Elígela tú."
    _pagina(rutas=l, foto=foto)
    return f"Voy con {_dice(l)}. Tu original no se toca."


@R.herramienta("medios", "Abre la ventana de audio, video y fotos", alias=("transcripciones",), palabras=("transcripciones",))
def abrir_medios() -> str:
    _pagina()
    return "Aquí están."


@R.herramienta("medios", "Graba el micrófono para pasarlo a texto", alias=("grabar", "grabadora"), palabras=("graba",))
def grabar_audio() -> str:
    _pagina(graba=True)
    return "Va, a grabar. Avísale a la gente."


def _al_escritorio(que: str, **d) -> dict | None:
    from escritorio.__main__ import pedir_al_abierto
    return pedir_al_abierto(que, d)


@R.herramienta("medios", "Termina la grabación y la pasa a texto", alias=("parar_grabacion",), palabras=("grabacion",))
def terminar_grabacion() -> str:
    r = _al_escritorio("m:para")
    if not r or not r.get("id"):
        return "No estoy grabando nada."
    return "Listo, dejé de grabar. Ahora lo paso a texto."


@R.herramienta("medios", "Cancela la transcripción o el video en curso", alias=(), palabras=("cancela",))
def cancelar_medios() -> str:
    r = _al_escritorio("m:inicio")
    if not r or not r.get("trabajo"):
        return "No estoy haciendo nada de eso."
    _al_escritorio("m:cancela")
    return "Cancelado."


@R.herramienta("medios", "Dice cómo va la transcripción o el video", alias=(), palabras=("transcripcion",))
def estado_medios() -> str:
    from escritorio.medios import Proyecto
    r = _al_escritorio("m:inicio")
    if r and (t := r.get("trabajo")):
        return f"Va al {t['avance']} por ciento. {t['falta']}".strip()
    l = Proyecto.todos()
    return f"Ya terminé «{l[0].d['titulo']}»." if l and l[0].d["listo"] else "No estoy haciendo nada de eso."


@R.herramienta("medios", "Lee en voz alta o copia la última transcripción", alias=("ultima_transcripcion",), palabras=("transcripcion",))
def leer_transcripcion(copiar: bool = False) -> str:
    from escritorio.medios import Proyecto
    p = next((p for p in Proyecto.todos() if p.d["listo"] and p.texto()), None)
    if not p:
        return "Todavía no tienes transcripciones."
    if copiar:
        from nucleo import mirada
        return "Copié la transcripción." if mirada.copiar(p.texto()) else "No pude copiarla."
    return p.texto()
