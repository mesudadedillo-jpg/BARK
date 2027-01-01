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
    (r"Significa .*", "Te lo dejé en pantalla."),
    (r"Actualic[eé] .*", "Listo, ya está actualizado."),
    (r"Agend[eé] «.*", "Listo, ya está en tu agenda."),
    (r"Borr[eé] la habilidad .*|Borr[eé] la nota .*|Borr[eé] «.*", "Listo, lo borré."),
    (r"Carpeta creada en: .*", "Hice la carpeta."),
    (r"Conectando a .*", "Me estoy conectando."),
    (r"Cre[eé] (?:[a-z]:[\\/]|/|«).*", "Listo, aquí está tu archivo."),
    (r"Extraje \d+ elementos en .*", "Listo, ya lo descomprimí."),
    (r"Descarga completada en .*", "Ya se descargó."),
    (r"Desinstal[eé] .*", "Listo, lo desinstalé."),
    (r"Instal[eé] .*", "Listo, ya está instalado."),
    (r"Encontr[eé] el archivo, pero no pude abrirlo.*", "Encontré el archivo, pero no abre."),
    (r"Escrib[ií] \d+ caracteres en la ventana activa\.?", "Ya lo escribí."),
    (r"Abr[ií] WhatsApp con .*", "Te abrí el chat. Tú tocas enviar."),
    (r"Prepar[eé] un correo para .*", "Tu correo está listo. Revísalo y tú lo envías."),
    (r"Guard[eé] a .{1,60}\.?", "Guardé el contacto."),
    (r"Mov[ií] a .*", "Lo moví."),
    (r"Copi[eé] a .*", "Hice la copia."),
    (r"Renombr[eé] a .*", "Listo, ya tiene el nombre nuevo."),
    (r"Plan de energ[ií]a cambiado a .*", "Cambié el plan de energía."),
    (r"No conozco el sitio .*", "No conozco esa página. Te la busqué en Google."),
    (r"No encontr[eé] una ventana abierta .*", "No encontré esa ventana."),
    (r"No encontr[eé] la ciudad .*", "No encontré esa ciudad."),
    (r"No tengo a nadie parecido a .*", "No tengo ese contacto."),
    (r"No tengo una b[uú]squeda de archivos reciente.*", "¿Qué archivo busco?"),
    (r"No tengo una b[uú]squeda de canciones reciente.*", "¿Qué canción busco?"),
    (r"No hay conversaciones guardadas .*", "No tengo nada guardado de ese día."),
    (r"No hay recuerdos personales .*", "De eso no me has contado nada."),
    (r"No hay redes Wi-?Fi guardadas.*", "No tengo redes guardadas. Conéctate una vez desde Windows."),
    (r"No pude consultar .*|No pude obtener .*", "No pude consultarlo. Revisa tu internet."),
    (r"No se encontraron resultados para .*|No encontr[eé] noticias.*", "No encontré nada de eso."),
    (r"Elige una opci[oó]n entre 1 y .*|Solo hay \d+ opciones.*", "Ese número no está en la lista."),
    (r"Habilidad «.*», ?guardada.*|Guard[eé] la habilidad .*", "Listo, ya me lo aprendí."),
    (r"IP p[uú]blica: .*", "Te la dejé en pantalla."),
    (r"Listo, te aviso .*", "Listo, yo te aviso."),
    (r"Me quedo .*", "Aquí me quedo."),
    (r"(?:Proyecto ·|Impresoras:|Servidores MCP:|Conectores|Redes Wi-?Fi|Dispositivos|Procesos|Servicios|Elementos de inicio|Noticias).*\n.*", "Te dejé la lista en pantalla."),
]]

#: Frases sueltas que ya decía Bark en la PC, tal cual.
FRASES = """Cargando.
Aquí están tus herramientas de archivos.
Elige los archivos y empiezo.
No encontré ese archivo. Elígelo tú.
No encontré ese archivo. Dime su nombre.
No encontré ninguno de esos.
Voy con tu último PDF.
Voy con tu último Word.
Voy con tu último Excel.
Voy con tu última presentación.
Voy con tu última foto.
Voy con tu último video.
Voy con tu último audio.
Voy con tu último documento.
Lo abro.
Ya lo tengo. Escribe ahí la contraseña.
Así quedarían los nombres. Si te gusta, dale a renombrar.
Los regreso a como estaban.
Lo busco dentro de tus archivos.
No pude copiarlo.
No veo ninguna ventana abierta.
No veo ningún programa abierto.
Listo, en grande.
Listo, la escondí.
A la izquierda. Elige cuál va del otro lado.
A la derecha. Elige cuál va del otro lado.
A la izquierda.
A la derecha.
La cerré. Si había algo sin guardar, te pregunta.
Pegado.
Deshecho.
Todo seleccionado.
Ahí está otra vez.
Recargada.
Más grande.
Más chico.
Revisa la impresora y dale a imprimir.
Aquí está lo que has copiado.
Escoge uno.
Ahí está.
Marca lo que quieras. Queda copiado.
Guardé la captura y la dejé copiada.
No pude tomar la captura.
Le pedí a Windows que grabe esta ventana. Dime «deja de grabar la pantalla» cuando acabes.
Listo. Windows lo guarda en Videos, en la carpeta Capturas.
Listo, en oscuro.
Listo, en claro.
La apago. Mueve el mouse y vuelve.
Aquí está. Revísala y dale a vaciar; eso ya no se recupera.
Dime cómo se va a llamar.
Está vacía.
Esta es la carpeta donde guardo todo.
No entendí la cuenta.
Entre cero no se puede.
Te copié una contraseña segura. Pégala donde la necesites; yo no la guardo.
Corriendo.
No hay un cronómetro corriendo.
No veo ninguna canción sonando.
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
Ya casi.
A ver.
Déjame ver.
Dame un segundo.
Sigo pensando.
Un momento más.
Te escucho.
Dime.
Claro.
Claro que sí.
Por supuesto.
Con gusto.
Enseguida.
Ahora mismo.
Voy.
Voy con eso.
Eso haré.
Ya está.
Ya quedó.
Todo listo.
Hecho.
Listo, ¿algo más?
¿Algo más?
¿En qué te ayudo?
¿Qué hacemos ahora?
¿Seguimos?
¿Cuál quieres?
¿Estás seguro?
¿Lo intento otra vez?
No te escuché bien. ¿Me lo repites?
No entendí. Dímelo de otra forma.
No encontré nada.
No lo sé, pero lo puedo buscar.
¿Lo busco en internet?
Estoy buscando.
Buscando en internet.
Encontré esto.
Esto es lo que encontré.
Aquí tienes.
Te lo dejé en pantalla.
Te dejé la lista en pantalla.
No tengo permiso para eso.
Eso no lo puedo hacer.
Eso necesita internet.
Para eso necesito que elijas un archivo.
¿Con cuál archivo?
Elige el archivo.
Elige los archivos.
Estoy trabajando en tu archivo.
Ya terminé con tu archivo.
Tu archivo está listo.
Tus archivos están listos.
Tu original no se tocó.
Hice una copia, tu original sigue igual.
Ese archivo tiene contraseña.
Ese archivo está dañado.
Ese tipo de archivo no lo abro todavía.
Ese archivo está abierto en otro programa. Ciérralo y lo intento.
No encontré ese archivo.
Los uní en un solo archivo.
Lo dividí en partes.
Lo comprimí.
Le puse contraseña.
Le quité la contraseña.
Le puse la marca de agua.
Numeré las páginas.
Giré las páginas.
Saqué las páginas.
Borré las páginas de la copia.
Saqué el texto.
Saqué las imágenes.
Son iguales.
Hay diferencias. Te las dejé en pantalla.
Aquí están todas mis opciones para archivos.
Modo voz iniciado.
Modo voz terminado.
Modo conversacional activo. Habla naturalmente; responderé cuando detecte que te diriges a mí.
Modo voz activo. Di Bark seguido de tu orden; di Bark salir para terminar.
Quedo en espera. Di Bark despierta cuando me necesites.
No pude usar el micrófono. Te dejé el motivo en pantalla.
Interrumpido. Te escucho.
Va, me callo.
Está bien, no lo hago.
Cancelé el recordatorio.
Tienes un recordatorio.
Ya es hora.
Buen trabajo.
Descansa un poco.
Toma agua.
Queda poca batería. Conéctame.
Batería cargada.
Ya no hay espacio en el disco.
Se fue el internet.
Ya volvió el internet.
Alterné el silencio del volumen.
Elige el archivo y empiezo.
Elige el video y empiezo.
Elige la foto y empiezo.
Cancelado.
No estoy grabando nada.
No estoy haciendo nada de eso.
Listo, dejé de grabar. Ahora lo paso a texto.
Va, a grabar. Avísale a la gente.
Listo, ya está en tu plan.
No lo encontré en tu plan.
No tienes alarmas puestas.
Quité la alarma.
¿A qué hora te aviso?
¿Qué te recuerdo?
¿De qué ciudad?
¿Qué escribo?
¿Qué busco?
No encontré archivos recientes.
No pude leer la batería.
Por seguridad, eso no lo ejecuto.
Ya existe un archivo con ese nombre.""".split("\n")

#: Principios que se juntan con un nombre: «Abriendo» + «Blender.»
INICIOS = ["Procesador al", "Memoria al", "Hoy llega a", "Abriendo", "Batería al", "Cerré", "Te aviso en", "Volumen al", "Brillo al", "Necesito tu permiso para", "Pongo"]

#: Programas que casi todos abren; los demás los dice la síntesis.
PROGRAMAS = """Word|Edge|Firefox|Opera|Brave|Paint|Visual Studio Code|Visual Studio|Android Studio|NetBeans|IntelliJ|Eclipse|Roblox Studio|Unity|Blender|OBS|OBS Studio|VLC|Epic Games|Bloc de notas|Explorador de archivos|Administrador de tareas|Panel de control|PowerShell|Terminal|Símbolo del sistema|Photoshop|Illustrator|Premiere|Zoom|Git Bash|Postman|Docker|Audacity|Figma|Notion|Access|OneNote|Microsoft Store|WhatsApp|Google Chrome|Calculadora|Recortes|Fotos|Correo|Xbox|Riot Client|League of Legends|Valorant|Fortnite|Minecraft Launcher|MySQL Workbench|XAMPP|Stitch|Bluestacks|El editor|Spotify|Discord|Steam""".split("|")


_CLIMA_DICHO = {"parcialmente nublado": "medio nublado", "mayormente despejado": "casi despejado", "lluvia": "lloviendo", "lluvia ligera": "lloviendo", "lluvia moderada": "lloviendo", "lluvia fuerte": "lloviendo fuerte",
                "llovizna": "con llovizna", "chubascos": "con chubascos", "niebla": "con niebla", "tormenta": "con tormenta", "nieve": "nevando", "lluvia helada": "con lluvia helada",
                "llovizna ligera": "con llovizna", "llovizna intensa": "con llovizna", "llovizna helada": "con lluvia helada", "chubascos fuertes": "con chubascos", "nieve ligera": "nevando", "nevada fuerte": "nevando",
                "granizo fino": "con tormenta y granizo", "tormenta con granizo": "con tormenta y granizo", "chubascos de nieve": "nevando"}


def _clima(m) -> str:
    """El pronóstico completo queda en pantalla; en voz alta, lo que uno necesita para salir."""
    ahora, cielo, alta, baja, lluvia = int(m["a"]), m["c"].strip().lower(), int(m["x"]), int(m["n"]), int(m["p"])
    cielo = _CLIMA_DICHO.get(cielo, cielo)
    grados = lambda n: f"{n} grado" if abs(n) == 1 else f"{n} grados"
    t = f"Ahora hay {grados(ahora)}, {cielo}. Hoy llega a {grados(alta)}."
    if baja <= 8 and ahora > baja + 4:
        t += f" Y baja a {grados(baja)}."
    return t + (" Lleva paraguas." if lluvia >= 60 else " Puede que llueva." if lluvia >= 35 else "")


#: Respuestas con varios datos: se dice solo lo importante.
ARMADOS = [(re.compile(a, re.I | re.S), f) for a, f in [
    (r".{2,80}?: (?P<a>-?\d+)°C \(sensación -?\d+°C\), (?P<c>[^,]+), humedad .*? máx (?P<x>-?\d+)°C / mín (?P<n>-?\d+)°C, (?P<p>\d+)% .*", _clima),
    (r"CPU: (?P<a>\d+)% +· +RAM: (?P<b>\d+)% usada.*", lambda m: f"Procesador al {m['a']} por ciento. Memoria al {m['b']} por ciento."),
    (r"(?P<a>\d+) (?:palabras?)[,·].*", lambda m: f"Son {m['a']} palabras."),
]]


def para_decir(respuesta: str) -> str:
    """La respuesta corta que se dice; si no hay una, la misma."""
    t = str(respuesta or "").strip()
    for patron, arma in ARMADOS:
        m = patron.fullmatch(t)
        if m:
            return arma(m)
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
