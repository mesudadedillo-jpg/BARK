"""Pedir la limpieza con palabras: «libera espacio», «busca archivos repetidos», «¿por qué está lenta mi compu?»."""

from __future__ import annotations

import re

from conectores.registro import REGISTRO

R = REGISTRO
R.conector("limpieza", "Limpieza de la PC", "Qué ocupa tu disco y qué frena tu PC: repetidos, pesados, capturas, instaladores, temporales y programas que arrancan solos. Tú eliges qué se borra.")

_VER = "(?:busca|buscame|buscar|encuentra|encuentrame|muestra|muestrame|ensename|ver|dime|checa|revisa|quiero ver|abre|abreme|que|cuales son|cuales|donde estan|hay|tengo)"
_BORRA = "(?:borra|borrame|borrar|elimina|eliminame|eliminar|quita|quitame|quitar|limpia|limpiame|limpiar|deshazte de|tira|quiero borrar|quiero eliminar|ayudame a borrar)"
_HACE = f"(?:{_VER}|{_BORRA})"
_ART = "(?:(?:todos|todas|mis|mi|los|las|el|la|unos|unas|de|si|que|algunos|algunas|un|una|hay|tengo|cuales|son|cuantos|cuantas|esos|esas) )*"
_PC = "(?:pc|compu|computadora|computador|laptop|lap|equipo|ordenador|windows|disco(?: duro)?|almacenamiento|maquina)"
_LENTA = "lent[oa]|lentisima|alentad[oa]|trabad[oa]|traba|trabando|pasmad[oa]|pasma|cicl[ao]|ciclad[oa]|congelad[oa]|congela|atorad[oa]|pegad[oa]|lague[oa]|laguead[oa]|laguea|con lag|tarda(?:ndo)?(?: (?:mucho|demasiado|en .*))?|no responde"
_FIN = f"(?: (?:del?|en|de|que tengo|que hay|hay|tengo|guardad[oa]s|viej[oa]s|(?:el|mi|la|este|esta) {_PC}|{_PC}|por favor|para borrar(?:los|las)?|para liberar espacio))*"

REGLAS: list[tuple[re.Pattern, str]] = [(re.compile(r), a) for r, a in (
    (rf"{_HACE} {_ART}(?:(?:archivos|fotos|imagenes|videos|documentos|canciones|cosas) )?(?:repetid[oa]s|duplicad[oa]s|iguales){_FIN}|(?:archivos|fotos|videos)? ?(?:repetid[oa]s|duplicad[oa]s)", "repetidos"),
    (rf"{_HACE} {_ART}(?:(?:archivos|cosas|videos|documentos) )?(?:(?:mas |muy )?(?:pesad[oa]s|grandes)|gigantes|enormes|que (?:mas )?(?:pesan|ocupan)(?: (?:mas|mucho|mas espacio|mucho espacio|espacio))?){_FIN}|que (?:me |mas |esta )*(?:ocupa|ocupando|llena|llenando|quita) (?:(?:mas|tanto|mucho|el|mi) )*(?:espacio|disco|almacenamiento){_FIN}|que (?:archivos|cosas|videos) (?:pesan|ocupan) mas{_FIN}|(?:archivos|videos) (?:mas )?(?:pesados|grandes)", "pesados"),
    (rf"{_HACE} {_ART}(?:capturas(?: de pantalla)?|screenshots|pantallazos){_FIN}", "capturas"),
    (rf"{_HACE} {_ART}(?:(?:archivos|fotos|videos|imagenes|audios|cosas) )+(?:de|del|por) whatsapp{_FIN}|limpia (?:el )?whatsapp", "whatsapp"),
    (rf"{_BORRA} {_ART}(?:descargas|carpeta de descargas){_FIN}|vacia (?:las |mis )?descargas", "descargas"),
    (rf"{_HACE} {_ART}(?:instaladores|descargas a medias){_FIN}", "instaladores"),
    (rf"{_BORRA} {_ART}(?:fotos|imagenes){_FIN}", "fotos"), (rf"{_BORRA} {_ART}videos{_FIN}", "videos"), (rf"{_BORRA} {_ART}(?:audios|grabaciones){_FIN}", "audios"), (rf"{_BORRA} {_ART}(?:documentos|archivos|pdfs?){_FIN}", "documentos"),
    (rf"(?:{_VER}|{_BORRA}|desactiva|apaga|elige) {_ART}(?:programas|apps|aplicaciones) (?:(?:que )?(?:se )?(?:arrancan|abren|inician)(?: solos| solas)?(?: al (?:prender|encender|iniciar)(?: (?:la|mi) {_PC})?)?|de (?:inicio|arranque))", "arranque"),
    (rf"(?:saca|quita|quitale|borra|borrale|tira|limpia|elimina|busca) (?:toda )?(?:la |el |los )?(?:basura|chatarra|cochinero|sobras) (?:a|al|de|del|en) (?:la |mi |el |este |esta )?{_PC}|{_VER} {_ART}(?:temporales|archivos temporales|archivos basura){_FIN}|que puedo borrar{_FIN}|que me sugieres borrar", "basura"),
    (rf"(?:(?:por ?que|porque|que tiene|que le pasa a|sabes por ?que) )(?:.* )?(?:(?:mi |la |el |esta |este )?{_PC} )?(?:esta |anda |va |se siente |se pone |es |se |tan |muy )*(?:{_LENTA})(?: .*)?|(?:mi |la |el |esta |este )?{_PC} (?:me )?(?:esta |anda |va |ya esta |se siente |se pone |se |ya se |siempre )*(?:muy |bien |todo |super |demasiado |tan )*(?:{_LENTA})(?: .*)?|(?:que |que cosa )(?:esta |me esta )?(?:hace|pone|frena|frenando|alentando) (?:lenta )?(?:a |al )?(?:la |mi |el |esta )?{_PC}(?: lenta)?|(?:esta|anda|va) (?:muy |bien |super )?(?:{_LENTA}) (?:mi|la|el|esta) {_PC}", "estado"),
    (rf"(?:limpia(?:r|me)?|limpieza|haz(?:me)? (?:una )?limpieza|dale (?:una )?limpieza)(?: (?:de|del|al?|en|a fondo|general|profunda|completa|un poco|bien|el|la|mi|este|esta|{_PC}))*|(?:abre|abreme|ver) (?:la )?limpieza|(?:libera(?:r|me)?|hazme|recupera|consigue|necesito|quiero|falta|me falta|ocupo) (?:mas |un poco de |algo de )?(?:espacio|almacenamiento){_FIN}"
     rf"|(?:mi |el |la |este |esta )?{_PC} (?:esta |anda |ya esta )?(?:muy |bien |todo |casi )?llen[oa]|disco (?:duro )?(?:esta )?saturado|(?:ya )?(?:no )?(?:me )?(?:queda|cabe|tengo) (?:nada|mas espacio|espacio){_FIN}", ""),
)]
#: Lo que otra parte de Bark ya hace al pedirlo así.
_NO = re.compile(r"(?:que|cuales|revisa|ver|dime|limpia|limpiar|limpiame) *(?:los |mi |el |la )?(?:whatsapp|historial|memoria|portapapeles|chat|ram)?")

DICE = {"repetidos": "Busco los repetidos comparando su contenido.", "pesados": "Estos son los que más pesan.", "capturas": "Aquí están tus capturas, las más viejas primero.", "descargas": "Aquí están tus descargas.", "basura": "Esto es lo que sobra. Tú marcas qué se va.",
        "arranque": "Estos programas arrancan solos. Apaga los que no uses.", "estado": "Reviso qué la frena.", "": "Aquí está lo que ocupa tu disco. Tú eliges qué se va."}


def entender(texto: str) -> str | None:
    if not texto or len(texto) > 90 or _NO.fullmatch(texto) and texto not in ("limpia", "limpiar", "limpiame"):
        return None
    return next((a for r, a in REGLAS if r.fullmatch(texto)), None)


def orden(mensaje: str, texto: str, original):
    r = entender(texto)
    return None if r is None else ("abrir_limpieza", {"que": r} if r else {})


@R.herramienta("limpieza", "Abre la limpieza de la PC, donde la persona elige qué borrar; que = repetidos, pesados, capturas, descargas, instaladores, whatsapp, fotos, videos, audios, documentos, basura, arranque, estado o vacío",
               alias=("limpieza", "liberar_espacio", "archivos_repetidos"), palabras=("limpia", "espacio", "repetidos", "pesados", "lenta", "basura", "disco"))
def abrir_limpieza(que: str = "") -> str:
    from conectores import ventanas
    que = que if que in DICE or que in ("instaladores", "whatsapp", "fotos", "videos", "audios", "documentos") else ""
    ventanas._pagina("limpieza" + (f"/{que}" if que else ""))
    return DICE.get(que, "Elige los que ya no quieras.")
