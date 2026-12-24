package mx.digipyme.bark.cerebro

import mx.digipyme.bark.texto.Numeros
import mx.digipyme.bark.texto.Texto
import java.time.LocalDateTime

/**
 * Resuelve las órdenes comunes al momento, sin pasar por el modelo de lenguaje.
 * Es la misma idea que el enrutador local de la PC, con lo que tiene sentido en un teléfono.
 * Lo que devuelve null se lo queda el modelo.
 */
object Enrutador {
    private const val ABRE = "(?:abre|abreme|abrir|abra|abri|inicia|ejecuta|lanza|entra a|metete a|ve a)"
    private const val PON = "(?:pon|ponme|pone|poner|ponle|activa|programa|crea|agrega|haz|hazme|quiero|necesito|despiertame)"
    private const val PRENDE = "(?:prende|prendeme|prender|enciende|encender|activa|pon)"
    private const val APAGA = "(?:apaga|apagame|apagar|desactiva|quita)"
    private const val ANOTA = "(?:anota|anotame|anotar|apunta|apuntame|escribe|escribeme|toma nota|crea una nota|haz una nota|nueva nota)"
    private const val BUSCA = "(?:busca|buscame|buscar|investiga|googlea)"

    private fun r(p: String) = Regex(p)

    fun interpretar(dicho: String, ahora: LocalDateTime = LocalDateTime.now()): Orden? {
        val crudo = Texto.plano(Texto.quitarLlamado(dicho))
            .replace(r("^(?:oye|a ver|bueno|porfa|por favor|podrias|puedes|me puedes|me podrias|quiero que|necesito que) "), "")
            .replace(r(" (?:por favor|porfa|porfavor)$"), "")
        if (crudo.isEmpty()) return null
        // El dictado suele oír «pone una alarma» por «pon una alarma».
        val t = Numeros.aCifras(crudo).replace(r("^(?:pone|poner|por|con|von|bon) (?=(?:una? |el |la )?(?:alarma|temporizador|recordatorio|cronometro|musica|volumen))"), "pon ")
        return control(t) ?: coloquial(t, ahora) ?: tiempo(t, ahora) ?: listas(t) ?: telefono(t) ?: musica(t) ?: consultas(t) ?: apps(t)
    }

    // ------------------------------------------------------------ callarse, dormir
    private fun control(t: String): Orden? = when {
        t.matches(r("(?:ya )?(?:callate|silencio|calla|detente|para|parale|basta|ya|alto|stop|shh+|cancela|cancelar|olvidalo|nada|dejalo)(?: ya| bark)?")) -> Orden.Callar
        t.matches(r("(?:duermete|suspendete|descansa|apagate|deja de escuchar|no escuches|desactivate|ya no escuches)(?: bark| por favor)?")) -> Orden.Dormir
        r("^(?:deja de escuchar|no escuches|duermete|descansa|pausa la escucha|pausate) (?:por |durante )?(.+)$").find(t) != null ->
            Fechas.duracion(t)?.let { Orden.PausarEscucha(it.first) }
        t.matches(r("(?:que (?:puedes|sabes) hacer.*|ayuda|que comandos .*|para que sirves|como te uso)")) -> Orden.Ayuda
        else -> null
    }

    // ------------------------------------------------------------ como se dice de verdad, sin nombrar la función
    private fun coloquial(t: String, ahora: LocalDateTime): Orden? {
        if (t.matches(r("(?:no veo nada|echame (?:una )?luz|alumbrame|dame luz|(?:aqui )?(?:esta|esta muy|esta bien) oscuro)(?: .*)?"))) return Orden.Linterna(true)
        if (t.matches(r("(?:me |le |lo )?(?:puedes )?(?:baja|bajar|bajarle|bajale)\\b.{0,20}\\b(?:a la musica|a la cancion|al video|a eso|al ruido)|se oye (?:muy|bien) (?:fuerte|alto)"))) return Orden.Volumen("bajar")
        if (t.matches(r("(?:me |le |lo )?(?:puedes )?(?:sube|subir|subirle|subele)\\b.{0,20}\\b(?:a la musica|a la cancion|al video|a eso)|(?:no se oye|se oye (?:muy|bien) (?:bajo|bajito|quedito))(?: .*)?"))) return Orden.Volumen("subir")
        r("^(?:que )?no se me (?:vaya a olvidar|olvide|va a olvidar) (.+?)(?: (?:apuntalo|anotalo|apuntamelo|anotamelo)\\b.*)?$").find(t)?.let { return Orden.Anotar(it.groupValues[1]) }
        r("^quiero (?:abrir|usar|entrar a|ver (?:videos|algo|unos videos|una pelicula|una serie) en) (?:el |la )?(.+)$").find(t)?.let { return Orden.AbrirApp(it.groupValues[1]) }
        if (t.matches(r("(?:me |tengo que |necesito |quiero |hay que )*(?:levantarme|despertarme|despertar|levantar|despiertas|levantas)\\b.*")))
            Fechas.momento(if (t.contains("temprano") && !t.contains(r("de la (?:mañana|madrugada)"))) t.replace(r("(las? \\d{1,2}(?: \\d{2}| y (?:media|cuarto|\\d{1,2}))?)"), "$1 de la mañana") else t, ahora)?.let { return Orden.Alarma(it.cuando, "") }
        return null
    }

    // ------------------------------------------------------------ alarmas, temporizadores, recordatorios
    private fun tiempo(t: String, ahora: LocalDateTime): Orden? {
        if (t.contains(r("\\b(?:cuanto (?:tiempo )?(?:falta|queda|le queda|le falta)|como va el temporizador)\\b"))) return Orden.CuantoFalta(t)
        if (t.matches(r("(?:cancela|quita|borra|elimina|apaga|deten|para) (?:el |la |los |las |mi |mis |todos los |todas las )?(?:temporizador|temporizadores|recordatorio|recordatorios|cronometro|avisos?)\\b.*"))) return Orden.CancelarAvisos(t)
        if (t.matches(r("(?:cancela|quita|borra|elimina|apaga|muestrame|ver|abre) (?:el |la |los |las |mi |mis |todas las )?alarmas?\\b.*"))) return Orden.AbrirAjustes("alarmas")

        if (t.contains(r("\\b(?:temporizador|cronometro|timer|cuenta regresiva)\\b")) || t.matches(r("(?:avisame|despiertame|cuenta) (?:en|dentro de) .+"))) {
            val (s, resto) = Fechas.duracion(t) ?: return Orden.Preguntar("¿De cuánto tiempo?", "pon un temporizador de ")
            val nombre = r("\\b(?:para|que se llame|llamado) (?!$)(.+)$").find(resto)?.groupValues?.get(1).orEmpty()
            return Orden.Temporizador(s, nombre.replace(r("\\b(?:temporizador|de)\\b"), "").trim())
        }
        if (t.contains(r("\\balarma\\b")) || t.matches(r("(?:despiertame|levantame) .+"))) {
            val m = Fechas.momento(t, ahora) ?: return Orden.Preguntar("¿A qué hora pongo la alarma?", "pon una alarma a ")
            val nombre = r("\\b(?:para|llamada|que diga|con el nombre(?: de)?) (?!las?\\b)(.+)$").find(m.resto)?.groupValues?.get(1).orEmpty()
            return Orden.Alarma(m.cuando, nombre)
        }
        r("^(?:recuerdame|recordarme|recuerda me|haz(?:me)? (?:un )?recordatorio|pon(?:me)? (?:un )?recordatorio|crea (?:un )?recordatorio|avisame)\\b ?(.*)$").find(t)?.let { c ->
            val cuerpo = c.groupValues[1].replace(r("^(?:que|de|para) (?!las?\\b)"), "")
            if (cuerpo.isBlank()) return Orden.Preguntar("¿Qué te recuerdo y a qué hora?", "recuérdame ")
            val m = Fechas.momento(cuerpo, ahora) ?: return Orden.Preguntar("¿A qué hora te lo recuerdo?", "recuérdame $cuerpo ")
            return Orden.Recordatorio(m.cuando, m.resto.replace(r("^(?:que|de|para) "), "").ifBlank { "lo que me pediste" })
        }
        return null
    }

    // ------------------------------------------------------------ notas, pendientes, recuerdos
    private fun listas(t: String): Orden? {
        if (t.matches(r("(?:lee|leeme|leer|dime|cuales son|muestrame|ver|que hay en|que dicen|abre|tengo) (?:mis |las |todas mis )?notas.*|que (?:he anotado|anote|notas tengo).*"))) return Orden.LeerNotas
        r("^(?:borra|elimina|quita) (?:la |las |mi |mis |todas (?:mis|las) )?(?:ultima )?notas?\\b ?(.*)$").find(t)?.let { return Orden.BorrarNotas(if (t.contains("ultima")) "ultima" else if (t.contains("todas") || t.contains(r("mis notas|las notas"))) "todas" else it.groupValues[1].ifBlank { "ultima" }) }

        if (t.matches(r("(?:que (?:pendientes|tareas) tengo|que tengo pendiente|(?:lee|leeme|dime|cuales son|muestrame|ver) (?:mis |los |las )?(?:pendientes|tareas|lista.*)|mis pendientes|que hay en (?:mi|la) lista.*).*"))) return Orden.LeerPendientes
        r("^(?:agrega|añade|anota|apunta|pon|mete|suma) (?:a (?:mis |los )?pendientes|en (?:mis |los )?pendientes|a la lista(?: del? \\w+)?|en la lista(?: del? \\w+)?|como pendiente)(?: que| de)? (.+)$").find(t)?.let { return Orden.AgregarPendiente(it.groupValues[1]) }
        r("^(?:agrega|añade|anota|apunta|pon|mete|suma|tengo que agregar) (.+?) (?:a|en) (?:mis |los |la )?(?:pendientes|lista(?: del? \\w+)?)$").find(t)?.let { return Orden.AgregarPendiente(it.groupValues[1]) }
        r("^(?:ya (?:hice|termine|complete|acabe)|marca(?:r)?(?: como (?:hecho|hecha|listo|terminado))?|tacha|completa|termine) (?:el pendiente(?: de)? |la tarea(?: de)? |lo de |de )?(.+?)(?: como (?:hecho|hecha|listo|lista|terminado|terminada))?$").find(t)?.let { return Orden.CompletarPendiente(it.groupValues[1]) }

        r("^$ANOTA(?: que| de que| una nota(?: que diga| de)?| lo siguiente| que diga)?(?: (.+))?$").find(t)?.let {
            val texto = it.groupValues[1]
            return if (texto.isBlank()) Orden.Preguntar("¿Qué anoto?", "anota ") else Orden.Anotar(texto)
        }
        if (t.matches(r("(?:que (?:recuerdas|sabes|te acuerdas) (?:de|sobre) mi|que recuerdas|cuales son tus recuerdos|que (?:te he|has) (?:dicho|guardado|memorizado).*|(?:lee|muestrame|dime) (?:tus|mis|los) recuerdos)"))) return Orden.LeerRecuerdos
        r("^(?:recuerda|acuerdate|memoriza|aprende|guarda en tu memoria|no olvides|ten en cuenta)(?: de)? que (.+)$").find(t)?.let { return Orden.Recordar(it.groupValues[1]) }
        r("^(?:olvida|olvidate|borra de tu memoria|elimina de tu memoria|borra el recuerdo|borra los recuerdos)(?: de)?(?: (?:que|lo de|lo que sabes de|todo sobre|todo lo de))? (.+)$").find(t)?.let { return Orden.Olvidar(it.groupValues[1]) }
        if (t.matches(r("(?:olvida todo|borra (?:toda )?tu memoria|borra todos (?:tus|los) recuerdos)"))) return Orden.Olvidar("todo")
        return null
    }

    // ------------------------------------------------------------ funciones del teléfono
    private fun telefono(t: String): Orden? {
        if (t.contains(r("\\b(?:linterna|lampara|flash|foco del (?:telefono|celular))\\b"))) {
            if (t.contains(r("\\b$APAGA\\b"))) return Orden.Linterna(false)
            if (t.contains(r("\\b$PRENDE\\b")) || t.matches(r("(?:la )?(?:linterna|lampara)"))) return Orden.Linterna(true)
        }
        if (t.contains(r("\\b(?:volumen|sonido)\\b")) || t.matches(r("(?:mas (?:alto|fuerte|bajo|bajito|quedito)|subele|bajale|habla mas (?:fuerte|alto|bajo|quedito))(?: .*)?"))) {
            val n = r("(?:al?|en) (\\d{1,3})\\b").find(t)?.groupValues?.get(1)?.toInt()?.coerceIn(0, 100)
            return when {
                n != null -> Orden.Volumen("fijar", n)
                t.contains(r("\\b(?:maximo|tope|todo el volumen)\\b")) -> Orden.Volumen("fijar", 100)
                t.contains(r("\\b(?:mitad|medio)\\b")) -> Orden.Volumen("fijar", 50)
                t.contains(r("\\b(?:minimo)\\b")) -> Orden.Volumen("fijar", 10)
                t.contains(r("\\b(?:silencia|quita|mutea|apaga)\\b")) -> Orden.Volumen("silenciar")
                t.contains(r("\\b(?:baja|bajar|bajale|bajo|bajito|quedito|menos)\\b")) -> Orden.Volumen("bajar")
                t.contains(r("\\b(?:sube|subir|subele|alto|fuerte|mas|aumenta)\\b")) -> Orden.Volumen("subir")
                else -> null
            }
        }
        if (t.matches(r("(?:silencia|mutea|pon en silencio|pon en vibrador)(?: el)?(?: telefono| celular)?")) || t.contains("no molestar")) return Orden.NoMolestarAjuste

        r("^(?:el )?(?:numero|telefono|celular) de (.+?) es (?:el )?([\\d ]{7,20})$").find(t)?.let { return Orden.GuardarContacto(it.groupValues[1].removePrefix("mi "), it.groupValues[2].filter { c -> c.isDigit() }) }
        r("^(?:llama|llamale|marca|marcale|marcarle|llamar|hablale) (?:a |al )?(.+)$").find(t)?.let { return Orden.Llamar(it.groupValues[1].removePrefix("mi ")) }
        r("^(?:manda|mandale|enviale|envia|escribele|dile|mensaje para)(?: un)?(?: mensaje| whatsapp| wasap| guasap)?(?: por whatsapp)? (?:a |al )?(.+?) (?:que diga|diciendo|diciendole|que) (.+)$").find(t)?.let { return Orden.Mensaje(it.groupValues[1].removePrefix("mi "), it.groupValues[2]) }
        r("^(?:manda|mandale|envia|enviale)(?: un)? (?:mensaje|whatsapp|wasap|guasap) (?:a |al )(\\S+(?: \\S+)?)$").find(t)?.let { return Orden.Preguntar("¿Qué le digo?", "mándale un mensaje a ${it.groupValues[1]} que diga ") }

        val ajuste = when {
            t.contains(r("\\b(?:wifi|wi fi|wi-fi|internet)\\b")) && t.contains(r("\\b(?:$PRENDE|$APAGA|conecta\\w*|ajustes|configuracion)\\b")) -> "wifi"
            t.contains("bluetooth") && !t.startsWith("que ") -> "bluetooth"
            t.contains(r("\\b(?:brillo)\\b")) -> "pantalla"
            t.contains(r("\\b(?:modo avion)\\b")) -> "avion"
            t.contains(r("\\b(?:datos moviles|datos del celular)\\b")) -> "datos"
            t.contains(r("\\b(?:ubicacion|gps)\\b")) && t.contains(r("\\b(?:$PRENDE|$APAGA)\\b")) -> "ubicacion"
            t.matches(r("$ABRE (?:los |la |el )?(?:ajustes|configuracion)(?: del (?:telefono|celular))?")) -> "general"
            t.matches(r("$ABRE (?:los )?ajustes de bark")) -> "bark"
            else -> null
        }
        return ajuste?.let { Orden.AbrirAjustes(it) }
    }

    // ------------------------------------------------------------ música
    private fun musica(t: String): Orden? {
        val cancion = "(?:cancion|musica|pista|rola|video|reproduccion|podcast)"
        return when {
            t.matches(r("(?:pausa|pausar|pausale|deten|para|quita)(?: la| el| mi)?(?: $cancion)?")) -> Orden.Musica("pausa")
            t.matches(r("(?:reanuda|continua|sigue|dale play|play|reproduce|pon)(?: la| el| con la)?(?: $cancion)?")) -> Orden.Musica("reproducir")
            t.matches(r("(?:siguiente|cambia(?:le)?(?: de| la)?|pasa(?:la)?(?: a la siguiente)?|salta(?:te)?(?: esta)?|otra)(?: $cancion)?|pon (?:la siguiente|otra)(?: $cancion)?")) -> Orden.Musica("siguiente")
            t.matches(r("(?:(?:pon |regresa a )?la )?(?:anterior|cancion anterior)|regresa(?:le)?(?: la)?(?: $cancion)?")) -> Orden.Musica("anterior")
            else -> {
                r("^(?:pon|ponme|reproduce|toca|quiero (?:oir|escuchar)|escuchar) (?:la cancion |musica de |una de |algo de |una cancion de |rolas de |a |el video de |un video de )?(.+?)(?: en (spotify|youtube|yutub|youtube music))?$").find(t)?.let {
                    val que = it.groupValues[1]
                    if (que.contains(r("\\b(?:alarma|temporizador|recordatorio|volumen|brillo|modo|pantalla)\\b"))) return null
                    val app = when { it.groupValues[2].isNotEmpty() -> it.groupValues[2].replace("yutub", "youtube"); t.contains("video") -> "youtube"; else -> "" }
                    Orden.PonerMusica(que, app)
                }
            }
        }
    }

    // ------------------------------------------------------------ preguntas que no necesitan al modelo
    private fun consultas(t: String): Orden? {
        if (t.matches(r("(?:que hora es|que horas son|dime la hora|la hora|me das la hora|tienes hora|que hora tienes)(?: .*)?"))) return Orden.Hora
        if (t.matches(r("(?:que (?:dia|fecha) (?:es|estamos)(?: hoy)?|a (?:que|cuanto|cuantos) (?:dia )?estamos|dime la fecha|que fecha.*|cual es la fecha.*|que dia es)"))) return Orden.Fecha()
        if (t.matches(r("que (?:dia|fecha) (?:es|sera) (?:mañana)"))) return Orden.Fecha(1)
        if (t.matches(r("que (?:dia|fecha) (?:fue|era) (?:ayer)"))) return Orden.Fecha(-1)
        if (t.contains(r("\\b(?:bateria|pila|carga)\\b")) && t.contains(r("\\b(?:cuanta|cuanto|como|nivel|porcentaje|queda|tengo|estado|dime)\\b"))) return Orden.Bateria
        if (t.contains(r("\\b(?:espacio|almacenamiento|memoria libre)\\b")) && t.contains(r("\\b(?:cuanto|cuanta|queda|tengo|libre|dime)\\b"))) return Orden.Espacio
        Calculadora.extraer(t)?.let { return Orden.Calcular(it) }

        r("^$BUSCA (?:en )?(youtube|yutub|google|maps|mapas|mercado libre|amazon|wikipedia|spotify) (.+)$").find(t)?.let { return Orden.Buscar(it.groupValues[2], it.groupValues[1]) }
        r("^$BUSCA (?:sobre |informacion (?:de|sobre) )?(.+?)(?: en (youtube|yutub|google|maps|mapas|mercado libre|amazon|wikipedia|internet|spotify))?$").find(t)?.let { return Orden.Buscar(it.groupValues[1], it.groupValues[2].ifEmpty { "google" }) }
        r("^(?:como llego a|llevame a|ruta (?:a|hacia|para)|navega a|donde (?:esta|queda)) (.+)$").find(t)?.let { return Orden.Buscar(it.groupValues[1], "maps") }
        return null
    }

    private fun apps(t: String): Orden? {
        r("^$ABRE (?:la app (?:de )?|la aplicacion (?:de )?|el |la |los |las |mi |mis )?(.+)$").find(t)?.let {
            val nombre = it.groupValues[1].replace(r(" (?:en el telefono|en mi celular|ya|por favor)$"), "")
            if (nombre.split(' ').size <= 5) return Orden.AbrirApp(nombre)
        }
        return null
    }
}
