"""Lo que se ve en pantalla puede ser largo; lo que Bark dice en voz alta es corto y casi siempre ya está grabado.

«Aplicación 'Spotify' abierta correctamente.» → «Abriendo Spotify.»
"""

from __future__ import annotations

import re

_N = r"['«]?([^'»\n]{1,60}?)['»]?"
#: (cómo empieza o es la respuesta, lo que se dice). Se prueban en orden y la respuesta completa debe encajar.
DICHOS = [(re.compile(a, re.I | re.S), b) for a, b in [
    (rf"Aplicaci[oó]n {_N} abierta correctamente\.?", r"Abriendo \1."),
    (rf"Abr[ií] ['«]([^'»\n]{{1,60}})['»] (?:encontrada en|usando).*", r"Abriendo \1."),
    (rf"Abr[ií]:? (?:[a-z]:[\\/]|/).*", "Aquí está."),
    (rf"Abr[ií] ['«]([^'»\n]{{1,60}})['»]\.?", "Aquí está."),
    (r"Abro tu archivo .*", "Abro tu archivo."),
    (r"Hay una versi[oó]n nueva: .*", "Hay una versión nueva. Te abro la página para instalarla."),
    (r"Listo\. Cuando me digas «.*", "Listo, ya me lo aprendí."),
    (r"Abr[ií] la carpeta .*", "Aquí está la carpeta."),
    (r"Abr[ií] la configuraci[oó]n de .*", "Te abro los ajustes."),
    (rf"Cerr[eé] {_N}(?: \(.*\)| .*)?\.?", r"Cerré \1."),
    (r"No encontr[eé] un proceso activo que .*|No se pudo cerrar una instancia .*", "Ese programa no está abierto."),
    (r"No encontr[eé] una forma de abrir .*|No se encontr[oó] la aplicaci[oó]n .*", "No encontré ese programa."),
    (r"Encontr[eé] la aplicaci[oó]n, pero no pude abrirla.*", "Encontré el programa, pero no abre."),
    (r"Encontr[eé] varias opciones para .*|Hay varias carpetas parecidas.*|Encontr[eé] esto \(di .*", "Encontré varias. Dime cuál quieres."),
    (r"Encontr[eé] estas opciones\. .*", "Encontré varios archivos. Dime cuál abro."),
    (r"Encontr[eé] estas canciones\. .*", "Encontré varias canciones. Dime cuál pongo."),
    (r"No encontr[eé] archivos.*|No encontr[eé] nada parecido a .*", "No encontré ese archivo."),
    (r"No encontr[eé] ninguna carpeta .*", "No encontré esa carpeta."),
    (r"No encontr[eé] canciones .*", "No encontré esa canción."),
    (r"Se solicit[oó] abrir el navegador.*", "Te abrí el navegador."),
    (r"Busqu[eé] «.*", "Aquí está lo que encontré."),
    (r"Volumen subido.*", "Subí el volumen."),
    (r"Volumen bajado.*", "Bajé el volumen."),
    (r"Dej[eé] el volumen en aproximadamente (\d+) ?%\.?", r"Volumen al \1 por ciento."),
    (r"Altern[eé] el silencio del volumen\.?", "Listo."),
    (r"Brillo ajustado a (\d+) ?%\.?", r"Brillo al \1 por ciento."),
    (r"Esta pantalla no permite cambiar el brillo.*", "Esta pantalla no me deja cambiar el brillo."),
    (r"Comando ['«]?[\w ]+['»]? enviado a Spotify\.?", "Listo."),
    (r"Sonando en Spotify: .*", "Sonando en Spotify."),
    (r"Dej[eé] «.*» en el buscador de Spotify.*|La busqu[eé] en Spotify, pero .*", "La busqué en Spotify. Dale clic para que suene."),
    (r"Se envi[oó] Ctrl\+W .*", "Cerré la pestaña."),
    (r"Listo, te aviso en (.{1,30}?) \(a las .*", r"Te aviso en \1."),
    (r"Cancel[eé] \d+ temporizador\(es\)\.?", "Cancelé el temporizador."),
    (r"Temporizadores activos:.*", "Aquí están tus temporizadores."),
    (r"Captura guardada en.*", "Guardé la captura."),
    (r"Documento Word creado correctamente.*", "Tu documento está listo."),
    (r"Convert[ií] .*", "Listo, ya lo convertí."),
    (r"Copi[eé] \d+ caracteres al portapapeles\.?", "Copiado."),
    (r"Anotado: «.*", "Anotado."),
    (r"Agregu[eé] a pendientes: .*", "Agregado a tus pendientes."),
    (r"No tienes pendientes\..*", "No tienes pendientes."),
    (r"No tienes notas.*", "No tienes notas."),
    (r"Listo, tach[eé]: .*", "Un pendiente menos."),
    (r"Guard[eé] este recuerdo local: .*", "Anotado, lo voy a recordar."),
    (r"Limpieza terminada: .*", "Terminé la limpieza."),
    (r"Encontr[eé] \d+ aplicaciones.*", "Aquí están tus programas."),
    (r"Encontr[eé] estos juegos .*", "Aquí están tus juegos."),
    (r"Archivos recientes:.*", "Aquí están tus archivos recientes."),
    (r"Ventanas abiertas:.*", "Aquí están tus ventanas."),
    (r"Habilidades guardadas:.*", "Aquí están tus habilidades."),
    (r"Todo est[aá] actualizado .*", "Todo está actualizado."),
    (r"Mand[eé] a imprimir .*", "Ya se está imprimiendo."),
    (r"Mand[eé] .* a la Papelera de reciclaje\.?", "Lo mandé a la papelera."),
    (r"Cambi[eé] a .*", "Aquí está."),
    (r"Este equipo no tiene bater[ií]a.*", "Esta PC no usa batería."),
    (r"Resultado: (-?[\d.,]+)\.?", r"Son \1."),
]]

#: Frases sueltas que ya decía Bark en la PC, tal cual.
FRASES = """Cargando.
Con batería.
Apagaré el equipo en treinta segundos.
Reiniciaré el equipo en treinta segundos.
Di «cancela el apagado» para detenerlo.
Bloqueé la sesión.
Mostré el escritorio.
No encontré ventanas abiertas.
¿Qué anoto?
¿Qué pendiente agrego?
¿Sí?
Autorizado.
Acción cancelada.
No te entendí. Di sí para autorizar o no para cancelar.
No escuché una respuesta clara; la acción se cancela.
¿Lo autorizas? Responde sí o no.
Cancelé el apagado programado.
No había un apagado programado.
No había temporizadores activos.
No hay temporizadores activos.
Dime en cuántos minutos quieres el aviso.
Dejo de escuchar. Tócame cuando me necesites.
Te dejé el detalle en pantalla.
El resto está en pantalla.
Te dejé el código en pantalla.
No pude hacerlo. Te dejé el detalle en pantalla.
Aquí está el editor.
Abro tu archivo.
Aquí está la ventana de Spotify.
Abre Spotify y vuelve a pedírmelo.
Ya tienes la última versión.
Hay una versión nueva. ¿La instalo?
Estoy bajando la versión nueva.
Listo, ya me actualicé. Ciérrame y ábreme.
No pude actualizarme. Todo sigue como estaba.
Revisando tus archivos.
Guardado.
Guardé una copia.
No hay internet.
Aquí están mis respuestas.
Aquí está mi centro de herramientas.
Es la hora.
Ya está abierto.
Encontré una falta.
No encontré faltas.
Ya lo corregí.
¿Qué archivo abro?
Elige tus fotos y las hago PDF.
Tu PDF está listo.
¿Qué canción pongo?
Sonando en Spotify.
La busco en Spotify.
Estoy buscando la canción.
Estoy pensando.
Dame un momento.
Ya casi.""".split("\n")

#: Principios que se juntan con un nombre: «Abriendo» + «Blender.»
INICIOS = ["Abriendo", "Batería al", "Cerré", "Te aviso en", "Volumen al", "Brillo al", "Necesito tu permiso para", "Pongo"]

#: Programas que casi todos abren; los demás los dice la síntesis.
PROGRAMAS = """Word|Edge|Firefox|Opera|Brave|Paint|Visual Studio Code|Visual Studio|Android Studio|NetBeans|IntelliJ|Eclipse|Roblox Studio|Unity|Blender|OBS|OBS Studio|VLC|Epic Games|Bloc de notas|Explorador de archivos|Administrador de tareas|Panel de control|PowerShell|Terminal|Símbolo del sistema|Photoshop|Illustrator|Premiere|Zoom|Git Bash|Postman|Docker|Audacity|Figma|Notion|Access|OneNote|Microsoft Store|WhatsApp|Google Chrome|Calculadora|Recortes|Fotos|Correo|Xbox|Riot Client|League of Legends|Valorant|Fortnite|Minecraft Launcher|MySQL Workbench|XAMPP|Stitch|Bluestacks|El editor|Spotify|Discord|Steam""".split("|")


def para_decir(respuesta: str) -> str:
    """La respuesta corta que se dice; si no hay una, la misma."""
    t = str(respuesta or "").strip()
    for patron, corto in DICHOS:
        m = patron.fullmatch(t)
        if m:
            return _tiempos(m.expand(corto))
    if len(t) > 90 and re.match(r"(?:Error al|No pude|No se pudo)\b", t):
        return "No pude hacerlo. Te dejé el detalle en pantalla."
    return _tiempos(t)


_MESES = "enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre".split()


def _tiempos(t: str) -> str:
    """«5 min» → «5 minutos»; «31/12/2026» → «31 de diciembre de 2026»."""
    t = re.sub(r"\b(\d{1,2})/(\d{1,2})/(\d{4})\b", lambda m: f"{int(m[1])} de {_MESES[int(m[2]) - 1]} de {m[3]}" if 1 <= int(m[2]) <= 12 else m[0], t)
    t = t.replace("Quedan unos ", "Te quedan ")
    for corto, uno, varios in (("h", "hora", "horas"), ("min", "minuto", "minutos"), ("s", "segundo", "segundos")):
        t = re.sub(rf"\b(\d+(?:\.\d+)?) {corto}\b", lambda m: f"{'una' if uno == 'hora' else 'un'} {uno}" if m[1] == "1" else f"{m[1]} {varios}", t)
    return t
