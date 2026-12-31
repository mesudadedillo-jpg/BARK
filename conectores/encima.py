"""Bark encima de cualquier programa: lee, copia, corrige o explica lo que se ve en la pantalla."""

from __future__ import annotations

import re

from conectores.registro import REGISTRO

R = REGISTRO
R.conector("encima", "Bark encima de tus programas", "Lee y corrige lo que tienes en pantalla, copia textos, enlaces y códigos, y lee códigos QR. Se llama con Ctrl + Alt + B.")

_AQUI = (r"(?: (?:(?:de|en|que (?:sale|salio|aparece|se ve|hay|esta|veo|tengo)(?: en)?) (?:la |mi |esta )?(?:pantalla(?: actual)?|pagina|app|ventana|programa|imagen|foto)"
         r"|que (?:sale|aparece|se ve|hay|esta|veo|tengo)(?: aqui| ahi| ahorita| enfrente)?|(?:de |por )?(?:aqui|ahi|ahorita)))*")
_LEE = "(?:lee|leeme|leer|leerme|leas|escanea|escaneame|escanear|escanees|checa|checame|revisa|ver|ve|que dice|que trae|que tiene|que hay en|abre|abreme|a donde lleva|adonde lleva|donde lleva)"
_COPIA = "(?:copia|copiame|copiar|copies)"
_ESTO = rf"(?:esto|eso|la pantalla|lo seleccionado|lo que seleccione|esta (?:pagina|noticia|publicacion|parte)|este (?:articulo|texto|mensaje|chat|correo|parrafo|error|problema)|lo que (?:dice|hay|sale|aparece)(?: la pantalla)?{_AQUI})"

REGLAS: list[tuple[re.Pattern, str]] = [(re.compile(r), a) for r, a in (
    (rf"{_LEE} (?:el |ese |este |un |los |mi |al )?(?:codigos? (?:de barras|qr|cr|cuerre|q r)|qr|q r|cr|cuerre|codigos? qr){_AQUI}|(?:codigo )?qr{_AQUI}|que es (?:ese|este|el) (?:qr|codigo qr){_AQUI}|(?:puedes )?(?:escanear|leer) (?:el )?codigo de la pantalla", "qr"),
    (r"(?:lee|leeme|leer|leerme|leas|que dice|que hay|dime que (?:dice|hay)|que se ve|que ves)(?: (?:todo|lo|toda|en voz alta))?(?: (?:lo que (?:dice|hay|sale|aparece|esta)))?(?: en| de)?(?: (?:la|mi|esta) (?:pantalla|pagina|app|ventana)(?: actual| en voz alta)?)"
     r"|(?:lee|leeme) (?:esto|lo seleccionado|lo que seleccione|este (?:articulo|mensaje|texto|chat|parrafo)|esta (?:noticia|pagina|publicacion))(?: en voz alta)?|que dice (?:aqui|ahi)", "leer"),
    (rf"{_COPIA} (?:el |ese |este )?(?:codigo|pin|token)(?: de (?:verificacion|confirmacion|acceso|seguridad|sms))?{_AQUI}", "codigo"),
    (rf"{_COPIA} (?:el |ese |este )?(?:numero de (?:telefono|celular)|telefono|celular){_AQUI}", "copiar_telefono"),
    (rf"{_COPIA} (?:el |ese |este )?(?:correo|mail|email|correo electronico){_AQUI}", "copiar_correo"),
    (rf"{_COPIA} (?:el |ese |este |la |esa )?(?:enlace|link|liga|url|direccion de la pagina){_AQUI}", "copiar_enlace"),
    (rf"(?:{_COPIA}|saca|sacame|extrae|dame|selecciona|muestrame) (?:todo )?(?:el |ese |este )?(?:texto|contenido|todo lo que dice)(?: (?:de|en|que (?:hay|sale|aparece|dice) en))? (?:la |mi |esta )?(?:pantalla|pagina|app|ventana|imagen)|{_COPIA} (?:todo )?el texto"
     rf"|{_COPIA} (?:esto|eso|todo esto|la pantalla|lo que (?:dice|sale|aparece)(?: (?:la|esta) (?:pantalla|pagina))?{_AQUI})", "copiar"),
    (rf"(?:abre|abreme|entra a|ve a|visita) (?:el |ese |este |la |esa |los )?(?:enlaces?|links?|ligas?|url){_AQUI}|que (?:enlaces|links|ligas) hay{_AQUI}", "enlaces"),
    (rf"(?:anota|apunta|guarda|guardame|anotame) (?:esto|lo que (?:dice|sale|aparece|hay)(?: la pantalla)?{_AQUI}|el texto de la pantalla|esta (?:pagina|noticia|publicacion)|este (?:articulo|enlace|link|texto))", "anotar"),
    (rf"(?:resume|resumeme|resumir|hazme un resumen de|de que trata|de que habla|de que va) {_ESTO}", "resumir"),
    (rf"(?:traduce|traduceme|traducir|pasa|que dice en espanol) ?{_ESTO}?(?: (?:al|a|en) (espanol|ingles))?|(?:traducelo|pasalo) (?:al|a) (espanol|ingles)", "traducir"),
    (rf"(?:explicame|explica|que significa|que quiere decir|ayudame con) {_ESTO}", "explicar"),
    (rf"(?:corrige|corrigeme|revisa la ortografia de|quita(?:le)? las faltas a) {_ESTO}|corrigelo|(?:corrige|revisa) (?:la|mi) ortografia", "faltas"),
    (rf"(?:mejora|mejorame|redacta mejor|escribe mejor) {_ESTO}|mejoralo", "mejorar"),
    (rf"(?:acorta|acortame|haz mas corto|resume mas) {_ESTO}|(?:acortalo|hazlo mas corto)", "acortar"),
    (rf"(?:haz(?:lo)? mas formal|ponlo mas formal)(?: {_ESTO})?", "formal"),
    (r"(?:desliza(?:te|me|r)?|baja(?:le)?|scrollea|scroll|recorre|sigue) (?:(?:hacia|para|la pagina|en la pagina|un poco) ?)*(?:abajo|la pagina|mas abajo)|baja (?:un poco )?(?:la|esta) pagina", "abajo"),
    (r"(?:desliza(?:te|me|r)?|sube(?:le)?|scrollea|recorre|regresa) (?:(?:hacia|para|la pagina|en la pagina|un poco) ?)*(?:arriba|mas arriba)|sube (?:un poco )?(?:la|esta) pagina", "arriba"),
    (r"(?:aparece(?:te)?|muestrate|asomate|ponte encima|sal(?:te)? encima|abre(?:te)? (?:el |tu |en )?(?:modo )?(?:asistente|encima|flotante|modo flotante)(?: (?:en|de) pantalla)?|(?:asistente|bark) encima|modo (?:asistente|flotante))", "salir"),
    (r"(?:quitate|escondete|cierrate de encima|quitate de (?:encima|la pantalla|ahi))", "quitarse"),
)]
_TOCA = re.compile(r"(?:presiona|pica(?:le)?|pulsa|oprime|aprieta|dale (?:clic|click)|haz (?:clic|click)|toca)(?: (?:en |a |al )?(?:el |la )?(?:boton|opcion|enlace|pestana)(?: (?:de|que dice))?| (?:en )?donde dice|(?<=clic|lick) (?:en|a|al)(?: el| la)?) (.{2,50})")

#: Con palabras de sobra para no confundirse con otra orden (letras del clip, un correo nuevo…).
NOMBRE = {"qr": "Leo el código.", "leer": "Te lo leo.", "salir": "Aquí estoy.", "quitarse": "Va.", "abajo": "Va.", "arriba": "Va."}


def entender(texto: str) -> tuple[str, str] | None:
    """(acción, con qué) de una frase ya sin acentos ni mayúsculas."""
    if not texto or len(texto) > 110 or texto in ("pasa", "traduce", "traducir"):
        return None
    for regla, accion in REGLAS:
        m = regla.fullmatch(texto)
        if m:
            return accion, next((g for g in m.groups() if g), "") if m.re.groups else ""
    m = _TOCA.fullmatch(texto)
    return ("tocar", m[1].strip()) if m else None


def orden(mensaje: str, texto: str, original):
    r = entender(texto)
    return ("bark_encima", {"accion": r[0], "con": r[1]}) if r else None


@R.herramienta("encima", "Bark aparece sobre el programa que la persona está usando y hace algo con lo que se ve: accion = salir, qr, leer, copiar, codigo, enlaces, resumir, traducir, explicar, faltas, mejorar o anotar",
               alias=("asistente_encima", "leer_pantalla"), palabras=("pantalla", "encima", "qr", "seleccionado", "esto"))
def bark_encima(accion: str = "salir", con: str = "") -> str:
    from conectores import ventanas
    from nucleo import mirada
    if not mirada.ES_WINDOWS:
        return "Eso solo funciona en Windows."
    ventanas.encima(0, accion, con)
    return NOMBRE.get(accion, "Lo veo.")
