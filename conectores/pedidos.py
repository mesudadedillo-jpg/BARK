"""Lo que se le pide a una PC todos los días: ventanas, teclas, capturas, tema oscuro, cuentas habladas, cronómetro, buscar en un sitio…

Van directo, sin preguntarle a la IA: así contesta al momento y funciona aunque no haya ninguna instalada."""

from __future__ import annotations

import os
import random
import re
import secrets
import threading
import time
import unicodedata
from datetime import datetime

from conectores.registro import REGISTRO

R = REGISTRO
R.conector("pedidos", "Pedidos de todos los días", "Acomoda ventanas, pulsa atajos en el programa que estás usando, toma capturas, cambia el tema, hace cuentas, lleva un cronómetro y busca en tus sitios.")

WINDOWS = os.name == "nt"
_NADA = "Eso solo lo puedo hacer en Windows."
_DESEO = re.compile(r"^(?:(?:oye|hey|por favor|porfa|ahora|a ver|bark|quiero(?: que)?|necesito(?: que)?|me puedes|puedes|podrias|hazme el favor de),? )+")
_CORTESIA = re.compile(r",? (?:por favor|porfa|porfis|gracias|bark)$")
_V = r"(?:la |esta |mi )?(?:ventana|pantalla|app|programa)"


def _plano(t: str) -> str:
    return "".join(c for c in unicodedata.normalize("NFD", t.lower()) if unicodedata.category(c) != "Mn")


# ------------------------------------------------------------ cuentas habladas
_UNO = dict(zip("cero un uno una dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciseis diecisiete dieciocho diecinueve veinte veintiun veintiuno veintidos veintitres veinticuatro veinticinco veintiseis veintisiete veintiocho veintinueve".split(),
                [0, 1, 1, 1, *range(2, 21), 21, 21, *range(22, 30)]))
_DIEZ = {"treinta": 30, "cuarenta": 40, "cincuenta": 50, "sesenta": 60, "setenta": 70, "ochenta": 80, "noventa": 90}
_CIEN = {"cien": 100, "ciento": 100, "doscientos": 200, "trescientos": 300, "cuatrocientos": 400, "quinientos": 500, "seiscientos": 600, "setecientos": 700, "ochocientos": 800, "novecientos": 900}


def numeros(t: str) -> str:
    """«treinta y cinco por dos» → «35 por 2»."""
    sale, v, vivo = [], 0, False  # vivo: va a la mitad de un número

    def suelta():
        nonlocal v, vivo
        if vivo:
            sale.append(str(v))
        v, vivo = 0, False

    l = t.split()
    for i, p in enumerate(l):
        if p in _CIEN or p in _DIEZ or p in _UNO:
            n = _CIEN.get(p) or _DIEZ.get(p) or _UNO.get(p, 0)
            if vivo and not (v % 1000 == 0 or n < 100 <= v % 1000 and v % 100 == 0 or n < 10 and v % 10 == 0 and v % 100):
                suelta()
            v, vivo = v + n, True
        elif p == "mil" and (not vivo or v < 1000):
            v, vivo = (v or 1) * 1000, True
        elif p == "y" and vivo and v % 100 in _DIEZ.values() and l[i + 1:i + 2] and l[i + 1] in _UNO and _UNO[l[i + 1]] < 10:
            continue
        else:
            suelta()
            sale.append(p)
    suelta()
    return " ".join(sale)


def cuenta(t: str) -> str | None:
    """«cuánto es el 15% de 340», «5 por 8», «raíz cuadrada de 144», «1200 más IVA». None = no es una cuenta."""
    t = re.sub(r"^(?:cuanto (?:es|son|da|seria)|calcula(?:me)?|dime cuanto (?:es|son)|resuelve|saca(?:me)?) ", "", t)
    t = re.sub(r"(\d),(\d{3})\b", r"\1\2", numeros(t.replace("$", "").replace("por ciento", "%").replace("porciento", "%")))
    t = re.sub(r" ?pesos\b", "", re.sub(r"\s+%", "%", t)).strip()
    n = r"(\d+(?:\.\d+)?)"
    if m := re.fullmatch(rf"(?:el |un )?{n}% (?:de|a) {n}", t):
        v = float(m[1]) * float(m[2]) / 100
    elif m := re.fullmatch(rf"{n} (?:mas|con|\+) (?:el )?iva", t):
        v = float(m[1]) * 1.16
    elif m := re.fullmatch(rf"{n} (?:sin|menos) (?:el )?iva", t):
        v = float(m[1]) / 1.16
    elif m := re.fullmatch(rf"{n} (mas|menos|con) (?:el |un )?{n}%(?: de (?:descuento|propina|aumento))?|{n} con (?:el |un )?{n}% de descuento", t):
        a, p = float(m[1] or m[4]), float(m[3] or m[5])
        v = a * (1 - p / 100) if m[2] == "menos" or "descuento" in t else a * (1 + p / 100)
    elif m := re.fullmatch(rf"(?:la )?(?:raiz|raiz cuadrada) de {n}", t):
        v = float(m[1]) ** .5
    elif m := re.fullmatch(rf"{n} (?:al|elevado al) (cuadrado|cubo)", t):
        v = float(m[1]) ** (2 if m[2] == "cuadrado" else 3)
    elif m := re.fullmatch(rf"(?:la |el )?(mitad|doble|triple|tercera parte|cuarta parte) de {n}", t):
        v = float(m[2]) * {"mitad": .5, "doble": 2, "triple": 3, "tercera parte": 1 / 3, "cuarta parte": .25}[m[1]]
    else:
        e = re.sub(r"\b(?:dividido|dividida)(?: entre| por)?\b|\bentre\b", "/", t)
        for de, a in (("multiplicado por", "*"), ("por", "*"), ("x", "*"), ("mas", "+"), ("menos", "-"), ("elevado a la", "**"), ("elevado a", "**"), ("a la", "**")):
            e = re.sub(rf"(?<=[\d) ]) ?\b{de}\b ?(?=[\d( ])", a, e)
        if not re.fullmatch(r"[\d\s+*/().\-]+", e) or not re.search(r"\d\)?\s*[+*/\-]+\s*\(?\d", e) or re.fullmatch(r"\d+([-/])\d+(?:\1\d+)?", e.replace(" ", "")) and " " not in t:
            return None
        from nucleo.cerebro import _calcular_expresion
        r = _calcular_expresion(e)
        if r is None:
            return "Entre cero no se puede." if re.search(r"/\s*0(?![\d.])", e) else None
        v = float(r)
    if abs(v) > 1e15:
        return None
    s = f"{v:,.0f}" if abs(v - round(v)) < 1e-9 else f"{v:,.2f}".rstrip("0").rstrip(".") if abs(v) >= .01 else f"{v:.6f}".rstrip("0")
    return f"{'Es' if s == '1' else 'Son'} {s}."


# ------------------------------------------------------------ entender
_TECLAS = [
    (r"pega(?:lo|la|me)?(?: (?:aqui|ahi|lo que copie|eso))?", "pegar", "Pegado."), (r"(?:guarda(?:lo)?|guarda (?:el|este|mi) (?:documento|archivo|trabajo|cambios?)|guarda (?:los )?cambios)", "guardar", "Guardado."),
    (r"(?:deshaz|deshazlo|deshaz (?:eso|lo ultimo|el ultimo cambio)|control zeta)", "deshacer", "Deshecho."), (r"(?:rehaz|rehazlo|rehacer)", "rehacer", "Listo."), (r"selecciona(?:lo)? todo", "seleccionar todo", "Todo seleccionado."),
    (r"(?:abre(?:me)? )?(?:una |otra )?(?:nueva pestana|pestana nueva|pestana)", "nueva pestaña", "Listo."), (r"(?:reabre|recupera|vuelve a abrir|abre) (?:la )?(?:ultima )?pestana(?: que cerre| cerrada)", "reabrir pestaña", "Ahí está otra vez."),
    (r"(?:siguiente pestana|pestana siguiente|(?:cambia|pasa) (?:de|a la (?:otra|siguiente)) pestana|la otra pestana)", "siguiente pestaña", "Listo."), (r"(?:pestana (?:anterior|de antes)|regresa a la pestana(?: anterior)?)", "pestaña anterior", "Listo."),
    (r"(?:recarga(?:la)?|recarga (?:la )?pagina|actualiza la pagina|refresca(?: la pagina)?)", "recargar", "Recargada."), (r"(?:pon(?:lo|la)? en |modo )?pantalla completa", "pantalla completa", "Listo."),
    (r"(?:acerca(?: la (?:pagina|pantalla))?|haz(?:le)? zoom|mas zoom|(?:aumenta|agranda|haz mas grande) (?:la letra|el texto|la pagina))", "ctrl+add", "Más grande."), (r"(?:aleja(?: la (?:pagina|pantalla))?|menos zoom|(?:reduce|achica|haz mas chica) (?:la letra|la pagina)|haz mas chico el texto)", "ctrl+subtract", "Más chico."),
    (r"(?:imprime|imprimelo|imprime (?:esto|la pagina|el documento|este documento|la hoja))", "imprimir", "Revisa la impresora y dale a imprimir."), (r"(?:cambia de (?:ventana|programa)|(?:regresa|vuelve) a la (?:ventana|app) (?:anterior|de antes)|ventana anterior|la otra ventana)", "cambiar ventana", "Listo."),
    (r"(?:(?:abre|muestra(?:me)?|ver) (?:el )?)?historial (?:del portapapeles|de lo que (?:copie|he copiado))", "historial del portapapeles", "Aquí está lo que has copiado."), (r"(?:abre|pon|muestra)(?:me)? (?:los )?emojis?", "emojis", "Escoge uno."),
    (r"(?:presiona|dale|aprieta|pica(?:le)?)(?: a| en)? enter", "enter", "Listo."), (r"(?:presiona|dale|aprieta)(?: a| en)? escape", "escape", "Listo."), (r"(?:baja|bajale|desliza|ve) (?:la pagina|mas|para abajo|hacia abajo|a la pagina)|baja tantito", "pagedown", "Listo."),
    (r"(?:sube|subele|desliza|ve) (?:la pagina|para arriba|hacia arriba)", "pageup", "Listo."), (r"(?:ve|sube|regresa)(?: hasta)? (?:al (?:principio|inicio)|hasta arriba)(?: de la pagina| del documento)?", "ctrl+home", "Listo."), (r"(?:ve|baja)(?: hasta)? (?:al (?:final|fondo)|hasta abajo)(?: de la pagina| del documento)?", "ctrl+end", "Listo."),
]
_SITIO = {"google": "Google", "internet": "Google", "la web": "Google", "youtube": "YouTube", "maps": "Google Maps", "google maps": "Google Maps", "el mapa": "Google Maps", "imagenes": "Imágenes", "google imagenes": "Imágenes", "amazon": "Amazon", "mercado libre": "Mercado Libre", "mercadolibre": "Mercado Libre",
          "wikipedia": "Wikipedia", "github": "GitHub", "tiktok": "TikTok", "stack overflow": "Stack Overflow", "pinterest": "Pinterest", "reddit": "Reddit", "twitch": "Twitch", "netflix": "Netflix"}
_SITIOS = "|".join(sorted(_SITIO, key=len, reverse=True))
_AJUSTES = {"wifi": "wifi", "wi fi": "wifi", "wi-fi": "wifi", "internet": "internet", "bluetooth": "bluetooth", "pantalla": "pantalla", "sonido": "sonido", "audio": "sonido", "bateria": "bateria", "energia": "energia", "almacenamiento": "almacenamiento", "actualizaciones": "actualizaciones", "aplicaciones": "aplicaciones",
            "programas": "aplicaciones", "inicio": "inicio", "privacidad": "privacidad", "fondo de pantalla": "fondo", "personalizacion": "personalizacion", "idioma": "idioma", "fecha y hora": "hora", "hora": "hora", "teclado": "teclado", "mouse": "mouse", "impresoras": "impresoras", "impresora": "impresoras", "modo avion": "modo avion", "notificaciones": "notificaciones", "seguridad": "seguridad"}


def orden(mensaje: str, texto: str, original):
    o = mensaje.strip(" .,;!?¿¡\n\t")
    t = _plano(o)
    if len(t) > 160:
        return None
    if len(o) != len(t):
        o = t
    for _ in range(2):
        if m := _CORTESIA.search(t):
            t, o = t[:m.start()], o[:m.start()]
        if r := _leer(t, lambda m, g: o[m.start(g):m.end(g)].strip(" .,;:«»“”\"'")):
            return r
        if not (m := _DESEO.match(t)):
            return None
        t, o = t[m.end():], o[m.end():]
    return None


def _leer(t: str, dijo):
    f = lambda p: re.fullmatch(p, t)
    # ---- ventanas
    lado = r"(?:(?:a|hacia|en|del lado) (?:la |el )?(?:lado )?(?P<l>izquierda|derecha|izquierdo|derecho))"
    for que, p in (("maximizar", r"(?:maximiza|agranda|haz grande)"), ("minimizar", r"(?:minimiza|esconde|baja)"), ("restaurar", r"(?:restaura|regresa a su tamano)")):
        if f(rf"{p}(?:la)?(?: {_V})?") and (que != "minimizar" or "ventana" in t or t in ("minimiza", "minimizala")):
            return "acomodar_ventana", {"como": que}
        if m := f(rf"{p} (?:a |el |la )?(?P<n>[a-z0-9 ]{{2,30}})"):
            if que in ("maximizar", "minimizar") and t.split()[0] in ("maximiza", "minimiza") and not re.search(r"\b(?:todo|todas|ventanas|foto|letra|volumen|brillo|pdf|peso)\b", m["n"]):
                return "acomodar_ventana", {"como": que, "nombre": dijo(m, "n")}
    if m := f(rf"(?:pon|manda|mueve|acomoda|pasa)(?:la|me)?(?: {_V})? {lado}"):
        return "acomodar_ventana", {"como": "izquierda" if m["l"].startswith("izq") else "derecha"}
    if m := f(rf"(?:pon|manda|mueve|acomoda|pasa) (?:a |el |la )?(?P<n>[a-z0-9 ]{{2,30}}?) {lado}"):
        return "acomodar_ventana", {"como": "izquierda" if m["l"].startswith("izq") else "derecha", "nombre": dijo(m, "n")}
    if f(r"(?:divide|parte|comparte) la pantalla(?: en (?:dos|2))?|pantalla dividida|pon(?:me)? dos ventanas(?: lado a lado| juntas)?"):
        return "acomodar_ventana", {"como": "izquierda"}
    if f(r"cierra(?:la)? (?:la |esta )?ventana|cierra esto"):
        return "cerrar_ventana", {}
    if f(r"cierra (?:la |esta )?pestana"):
        return "cerrar_pestana_navegador", {}
    if f(r"(?:que|cuales) (?:programas|ventanas|apps|aplicaciones) (?:tengo|estan|hay) abiert[oa]s"):
        return "listar_ventanas_abiertas", {}
    # ---- teclas en el programa que se está usando
    for p, atajo, dice in _TECLAS:
        if f(p):
            return "pulsar", {"atajo": atajo, "dice": dice}
    if m := f(r"busca (?:en|dentro de) (?:la|esta|este|el) (?:pagina|documento)(?: la palabra)? (?P<q>.+)|busca (?P<r>.+) en (?:la|esta|este|el) (?:pagina|documento)"):
        return "pulsar", {"atajo": "buscar", "escribe": dijo(m, "q" if m["q"] else "r"), "dice": "Ahí está."}
    if m := f(r"(?:teclea|escribe (?:aqui|ahi|en la ventana|en el documento|textual(?:mente)?|lo siguiente))[:,]? (?P<q>.+)"):
        return "escribir_texto", {"texto": dijo(m, "q")}
    # ---- capturas
    if f(r"(?:toma(?:me|le)?|saca(?:me|le)?|haz(?:me)?|captura(?:me)?)(?: una)? ?(?:captura(?: de pantalla)?|screenshot|foto (?:a|de) (?:la |mi )?pantalla|(?:la |mi )?pantalla)(?: completa)?|captura(?: de pantalla)?|screenshot"):
        return "captura", {}
    if f(r"(?:toma(?:me|le)?|saca(?:me|le)?|haz(?:me)?|captura)(?: una)? ?(?:captura|foto|screenshot)?(?: (?:de|a|solo de))? ?(?:la |esta )ventana"):
        return "captura", {"que": "ventana"}
    if f(r"recorta (?:la |un pedazo de la |una parte de la )?pantalla|captura (?:un pedazo|una parte)(?: de la pantalla)?"):
        return "pulsar", {"atajo": "win+shift+s", "dice": "Marca lo que quieras. Queda copiado."}
    if f(r"graba(?:me)? (?:la |mi )?pantalla|empieza a grabar la pantalla"):
        return "grabar_pantalla", {}
    if f(r"(?:deja de|para de|termina de|ya no) (?:grabar|grabes) (?:la |mi )?pantalla|(?:deten|para|termina) (?:la )?grabacion de (?:la )?pantalla"):
        return "grabar_pantalla", {"para": True}
    # ---- Windows
    if f(r"(?:(?:pon|activa|prende|cambia al?|quiero)(?: el)? )?(?:modo|tema) (?:oscuro|noche|nocturno)|(?:quita|desactiva|apaga)(?: el)? (?:modo|tema) claro"):
        return "tema_de_windows", {"oscuro": True}
    if f(r"(?:(?:pon|activa|prende|cambia al?|quiero)(?: el)? )?(?:modo|tema) (?:claro|dia|blanco)|(?:quita|desactiva|apaga)(?: el)? (?:modo|tema) (?:oscuro|noche|nocturno)"):
        return "tema_de_windows", {"oscuro": False}
    if f(r"(?:apaga|apagame) (?:la |el )?(?:pantalla|monitor)(?: nada mas| nomas)?"):
        return "apagar_pantalla", {}
    if f(r"(?:vacia|limpia|abre|muestra(?:me)?|borra) (?:la )?papelera(?: de reciclaje)?"):
        return "abrir_papelera", {}
    if m := f(r"(?P<q>apaga|apagar|reinicia|reiniciar)(?:me|la)?(?: (?:la |el |mi )?(?:pc|compu|computadora|equipo|laptop))? (?:en|dentro de) (?P<n>.+?) ?(?P<u>segundos?|minutos?|horas?)(?P<y> y media)?"):
        n = {"media": 30 if m["u"].startswith("hora") else 0, "un": 1, "una": 1}.get(m["n"]) or (lambda x: int(x) if x.isdigit() else 0)(numeros(m["n"]))
        if n:
            s = n * (1 if m["u"][0] == "s" else 60 if m["u"][0] == "m" or m["n"] == "media" else 3600) + (1800 if m["y"] else 0)
            return "apagar_pc" if m["q"].startswith("apaga") else "reiniciar_pc", {"segundos": s}
    if m := f(r"(?:sube|subele|aumenta|baja|bajale|disminuye)(?: un poco| tantito)?(?: el| al)? brillo(?: un poco| tantito)?"):
        return "mover_brillo", {"cuanto": 20 if re.match(r"sub|aum", t) else -20}
    if f(r"(?:silencia|calla|mutea|ponle mute a|pon en silencio)(?: (?:la|el|mi))?(?: (?:pc|compu|computadora|sonido|volumen|audio))?|quita(?:le)? (?:el )?(?:sonido|volumen|silencio|mute)|(?:regresa|activa|pon) el sonido"):
        return "controlar_volumen", {"accion": "silenciar"}
    if f(r"(?:habla|hablame) (?:mas )?(?:fuerte|alto)|no te (?:oigo|escucho)(?: bien)?|mas (?:fuerte|volumen)|subele"):
        return "controlar_volumen", {"accion": "subir", "pasos": 8}
    if f(r"(?:habla|hablame) (?:mas )?(?:bajito|quedito|bajo|quedo)|mas (?:bajito|quedito)|bajale"):
        return "controlar_volumen", {"accion": "bajar", "pasos": 8}
    if f(r"(?:por que|porque) (?:esta|va|anda)(?: tan)? (?:lenta|lento|trabada)(?: (?:la|mi) (?:pc|compu|computadora))?|que (?:esta haciendo lenta|hace lenta|alenta)(?: a)? (?:la|mi) (?:pc|compu|computadora)|(?:la|mi) (?:pc|compu|computadora) (?:esta|va|anda) (?:muy )?(?:lenta|trabada)"):
        return "diagnosticar_equipo", {}
    if f(r"cuanta (?:ram|memoria)(?: ram)? (?:estoy usando|uso|tengo(?: libre)?|queda|me queda|esta usando(?: la pc)?)|(?:uso|como va)(?: de| la| el)* (?:ram|memoria|cpu|procesador)|como va (?:la|mi) (?:pc|compu|computadora)"):
        return "uso_recursos", {}
    if f(r"que (?:programas?|apps?|procesos?) (?:usan?|gastan?|consumen?|ocupan?) mas (?:memoria|ram|recursos)|(?:en )?que se va la memoria"):
        return "listar_procesos", {}
    if f(r"(?:mide|prueba|revisa|checa|haz una prueba de|cual es)?(?: la| mi)? ?velocidad de(?:l| mi)? internet|(?:que tan rapido|como) (?:esta|va|anda) (?:el|mi) internet"):
        return "abrir_en_navegador", {"url": "https://fast.com"}
    if m := f(rf"(?:(?:abre|abreme|ve a|entra a|muestra(?:me)?) )?(?:la |los )?(?:configuracion|ajustes|opciones) (?:de |del |de la )(?:el )?(?P<a>{'|'.join(sorted(_AJUSTES, key=len, reverse=True))})|(?:apaga|prende|enciende|activa|desactiva|conecta|quita|pon)(?:me)? (?:el )?(?P<b>wifi|wi fi|wi-fi|bluetooth|modo avion)|(?:cambia|cambiar|cambiame|pon otro)(?: (?:el|mi))? (?P<c>fondo de pantalla|idioma|hora)(?: de (?:la|mi) (?:pc|compu|computadora))?"):
        return "abrir_configuracion", {"seccion": _AJUSTES[m["a"] or m["b"] or m["c"]]}
    if f(r"(?:pon|usa)(?:me)? (?:la )?(?:ultima )?(?:foto|imagen)(?: mas reciente)? (?:de|como) fondo(?: de pantalla| de escritorio)?"):
        return "fondo_de_pantalla", {}
    # ---- portapapeles
    if f(r"(?:que tengo copiado|que copie|(?:lee|leeme|dime) lo que (?:copie|tengo copiado)|que hay en el portapapeles)"):
        return "leer_portapapeles", {}
    # ---- buscar
    if m := f(rf"(?:busca(?:me)?|buscar) en (?P<s>{_SITIOS}) (?P<q>.+)") or f(rf"(?:busca(?:me)?|buscar|encuentra(?:me)?|cuanto cuesta(?:n)?|que precio tiene(?:n)?) (?:videos de |un video de )?(?P<q>.+?) en (?P<s>{_SITIOS})") or f(rf"(?:abre|ve a|entra a) (?P<s>{_SITIOS}) y (?:busca|pon|escribe)(?:me)? (?P<q>.+)") \
            or f(r"(?P<s>google)(?:a|ame|alo) (?P<q>.+)"):
        return "buscar_en_sitio", {"consulta": dijo(m, "q"), "sitio": _SITIO[m["s"]]}
    if m := f(r"(?:busca(?:me)?|muestra(?:me)?|ensename) (?:fotos|imagenes) de (?P<q>.+)"):
        if not re.search(r"\b(?:hoy|ayer|mis|descargas)\b", m["q"]):
            return "buscar_en_sitio", {"consulta": dijo(m, "q"), "sitio": "Imágenes"}
    if m := f(r"(?:como (?:llego|llegar|me voy|ir) (?:a|al|hasta)|(?:dame |muestra(?:me)? )?(?:la )?ruta (?:a|al|hasta|para)|llevame (?:a|al)|en que parte (?:esta|queda)|(?:busca|abre|muestra(?:me)?) en el mapa) (?P<q>.+)"):
        return "buscar_en_sitio", {"consulta": dijo(m, "q"), "sitio": "Google Maps"}
    # ---- carpetas
    donde = r"(?P<d>escritorio|documentos|descargas|imagenes|videos|musica)"
    if m := f(rf"(?:crea|haz|hazme|creame)(?:me)? (?:una )?(?:nueva )?carpeta(?: nueva)?(?: (?:llamada|que se llame|con el nombre(?: de)?|de|para))? (?P<n>.+?)(?: (?:en|dentro de) (?:el |mi |mis |la )?(?:carpeta (?:de )?)?{donde})?"):
        return "crear_carpeta_en", {"nombre": dijo(m, "n"), "donde": m["d"] or "escritorio"}
    if m := f(rf"(?:que (?:hay|tengo)|dime que hay|lista(?:me)? (?:lo que hay|los archivos)|muestra(?:me)? los archivos) (?:en|de) (?:el |mi |mis |la )?(?:carpeta (?:de )?)?{donde}"):
        return "que_hay_en", {"donde": m["d"]}
    if f(r"abre(?:me)? (?:la |tu )?carpeta (?:de )?bark|(?:abre|muestra(?:me)?) (?:lo que (?:has|haz) (?:hecho|guardado)|mis copias)"):
        return "que_hay_en", {"donde": "bark"}
    # ---- cuentas, azar y tiempo
    if re.search(r"\d|\b(?:mitad|doble|raiz|por|entre|mas|menos)\b", t) and (c := cuenta(t)):
        return "calcular", {"que": t}
    if m := f(r"(?:dame |dime |elige |escoge |saca )?(?:un )?numero (?:al azar|aleatorio|cualquiera|random)(?: (?:del|entre(?: el)?|de) (?P<a>\w+(?: y \w+)?) (?:al|y(?: el)?|a) (?P<b>.+))?"):
        a, b = (numeros(m[x] or "") for x in "ab")
        return "al_azar", {"de": int(a) if a.isdigit() else 1, "a": int(b) if b.isdigit() else 100}
    if m := f(r"(?:tira|lanza|avienta|echa)(?:me)? (?P<n>un|dos|tres|cuatro|cinco|\d) dados?"):
        return "al_azar", {"dados": int(numeros(m["n"]))}
    if m := f(r"(?:elige|escoge|decide|que (?:elijo|escojo|prefieres)|cual (?:elijo|escojo))(?: tu)?,?:? (?:entre )?(?P<q>.+(?:,| o | u | y ).+)"):
        l = [x.strip() for x in re.split(r"\s*,\s*(?:o |u |y )?|\s+(?:o|u)\s+" + (r"|\s+y\s+" if not re.search(r" (?:o|u) ", m["q"]) else ""), dijo(m, "q")) if x.strip()]
        if 2 <= len(l) <= 20:
            return "al_azar", {"entre": l}
    if m := f(r"(?:genera|crea|dame|haz|inventa|hazme)(?:me)? una (?:contrasena|clave)(?: (?:segura|fuerte|nueva|dificil))?(?: (?:de|con) (?P<n>\w+)(?: (?:letras|caracteres|digitos))?)?"):
        n = numeros(m["n"] or "")
        return "contrasena_nueva", {"largo": int(n) if n.isdigit() else 16}
    if f(r"(?:inicia|empieza|pon|prende|arranca|abre|corre)(?:me)? (?:un |el )?cronometro|cronometro|toma(?:me)? el tiempo|cuenta(?:me)? el tiempo"):
        return "cronometro", {}
    if f(r"(?:para|deten|termina|apaga|quita) (?:el )?cronometro|(?:cuanto (?:lleva|va|marca)|como va)(?: el)? cronometro|cuanto tiempo (?:llevo|va)|ya(?:,)? para el tiempo"):
        return "cronometro", {"que": "ver" if re.match(r"cuanto|como", t) else "parar"}
    if m := f(r"(?:deletrea(?:me)?|como se (?:escribe|deletrea)) (?:la palabra )?(?P<q>[^\W\d_]{2,30})"):
        return "deletrear", {"palabra": dijo(m, "q")}
    if f(r"(?:que|cual) (?:cancion|rola|musica) (?:es (?:esta|esa)|esta (?:sonando|puesta)|suena)|(?:que|como) (?:esta sonando|se llama (?:esta|esa) (?:cancion|rola))|quien canta(?: esto| esta cancion)?"):
        return "que_suena", {}
    return None


# ------------------------------------------------------------ hacer
def _enfrente() -> int:
    """Trae al frente el programa de la persona (si quien está al frente es Bark) y dice cuál es. 0 = no hay."""
    from nucleo import mirada
    h = mirada.ventana_de_trabajo()
    if h and mirada.ventana_actual() != h:
        mirada.al_frente(h)
        time.sleep(0.08)
    return h


def _teclas(*t: str) -> None:
    import pyautogui
    pyautogui.hotkey(*t)


@R.herramienta("pedidos", "Acomoda una ventana. como = izquierda, derecha, maximizar, minimizar o restaurar; nombre = programa (vacío = la que se está usando)", alias=("mover_ventana",), palabras=("ventana", "izquierda", "derecha", "maximiza", "minimiza", "divide"))
def acomodar_ventana(como: str = "maximizar", nombre: str = "") -> str:
    if not WINDOWS:
        return _NADA
    from nucleo import mirada
    if nombre:
        from acciones import sistema
        r = sistema.enfocar_ventana(nombre)
        if r.startswith("No encontré"):
            return f"No veo {nombre} abierto."
        time.sleep(0.25)
        h = mirada.ventana_actual()
    else:
        h = _enfrente()
    if not h:
        return "No veo ninguna ventana abierta."
    if como in ("izquierda", "derecha"):
        mirada._u.ShowWindow(h, 9)
        mirada.al_frente(h)
        time.sleep(0.08)
        _teclas("win", "left" if como == "izquierda" else "right")
        return f"A la {como}. Elige cuál va del otro lado." if not nombre else f"A la {como}."
    mirada._u.ShowWindow(h, {"maximizar": 3, "minimizar": 6}.get(como, 9))
    return {"maximizar": "Listo, en grande.", "minimizar": "Listo, la escondí."}.get(como, "Listo.")


@R.herramienta("pedidos", "Cierra la ventana que se está usando; si hay algo sin guardar, el programa pregunta", palabras=("cierra", "ventana"), sensible=True)
def cerrar_ventana() -> str:
    if not WINDOWS:
        return _NADA
    from nucleo import mirada
    h = mirada.ventana_de_trabajo()
    if not h:
        return "No veo ninguna ventana abierta."
    mirada._u.PostMessageW(h, 0x10, 0, 0)
    return "La cerré. Si había algo sin guardar, te pregunta."


@R.herramienta("pedidos", "Pulsa un atajo en el programa que se está usando (pegar, guardar, deshacer, nueva pestaña…)", palabras=("pega", "guarda", "deshaz", "pestana", "zoom", "imprime"))
def pulsar(atajo: str, escribe: str = "", dice: str = "Listo.") -> str:
    if not WINDOWS:
        return _NADA
    from conectores import teclado
    if atajo not in ("historial del portapapeles", "emojis", "win+shift+s", "cambiar ventana") and not _enfrente():
        return "No veo ningún programa abierto."
    if atajo == "emojis":
        _enfrente()
    teclas = teclado.ATAJOS.get(atajo, atajo).split("+")
    if "+".join(teclas) in teclado._PELIGROSOS:
        return "Ese atajo cierra cosas. Mejor dime qué cierro."
    _teclas(*teclas)
    if escribe:
        time.sleep(0.25)
        from nucleo import mirada
        antes = mirada._portapapeles()
        mirada.copiar(escribe)
        _teclas("ctrl", "v")
        time.sleep(0.2)
        _teclas("enter")
        if antes is not None:
            mirada.copiar(antes)
    return dice


@R.herramienta("pedidos", "Toma una captura de la pantalla o de la ventana, la guarda en Documentos › Bark y la deja copiada", palabras=("captura", "pantalla", "screenshot"))
def captura(que: str = "") -> str:
    from PIL import ImageGrab

    from escritorio import dialogos, rutas
    try:
        if que == "ventana" and WINDOWS:
            from nucleo import mirada
            h = _enfrente()
            time.sleep(0.15)
            im = ImageGrab.grab(mirada.rectangulo(h), all_screens=True) if h else ImageGrab.grab(all_screens=True)
        else:
            im = ImageGrab.grab(all_screens=True)
    except Exception:  # sin pantalla, o bloqueada
        return "No pude tomar la captura."
    ruta = rutas.documentos() / f"Captura {datetime.now():%Y-%m-%d %H.%M.%S}.png"
    im.save(ruta)
    return "Guardé la captura y la dejé copiada." if WINDOWS and dialogos.copiar_archivo(str(ruta)) else "Guardé la captura."


@R.herramienta("pedidos", "Empieza o termina de grabar la pantalla con la grabadora de Windows", palabras=("graba", "pantalla"))
def grabar_pantalla(para: bool = False) -> str:
    if not WINDOWS:
        return _NADA
    if not _enfrente():
        return "Abre primero el programa que quieres grabar."
    _teclas("win", "alt", "r")
    return "Listo. Windows lo guarda en Videos, en la carpeta Capturas." if para else "Le pedí a Windows que grabe esta ventana. Dime «deja de grabar la pantalla» cuando acabes."


@R.herramienta("pedidos", "Pone Windows en tema oscuro o claro", palabras=("modo", "tema", "oscuro", "claro"))
def tema_de_windows(oscuro: bool = True) -> str:
    if not WINDOWS:
        return _NADA
    import ctypes
    import winreg
    with winreg.CreateKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize") as k:
        for n in ("AppsUseLightTheme", "SystemUsesLightTheme"):
            winreg.SetValueEx(k, n, 0, winreg.REG_DWORD, 0 if oscuro else 1)
    ctypes.windll.user32.SendMessageTimeoutW(0xFFFF, 0x1A, 0, ctypes.c_wchar_p("ImmersiveColorSet"), 2, 400, None)
    return "Listo, en oscuro." if oscuro else "Listo, en claro."


@R.herramienta("pedidos", "Apaga la pantalla sin apagar la PC", palabras=("apaga", "pantalla", "monitor"))
def apagar_pantalla() -> str:
    if not WINDOWS:
        return _NADA
    import ctypes
    threading.Timer(2.5, lambda: ctypes.windll.user32.SendMessageTimeoutW(0xFFFF, 0x112, 0xF170, 2, 2, 400, None)).start()
    return "La apago. Mueve el mouse y vuelve."


@R.herramienta("pedidos", "Abre la papelera para revisarla y vaciarla", palabras=("papelera", "vacia"))
def abrir_papelera() -> str:
    if not WINDOWS:
        return _NADA
    os.startfile("shell:RecycleBinFolder")  # type: ignore[attr-defined]
    return "Aquí está. Revísala y dale a vaciar; eso ya no se recupera."


@R.herramienta("pedidos", "Sube o baja el brillo de la pantalla de una laptop. cuanto = puntos, negativo para bajar", palabras=("brillo", "sube", "baja"))
def mover_brillo(cuanto: int = 20) -> str:
    if not WINDOWS:
        return _NADA
    from acciones import apps, sistema
    hay = apps._powershell("try { (Get-WmiObject -Namespace root/WMI -Class WmiMonitorBrightness).CurrentBrightness } catch { '' }").split()
    if not hay or not hay[0].isdigit():
        return sistema.fijar_brillo(50 + int(cuanto))
    return sistema.fijar_brillo(max(5, min(100, int(hay[0]) + int(cuanto))))


@R.herramienta("pedidos", "Pone la foto más reciente como fondo de pantalla, o la de una ruta", palabras=("fondo", "pantalla", "foto"))
def fondo_de_pantalla(ruta: str = "") -> str:
    if not WINDOWS:
        return _NADA
    import ctypes
    from conectores import taller
    l = [ruta] if ruta and os.path.isfile(ruta) else taller._busca("ultimo", "foto")
    if not l:
        return "No encontré ninguna foto."
    return f"Puse «{os.path.splitext(os.path.basename(l[0]))[0]}» de fondo." if ctypes.windll.user32.SystemParametersInfoW(20, 0, os.path.abspath(l[0]), 3) else "No pude ponerla de fondo."


def _carpeta(donde: str) -> str:
    from nucleo import limpieza
    if donde == "bark":
        from escritorio import rutas
        return str(rutas.documentos())
    nombre = {"imagenes": "Imágenes", "musica": "Música"}.get(donde, donde.capitalize())
    return limpieza.carpetas().get(nombre, "")


@R.herramienta("pedidos", "Crea una carpeta. donde = escritorio, documentos, descargas, imagenes, videos o musica", palabras=("crea", "carpeta"))
def crear_carpeta_en(nombre: str, donde: str = "escritorio") -> str:
    base, n = _carpeta(_plano(donde)), " ".join(re.sub(r'[\\/:*?"<>|]+', " ", nombre).split()).strip(" .")[:80]
    if not base or not n:
        return "Dime cómo se va a llamar."
    ruta = os.path.join(base, n)
    if os.path.exists(ruta):
        return f"Ya hay una carpeta «{n}» ahí."
    os.mkdir(ruta)
    return f"Creé la carpeta «{n}» en {'tu Escritorio' if donde == 'escritorio' else donde.capitalize()}."


@R.herramienta("pedidos", "Dice qué hay en el escritorio, documentos, descargas… o abre la carpeta de Bark", palabras=("que", "hay", "escritorio", "descargas"))
def que_hay_en(donde: str = "escritorio") -> str:
    base = _carpeta(_plano(donde))
    if not base or not os.path.isdir(base):
        return "No encontré esa carpeta."
    if donde == "bark":
        if WINDOWS:
            os.startfile(base)  # type: ignore[attr-defined]
        return "Esta es la carpeta donde guardo todo."
    l = sorted((e for e in os.scandir(base) if not e.name.startswith((".", "~$")) and e.name.lower() != "desktop.ini"), key=lambda e: -e.stat().st_mtime)
    if not l:
        return "Está vacía."
    c = sum(e.is_dir() for e in l)
    a = len(l) - c
    son = " y ".join(x for x in (f"{a} archivo{'s' if a != 1 else ''}" if a else "", f"{c} carpeta{'s' if c != 1 else ''}" if c else "") if x)
    return f"Hay {son}. Lo más nuevo: " + ", ".join(os.path.splitext(e.name)[0] if e.is_file() else e.name for e in l[:4]) + "."


@R.herramienta("pedidos", "Hace una cuenta dicha con palabras: «15% de 340», «5 por 8», «1200 más iva», «raíz de 144»", palabras=("cuanto", "calcula", "por ciento", "iva"))
def calcular(que: str) -> str:
    return cuenta(_plano(que).strip(" ?¿.")) or "No entendí la cuenta."


@R.herramienta("pedidos", "Al azar: un número, dados, o una de varias opciones", palabras=("azar", "dado", "elige", "numero"))
def al_azar(de: int = 1, a: int = 100, dados: int = 0, entre: list | None = None) -> str:
    if entre:
        return f"{str(random.choice(entre)).strip().capitalize()}."
    if dados:
        l = [random.randint(1, 6) for _ in range(max(1, min(10, int(dados))))]
        return f"Salió {l[0]}." if len(l) == 1 else f"Salieron {', '.join(map(str, l[:-1]))} y {l[-1]}. Suman {sum(l)}."
    de, a = sorted((int(de), int(a)))
    return f"El {random.randint(de, a)}."


@R.herramienta("pedidos", "Inventa una contraseña segura y la deja copiada, sin decirla ni guardarla", palabras=("contrasena", "genera", "segura"))
def contrasena_nueva(largo: int = 16) -> str:
    from nucleo import mirada
    largo = max(8, min(64, int(largo)))
    grupos = ("abcdefghijkmnpqrstuvwxyz", "ABCDEFGHJKLMNPQRSTUVWXYZ", "23456789", "!#$%&*+-=?@")
    l = [secrets.choice(g) for g in grupos] + [secrets.choice("".join(grupos)) for _ in range(largo - 4)]
    secrets.SystemRandom().shuffle(l)
    return "Te copié una contraseña segura. Pégala donde la necesites; yo no la guardo." if mirada.copiar("".join(l)) else "No pude copiarla."


_desde = [0.0]


@R.herramienta("pedidos", "Cronómetro. que = iniciar, ver o parar", palabras=("cronometro", "tiempo"))
def cronometro(que: str = "iniciar") -> str:
    if que == "iniciar":
        _desde[0] = time.monotonic()
        return "Corriendo."
    if not _desde[0]:
        return "No hay un cronómetro corriendo."
    s = int(time.monotonic() - _desde[0])
    if que == "parar":
        _desde[0] = 0.0
    p = [f"{n} {u}{'s' if n != 1 else ''}" for n, u in ((s // 3600, "hora"), (s // 60 % 60, "minuto"), (s % 60, "segundo")) if n]
    return ("Fueron " if que == "parar" else "Van ") + (" con ".join(p) or "cero segundos") + "."


@R.herramienta("pedidos", "Deletrea una palabra", palabras=("deletrea", "escribe"))
def deletrear(palabra: str) -> str:
    l = [f"{_plano(c).upper()} con acento" if c in "áéíóúÁÉÍÓÚ" else c.upper() for c in palabra.strip()]
    return f"{palabra.strip().capitalize()}: " + ", ".join(l) + "."


@R.herramienta("pedidos", "Dice qué canción está sonando", palabras=("cancion", "suena", "canta"))
def que_suena() -> str:
    from nucleo import medios
    if not WINDOWS:
        return _NADA
    m = medios.MonitorMedios()
    m._portada, m._script = m._portada + "_suena", m._script.replace(".ps1", "_suena.ps1")  # los otros son de la ventana de Bark
    try:
        m.iniciar()
        for _ in range(45):
            if m.estado:
                break
            time.sleep(0.1)
        e = m.estado
    finally:
        m.detener()
    if not e or not e.get("titulo"):
        return "No veo ninguna canción sonando."
    return f"Es {e['titulo']}" + (f", de {e['artista']}" if e.get("artista") else "") + "."
