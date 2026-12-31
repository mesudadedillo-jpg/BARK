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
    private const val ABRE = "(?:abre|abreme|abrelo|abrir|abrirme|abra|abri|abras|abres|abrete|inicia|iniciame|iniciar|inicies|ejecuta|ejecutar|lanza|lanzar|entra (?:a|en)|entrar (?:a|en)|entres (?:a|en)|metete (?:a|en)|meterte (?:a|en)|vete a|ve a|vamos a|carga|corre|arranca|muestrame|enseñame|saca|jala)"
    private const val CIERRA = "(?:cierra|cierrame|cierralas?|cierralos?|cerrar|cerrarme|cierres|cierre|quita|quitame|quitar|quites|elimina|eliminar|borra|borrame|borrar|borres|limpia|limpiame|limpiar|mata|matar|finaliza|termina|desaparece|barre|vacia|deshazte de|acaba con)"
    private const val APPS = "(?:apps?|aplicacion(?:es)?|pestañas?|ventanas?|programas?|procesos|recientes|tareas (?:abiertas|recientes)|multitarea|cosas abiertas)"
    private const val PON = "(?:pon|ponme|pone|poner|ponle|activa|programa|crea|agrega|haz|hazme|quiero|necesito|despiertame)"
    private const val PRENDE = "(?:prende|prendeme|prender|enciende|encender|activa|pon)"
    private const val APAGA = "(?:apaga|apagame|apagar|desactiva|quita)"
    private const val ANOTA = "(?:anota|anotame|anotar|apunta|apuntame|escribe|escribeme|toma nota|crea una nota|haz una nota|nueva nota)"
    private const val BUSCA = "(?:busca|buscame|buscar|investiga|googlea)"

    private const val DORMIR = "(?:duermete|suspendete|descansa|apagate|callate y duermete|desactivate|deja(?:r)? de (?:escuchar(?:me|nos)?|oir(?:me|nos)?|grabar(?:me)?)|(?:ya )?no (?:me |nos )?(?:escuches|oigas)|para de escuchar(?:me)?|apaga (?:el microfono|la escucha|bark|a bark|a)|quita el microfono|cierrate|vete a dormir|ya puedes descansar|bark apagate)"
    private val NO_NOMBRES = setOf("algo", "hola", "bark", "eso", "todo", "nada", "gracias", "si", "no", "otra", "otro", "mas")

    private val hechos = java.util.concurrent.ConcurrentHashMap<String, Regex>()
    private fun r(p: String) = hechos.getOrPut(p) { Regex(p) }

    fun interpretar(dicho: String, ahora: LocalDateTime = LocalDateTime.now()): Orden? = entender(dicho, ahora)?.let { o ->
        fun c(t: String) = Texto.comoSeDijo(t, dicho)
        when (o) {
            is Orden.Anotar -> Orden.Anotar(c(o.texto)); is Orden.Recordatorio -> o.copy(texto = c(o.texto)); is Orden.AgregarPendiente -> Orden.AgregarPendiente(c(o.texto)); is Orden.Recordar -> Orden.Recordar(c(o.dato))
            is Orden.Mensaje -> Orden.Mensaje(c(o.quien), c(o.texto)); is Orden.Llamar -> Orden.Llamar(c(o.quien)); is Orden.GuardarContacto -> o.copy(nombre = c(o.nombre)); is Orden.Alarma -> o.copy(nombre = c(o.nombre)); is Orden.Temporizador -> o.copy(nombre = c(o.nombre))
            is Orden.Propia -> if (o.datos.keys.none { it in LIBRES }) o else o.copy(datos = o.datos.mapValues { (k, v) -> if (k in LIBRES) c(v) else v })
            else -> o
        }
    }
    /** Los datos de un módulo que se guardan o se enseñan tal como los dijiste. */
    private val LIBRES = setOf("titulo", "nombre", "nuevo", "texto", "quien")

    private fun entender(dicho: String, ahora: LocalDateTime): Orden? {
        mx.digipyme.bark.musica.OrdenesMusica.enlace(dicho)?.let { return it }
        mx.digipyme.bark.dia.OrdenesDia.crudo(dicho)?.let { return it }
        mx.digipyme.bark.encima.Nombres.escrita(dicho)?.let { return it }
        mx.digipyme.bark.encima.Paginas.direccion(dicho)?.let { return it }
        val crudo = Arreglos.limpiar(dicho)
        if (crudo.isEmpty()) return null
        // El dictado suele oír «pone una alarma» por «pon una alarma».
        if (crudo.startsWith("elijo donde abrir ")) return mx.digipyme.bark.encima.Paginas.eleccion(crudo)
        val t = Numeros.aCifras(crudo).replace(r("^(?:pone|poner|por|con|von|bon) (?=(?:una? |el |la )?(?:alarma|temporizador|recordatorio|cronometro|musica|volumen))"), "pon ")
        return ia(t) ?: guia(t) ?: ensenar(t) ?: control(t) ?: Modulos.entender(t) ?: volumen(t) ?: pantalla(t) ?: coloquial(t, ahora) ?: tiempo(t, ahora) ?: listas(t) ?: telefono(t) ?: enVivo(t) ?: musica(t) ?: consultas(t) ?: apps(t) ?: saber(t)
    }

    /** Varias órdenes en un mensaje, o null si es una sola. */
    fun varias(dicho: String, esApp: (String) -> Boolean, ahora: LocalDateTime = LocalDateTime.now()): List<Orden>? {
        if (dicho.contains("://")) return null
        // Una coma también separa: «prende la linterna, sube el volumen».
        val t = Arreglos.limpiar(Texto.quitarLlamado(dicho).replace(r("\\s*[,;.]\\s+(?!(?:y|e|luego|despu[eé]s|tambi[eé]n|adem[aá]s)\\b)"), " y ").replace(r("\\s*[,;.]\\s+"), " "))
        return if (t.length > 300) null else Varias({ interpretar(it, ahora) }, esApp).separar(t)
    }

    // ------------------------------------------------------------ la IA externa, por su nombre
    private const val IA = "(?:gemini|geminis|chat ?gpt|openai|la ia(?: externa)?|la inteligencia artificial)"
    private fun ia(t: String): Orden? {
        r("^(?:preguntale|pregunta|consulta|consultale|dile|pidele)(?: esto)? a $IA(?: que| si)? (.+)$").find(t)?.let { return Orden.PreguntarIA(it.groupValues[1]) }
        r("^(?:con|usando) $IA (.+)$").find(t)?.let { return Orden.PreguntarIA(it.groupValues[1]) }
        if (t.matches(r("(?:usa|utiliza|activa|prende|enciende|conecta) $IA"))) return Orden.UsarIA(true)
        if (t.matches(r("(?:no uses|ya no uses|deja de usar|desactiva|apaga|desconecta) $IA"))) return Orden.UsarIA(false)
        return null
    }

    // ------------------------------------------------------------ cómo se usa
    private fun guia(t: String): Orden? {
        val m = r("^(?:(?:me )?(?:enseñas?|enseñame|enseñarme|explicame|explicas|dime|muestrame|quiero saber|quiero aprender|no se)(?: a| como)?(?: puedo)? (?:usar|se usan?|uso|utilizar|funcionan?|manejar|hacer|pedirte|hago)|como (?:se )?(?:uso|usan?|utilizo|puedo usar|funcionan?|manejo|te pido|puedo pedirte|se piden?|hago para usar)|para que sirven?|ayuda (?:con|para|de)|guia (?:de|para)|tutorial (?:de|para)|instrucciones (?:de|para)|enseñame a) (.+)$").find(t) ?: return null
        return Guias.buscar(m.groupValues[1])?.let { Orden.ComoSeUsa(it.titulo) }
    }

    // ------------------------------------------------------------ lo que tú le enseñas
    private fun ensenar(t: String): Orden? {
        r("^(?:aprende(?:te)? que |acuerdate (?:de )?que |quiero que |recuerda que )?cuando (?:yo )?(?:te )?(?:diga|digo|pida|pido|escriba) (.+?) (?:que )?(?:haz(?:me)? (?:esto )?|hagas |quiero que |significa(?: que)? |quiere decir(?: que)? |tienes que |debes )(.+)$").find(t)?.let { return Orden.Ensenar(it.groupValues[1].removePrefix("que "), it.groupValues[2]) }
        // «cuando diga modo estudio activa no molestar y pon lofi»: el paso empieza donde empieza una orden.
        r("^(?:aprende(?:te)? que |recuerda que )?cuando (?:yo )?(?:te )?(?:diga|digo|pida|pido) (.+)$").find(t)?.let { m ->
            val p = m.groupValues[1].split(' ')
            for (i in 1 until p.size) if (p[i].matches(r("abr\\w+|pon\\w*|activ\\w+|desactiv\\w+|prend\\w+|enciend\\w+|apag\\w+|sub\\w+|baj\\w+|cierr\\w+|cierres|reproduc\\w+|busc\\w+|busques|quit\\w+|bloque\\w+|toma\\w*|manda\\w*|llama\\w*|lee\\w*|dime|dame|limpi\\w+|borr\\w+|anota(?:me)?|apunta(?:me)?|recuerdame|agendame|guarda(?:me)?|escanea(?:me)?|transcribe(?:me)?|graba(?:me)?|revisa(?:me)?|optimiza|convierte(?:me)?|crea(?:me)?|pide(?:me)?|preguntame|escribe(?:me)?|envia(?:me)?|muestra(?:me)?|enseñame|cuentame|silencia|contesta|haz(?:me)?"))) return Orden.Ensenar(p.take(i).joinToString(" "), p.drop(i).joinToString(" "))
            return Orden.Preguntar("¿Y qué hago cuando digas eso?", "cuando te diga ${m.groupValues[1]} haz ")
        }
        r("^(?:te )?(?:voy a )?(?:enseñ(?:ar(?:te)?|ate|o)|aprende(?:te)?)(?: (?:algo|algo nuevo|una orden|una orden nueva|un truco|una cosa|una rutina|esto))$").find(t)?.let { return Orden.Preguntar("Va. ¿Con qué frase me lo vas a pedir?", "cuando te diga ") }
        if (t.matches(r("(?:que (?:te he enseñado|te enseñe|ordenes (?:propias |mias )?(?:tienes|sabes)|has aprendido|aprendiste)|(?:dime|lee|muestrame|cuales son) (?:las ordenes que te enseñe|mis ordenes|tus trucos|lo que te enseñe))"))) return Orden.LeerEnsenadas
        r("^(?:olvida|borra|quita|elimina) (?:la orden|el truco|la rutina|lo que te enseñe (?:de|sobre|con)|la frase) (?:de |del )?(.+)$").find(t)?.let { return Orden.OlvidarEnsenada(it.groupValues[1]) }
        return null
    }

    // ------------------------------------------------------------ callarse, dormir
    private const val LA_VOZ = "(?:(?:el |la |tu |a la |al )?(?:modo (?:de )?)?(?:voz|habla|hablado|voz alta)|(?:tus |las )?respuestas? (?:de|por|en|con) voz(?: alta)?|(?:el |la )?(?:lectura|respuesta) (?:en|por) voz(?: alta)?)"
    private const val CONTESTA = "(?:contesta(?:me)?|responde(?:me)?|contestes|respondas|habla(?:me)?|dime(?: todo)?|dimelo(?: todo)?|quiero que (?:me )?(?:contestes|respondas))"
    private const val DESDE = "(?: (?:ya|bark|por favor|por ahora|ahora|ahorita|otra vez|de nuevo|mas|de ahora en adelante|desde ahora|a partir de ahora|nada mas|solamente|solo))*"
    /** «Ya no hables» es callarse una vez; esto es quedarse sin voz hasta que la pidas. */
    private val SIN_VOZ = r("(?:(?:ya )?(?:desactiva|desactivame|desactivar|desactives|apaga|apagame|apagar|quita|quitame|quitar|quitate|deshabilita|silencia|sin|cancela) $LA_VOZ|(?:modo|activa (?:el )?modo|pon(?:te)?(?: en)?(?: el)? modo|ponte) (?:texto|solo texto|mudo|escrito|sin voz|silencioso bark)|sin voz|solo (?:texto|escribe(?:me)?|escrito|por escrito|escribelo)|(?:solo )?$CONTESTA (?:solo |nada mas |mejor )?(?:por escrito|escrito|escribiendo|en texto|por texto|con texto|sin voz|sin hablar|en silencio)|(?:ya )?no (?:me )?(?:contestes|respondas|hables|digas nada|digas todo|lo digas)(?: todo)? (?:en|con|por) voz(?: alta)?|no (?:digas|leas) (?:todo|las respuestas|lo que escribes)(?: en voz alta)?|(?:mejor )?(?:escribe(?:me)?|escribemelo)(?: (?:las|tus) respuestas)?(?: y no hables| en vez de hablar| no hables)?|no quiero (?:que (?:me )?hables|oir(?:te)?|escuchar(?:te)?|tu voz|que hables)|quedate mudo|vuelvete mudo)$DESDE")
    private val CON_VOZ = r("(?:(?:ya )?(?:activa|activame|activar|actives|prende|prendeme|prender|enciende|encender|pon|ponme|poner|habilita|regresa|devuelve|quiero|con|vuelve a poner|vuelve a activar) (?:otra vez )?$LA_VOZ|(?:quita|desactiva|sal del?|apaga)(?: el)? modo (?:texto|solo texto|mudo|escrito)|(?:ya )?(?:puedes|vuelve a|vuelve) hablar(?:me)?|(?:ya )?habla(?:me)? (?:otra vez|de nuevo|ya)|$CONTESTA (?:en|con|por) voz(?: alta)?|$CONTESTA hablando|quiero (?:que (?:me )?hables|oir(?:te)?|escuchar(?:te)?)|(?:que )?me hables|recupera (?:la|tu) voz)$DESDE")

    private fun control(t: String): Orden? = when {
        t.matches(SIN_VOZ) -> Orden.Hablar(false)
        t.matches(CON_VOZ) -> Orden.Hablar(true)
        t.matches(r("(?:cierra|calla) (?:la|esa) boca|ya no hables|deja de hablar|guarda silencio")) -> Orden.Callar
        t.matches(r("(?:ya )?(?:callate|silencio|calla|detente|para|parale|basta|ya|alto|stop|shh+|cancela|cancelar|olvidalo|nada|dejalo)(?: ya| bark)?")) -> Orden.Callar
        r("^(?:$DORMIR|pausa la escucha|pausate)(?: ya| bark)? (?:por |durante |unos |un rato de )?(.+)$").find(t)?.let { Fechas.duracion(t) } != null -> Orden.PausarEscucha(Fechas.duracion(t)!!.first)
        t.matches(r("(?:ya )?$DORMIR(?: ya| bark| por favor| un rato| por ahora| ahora| ahorita)*")) -> Orden.Dormir
        t.matches(r("(?:repite|repitelo|que dijiste|como dijiste|dilo otra vez|repite eso|puedes repetir(?:lo)?|no te (?:oi|escuche|entendi))")) -> Orden.Repetir
        t.matches(r("(?:sabes )?(?:como me llamo|cual es mi nombre|quien soy(?: yo)?)")) -> Orden.ComoMeLlamo
        r("^(?:me llamo|mi nombre es|llamame|puedes llamarme) ([a-zñ]+(?: [a-zñ]+)?)$").find(t)?.takeIf { it.groupValues[1] !in NO_NOMBRES } != null ->
            Orden.MiNombre(r("^(?:me llamo|mi nombre es|llamame|puedes llamarme) (.+)$").find(t)!!.groupValues[1].split(' ').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } })
        t.matches(r("(?:que (?:puedes|sabes) hacer.*|ayuda|que comandos .*|para que sirves|como te uso)")) -> Orden.Ayuda
        else -> null
    }

    // ------------------------------------------------------------ volumen, silencio y brillo
    private fun porciento(t: String): Int? = when {
        t.contains(r("\\b(?:maximo|maxima|tope|todo el volumen|todo lo que da|full|hasta arriba|completo)\\b")) || t.matches(r(".*\\ba todo\\b.*")) -> 100
        t.contains(r("\\b(?:mitad|a medias?|medio)\\b")) -> 50
        t.contains(r("\\b(?:minimo|minima|hasta abajo|lo mas bajo)\\b")) -> 10
        else -> r("(?<!las )\\b(\\d{1,3})\\b(?! (?:minutos|horas|segundos))").find(t)?.groupValues?.get(1)?.toInt()?.coerceIn(0, 100)
    }
    private fun sube(t: String) = t.contains(r("\\b(?:sube\\w*|subir\\w*|subas|subiendo|aumenta\\w*|incrementa|alto|fuerte|mas|levanta\\w*)\\b"))
    private fun baja(t: String) = t.contains(r("\\b(?:baja\\w*|bajes|bajo|bajito|quedito|menos|reduce\\w*|disminuye|despacito|suave)\\b"))

    private fun volumen(t: String): Orden? {
        if (t.contains(r("\\b(?:recuerdame|anota|apunta|busca|que es|por que)\\b"))) return null
        val brillo = t.contains(r("\\bbrillo\\b")) || t.contains(r("\\bpantalla\\b")) && t.contains(r("\\b(?:oscura|clara|brillante|baja(?:le)? a la|sube(?:le)? a la)\\b"))
        if (brillo) return porciento(t).let { n -> when {
            n != null -> Orden.Brillo("fijar", n)
            baja(t) && !t.contains(r("\\b(?:oscura)\\b")) || t.contains(r("\\bmenos (?:clara|brillante|brillo)\\b|\\bmas oscura\\b")) -> Orden.Brillo("bajar")
            sube(t) || t.contains(r("\\b(?:clara|brillante|oscura)\\b")) -> Orden.Brillo("subir")
            t.matches(r("(?:$ABRE |ajusta |cambia |pon )?(?:el )?brillo(?: de la pantalla)?")) -> Orden.AbrirAjustes("pantalla")
            else -> null
        } }

        if (t.contains(r("\\bno molestar\\b"))) return Orden.NoMolestar(!t.contains(r("\\b(?:$APAGA|desactivar|quitar|quitale|sal|salte)\\b")))
        val telefono = "(?: (?:el|al|mi|a mi))?(?: (?:telefono|celular|aparato|movil))?"
        if (t.matches(r("(?:pon(?:lo|me|le|er|erlo)?|activa(?:r)?|deja(?:lo)?|cambia(?:lo)?|pasa(?:lo)?|quiero|modo)?$telefono ?(?:en |a |el |solo )?(?:modo |que )?(?:vibrador|vibrar|vibracion|vibre)$telefono"))) return Orden.Sonido("vibrar")
        if (t.matches(r("(?:quita(?:r|le)?|desactiva(?:r)?|apaga|saca(?:lo)?|sal|salte)$telefono (?:el |de |del )?(?:modo )?(?:silencio|silenciado|vibrador|vibrar|vibracion|mute|mudo)$telefono|(?:pon(?:le|lo)?|activa(?:le)?|regresa(?:le)?|devuelve(?:le)?|quiero)$telefono (?:el |con |en |de nuevo el )?(?:sonido|modo sonido|modo normal|modo general)$telefono(?: con sonido)?|que suene$telefono"))) return Orden.Sonido("normal")
        if (t.matches(r("(?:silencia(?:r|lo)?|mutea(?:r|lo)?|enmudece)$telefono|(?:pon(?:lo|me|le|er|erlo)?|activa(?:r)?|deja(?:lo)?|cambia(?:lo)?|pasa(?:lo)?|quiero)$telefono (?:en |a |el )?(?:modo )?(?:silencio|silencioso|mudo|mute)$telefono|modo (?:silencio|silencioso)"))) return Orden.Sonido("silencio")

        val vol = t.contains(r("\\b(?:volumen|sonido|audio)\\b"))
        val canal = when {
            t.contains(r("\\balarmas?\\b")) -> "alarma"
            t.contains(r("\\b(?:timbre|tono(?: de llamada)?|ring|ringtone|telefono suene)\\b")) -> "timbre"
            t.contains(r("\\b(?:notificaciones|avisos|mensajes)\\b")) -> "notificaciones"
            t.contains(r("\\b(?:llamadas?|bocina de la llamada|auricular)\\b")) -> "llamada"
            t.contains(r("\\b(?:todos los (?:volumen|sonidos)|todo el (?:telefono|celular)|de todo)\\b")) -> "todo"
            else -> "musica"
        }
        // «sube la alarma a 100», «baja el timbre»: con estos nombres solo puede ser el volumen
        val directo = t.matches(r("(?:sube|baja|aumenta|pon)(?:le)? (?:al? |el |la |las |los )*(?:alarmas?|timbre|tono(?: de llamada)?|notificaciones)(?: (?:al?|en) (?:\\d{1,3}(?: por ?ciento)?|maximo|tope|la mitad|todo volumen))?")) && (!t.startsWith("pon") || t.contains("todo volumen")) && t != "baja las notificaciones"
        val mover = "(?:subele|bajale|subelo|bajalo|sube|baja|aumenta|aumentale|mas (?:alto|fuerte|bajo|bajito|quedito)|un poco mas (?:alto|fuerte|bajo|bajito|quedito)|habla mas (?:fuerte|alto|bajo|bajito|quedito)|a todo (?:volumen|lo que da)|ponlo a todo|todo (?:el )?volumen|quitale (?:el )?(?:volumen|sonido))"
        if (!vol && !directo && !t.matches(r("$mover(?: (?:un )?(?:poco|poquito|tantito|chingo|monton|mucho|mas))*(?: (?:a |al? |de )(?:la |el |las |los )?(?:musica|cancion|video|alarma|timbre|tono|bocina|telefono|celular|notificaciones|llamada|\\d{1,3}(?: por ?ciento)?))*(?: (?:al?|en) (?:\\d{1,3}(?: por ?ciento)?|maximo|tope|la mitad))?"))
            && !t.matches(r("(?:silencia|mutea|calla) (?:la |las |el |los )?(?:musica|alarma|alarmas|timbre|notificaciones|video)"))) return null
        // «baja el audio de la clase», «abre el sonido»: no son volumen
        if (vol && t.contains(r("\\b(?:descarga|graba|abre|ajustes|configuracion|pista|envia|manda)\\w*\\b"))) return null
        val n = porciento(t)
        return when {
            n != null && !(t.contains(r("\\bun poco|un poquito|tantito\\b")) && !t.contains(r("\\d"))) -> Orden.Volumen("fijar", n, canal)
            t.contains(r("\\b(?:silencia|quita|quitale|mutea|apaga|calla|sin)\\b")) -> Orden.Volumen("silenciar", null, canal)
            baja(t) -> Orden.Volumen("bajar", null, canal)
            sube(t) -> Orden.Volumen("subir", null, canal)
            t.matches(r("(?:pon|ponle|activa|prende)(?: el)? (?:volumen|sonido|audio)(?: .*)?")) -> Orden.Volumen("fijar", 60, canal)
            else -> null
        }
    }

    // ------------------------------------------------------------ apps abiertas, notificaciones y botones del teléfono
    private fun pantalla(t: String): Orden? {
        val fin = "(?: (?:del|de el|de mi|de la|en el|en mi) (?:telefono|celular|barra|aparato|barra de arriba)| (?:que (?:tengo|tenga|estan|esten|hay|haya|estan corriendo)(?: abiertas?| abiertos?| ahi| pendientes| arriba)?|abiertas?|abiertos?|pendientes|recientes|de arriba|en segundo plano|de fondo|de atras|ahorita|ahora|ya|todas|todos|porfa))*"
        // Notificaciones
        if (t.matches(r("$CIERRA(?: de)? ?(?:todas |toda )?(?:mis |las |esas |la |los |tus )?(?:notificaciones|barra de notificaciones|avisos del (?:telefono|celular))$fin|(?:descarta|desecha|quitame de encima) (?:todas )?(?:las |mis )?notificaciones$fin|(?:sin|no quiero(?: ver)?|ya no quiero(?: ver)?) (?:mas )?(?:las |tantas )?notificaciones$fin"))) return Orden.BorrarNotificaciones
        if (t.matches(r("(?:$ABRE|baja|bajame|despliega|ver|quiero ver|ve) ?(?:las |mis |la |el )?(?:notificaciones|barra de notificaciones|panel de notificaciones|centro de notificaciones)"))) return Orden.Pantalla("notificaciones")

        // Pestañas del navegador, dichas con todas sus letras
        if (t.matches(r("$CIERRA (?:todas )?(?:las |mis )?(?:pestañas|ventanas)(?: abiertas)? (?:de |del |en |en el )(?:chrome|google|navegador|internet|firefox|edge|brave)(?: .*)?"))) return Orden.PestanasNavegador
        // Todo lo abierto
        if (t.matches(r("$CIERRA (?:todas |todos |todo |toda )?(?:las |los |mis |el |la )?(?:demas |otras )?(?:apps|aplicaciones|pestañas|ventanas|programas|procesos|recientes|multitarea|tareas (?:abiertas|recientes)|cosas (?:abiertas|que tengo abiertas))$fin|(?:cierra|cierrame|cerrar|cierralo|cierres|quita|quitame|mata) tod[oa]s?(?: lo (?:que (?:esta|este|tengo|haya|hay)(?: abierto)?|abierto|de atras|demas))?$fin|(?:cierralas?|cierralos?|quitalas|matalas) (?:todas|todos|todo)$fin|(?:libera(?:r|me)?|limpia(?:r|me)?|vacia(?:r)?) (?:la |el |mi )?(?:memoria|ram|memoria ram|telefono|celular)$fin|(?:acelera|optimiza) (?:el |mi )?(?:telefono|celular)"))
            && !t.contains(r("\\b(?:tu memoria|notas|recuerdos)\\b"))) return Orden.CerrarRecientes
        if (t.matches(r("(?:$ABRE|ver|quiero ver|ve) ?(?:las |mis |los )?(?:apps |aplicaciones |pestañas )?(?:recientes|abiertas|multitarea)|que (?:apps|aplicaciones) tengo abiertas"))) return Orden.Pantalla("recientes")

        // Una sola
        if (t.matches(r("(?:cierra|cierrame|cerrar|cierres|quita|quitame|sal(?:te)? de|salir de|salir) (?:esta|esto|eso|la|este|esa)?(?: (?:app|aplicacion|ventana|pestaña|programa|pantalla|juego))?(?: actual| abierta)?|(?:cierrala|cierralo|salte|salir)"))) return Orden.CerrarApp("")
        r("^(?:cierra|cierrame|cerrar|cierres|mata|finaliza|sal(?:te)? de|salir de) (?:la (?:app|aplicacion) (?:de )?|el |la |los |las |mi |a )?(.+)$").find(t)?.let {
            val n = it.groupValues[1]
            if (n in setOf("juego", "juegos", "video", "pantalla", "aplicacion")) return Orden.CerrarApp("")
            if (n.split(' ').size <= 3 && !n.contains(r("\\b(?:puertas?|ojos?|sesion|cuenta|llave|gas|trato|boca|refri|cortinas?|casa|bien|cama|nota|notas|persianas?|cocina|cuarto|bucle|trabajo|escuela|clases?)\\b"))) return Orden.CerrarApp(n)
        }

        // Botones
        if (t.matches(r("(?:ve(?:te)?|vamos|regresa(?:te|me)?|vuelve|ir|llevame|manda(?:me)?|pon(?:me|te)?|sal(?:te)?) (?:a |al |a la |para |en (?:el |la )?)(?:inicio|pantalla (?:de inicio|principal)|escritorio|home|menu principal)|(?:pantalla de inicio|pantalla principal|inicio|home|minimiza(?:r|lo|la)?(?: (?:todo|la app|esto))?)"))) return Orden.Pantalla("inicio")
        if (t.matches(r("(?:atras|para atras|regresa(?:te|r)?|vuelve(?: atras)?|ve(?:te)? (?:para |hacia )?atras|regresa (?:para )?atras|dale atras|pantalla anterior|volver)"))) return Orden.Pantalla("atras")
        if (t.matches(r("(?:bloquea(?:r|me|lo)?|apaga(?:me|r)?|ponle bloqueo a|bloqueale) ?(?:la |el |mi |al? )?(?:pantalla|telefono con (?:clave|contraseña)|celular con (?:clave|contraseña))|(?:bloquea(?:r|me|lo)?|bloqueate) ?(?:el |mi |al? )?(?:telefono|celular)?"))) return Orden.Pantalla("bloquear")
        if (t.matches(r("(?:(?:toma(?:r|me|le)?|haz(?:me|le)?|saca(?:r|me|le)?|captura(?:r|me)?|dale) ?(?:una |un |la )?)?(?:captura(?: de)?(?: la)?(?: pantalla)?|pantallazo|screenshot|screen|foto (?:a|de) la pantalla)(?: .{0,20})?|captura(?:r)? (?:la )?pantalla"))) return Orden.Pantalla("captura")
        if (t.matches(r("(?:apaga(?:r|me)?|reinicia(?:r|me)?|apagues|reinicies) (?:el |mi |este )?(?:telefono|celular|aparato|dispositivo)|menu de apagado"))) return Orden.Pantalla("apagar")

        // Cámara
        if (t.matches(r("(?:toma(?:r|me)?|saca(?:r|me)?|haz(?:me)?|quiero|abre|quiero tomar(?:me)?|vamos a tomar(?:nos)?) (?:una |un |la )?(?:selfie|selfi|foto mia|foto de mi|foto conmigo|foto con la (?:camara )?(?:frontal|de enfrente)|camara (?:frontal|de selfies?|de enfrente))"))) return Orden.Camara("selfie")
        if (t.matches(r("(?:graba(?:r|me)?|haz(?:me)?|toma(?:r|me)?|quiero grabar) (?:un |unos )?(?:video|videos)|(?:ponte a |empieza a )grabar(?: video)?|abre la camara (?:de|en) video"))) return Orden.Camara("video")
        if (t.matches(r("(?:toma(?:r|me|le|nos)?|saca(?:r|me|le|nos)?|haz(?:me)?|quiero tomar) (?:una |unas |la )?fotos?(?: .{0,25})?|$ABRE (?:la |mi )?camara|(?:la )?camara|prende la camara"))) return Orden.Camara("foto")
        return null
    }

    // ------------------------------------------------------------ como se dice de verdad, sin nombrar la función
    private fun coloquial(t: String, ahora: LocalDateTime): Orden? {
        if (t.matches(r("(?:no veo nada|echame (?:una )?luz|alumbrame|dame luz|(?:aqui )?(?:esta|esta muy|esta bien) oscuro)(?: .*)?"))) return Orden.Linterna(true)
        if (t.matches(r("(?:me |le |lo )?(?:puedes )?(?:baja|bajar|bajarle|bajale)\\b.{0,20}\\b(?:a la musica|a la cancion|al video|a eso|al ruido)|se oye (?:muy|bien) (?:fuerte|alto)"))) return Orden.Volumen("bajar")
        if (t.matches(r("(?:me |le |lo )?(?:puedes )?(?:sube|subir|subirle|subele)\\b.{0,20}\\b(?:a la musica|a la cancion|al video|a eso)|(?:no se oye|se oye (?:muy|bien) (?:bajo|bajito|quedito))(?: .*)?"))) return Orden.Volumen("subir")
        r("^(?:que )?no se me (?:vaya a olvidar|olvide|va a olvidar) (.+?)(?: (?:apuntalo|anotalo|apuntamelo|anotamelo)\\b.*)?$").find(t)?.let { return Orden.Anotar(it.groupValues[1]) }
        r("^quiero (?:abrir|usar|entrar a|ver (?:videos|algo|unos videos|una pelicula|una serie) en) (?:el |la )?(.+)$").find(t)?.let { return Orden.AbrirApp(it.groupValues[1]) }
        if (t.matches(r("(?:me |tengo que |necesito |quiero |hay que )*(?:levantarme|despertarme|despertar|levantar|despiertas|levantas)\\b.*")))
            Fechas.momento(if (t.contains("temprano") && !t.contains(r("de la (?:mañana|madrugada)"))) t.replace(r("(las? \\d{1,2}(?: \\d{2}| y (?:media|cuarto|\\d{1,2}))?)"), "$1 de la mañana") else t, ahora, alarma = true)?.let { return Orden.Alarma(it.cuando, "") }
        return null
    }

    // ------------------------------------------------------------ alarmas, temporizadores, recordatorios
    private fun tiempo(t: String, ahora: LocalDateTime): Orden? {
        if (t.contains(r("\\b(?:cuanto (?:tiempo )?(?:falta|queda|le queda|le falta)|como va el temporizador)\\b"))) return Orden.CuantoFalta(t)
        if (t.matches(r("(?:cancela|quita|borra|elimina|apaga|deten|para) (?:el |la |los |las |mi |mis |todos los |todas las )?(?:temporizador|temporizadores|recordatorio|recordatorios|cronometro|avisos?)\\b.*"))) return Orden.CancelarAvisos(t)
        if (t.matches(r("(?:cancela|quita|borra|elimina|apaga|desactiva|muestrame|ver|abre|que) (?:el |la |los |las |mi |mis |todas las )?alarmas?\\b.*"))) return Orden.AbrirAjustes("alarmas")

        if (t.contains(r("\\b(?:temporizador|cronometro|timer|cuenta regresiva)\\b")) || t.matches(r("(?:avisame|despiertame|cuenta) (?:en|dentro de) .+"))) {
            val (s, resto) = Fechas.duracion(t) ?: return Orden.Preguntar("¿De cuánto tiempo?", "pon un temporizador de ")
            val nombre = r("\\b(?:para|que se llame|llamado) (?!$)(.+)$").find(resto)?.groupValues?.get(1).orEmpty()
            return Orden.Temporizador(s, nombre.replace(r("\\b(?:temporizador|de)\\b"), "").trim())
        }
        if (t.contains(r("\\balarma\\b")) || t.matches(r("(?:despiertame|levantame) .+"))) {
            // «no sonó la alarma» es plática; «pon una alarma» sin hora sí es una orden a medias.
            val m = Fechas.momento(t, ahora, alarma = true)?.takeIf { t.matches(r("(?:$PON|ponga|pongas|despiertame|levantame|una |otra |la |alarma)\\b.*")) } ?: return if (!t.matches(r("(?:$PON |ponga |pongas )?(?:me )?(?:una |otra |la )?alarma"))) null else Orden.Preguntar("¿A qué hora pongo la alarma?", "pon una alarma a ")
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
        r("^(?:el )?(?:numero|telefono|celular) de (.+?) es (?:el )?([\\d ]{7,20})$").find(t)?.let { return Orden.GuardarContacto(it.groupValues[1].removePrefix("mi "), it.groupValues[2].filter { c -> c.isDigit() }) }
        r("^(?:llama|llamale|marca|marcale|marcarle|llamar|hablale) (?:a |al )?(.+)$").find(t)?.let { return Orden.Llamar(it.groupValues[1].removePrefix("mi ")) }
        r("^(?:manda|mandale|enviale|envia|escribele|dile|mensaje para)(?: un)?(?: mensaje| whatsapp| wasap| guasap)?(?: por whatsapp)? (?:a |al )?(.+?) (?:que diga|diciendo|diciendole|que) (.+)$").find(t)?.let { return Orden.Mensaje(it.groupValues[1].removePrefix("mi "), it.groupValues[2]) }
        r("^(?:manda|mandale|envia|enviale)(?: un)? (?:mensaje|whatsapp|wasap|guasap) (?:a |al )(\\S+(?: \\S+)?)$").find(t)?.let { return Orden.Preguntar("¿Qué le digo?", "mándale un mensaje a ${it.groupValues[1]} que diga ") }

        val ajuste = when {
            t.contains(r("\\b(?:wifi|wi fi|wi-fi|internet)\\b")) && t.contains(r("\\b(?:$PRENDE|$APAGA|conecta\\w*|ajustes|configuracion)\\b")) -> "wifi"
            t.contains("bluetooth") && !t.startsWith("que ") -> "bluetooth"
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
    /** «Échame la mano», «ponle ganas», «toca la puerta»: empiezan como quien pide una canción. */
    private val NO_ES_CANCION = r("(?:me )?(?:echa(?:me|te|le)? (?:(?:la|una|tu) man(?:o|ita)|un (?:ojo|ojito|vistazo|grito|cable)|aguas|porras|ganas|la culpa|una siesta|mas ganas)|pon(?:me|te|le|gas|ga|er|erme)? (?:(?:mucha|muchas|mas|unas) )?(?:ganas|cuidado|a trabajar|a hacer|a pensar|las pilas|empeño|interes|en mi lugar|de acuerdo|la mesa|gasolina|una cita|fin a)|toca(?:me|s)? (?:la puerta|el timbre|madera|el tema|base|fondo)|escucha(?:r)? (?:esto|bien|lo que|mi problema|con atencion))(?: .*)?")

    private fun musica(t: String): Orden? {
        val cancion = "(?:cancion|musica|pista|rola|video|reproduccion|podcast)"
        return when {
            t.matches(r("(?:pausa|pausar|pausale|pausala|(?:ponle|dale|pon|haz) pausa|deten|detenla|para|parale|quita|apaga|callate la)(?: a)?(?: la| el| mi)?(?: $cancion| spotify| youtube)?(?: de spotify)?")) -> Orden.Musica("pausa")
            t.matches(r("(?:reanuda|reanudala|continua|continuale|sigue|siguele|dale play|dale|play|ponle play|reproduce|pon|ponme|ponle|quiero|quiero oir|quiero escuchar|toca|echame|prende)(?: a)?(?: la| el| con la| un poco de| algo de)?(?: $cancion| spotify)?(?: en spotify)?|musica|pon algo|ponme algo")) -> Orden.Musica("reproducir")
            t.matches(r("(?:la )?(?:siguiente|cambia(?:le|la)?(?: de| la| a la(?: siguiente| otra| que sigue)?)?|pasa(?:la|le)?(?: a)?(?: la)?(?: siguiente)?|salta(?:te|la)?(?: esta)?|brincate(?: esta)?|otra|adelanta(?:le|la)?)(?: $cancion)?|(?:pon|ponme) (?:la siguiente|otra)(?: $cancion)?|no me gusta esta(?: $cancion)?|quita esta(?: $cancion)?")) -> Orden.Musica("siguiente")
            t.matches(r("(?:(?:pon |ponme |regresa a )?la )?(?:anterior|cancion anterior|$cancion anterior|pasada|de antes)|regresa(?:le|la|te)?(?: a?)?(?: la)?(?: $cancion)?(?: anterior)?")) -> Orden.Musica("anterior")
            else -> {
                r("^(?:busca(?:me)? (?:la |una )?(?:cancion|rola|musica)|pon|ponme|ponle|poner|ponerme|pongas|me pongas|ponga|reproduce|reproduceme|reproducir|reproduzcas|toca|toques|tocame|echame|echate|avientate|quiero (?:oir|escuchar)|escuchar|escucha) (?:(?:en spotify|spotify) (?=.))?(?:(?:la |una |esa )?(?:cancion|rola|canciones|rolas|musica)(?: de| llamada| que se llama)? |una de |algo de |lo nuevo de |lo mejor de |a (?=\\w{3})|el video de |un video de |de )?(.+?)(?: (?:en|por|de) (spotify|youtube music|youtube|yutub|bark|(?:mi|el) telefono|mi reproductor|mi musica|mis canciones))?(?: y reproduce(?:la|lo)?| y ponla| y dale play)?$").find(t)?.let {
                    // «…en Bark»: su nombre al final se quita antes, como en «qué hora es, Bark».
                    val enMi = it.groupValues[1].endsWith(" en"); val que = it.groupValues[1].removeSuffix(" en")
                    if (que in setOf("spotify", "youtube music", "la app de spotify")) return Orden.Musica("reproducir")
                    if (t.matches(NO_ES_CANCION) || que.split(' ').size > 14) return null
                    if (que.contains(r("\\b(?:alarma|temporizador|recordatorio|volumen|brillo|modo|pantalla|atencion|linterna|clima|noticias|chistes?|acertijos?|adivinanzas?|cuentos?|voz|trabalenguas|ejemplos?|captura)\\b")) || que in setOf("otro", "uno", "algo", "eso", "esto")) return null
                    val app = when { enMi -> "bark"; it.groupValues[2].isNotEmpty() -> it.groupValues[2].replace("yutub", "youtube"); t.contains("video") -> "youtube"; else -> "" }
                    Orden.PonerMusica(que, app)
                }
            }
        }
    }

    // ------------------------------------------------------------ preguntas que no necesitan al modelo
    private fun consultas(t: String): Orden? {
        if (t.matches(r("(?:sabes |me dices |me puedes decir |dime |y )?(?:que hora es|que horas son|dime la hora|la hora|me das la hora|tienes hora|que hora tienes)(?: .*)?"))) return Orden.Hora
        if (t.matches(r("(?:que (?:dia|fecha) (?:es|estamos)(?: hoy)?|a (?:que|cuanto|cuantos) (?:dia )?estamos|dime la fecha|que fecha.*|cual es la fecha.*|que dia es)"))) return Orden.Fecha()
        if (t.matches(r("que (?:dia|fecha) (?:es|sera) (?:mañana)"))) return Orden.Fecha(1)
        if (t.matches(r("que (?:dia|fecha) (?:fue|era) (?:ayer)"))) return Orden.Fecha(-1)
        if (!t.contains(r("\\b(?:gastas|cuido|cuidar|ahorr\\w*|dure|acabas)\\b")) && t.contains(r("\\b(?:bateria|pila|carga)\\b")) && t.contains(r("\\b(?:cuanta|cuanto|como|nivel|porcentaje|queda|tengo|estado|dime)\\b"))) return Orden.Bateria
        if (t.contains(r("\\b(?:espacio|almacenamiento|memoria libre)\\b")) && t.contains(r("\\b(?:cuanto|cuanta|queda|tengo|libre|dime)\\b"))) return Orden.Espacio
        Calculadora.extraer(t)?.let { return Orden.Calcular(it) }

        r("^$BUSCA (?:en )?(?:la )?wikipedia (?:a |que es |quien (?:es|fue) )?(.+)$").find(t)?.let { return Orden.Saber(it.groupValues[1]) }
        r("^$BUSCA (?:en )?(youtube|yutub|google|maps|mapas|mercado libre|amazon|wikipedia|spotify) (.+)$").find(t)?.let { return Orden.Buscar(it.groupValues[2], it.groupValues[1]) }
        r("^$BUSCA (?:sobre |informacion (?:de|sobre) )?(.+?)(?: en (youtube|yutub|google|maps|mapas|mercado libre|amazon|wikipedia|internet|spotify))?$").find(t)?.let { return Orden.Buscar(it.groupValues[1], it.groupValues[2].ifEmpty { "google" }) }
        r("^(?:como llego a|llevame a|ruta (?:a|hacia|para)|navega a|donde (?:esta|queda)) (.+)$").find(t)?.let { return Orden.Buscar(it.groupValues[1], "maps") }
        return null
    }

    // ------------------------------------------------------------ datos en vivo
    private const val MONEDA = "(dolar(?:es)?(?: canadienses?)?|euros?|pesos?(?: mexicanos?| colombianos?| argentinos?| chilenos?)?|yen(?:es)?|libras?(?: esterlinas?)?|reales?|yuan(?:es)?|quetzal(?:es)?|won(?:es|s)?|soles?)"
    private fun moneda(t: String) = when {
        t.contains("canadiense") -> "CAD"; t.startsWith("dolar") -> "USD"; t.startsWith("euro") -> "EUR"; t.contains("colombiano") -> "COP"; t.contains("argentino") -> "ARS"; t.contains("chileno") -> "CLP"; t.startsWith("peso") -> "MXN"
        t.startsWith("yen") -> "JPY"; t.startsWith("libra") -> "GBP"; t.startsWith("real") -> "BRL"; t.startsWith("yuan") -> "CNY"; t.startsWith("quetzal") -> "GTQ"; t.startsWith("won") -> "KRW"; else -> "PEN"
    }
    private val MONEDAS_DIGITALES = mapOf("bitcoin" to "bitcoin", "bitcoins" to "bitcoin", "bit coin" to "bitcoin", "ethereum" to "ethereum", "etereum" to "ethereum", "solana" to "solana", "dogecoin" to "dogecoin", "litecoin" to "litecoin")

    private fun enVivo(t: String): Orden? {
        r("^(?:vivo en|estoy en|mi ciudad es|cambia mi ciudad a|pon mi ciudad en) (.+)$").find(t)?.let { m -> val c = m.groupValues[1]; if (c.split(' ').size <= 4 && !c.contains(r("\\b(?:casa|escuela|trabajo|clase|camino|el|la|un|una)\\b"))) return Orden.MiCiudad(c) }
        r("^clima para mudar a (?:en |vivo en |estoy en |es )?(.+)$").find(t)?.let { return Orden.Clima(it.groupValues[1], mudar = true) }

        val sol = t.contains(r("\\b(?:amanece|sale el sol|amanecer|salida del sol)\\b")); val puesta = t.contains(r("\\b(?:anochece|se mete el sol|atardece|se oculta el sol|puesta de sol|atardecer|se pone el sol)\\b"))
        val lluvia = t.contains(r("\\b(?:llover|llovera|llueva|llueve|lloviendo|lluvia|paraguas|sombrilla|impermeable)\\b")) && (t.contains(r("\\b(?:va|vaya|esta|llovera|llueve|llueva|necesito|llevo|habra|hay|hoy|mañana|probabilidad|pronostico)\\b")))
        val clima = t.contains(r("\\b(?:clima|pronostico|que tiempo hace|que tiempo hara|como esta el tiempo|como esta el dia|como estara el dia)\\b")) || t.contains(r("\\b(?:hace|hara|haga|esta haciendo|va a hacer) (?:mucho |mucha )?(?:frio|calor|sol|viento)\\b")) || t.contains(r("\\b(?:que temperatura|a cuantos grados|cuantos grados|cuanto calor|cuanto frio)\\b")) && !t.contains(r("\\b(?:hierve|congela|son|fahrenheit|sol|luna)\\b")) || t.matches(r("(?:la )?temperatura(?: .*)?")) || t.contains(r("\\b(?:chamarra|sueter|abrigarme)\\b")) && t.contains(r("\\b(?:necesito|llevo|hace falta)\\b"))
        val uv = t.contains(r("\\b(?:indice uv|rayos uv|indice ultravioleta|bloqueador|protector solar)\\b"))
        if (t.contains(r("\\bcalidad del aire\\b|\\bcontaminacion\\b.*\\b(?:hoy|hay|esta)\\b"))) return Orden.Aire(lugar(t))
        if ((clima || lluvia || uv || ((sol || puesta) && t.contains(r("\\b(?:a que hora|cuando|hora)\\b")))) && !t.startsWith("pon ") && !t.startsWith("recuerdame")) {
            val dia = when { t.contains("pasado mañana") -> 2; t.contains(r("\\bmañana\\b(?<!la mañana)")) -> 1; else -> DIAS_SEMANA.indexOfFirst { t.contains(r("\\b$it\\b")) }.let { if (it < 0) 0 else ((it + 1 - java.time.LocalDate.now().dayOfWeek.value + 7) % 7).let { d -> if (d == 0) 0 else d } } }
            return Orden.Clima(lugar(t), dia, when { sol -> "sale"; puesta -> "mete"; uv -> "uv"; lluvia -> "lluvia"; else -> "general" })
        }

        r("(\\d+(?:\\.\\d+)?|\\bun|\\buna) $MONEDA (?:a|en) $MONEDA").find(t)?.let { m -> val a = moneda(m.groupValues[2]); val b = moneda(m.groupValues[3]); if (a != b) return Orden.Cambio(a, b, m.groupValues[1].toDoubleOrNull() ?: 1.0) }
        r("\\bcuant[oa]s? $MONEDA (?:son|es|valen|cuestan) (\\d+(?:\\.\\d+)?) $MONEDA").find(t)?.let { m -> val a = moneda(m.groupValues[3]); val b = moneda(m.groupValues[1]); if (a != b) return Orden.Cambio(a, b, m.groupValues[2].toDouble()) }
        r("\\b(?:tipo de cambio(?: del?)?(?: el)?|a (?:como|cuanto) (?:esta|anda|amanecio)(?: el| la)?|(?:cuanto|que) (?:esta|vale|cuesta|precio tiene)(?: el| la| un| una)?|precio del?(?: la)?|(?:como|en cuanto) (?:esta|anda|va)(?: el| la)|cuanto es un|valor del?) $MONEDA(?: hoy| ahorita| ahora)?$").find(t)?.let { m -> val a = moneda(m.groupValues[1]); return Orden.Cambio(if (a == "MXN") "USD" else a, "MXN", 1.0) }
        if (t.matches(r("(?:el )?(?:dolar|tipo de cambio)(?: hoy)?"))) return Orden.Cambio("USD", "MXN", 1.0)
        if (t.contains(r("\\b(?:vale|cuesta|precio|esta|anda|cuanto|como va)\\b")) || t.split(' ').size <= 2) MONEDAS_DIGITALES.entries.firstOrNull { t.contains(r("\\b${it.key}\\b")) }?.let { return Orden.Cripto(it.value, it.value) }

        if (t.matches(r("(?:oye )?(?:acaba de temblar|temblo|tembló|hubo (?:un )?(?:sismo|temblor|terremoto)|(?:cual fue |de cuanto fue )?(?:el )?ultimo (?:sismo|temblor)|(?:hubo |hay )?sismos?(?: hoy)?|de cuanto fue el (?:sismo|temblor)|donde (?:temblo|fue el (?:sismo|temblor))|temblores)(?: .*)?"))) return Orden.Sismos
        r("^(?:dame |dime |cuales son |muestrame |lee |leeme |que |ponme |pon |y )?(?:las |los )?(?:ultimas |nuevas )?(?:noticias|titulares)(?: hay| tienes)?(?: (?:de )?(?:hoy|ahorita|recientes|del dia))?(?:(?: hay)? (?:de|del|sobre|acerca de) (?:la |el |los |las )?(.+))?$").find(t)?.let { return Orden.Noticias(it.groupValues[1]) }
        if (t.matches(r("que (?:esta pasando|paso|ha pasado|hay de nuevo)(?: hoy)?(?: en (?:el mundo|mexico|el pais|las noticias))"))) return Orden.Noticias()
        r("^(?:como (?:quedo|quedaron|va|van)|quien (?:gano|va ganando)|cuanto quedo|resultado del?|a que hora juega|cuando juega) (?:el |la |los |las )?(.+?)(?: (?:ayer|anoche|hoy))?$").find(t)?.let { m -> val c = m.groupValues[1]; if (t.contains(r("\\b(?:partido|america|chivas|pumas|cruz azul|tigres|monterrey|pachuca|toluca|santos|leon|atlas|necaxa|tijuana|juarez|puebla|queretaro|mazatlan|seleccion|barcelona|real madrid|mundial|final|liga|f1|formula|pelea|clasico)\\b"))) return Orden.Noticias("$c resultado") }
        return null
    }

    private val DIAS_SEMANA = listOf("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo")
    /** «…en Guadalajara mañana» → «guadalajara». */
    private fun lugar(t: String) = r("\\b(?:en|de|para) (?!hoy\\b|mañana\\b|pasado\\b|la (?:semana|tarde|noche|mañana|ciudad$)|el |los |las |este |esta |ahorita|lluvia|sol\\b|casa\\b)([a-zñ][a-zñ .]{2,40}?)(?: (?:hoy|mañana|pasado mañana|ahorita|ahora|el \\w+|este \\w+))?$").find(t)?.groupValues?.get(1).orEmpty()

    // ------------------------------------------------------------ «¿quién fue…?», «¿qué es…?»
    private fun saber(t: String): Orden? {
        r("^(?:busca en wikipedia|wikipedia) (.+)$").find(t)?.let { return Orden.Saber(it.groupValues[1]) }
        r("^(?:y )?(?:dime |sabes |explicame |quiero saber |me puedes decir )?(?:que|quien|quienes) (?:es|son|fue|fueron|era|eran) (?:el |la |los |las |un |una |eso de )?(.+)$").find(t)?.let { m ->
            val q = m.groupValues[1]
            if (q.length >= 3 && !q.contains(r("^(?:eso|esto|lo que|mejor|peor|mas|bueno|malo|que|tu|mi|ese|esa|este|esta|aquel)\\b|\\b(?:tu|tus|mi|mis)\\b"))) return Orden.Saber(q)
        }
        r("^(?:que significa|que quiere decir|definicion de|definicion|hablame (?:de|sobre)|cuentame (?:de|sobre|quien (?:es|fue)|que es)|informacion (?:de|sobre)|que sabes (?:de|sobre)|explicame) (?:el |la |los |las |un |una )?(.+)$").find(t)?.let { m -> val q = m.groupValues[1]; if (q.length >= 3 && !q.contains(r("^(?:ti|mi|tu|eso|esto|algo|como|por que)\\b"))) return Orden.Saber(q) }
        r("^(?:cuando|donde|en que año) (?:nacio|murio|fue|se fundo|empezo|termino|ocurrio|queda|se invento|inicio) (?:el |la |los |las )?(.+)$").find(t)?.let { return Orden.Saber(it.groupValues[1]) }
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
