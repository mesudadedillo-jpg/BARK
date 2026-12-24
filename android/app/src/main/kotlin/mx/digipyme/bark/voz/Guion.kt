package mx.digipyme.bark.voz

import mx.digipyme.bark.cerebro.Modulos
import mx.digipyme.bark.cerebro.Respuestas
import mx.digipyme.bark.cerebro.Saber
import mx.digipyme.bark.texto.Numeros
import mx.digipyme.bark.texto.Texto

/** Todo lo que se graba por adelantado. herramientas/voces/ lo pasa a clips.bin, y una prueba revisa que no falte nada. */
object Guion {
    /** [texto] con su signo final: «ocho,» suena a que sigue algo; «ocho.» suena a final. */
    data class Linea(val clave: String, val texto: String, val ingles: String = "")

    private val FIJAS = listOf(
        "Dime.", "Va, no lo hago.", "Déjame pensar.", "Abriendo", "Te abro", "Listo.", "Va.", "Hecho.", "No tengo nada que repetir.",
        "Dejo de escuchar. Tócame cuando me necesites.", "Me apago. Tócame cuando me necesites.", "No escucho por", "Vuelvo en",
        "Linterna encendida.", "Linterna apagada.", "Este teléfono no tiene linterna.", "La cámara está ocupada y no pude usar la linterna.",
        "Volumen en silencio.", "Volumen al", "por ciento", "por ciento.", "El modo No molestar no me deja cambiar el volumen.",
        "Volumen de la alarma al", "Volumen del timbre al", "Volumen de las notificaciones al", "Volumen de la llamada al", "Todo el volumen al", "Brillo al", "Volumen de la alarma en silencio.", "Volumen del timbre en silencio.", "Volumen de las notificaciones en silencio.", "Volumen de la llamada en silencio.",
        "Listo, el teléfono ya suena.", "Listo, en vibrador.", "Listo, en silencio.", "Lo dejé en vibrador. Para silencio total me falta un permiso, está en Ajustes.", "No molestar encendido.", "No molestar apagado.",
        "Para eso me falta el permiso de No molestar.", "Para el brillo me falta un permiso.", "Para cerrar tus apps me falta el permiso de accesibilidad.", "Para borrarlas me falta el permiso de notificaciones.", "Para eso me falta el permiso de accesibilidad.", "Actívalo en mis Ajustes, en «Permisos opcionales».",
        "Listo, cerré tus apps abiertas.", "No encontré el botón de cerrar todo en este teléfono.", "Listo, borré tus notificaciones.", "Android no me dejó borrarlas. Intenta otra vez.", "Listo, salí de la app.", "Android no me dejó.", "Te abrí el menú de apagado. Tú eliges.",
        "Te abrí el navegador. Toca el cuadrito con el número, luego los tres puntos, y ahí está cerrar todas las pestañas. Android no me deja tocarlo por ti.", "Cámara lista. Tú disparas.", "Te abro el teléfono.", "No escucho por un momento.", "¿En qué ciudad estás?", "Listo, tu ciudad es",
        "Pausado.", "Siguiente.", "Anterior.", "No escucho nada sonando.", "Va, te la pongo.", "Va, pongo música.", "Sigue la música.", "Ahí va.",
        "No tienes Spotify instalado.", "No encontré esa app.", "Aquí están mis ajustes.", "Te abro los ajustes.", "Te abro los ajustes de Wi-Fi.",
        "Te abro los ajustes de Bluetooth.", "Te abro los ajustes de pantalla.", "Te abro el modo avión.", "Te abro los datos móviles.", "Te abro la ubicación.", "Te abro No molestar.", "Te abro tus alarmas.",
        "Android no me deja cambiarlo por ti, así que ahí lo mueves tú.", "Desbloquea el teléfono para verlo.",
        "Android no me dejó abrirlo desde atrás. Te dejé una notificación. En Ajustes te digo cómo quitar ese paso.",
        "Tienes", "de batería.", "de batería y está cargando.", "Te quedan", "gigas libres de", "gigas libres.",
        "Temporizador de", "Le pedí a tu reloj una alarma para", "Te recuerdo", "No tengo nada programado.", "Falta", "Faltan", "para la alarma.", "para el temporizador.", "para el recordatorio.",
        "Cancelado.", "Terminó tu temporizador.", "Tienes un recordatorio.", "¿De cuánto tiempo?", "¿A qué hora pongo la alarma?", "¿A qué hora te lo recuerdo?", "¿Qué te recuerdo y a qué hora?", "¿Qué le digo?", "¿Qué anoto?",
        "Anotado.", "Anotado:", "Agregado a tus pendientes.", "Nota borrada.", "No tienes notas.", "No tienes pendientes. Bien ahí.", "Todavía no me has pedido recordar nada.", "Lo voy a recordar.", "Eso ya lo sabía.", "Olvidado.",
        "Tienes una nota:", "Tienes un pendiente:", "notas.", "pendientes.", "Eso es privado. Desbloquea el teléfono y te lo digo.", "No encontré nada que coincida.",
        "Eso todavía no lo sé hacer en el teléfono.", "Esa cuenta no la puedo hacer.", "Algo falló y no pude terminar.",
        "Puedo abrir apps, poner música, alarmas, temporizadores y recordatorios, mover el volumen y la linterna, tomar notas y pendientes, hacer cuentas, y decirte el clima, el dólar, las noticias y lo que sepa Wikipedia.",
        "Eso no lo sé. ¿Lo busco en Google?", "¿Lo busco en Google?", "Lo busco en Google.", "Lo busco en YouTube.", "Lo busco en Maps.",
        "No hay internet para eso.", "No hay internet. Lo último que supe:", "Los datos en vivo están apagados en Ajustes.", "La fuente no respondió. Intenta en un momento.", "No encontré esa ciudad.", "¿En qué ciudad estás?", "No encontré nada sobre eso.", "No entendí bien. ¿Me lo repites?",
        "Ahora hay", "Ahora está", "grados", "grados.", "grado", "grado.", "y", "y se sienten como", "Hoy", "Mañana", "Pasado mañana", "llega a", "y baja a", "con", "Va a llover, probablemente.", "Puede que llueva.", "No parece que vaya a llover.",
        "de probabilidad de lluvia.", "Lleva paraguas.", "Hace frío: abrígate.", "Hace calor: toma agua.", "Humedad del", "Viento de", "kilómetros por hora.", "Hoy no parece que vaya a llover.", "Mañana no parece que vaya a llover.",
        "Hoy puede que llueva:", "Mañana puede que llueva:", "Hoy es muy probable que llueva:", "Mañana es muy probable que llueva:", "El sol sale", "El sol se mete", "a las", "a la",
        "El índice de rayos ultravioleta llega a", "Usa protector solar.", "La calidad del aire es buena.", "La calidad del aire es regular.", "La calidad del aire es mala.", "La calidad del aire es muy mala.",
        "El dólar está a", "El euro está a", "pesos", "pesos.", "peso", "centavos.", "con", "son", "son,", "dólares.", "dólares", "euros.", "euros", "más o menos.", "El bitcoin está en", "El ethereum está en",
        "En las últimas veinticuatro horas no hubo sismos fuertes en México.", "El más reciente fue de magnitud", "hace", "Lo más reciente:", "Esto dicen las noticias:", "La demás están en pantalla.", "Las demás están en pantalla.", "Te dejé el resto en pantalla.",
        "Según Wikipedia:", "Son", "Es", "Hoy es", "Mañana es", "Ayer fue", "de", "del", "punto", "menos", "cero", "En", "son las", "es la",
        "días.", "días", "día", "un día", "un día.", "para Navidad.", "para Año Nuevo.", "para el Día de Muertos.", "¡Hoy es!", "horas.", "horas", "una hora", "una hora.", "minutos.", "minutos", "un minuto", "un minuto.", "segundos.", "segundos", "un segundo.",
        "Salió cara.", "Salió cruz.", "Salió el", "Yo digo que sí.", "Yo digo que no.", "Mucho gusto.", "Te llamas", "No me has dicho cómo te llamas.", "Te digo",
        "No sé cómo se dice eso. ¿Lo busco en Google?", "La capital de", "Cuarto.", "y media", "y cuarto", "y media.", "y cuarto.", "en punto.",
        "de la madrugada", "de la mañana", "de la tarde", "de la noche", "de la madrugada.", "de la mañana.", "de la tarde.", "de la noche.",
        "¿Cancelo el temporizador?", "¿Borro todas tus notas?", "¿Te llamo?", "millón", "millones", "un millón", "mil", "mil.", "millones.", "por", "entre", "igual a",
        "kilómetros.", "kilómetros", "metros.", "metros", "centímetros.", "millas.", "pies.", "pulgadas.", "kilos.", "gramos.", "libras.", "onzas.", "litros.", "mililitros.", "galones.", "tazas.", "cucharadas.", "gigas.", "megas.", "años.", "semanas.", "meses.",
        "Ya marqué el número. Tú tocas llamar.", "Te dejé el mensaje escrito. Tú tocas enviar.", "No tengo ese número. Elige tú el chat.", "Mi voz tardará un poco la primera vez.",
        "Hola, soy Bark. Así sueno en tu teléfono.", "Hola, soy Bark.", "No te oí nada.", "Prueba uno, dos, tres.",
    )
    private val CIELO = listOf("despejado", "casi despejado", "medio nublado", "nublado", "con niebla", "con llovizna", "lloviendo", "lloviendo fuerte", "con lluvia helada", "nevando", "con chubascos", "con tormenta", "con tormenta y granizo")
    private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    /** Nombres de apps comunes, para que «Abriendo Spotify» suene completo. */
    private val APPS = listOf("WhatsApp", "Spotify", "YouTube", "Facebook", "Instagram", "TikTok", "Messenger", "Telegram", "Gmail", "Chrome", "Google", "Maps", "Netflix", "Cámara", "Galería", "Fotos", "Google Fotos", "Teléfono", "Mensajes",
        "Contactos", "Reloj", "Calculadora", "Calendario", "Configuración", "Ajustes", "Archivos", "Música", "Play Store", "Google Play Store", "Drive", "Discord", "X", "Twitter", "Pinterest", "Snapchat", "Uber", "Uber Eats", "DiDi", "Rappi", "Mercado Libre", "Mercado Pago",
        "Amazon", "Amazon Shopping", "BBVA México", "Banco Azteca", "Nu", "Zoom", "Meet", "Teams", "Classroom", "Duolingo", "Roblox", "Free Fire", "Minecraft", "Clash Royale", "Clima", "Notas", "Grabadora", "Linterna", "Steam", "Twitch", "ChatGPT", "Claude", "Gemini", "CapCut", "Canva", "GitHub", "LinkedIn", "Shein", "Temu", "Disney+", "HBO Max", "Max", "Prime Video", "YouTube Music", "Waze", "Shazam", "Word", "Excel", "PowerPoint", "Outlook", "Seguridad", "Temas", "Explorador", "Mi Remote", "Video", "Radio FM", "Brújula", "Escáner", "Traductor", "Lens", "Threads", "Kwai")

    fun lineas(respuestas: Respuestas, saber: Saber): List<Linea> {
        val r = LinkedHashMap<String, Linea>()
        fun pon(t: String) { val k = Clips.clave(t); if (k.isNotEmpty()) r.getOrPut(k) { Linea(k, if (t.last().isLetterOrDigit() || t.last() == '+') "$t," else t) } }
        fun frases(t: String) { for (f in FRASE.findAll(Texto.paraVoz(t))) pon(f.value.trim()) }
        FIJAS.forEach { if (it.last().isLetterOrDigit() || it.count { c -> c in ".?!" } == 1 && it.last() in ".?!") pon(it) else if (it.last() in ":,") pon(it) else frases(it) }
        for (c in CIELO) { pon(c); pon("$c.") }
        for (n in 0L..100L) { val p = Numeros.palabra(n); pon(p); pon("$p."); }
        for (n in 1L..9L) { val c = if (n == 1L) "ciento" else Numeros.palabra(n * 100); pon(c); pon("$c.") }
        for (p in listOf("un", "una", "veintiún", "treinta y un", "cuarenta y un", "cincuenta y un")) { pon(p); pon("$p.") }
        for (n in 2L..9L) pon("y ${Numeros.palabra(n)}")
        for (n in 1L..12L) { val h = if (n == 1L) "es la una" else "son las ${Numeros.palabra(n)}"; pon(h); val a = if (n == 1L) "a la una" else "a las ${Numeros.palabra(n)}"; pon(a); pon("$a.") }
        for (m in 1L..59L) pon("y ${Numeros.palabra(m)}")
        for (y in 2026L..2030L) pon("de ${Numeros.palabra(y)}.")
        for (d in DIAS) { pon(d); pon("$d."); pon("el $d") }
        for (m in MESES) { pon("de $m"); pon("de $m.") }
        for (a in APPS) pon("$a.")
        for (f in Saber.NOMBRES_FIESTAS) pon("para $f.")
        pon("Águila."); pon("Sol.")
        respuestas.todas().forEach(::frases)
        Modulos.TODOS.forEach { it.frases.forEach(::frases) }
        for ((p, c) in saber.capitales) frases(Saber.capital(p, c))
        for ((p, c) in saber.estados) frases(Saber.capital(p, c))
        for ((es, en) in saber.ingles) { val t = Saber.enIngles(es, en); val k = Clips.clave(t); r[k] = Linea(k, Saber.enIngles(es, "").trim().trimEnd('.'), en) }
        return r.values.toList()
    }

    private val FRASE = Regex("[^.?!]+(?:[.?!]+|$)")
}
