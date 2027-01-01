"""Archivos con palabras: «une mis últimos 3 PDF», «pasa el último Word a PDF», «¿cuántas páginas tiene mi PDF?», «busca en mis archivos contrato de renta».

Las copias las hace la ventana Archivos, que enseña qué tomó y qué salió. Lo que solo es una pregunta se contesta aquí mismo, sin abrir nada."""

from __future__ import annotations

import os
import re
import time
import unicodedata
from datetime import datetime

from conectores.registro import REGISTRO

R = REGISTRO
R.conector("taller", "Archivos", "Une, divide, convierte, compara, comprime, protege, renombra y busca dentro de PDF, Word, Excel, PowerPoint, fotos y más. Siempre en una copia y sin internet.")

EXT = {"pdf": "pdf", "word": "docx docm dotx doc rtf odt", "excel": "xlsx xlsm xls ods csv tsv", "csv": "csv tsv", "ppt": "pptx ppsx pptm ppt odp", "foto": "png jpg jpeg webp gif bmp avif jfif", "json": "json", "texto": "txt md markdown html htm log srt",
       "zip": "zip", "audio": "mp3 m4a wav ogg opus aac flac wma amr", "video": "mp4 mov mkv webm avi wmv m4v 3gp"}
EXT["documento"] = " ".join(EXT[t] for t in ("pdf", "word", "ppt", "texto"))
EXT["archivo"] = " ".join(EXT[t] for t in EXT)
_TIPO = [("excel", r"hojas? de calculo|(?:archivos?|libros?|documentos?|tablas?|hojas?)(?: de)? excel|tablas?|excels?"), ("csv", r"(?:archivos? )?csvs?"), ("word", r"(?:archivos?|documentos?)(?: de)? word|words?"),
         ("ppt", r"(?:archivos?|presentacion(?:es)?)(?: de)? power ?points?|presentacion(?:es)?|power ?points?|diapositivas"), ("pdf", r"(?:archivos?|documentos?)(?: en)? pdfs?|pdfs?"), ("zip", r"(?:archivos? |carpetas? )?(?:zips?|comprimid[oa]s?)"), ("json", r"(?:archivos? )?jsons?"),
         ("foto", r"fotos?|imagen(?:es)?|fotografias?|capturas?(?: de pantalla)?|selfies?"), ("video", r"(?:archivos? de )?videos?|videitos?"), ("audio", r"(?:archivos? de )?audios?|notas? de voz|grabacion(?:es)?"), ("texto", r"(?:archivos?|documentos?) de texto|markdowns?"), ("documento", r"documentos?"), ("archivo", r"archivos?")]
_TIPOS = "|".join(p for _, p in _TIPO)
_N = {"un par de": 2, "dos": 2, "tres": 3, "cuatro": 4, "cinco": 5, "seis": 6, "siete": 7, "ocho": 8, "nueve": 9, "diez": 10, "doce": 12, "quince": 15, "veinte": 20}
_NUM = r"\d{1,3}|" + "|".join(_N)
_ULT = r"(?:ultim[oa]s?|mas recientes?|mas nuev[oa]s?|recientes)"
_DET = r"(?:(?:tod[oa]s )?(?:el|la|los|las|mi|mis|este|esta|estos|estas|ese|esa|esos|esas|un|una|unos|unas|varios|varias|algunos|algunas|otro|otra|tod[oa]s))"
_LUGAR = r"(?: (?:que (?:baje|descargue|hice|tome|guarde|tengo|me (?:mandaron|pasaron|llego))|que esta(?:n)?|de|en) ?(?:(?:mis?|la|las|el|los) )?(?:carpeta de )?(?:descargas|escritorio|documentos|compu|pc|computadora|galeria)?)?"
_PAG = r"(?:(?:las? |los? )?(?:paginas?|hojas?) )"
_CLAVE = re.compile(r"\b(?:pdfs?|words?|excels?|csvs?|jsons?|power ?points?|archivos?|documentos?|presentacion(?:es)?|diapositivas|tablas?|hojas?|paginas?|zips?|descomprim\w+|collage|fotos?|imagen(?:es)?|videos?|audios?|contrasena|marca de agua|hiciste|hacer|contenido|renombra\w*|guardaste|quedo|nombres?)\b")
_DESEO = re.compile(r"^(?:(?:oye|hey|por favor|porfa|ahora|a ver|y|bark|quiero(?: que)?|quisiera|necesito(?: que)?|me gustaria|ocupo|ayudame a|me ayudas a|me puedes|puedes|podrias|hay que|hazme el favor de|favor de),? )+")
#: «quiero que me unas…» se entiende igual que «une…».
_PIDE = {"unas": "une", "juntes": "junta", "combines": "combina", "dividas": "divide", "separes": "separa", "partas": "parte", "conviertas": "convierte", "pases": "pasa", "transformes": "transforma", "comprimas": "comprime", "descomprimas": "descomprime", "saques": "saca", "extraigas": "extrae",
         "quites": "quita", "borres": "borra", "pongas": "pon", "agregues": "agrega", "busques": "busca", "encuentres": "encuentra", "leas": "lee", "abras": "abre", "gires": "gira", "rotes": "rota", "voltees": "voltea", "compares": "compara", "cambies": "cambia", "renombres": "renombra", "copies": "copia",
         "numeres": "numera", "protejas": "protege", "ordenes": "ordena", "recortes": "recorta", "resumas": "resume", "traduzcas": "traduce", "corrijas": "corrige", "revises": "revisa", "presentes": "presenta", "hagas": "haz", "digas": "dime", "cuentes": "cuenta", "metas": "mete", "bajes": "baja"}
_SUBJUNTIVO = re.compile(rf"^(?:(?:me|le|les) )?({'|'.join(_PIDE)})\b")
_CORTESIA = re.compile(r",? (?:por favor|porfa|porfis|gracias|bark)$")


def _plano(t: str) -> str:
    return "".join(c for c in unicodedata.normalize("NFD", t.lower()) if unicodedata.category(c) != "Mn")


def que_archivo(x: str) -> tuple[str, str] | None:
    """De «mis últimos tres PDF de hoy» a ("pdf", "ultimo:3"). cual: ultimo, ultimo:N, hoy, ayer, hecho, elegir o nombre:palabras. None = no habla de un archivo."""
    x = re.sub(r"^(?:(?:a|al|de|del|en|con|para|sobre) )+", "", x.strip())
    if re.fullmatch(r"(?:(?:lo|el|la|los|las)(?: \w+)? (?:ultim[oa]s? )?que (?:acabas de (?:hacer|guardar|crear)|hiciste|guardaste|creaste)|(?:lo|el) ultimo que (?:hiciste|guardaste))", x):
        return "archivo", "hecho"
    if x in ("", "eso", "esto", "ese", "este", "lo", "la"):
        return "", "esto"
    m = re.fullmatch(rf"(?:{_DET} )?(?P<u>{_ULT} )?(?P<n>(?:{_NUM}) )?(?P<u2>{_ULT} )?(?P<t>{_TIPOS})(?P<u3> {_ULT})?(?P<d> de (?:hoy|ayer)| que (?:hice|baje|descargue|tome|guarde|me (?:mandaron|pasaron)) (?:hoy|ayer))?{_LUGAR}", x)
    if m:
        t = m["t"]
        tipo = next(k for k, p in _TIPO if re.fullmatch(p, t))
        n = (m["n"] or "").strip()
        varios = bool(re.search(r"s$", t) and t != "diapositivas") or bool(re.match(r"(?:tod[oa]s )?(?:los|las|mis|estos|estas|esos|esas)\b", x))
        if m["d"]:
            return tipo, m["d"].split()[-1]
        if n:
            return tipo, f"ultimo:{max(1, min(200, _N.get(n) or int(n)))}"
        if m["u"] or m["u2"] or m["u3"]:
            return tipo, "ultimo:0" if varios else "ultimo"
        return tipo, "elegir" if varios or re.match(r"(?:un|una|otro|otra|unos|unas|varios|varias)\b", x) else "ultimo"
    m = re.fullmatch(rf"(?:{_DET} )?(?P<t>{_TIPOS})(?: (?:llamad[oa]|que se llama|titulad[oa]|con (?:el )?nombre(?: de)?|de la|de los|de las|del|de))? (?P<q>.+)", x)
    if m and len(m["q"].split()) <= 10:
        return next(k for k, p in _TIPO if re.fullmatch(p, m["t"])), "nombre:" + m["q"]
    return None


def _segundos(t: str) -> str | None:
    """«1:30», «90 segundos», «minuto 2», «un minuto y medio» → m:ss."""
    t = re.sub(r"^(?:el |la |los )?(?:segundo |minuto )?", lambda m: "m " if "minuto" in m[0] else "", t.strip())
    if m := re.fullmatch(r"(?:m )?(\d{1,2}):(\d{2})(?::(\d{2}))?", t):
        return t.removeprefix("m ")
    t = re.sub(r"\b(?:un|uno)\b", "1", t)
    if m := re.fullmatch(r"(?:m (\d+)|(\d+) ?(?:min|minutos?))(?: y medio| con (?:\d+)(?: segundos)?| (?:y )?(\d+)(?: segundos)?)?", t):
        s = 30 if "medio" in t else int((re.search(r"(?:con|y|minutos?) (\d+)(?: segundos)?$", t) or [0, 0])[1])
        return f"{int(m[1] or m[2])}:{s:02d}"
    if m := re.fullmatch(r"(\d+)(?: ?(?:s|seg|segundos?))?", t):
        return f"{int(m[1]) // 60}:{int(m[1]) % 60:02d}"
    return "0:00" if t in ("el principio", "principio", "el inicio", "inicio", "0") else None


def orden(mensaje: str, texto: str, original):
    o = mensaje.strip(" .,;!?¿¡\n\t")
    t = _plano(o)
    if len(t) > 220 or not _CLAVE.search(t):
        return None
    if len(o) != len(t):
        o = t
    for _ in range(2):  # como lo dijo, y otra vez sin el «quiero que me…»
        if m := _CORTESIA.search(t):
            t, o = t[:m.start()], o[:m.start()]
        if r := _leer(t, lambda m, g: o[m.start(g):m.end(g)].strip(" .,;:«»“”\"'")):
            return r
        if not (m := _DESEO.match(t)):
            return None
        t, o = t[m.end():], o[m.end():]
        if m := _SUBJUNTIVO.match(t):
            t, o = _PIDE[m[1]] + t[m.end():], _PIDE[m[1]] + o[m.end():]
    return None


def _leer(t: str, dijo):
    def obra(que: str, x: str | None, solo: str = "", **op):
        """La orden si x es un archivo de los que sirven. solo: tipos que acepta; vacío = cualquiera."""
        q = que_archivo(x or "")
        if not q:
            return None
        tipo, cual = q
        acepta = solo.split()
        if cual == "esto" or tipo == "archivo":
            tipo = tipo or ("archivo" if not acepta else acepta[0])
            if acepta and tipo == "archivo":
                tipo = acepta[0] if len(acepta) == 1 else "+".join(acepta)
        elif acepta and tipo not in acepta:
            if tipo != "documento":
                return None
            tipo = "+".join(a for a in acepta if a in ("pdf", "word", "ppt", "texto")) or acepta[0]
        return "trabajar_archivos", {"que": que, "cual": cual, "tipo": tipo, **({"opciones": op} if op else {})}

    def pregunta(que: str, x: str, solo: str = ""):
        r = obra(que, x, solo)
        return r and ("datos_de_archivo", {"que": que, "cual": r[1]["cual"], "tipo": r[1]["tipo"]})

    f = lambda p: re.fullmatch(p, t)
    TXT = "pdf word excel csv ppt json texto"
    # ---- la ventana
    if f(r"(?:abre(?:me)?|muestra(?:me)?|ve a|ir a|ensename|quiero ver) (?:la ventana de |la pagina de |tu |tus |el |las )?(?:archivos|taller(?: de archivos)?|herramientas (?:de|para) archivos|opciones (?:de|para) archivos)|(?:herramientas|opciones|taller) (?:de|para) (?:los |mis )?archivos"):
        return "trabajar_archivos", {"que": "", "cual": "esto", "tipo": ""}
    # ---- preguntas que se contestan hablando
    if m := f(r"cuant[oa]s (?:paginas|hojas) (?:tiene|trae|son|hay en|mide) (.+)"):
        return pregunta("paginas", m[1], "pdf word ppt")
    if m := f(r"(?:cuant[oa]s (?:palabras|letras|caracteres) (?:tiene|trae|hay en|lleva|van en)|cuenta(?:me)? (?:las )?(?:palabras|letras)(?: que tiene)?(?: de| del| en)?|cuanto (?:me )?tard[oa](?: en leer| leyendo)) (.+)"):
        return pregunta("palabras", m[1], TXT)
    if m := f(r"(?:cuanto pesa(?:n)?|que tan pesad[oa] es|de que tamano es|cuantos megas (?:pesa|tiene)) (.+)"):
        return pregunta("peso", m[1])
    if m := f(r"(?:de cuando es|cuando (?:hice|guarde|baje|descargue|cambie)|que fecha tiene) (.+)"):
        return pregunta("fecha", m[1])
    if m := f(r"(?:donde (?:esta|quedo|guarde|guardaste|se guardo|lo guardaste)|en que carpeta (?:esta|quedo)|ensename donde (?:esta|quedo)|abre la carpeta (?:de|del|donde esta)) ?(.*)"):
        return pregunta("carpeta", m[1]) if m[1] else ("datos_de_archivo", {"que": "carpeta", "cual": "hecho", "tipo": "archivo"}) if f(r".*(?:guarda|quedo).*") else None
    if m := f(rf"(?:cuales (?:son|fueron)|dime|lista(?:me)?|que) (?:son )?(?:(?:mis|los|las) )?(?:{_ULT} )?(?P<t>{_TIPOS})(?: {_ULT})?(?: (?:tengo|hay|baje|descargue|hice|guarde|son))?(?P<d> (?:de )?(?:hoy|ayer|esta semana))?"):
        if m["d"] or re.search(_ULT, t):
            return "ultimos_archivos", {"tipo": next(k for k, p in _TIPO if re.fullmatch(p, m["t"])), "cuando": (m["d"] or "").replace(" de ", " ").strip()}
    if m := f(r"(?:copia(?:me)?|copiar) (.+?)(?: (?:para|y) (?:pegarlo|mandarlo|enviarlo|pegarla|mandarla|whatsapp|el correo)(?: .*)?)?"):
        q = que_archivo(m[1])
        if q and (q[1] in ("ultimo", "hecho") or q[1].startswith("nombre:") and " " not in q[0] and re.search(rf"\b(?:{_TIPOS})\b", m[1]) and not re.match(r"(?:el )?texto", m[1])):
            return "datos_de_archivo", {"que": "copiar", "cual": q[1], "tipo": q[0]}
    if m := f(r"(?:abre(?:me)?|muestra(?:me)?|ensename|quiero ver|ponme) (.+)"):
        q = que_archivo(m[1])
        if q and q[1] in ("ultimo", "hecho") and re.search(rf"\b{_ULT}\b|hiciste|hacer|guardaste|creaste|guardar|crear", m[1]):
            return "datos_de_archivo", {"que": "abrir", "cual": q[1], "tipo": q[0]}
    if f(r"(?:deshaz|regresa|devuelve|quita) (?:los )?nombres(?: (?:de antes|anteriores|nuevos))?(?: (?:a|de) (?:los |mis )?(?:archivos|fotos))?|regresales (?:el|su) nombre(?: de antes)?"):
        return "deshacer_nombres", {}
    # ---- buscar por lo que dicen
    for p in (r"(?:busca(?:me)?|encuentra(?:me)?|buscar) (?:en|dentro de|adentro de) (?:todos )?(?:mis|los) (?:archivos|documentos|pdfs?|words?)(?: (?:lo de|donde (?:diga|dice|hable de)|el que (?:diga|dice|habla de)|que (?:digan|hablen de)|algo (?:de|sobre)|la palabra|la frase|las palabras))? (?P<q>.+)",
              r"(?:busca(?:me)?|encuentra(?:me)?) (?:la palabra |la frase |donde dice |lo de )?(?P<q>.+?) (?:dentro de|adentro de|en el contenido de|en) (?:todos )?mis (?:archivos|documentos)",
              r"(?:busca(?:me)?|encuentra(?:me)?) (?:el |un |los )?(?:archivo|documento|pdf|word)s? (?:que (?:diga|dice|digan|hable|habla|hablen|mencione|menciona|contenga|trae|traiga)(?: de| sobre)?|donde (?:dice|diga|sale|salga|viene|venga)) (?P<q>.+)",
              r"(?:en )?(?:que|cual) (?:archivo|documento|pdf|word)s? (?:dice|dicen|habla|hablan|menciona|mencionan|trae|sale|viene|esta)(?: de| sobre)? (?P<q>.+)"):
        if (m := f(p)) and len(m["q"]) > 1:
            return "buscar_dentro", {"texto": dijo(m, "q")}
    # ---- juntar y separar
    if m := f(r"(?:haz(?:me)?|arma(?:me)?|crea|quiero) un collage (?:con |de )?(.+)|(?:une|junta|pon)(?:me)? (.+) en un collage"):
        return obra("collage", m[1] or m[2], "foto")
    if m := f(r"(?:une|junta|juntame|uneme|combina|fusiona|unir|juntar|combinar|pega)(?: en (?:un )?(?:solo )?(?P<a>pdf|word|archivo|excel))? (?P<x>.+?)(?: (?:en|a|como) (?:un[oa]?(?: sol[oa])?|(?:un[oa]? )?(?:sol[oa] )?(?P<b>pdf|word|archivo|excel|tabla|documento)))?"):
        q, en = que_archivo(m["x"]), m["a"] or m["b"]
        if q and q[1] not in ("esto", "ultimo") and not q[1].startswith("nombre:"):
            que = "unirtablas" if q[0] in ("excel", "csv") and en != "pdf" else "unirword" if (q[0] == "word" and en != "pdf") or en == "word" else "unir"
            return obra(que, m["x"], {"unir": "pdf word excel csv ppt foto texto documento", "unirword": "word", "unirtablas": "excel csv"}[que])
    if m := f(rf"(?:divide(?:me)?|separa(?:me)?|parte(?:me)?|dividir|separar|corta) (?P<x>.+?)(?: (?:en (?P<en>{_NUM}) (?:partes|archivos|pedazos)|cada (?P<c>{_NUM}) (?:paginas|hojas)|(?:por|en|cada) (?:paginas?|hojas?)(?: sueltas| por separado)?|(?:por|segun|con) (?:la )?(?:columna )?(?P<col>.+)))?"):
        q = que_archivo(m["x"])
        if q and q[0] in ("excel", "csv"):
            return obra("partirtabla", m["x"], "excel csv", **({"col": dijo(m, "col")} if m["col"] else {}))
        if q and q[0] in ("pdf", "archivo", "documento") and q[1] != "esto" and not m["col"]:
            n = lambda g: _N.get(m[g]) or int(m[g])
            return obra("dividir", m["x"], "pdf", **({"en": n("en")} if m["en"] else {"cada": n("c")} if m["c"] else {"cada": 1} if re.search(r"(?:por|en|cada) (?:paginas?|hojas?)", t) else {}))
    if m := f(r"(?:descomprime(?:me)?|descomprimir|extrae|desempaca|abre) (.*\b(?:zips?|comprimid[oa]s?)\b.*)|descomprime(?:me)?()"):
        return obra("unzip", m[1] or "", "zip")
    if m := f(r"(?:comprime(?:me)?|mete(?:me)?|empaca(?:me)?|pon(?:me)?|guarda(?:me)?|junta(?:me)?|comprimir) (.+?) (?:en|a|como) (?:un )?(?:archivo )?zip|(?:haz(?:me)?|crea(?:me)?|arma(?:me)?) un zip (?:con|de) (.+)"):
        return obra("zip", m[1] or m[2])
    # ---- páginas de un PDF
    if m := f(rf"(?:saca(?:me)?|extrae(?:me)?|dame|separa(?:me)?|quiero) (?:solo )?{_PAG}(?P<p>.+?) (?P<x>(?:de|del) .+)"):
        return obra("sacarpag", m["x"], "pdf", pag=_paginas(m["p"]))
    if m := f(r"(?:saca(?:me)?|extrae(?:me)?|dame) (?:la )?(?P<p>primera|ultima) (?:pagina|hoja) (?P<x>(?:de|del) .+)"):
        return obra("sacarpag", m["x"], "pdf", pag=_paginas(m["p"]))
    if m := f(rf"(?:quita(?:le|me)?|borra(?:le|me)?|elimina(?:le)?) (?:{_PAG}(?P<p>.+?)|(?:la )?(?P<p2>primera|ultima) (?:pagina|hoja)) (?P<x>(?:a|al|de|del) .+)"):
        return obra("borrarpag", m["x"], "pdf", pag=_paginas(m["p"] or m["p2"]))
    giro = r"(?: (?:a|hacia|para) (?:la )?(?P<g>derecha|izquierda)| (?P<c>de cabeza|180 grados|al reves)| 90 grados)?"
    if m := f(rf"(?:gira(?:me)?|rota|voltea(?:me)?|endereza|girar|rotar|voltear)(?: {_PAG}(?P<p>[\d, yal\-]+?|ultima))? (?P<x>.+?){giro}"):
        g = "270" if m["g"] == "izquierda" else "180" if m["c"] else "90"
        q = que_archivo(m["x"])
        if q and q[1] != "esto":
            return obra("girarfoto", m["x"], "foto", g=g) if q[0] == "foto" else obra("girarpag", m["x"], "pdf", g=g, **({"pag": _paginas(m["p"])} if m["p"] else {}))
    if m := f(r"(?:numera(?:le|r)?|pon(?:le)? numeros? (?:de pagina )?|enumera)(?: ?(?:las )?(?:paginas|hojas))? ?(.+)"):
        return obra("numerar", m[1], "pdf")
    if m := f(r"(?:invierte|voltea|pon al reves) (?:el orden (?:de las (?:paginas|hojas) )?)(.+)"):
        return obra("ordenar", m[1], "pdf")
    if m := f(r"(?:pon(?:le|les|er|erle)?|agrega(?:le|les)?) (?:la |una |el |un )?(?:marca de agua|texto|letrero)(?: (?:que diga|de|con)? ?(?P<w>.+?))?? (?P<x>(?:a|al|en|sobre) .+)"):
        q = que_archivo(m["x"])
        if q:
            w = {"texto": dijo(m, "w")} if m["w"] else {}
            return obra("letrero", m["x"], "foto", **w) if q[0] == "foto" else obra("marca", m["x"], "pdf", **w)
    # ---- peso y protección
    if m := f(r"(?:quita(?:le|les|r)?|borra(?:le)?|saca(?:le)?) (?:la )?(?:contrasena|clave|proteccion|candado)(?: (.+))?|(?:desprotege|desbloquea) (.+)"):
        return obra("sinclave", m[1] or m[2] or "", "pdf")
    if m := f(r"(?:pon(?:le|les|er|erle)?|agrega(?:le)?) (?:una |la )?(?:contrasena|clave|candado)(?: (.+))?|(?:protege(?:me)?|proteger|cifra|bloquea) (.+?)(?: con (?:una )?(?:contrasena|clave))?"):
        return obra("clave", m[1] or m[2] or "", "pdf")
    if m := f(r"(?:quita(?:le|les)?|borra(?:le|les)?|elimina) (?:mis datos|mi nombre|el autor|los metadatos|la ubicacion|los datos ocultos|los datos personales)(?: (.+))?"):
        return obra("sindatos", m[1] or "", "word excel ppt pdf foto")
    if m := f(r"(?:comprime(?:me|le)?|comprimir|aligera(?:me)?|(?:baja(?:le)?|reduce(?:le)?|reducir|disminuye)(?: el)? (?:peso|tamano|los megas)) (.+?)(?P<n> (?:al maximo|mucho|lo mas que puedas|un poco|tantito))?"):
        q = que_archivo(m[1])
        if q and q[0] in ("pdf", "documento") and q[1] != "esto":
            return obra("comprimir", m[1], "pdf", **({"nivel": "suave" if "poco" in m["n"] or "tant" in m["n"] else "fuerte"} if m["n"] else {}))
        if q and q[0] != "foto" and q[1] != "esto" and t.startswith("comprim"):
            return obra("zip", m[1])
    # ---- convertir
    sale = r"(?P<f>pdfs?|words?|docx|documento de word|excel|xlsx|csv|json|pagina web|html|imagen(?:es)?|fotos?|jpg|jpeg|png|texto|powerpoint)"
    v = r"(?:convierte(?:me|lo)?|convertir|pasa(?:me|r)?|transforma(?:me)?|exporta(?:me)?|haz(?:me)?|cambia(?:me)?|guarda(?:me)?|vuelve(?:me)?|volver)"
    m = f(rf"{v} (?P<x>.+?) (?:a|en|como)(?: un[oa]?| formato)? {sale}") or f(rf"{v} (?:a|en)(?: un[oa]?| formato)? {sale} (?P<x>.+)")
    if m:
        s = re.sub(r"^(?:docx|documento de word)$", "word", m["f"]).replace("xlsx", "excel").replace("pagina web", "html")
        q = que_archivo(m["x"])
        if q and q[1] != "esto":
            if s.startswith("pdf"):
                return obra("apdf", m["x"], "word excel csv ppt foto texto json documento")
            if s.startswith("word"):
                return obra("aword", m["x"], "pdf texto foto json")
            if s in ("excel", "csv", "json", "html"):
                return obra({"excel": "aexcel", "csv": "acsv", "json": "ajson", "html": "ahtml"}[s], m["x"], {"excel": "csv json", "csv": "excel", "json": "excel csv", "html": "texto"}[s])
            if s == "texto":
                return obra("texto", m["x"], "pdf word excel csv ppt foto")
            if re.match(r"imagen|foto|jpe?g|png", s) and q[0] != "foto":
                return obra("aimagen", m["x"], "pdf word ppt excel", **({"ext": "png"} if s == "png" else {}))
    # ---- sacar
    if m := f(r"(?:saca(?:me|le)?|extrae(?:me|le)?|copia(?:me)?|dame|quiero) (?:todo )?(?:el |las )?(?:texto|letras) (.+)"):
        return obra("texto", m[1], "pdf word excel csv ppt foto")
    if m := f(r"(?:saca(?:me|le)?|extrae(?:me|le)?|dame|quiero) (?:todas )?(?:las )?(?:imagenes|fotos)(?: que (?:trae|tiene|vienen en))? (.+)"):
        return obra("imagenes", m[1], "pdf word ppt excel")
    if m := f(r"(?:compara(?:me)?|comparar|(?:que )?(?:diferencias?|cambios?) (?:hay )?entre|que cambio entre|en que se diferencian|dime (?:las diferencias|que cambio) entre) (.+)"):
        if p := re.fullmatch(rf"(?P<a>.+?) (?:con|y|contra) (?P<b>(?:(?:el|la|mi) )?(?:{_TIPOS}) .+)", m[1]):
            a, b = que_archivo(p["a"]), que_archivo(p["b"])
            if a and b and a[1].startswith("nombre:") and b[1].startswith("nombre:"):
                return "trabajar_archivos", {"que": "comparar", "cual": a[1] + "|" + b[1][7:], "tipo": a[0]}
        r = obra("comparar", m[1], TXT)
        if r and r[1]["cual"] in ("ultimo", "ultimo:0"):
            r[1]["cual"] = "ultimo:2"
        return r
    # ---- tablas
    if m := f(r"(?:quita(?:le|me)?|borra(?:le)?|elimina(?:le)?) (?:las? |los |todas las )?(?:filas? |renglones |registros )?(?:repetid[oa]s|duplicad[oa]s|filas dobles) (.+)"):
        return obra("repetidas", m[1], "excel csv")
    if m := f(r"(?:ordena(?:me)?|ordenar|acomoda) (?P<x>.+?) (?:por|segun) (?:la )?(?:columna )?(?:de )?(?P<c>.+?)(?P<z> (?:de mayor a menor|de la z a la a|al reves|descendente))?(?: (?:de menor a mayor|de la a a la z|ascendente))?"):
        return obra("ordentabla", m["x"], "excel csv", col=dijo(m, "c"), **({"al": "z"} if m["z"] else {}))
    if m := f(r"(?:dame|haz(?:me)?|saca(?:me)?|dime) (?:el |un |la |los |las )?(?:resumen|estadisticas?|totales|promedios?|sumas?|numeros) (.+)"):
        q = que_archivo(m[1])
        if q and q[0] in ("excel", "csv") and q[1] != "esto":
            return obra("resumen", m[1], "excel csv")
    # ---- con la ayuda del editor (si hace falta la IA, él pregunta)
    ia = [(r"(?:resume(?:me)?|resumir|haz(?:me)? un resumen|dame un resumen|dime de que (?:trata|habla)|de que (?:trata|habla)) (?P<x>.+)", "resume", TXT), (r"(?:traduce(?:me)?|traducir) (?P<x>.+?)(?: (?P<r>al? (?:\w+)))?", "traduce", TXT),
          (r"(?:corrige(?:me|le)?|revisa(?:me|le)?|checa(?:me|le)?) (?:la ortografia|las faltas(?: de ortografia)?|los acentos)(?: (?P<x>.+))", "revisa la ortografía", "word ppt texto excel pdf"), (r"(?:presenta(?:me)?|proyecta(?:me)?|presentar|proyectar) (?P<x>.+)", "presentar", "ppt pdf"),
          (r"(?:firma(?:me)?|firmar|quiero firmar) (?P<x>.+)", "firma el documento", "pdf word"), (r"(?:haz(?:me)?|vuelve) (?:buscable|editable) (?P<x>.+)", "hazlo buscable", "pdf"), (r"(?:haz(?:me)?|dame) (?:tarjetas de estudio|preguntas de examen|un examen) (?P<x>.+)", "hazme preguntas de examen", TXT)]
    for p, que, tipos in ia:
        if (m := f(p)) and (r := obra("editor", m["x"], tipos)) and r[1]["cual"] not in ("esto", "elegir") and (r[1]["tipo"] != "archivo"):
            lengua = f" {m['r']}" if "r" in m.groupdict() and m["r"] else ""
            return "trabajar_archivos", {**r[1], "que": "editor", "opciones": {"orden": que + lengua}}
    # ---- texto, nombres y voz
    if m := f(r"(?:cambia|reemplaza|sustituye) (?:la palabra |todas las |el texto |donde dice )?(?P<a>.+?) (?:por|a) (?P<b>.+?) (?P<x>en (?:todos )?.+)"):
        return obra("reemplazar", m["x"], "word excel ppt csv json texto", de=dijo(m, "a"), a=dijo(m, "b"))
    if m := f(r"(?:renombra(?:me)?|renombrar|cambia(?:le|les|me)? (?:el |los )?nombres?|pon(?:le|les) (?:de )?nombre)(?: (?P<x>.+?))?(?: (?:a|como|por) (?P<n>(?!mis |los |las |varios ).+))?"):
        q = que_archivo(m["x"] or "archivos")
        if q and q[1] != "esto":
            return obra("renombrar", m["x"] or "archivos", **({"nombre": dijo(m, "n")} if m["n"] else {}))
    if m := f(r"(?:lee(?:me)?|leer)(?: en voz alta)? (.+?)(?: en voz alta)?"):
        q = que_archivo(m[1])
        if q and q[0] in ("pdf", "word", "documento", "texto", "ppt") and (q[1] in ("ultimo", "hecho") and re.search(rf"\b{_ULT}\b|hiciste|hacer", m[1]) or q[1].startswith("nombre:")):
            return obra("leer", m[1], "pdf word texto ppt")
    # ---- fotos y video
    if m := f(r"(?:pon(?:me)?|pasa(?:me)?|deja(?:me)?|haz(?:me)?|convierte|vuelve) (.+?) (?:a|en) (?:blanco y negro|grises|escala de grises)"):
        return obra("gris", m[1], "foto")
    if m := f(r"(?:haz(?:me|le)?|deja(?:me)?|pon(?:me)?|achica|agranda|reduce|redimensiona|cambia(?:le)?(?: el)?(?: tamano)?(?: a| de)?|ajusta) (?P<x>.+?) (?:a|de|al|en|para que mida) (?P<w>\d{2,5})(?: ?(?:por|x) ?(?P<h>\d{2,5}))?(?: ?(?P<p>%|por ?ciento))?(?: ?(?:pixeles|px|de ancho))?"):
        q = que_archivo(m["x"])
        if q and q[0] == "foto" and q[1] != "esto":
            return obra("tamano", m["x"], "foto", w=m["w"] + ("%" if m["p"] else ""), **({"h": m["h"], "modo": "llenar"} if m["h"] else {}))
    if m := f(r"(?:haz(?:me)?|deja(?:me)?|pon(?:me)?|achica(?:me)?|reduce) (.+?) (?:a la mitad|al doble)(?: de tamano)?"):
        return obra("tamano", m[1], "foto", w="200%" if "doble" in t else "50%")
    if m := f(r"(?:recorta(?:me)?|corta(?:me)?|recortar|cortar|deja(?:me)? solo) (?P<x>.+?) (?:del?|desde(?: el| la)?|entre(?: el| la)?) (?P<a>.+?) (?:a|al|hasta(?: el| la)?|y(?: el)?) (?P<b>.+)"):
        a, b = _segundos(m["a"]), _segundos(m["b"])
        if a and b:
            return obra("cortar", m["x"], "video audio", de=a, a=b)
    if m := f(r"(?:recorta(?:me)?|corta(?:me)?) (.+)"):
        q = que_archivo(m[1])
        if q and q[0] in ("video", "audio") and q[1] != "esto":
            return obra("cortar", m[1], "video audio")
    return None


def _paginas(t: str) -> str:
    t = re.sub(r"\b(?:de la |la |las |del |el )", "", t.strip())
    t = re.sub(r"(\d+) (?:a|al|hasta) (\d+|ultima|final)", r"\1-\2", t)
    return re.sub(r" ?(?:,| y) ?", ", ", t).replace("final", "última").replace("ultima", "última").replace("primera", "1")


# ------------------------------------------------------------ hacer
#: Lo que se le tomó la última vez, para «ponle contraseña» a secas.
_POCO = 900


def _hechos() -> list[str]:
    from escritorio import rutas
    l = []
    for raiz, _d, f in os.walk(rutas.documentos()):
        l += [os.path.join(raiz, x) for x in f if not x.startswith("~$")]
    return sorted(l, key=lambda r: -os.path.getmtime(r))


def _busca(cual: str, tipo: str) -> list[str] | None:
    """Rutas de lo que se pidió. [] = no se encontró; None = lo elige la persona."""
    from escritorio.medios import recientes
    exts = tuple("." + x for t in (tipo or "archivo").split("+") for x in EXT.get(t, EXT["archivo"]).split())
    sirve = lambda r: r.lower().endswith(exts)
    modo, _, dato = cual.partition(":")
    if modo == "elegir":
        return None
    if modo in ("hecho", "esto"):
        l = [r for r in _hechos() if sirve(r)][:1]
        return l if l and (modo == "hecho" or time.time() - os.path.getmtime(l[0]) < _POCO) else [] if modo == "hecho" else None
    l = [c.ruta for c in recientes(exts, 20_000)]
    if modo == "ultimo":
        return l[:int(dato)][::-1] if dato not in ("", "0") else l[:1] if dato == "" else None
    if modo in ("hoy", "ayer"):
        d = datetime.fromtimestamp(time.time() - (86400 if modo == "ayer" else 0)).date()
        return [r for r in l if datetime.fromtimestamp(os.path.getmtime(r)).date() == d][:200][::-1]
    limpio = lambda t: re.sub(r"[_\W]+", " ", _plano(t)).strip()
    r = []
    for q in dato.split("|"):
        q = limpio(q)
        todos = [x for x in _hechos() if sirve(x)] + l
        nombre = {x: limpio(os.path.splitext(os.path.basename(x))[0]) for x in todos}
        bien = [x for x in todos if nombre[x] == q] or [x for x in todos if f" {q} " in f" {nombre[x]} "] or [x for x in todos if all(p in nombre[x] for p in q.split())]
        r += bien[:1]
    return r if len(r) == len(dato.split("|")) else []


_DICE = {"pdf": "tu último PDF", "word": "tu último Word", "excel": "tu último Excel", "csv": "tu último CSV", "ppt": "tu última presentación", "foto": "tu última foto", "video": "tu último video", "audio": "tu último audio", "zip": "tu último ZIP", "documento": "tu último documento"}


@R.herramienta("taller", "Hace algo con archivos de la PC, en una copia. que = unir, unirword, unirtablas, dividir, zip, unzip, apdf, aword, aexcel, acsv, aimagen, texto, imagenes, comparar, sacarpag, borrarpag, girarpag, numerar, marca, comprimir, clave, sinclave, sindatos, collage, tamano, "
               "girarfoto, gris, cortar, renombrar, leer. cual = «ultimo», «ultimo:3», «hoy», «elegir» o «nombre:palabras». tipo = pdf, word, excel, ppt, foto, video, audio o archivo. opciones, por ejemplo {\"pag\": \"1, 3-5\"}", alias=("archivos", "convertir_archivo", "unir_pdf"),
               palabras=("une", "junta", "divide", "convierte", "compara", "pdf", "contraseña", "renombra", "zip"))
def trabajar_archivos(que: str = "", cual: str = "elegir", tipo: str = "", opciones: dict | None = None) -> str:
    from conectores import ventanas
    op = {str(k): v for k, v in (opciones or {}).items() if k not in ("clave", "otra")}  # una contraseña no se dice en voz alta: se escribe
    if not que:
        ventanas._pagina("archivos")
        return "Aquí están tus herramientas de archivos."
    l = _busca(cual, tipo)
    if que == "editor":
        if not l:
            return "No encontré ese archivo. Dime su nombre."
        ventanas._lanzar(l[-1], str(op.get("orden") or ""), orden={"archivo": os.path.abspath(l[-1]), "orden": str(op.get("orden") or "")})
        return "Lo abro."
    if not l:
        ventanas._pagina("archivos", obra=que, op=op)
        return "Elige los archivos y empiezo." if l is None else "No encontré ese archivo. Elígelo tú."
    ventanas._pagina("archivos", rutas=l, obra=que, op=op, habla=True)
    if que in ("clave", "sinclave"):
        return "Ya lo tengo. Escribe ahí la contraseña."
    if que == "renombrar":
        return "Así quedarían los nombres. Si te gusta, dale a renombrar."
    return f"Voy con {_DICE[tipo]}." if cual == "ultimo" and tipo in _DICE else "Voy con eso."


@R.herramienta("taller", "Busca dentro de los archivos de la PC el que dice algo", alias=("buscar_en_documentos", "buscar_contenido"), palabras=("busca", "dentro", "archivos", "dice"))
def buscar_dentro(texto: str) -> str:
    from conectores import ventanas
    ventanas._pagina("archivos", obra="buscar", op={"q": texto.strip()}, habla=True)
    return "Lo busco dentro de tus archivos."


def _n(n: int, uno: str, varios: str) -> str:
    return f"{n:,} {uno if n == 1 else varios}"


@R.herramienta("taller", "Contesta algo de un archivo de la PC, o lo abre. que = paginas, palabras, peso, fecha, carpeta, copiar o abrir. cual = «ultimo», «hecho» (lo último que hizo Bark) o «nombre:palabras». tipo = pdf, word, excel, ppt, foto, video, audio o archivo",
               alias=("info_archivo",), palabras=("cuantas", "paginas", "palabras", "pesa", "ultimo", "donde"))
def datos_de_archivo(que: str, cual: str = "ultimo", tipo: str = "") -> str:
    from nucleo import dia
    l = _busca("hecho" if cual == "esto" else "ultimo" if cual == "elegir" else cual, tipo)
    if not l:
        return "No encontré ese archivo. Dime su nombre."
    r, nombre = l[-1], f"«{os.path.splitext(os.path.basename(l[-1]))[0]}»"
    if que == "abrir":
        from conectores import ventanas
        ventanas._lanzar(r, orden={"archivo": os.path.abspath(r)})
        return "Lo abro."
    if que == "carpeta":
        from escritorio import dialogos
        dialogos.mostrar_en_carpeta(r)
        return f"Está en la carpeta {os.path.basename(os.path.dirname(r))}. Te la abro."
    if que == "copiar":
        from escritorio import dialogos
        return f"Copié {nombre}. Pégalo donde quieras." if dialogos.copiar_archivo(r) else "No pude copiarlo."
    if que == "peso":
        b = sum(os.path.getsize(x) for x in l)
        t = f"{b / 1e9:.1f} GB" if b >= 1e9 else f"{b / 1e6:.1f} MB" if b >= 1e6 else f"{max(1, round(b / 1000))} KB"
        return f"{nombre} pesa {t}." if len(l) == 1 else f"Juntos pesan {t}."
    if que == "fecha":
        f = datetime.fromtimestamp(os.path.getmtime(r))
        return f"{nombre} es de {dia.decir_dia(f.date())}, a las {f.hour % 12 or 12}:{f.minute:02d}."
    if que == "paginas":
        n = contar_paginas(r)
        return f"{nombre} tiene {_n(n, 'página', 'páginas')}." if n else f"No pude contar las páginas de {nombre}. Ábrelo y ahí se ven."
    from nucleo import leer_todo
    p = len(re.findall(r"[^\W_]+(?:['’-][^\W_]+)*", leer_todo.texto_de(r)))
    return f"{nombre} tiene {_n(p, 'palabra', 'palabras')}. Se lee en {_n(max(1, round(p / 220)), 'minuto', 'minutos')}." if p else f"{nombre} no trae texto que pueda leer."


def contar_paginas(ruta: str) -> int:
    """Páginas de un PDF, las que Word guardó la última vez, o las diapositivas. 0 = no se sabe."""
    import zipfile
    try:
        if ruta.lower().endswith(".pdf"):
            try:
                from PyPDF2 import PdfReader
            except ImportError:
                from pypdf import PdfReader
            p = PdfReader(ruta)
            return 0 if p.is_encrypted and not p.decrypt("") else len(p.pages)
        with zipfile.ZipFile(ruta) as z:
            if ruta.lower().endswith((".pptx", ".ppsx", ".pptm")):
                return sum(bool(re.fullmatch(r"ppt/slides/slide\d+\.xml", n)) for n in z.namelist())
            m = re.search(rb"<Pages>(\d+)</Pages>", z.read("docProps/app.xml"))
            return int(m[1]) if m else 0
    except Exception:  # un archivo dañado no debe tumbar la respuesta
        return 0


@R.herramienta("taller", "Dice cuáles son los archivos más recientes. tipo = pdf, word, excel, ppt, foto, video, audio o archivo; cuando = hoy, ayer, esta semana o vacío", alias=("archivos_recientes",), palabras=("ultimos", "recientes", "archivos", "hoy"))
def ultimos_archivos(tipo: str = "archivo", cuando: str = "") -> str:
    from escritorio.medios import recientes
    from nucleo import dia
    l = recientes(tuple("." + x for x in EXT.get(tipo, EXT["archivo"]).split()), 20_000)
    hoy = datetime.now().date()
    dias = lambda c: (hoy - datetime.fromtimestamp(c.fecha).date()).days
    if cuando:
        l = [c for c in l if (dias(c) == 0 if "hoy" in cuando else dias(c) == 1 if "ayer" in cuando else dias(c) < 7)]
    if not l:
        return "No encontré ninguno de esos."
    x = [f"{os.path.splitext(c.nombre)[0]}, de {dia.decir_dia(datetime.fromtimestamp(c.fecha).date())}" if not cuando else os.path.splitext(c.nombre)[0] for c in l[:5]]
    return ("Los más recientes: " if len(l) > 1 else "Solo está ") + "; ".join(x) + (f". Y {len(l) - 5} más." if cuando and len(l) > 5 else ".")


@R.herramienta("taller", "Regresa los nombres que tenían los archivos antes de renombrarlos", palabras=("nombres", "deshaz"))
def deshacer_nombres() -> str:
    from conectores import ventanas
    ventanas._pagina("archivos", deshaz=True)
    return "Los regreso a como estaban."
