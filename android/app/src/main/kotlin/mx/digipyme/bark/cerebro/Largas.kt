package mx.digipyme.bark.cerebro

import mx.digipyme.bark.texto.Numeros

/**
 * Oraciones largas: «es que mañana entro temprano, así que ponme una alarma a las cinco».
 * Busca dónde empieza la orden de verdad, le quita lo que se platicó antes y después, y solo entonces la interpreta.
 * Si lo que hay es plática, algo que ya pasó o un «no hagas…», devuelve null y contesta la IA.
 */
class Largas(private val interpretar: (String) -> Orden?, /** ¿Hay una app con ese nombre? En una frase larga no se abre algo que solo se parece. */ private val hayApp: (String) -> Boolean, private val quiza: (String) -> Quiza? = { null }) {

    /** [entera]: lo que se entendió leyendo la frase completa, si algo se entendió. */
    fun buscar(dicho: String, entera: Orden?): Quiza? {
        val t = Numeros.aCifras(Arreglos.limpiar(dicho)).trim(); val p = t.split(' ')
        if (p.size < MINIMO && entera != null) return Quiza(entera)
        if (p.size < 3) return null
        // Lo que se dicta empieza por su verbo y va completo, aunque sea largo.
        if (entera != null && dictado(entera) && !CREAR.containsMatchIn(t)) return Quiza(entera)
        if (PLATICA.containsMatchIn(t)) return null
        var aMedias: Orden? = null
        for (i in p.indices) {
            if (!empieza(p, i)) continue
            val antes = p.subList(0, i).joinToString(" "); if (i > 0 && NO_ANTES.containsMatchIn("$antes ")) continue
            val desde = derecho(p.subList(i, p.size).joinToString(" "))
            conLoDeAntes(desde, antes)?.let { return Quiza(it) }
            if (DICTA.containsMatchIn(desde)) interpretar(desde)?.takeIf { dictado(it) || it is Orden.AgregarPendiente }?.let { return Quiza(it) }
            val corto = COLA.replace(desde, "").trim()
            val o = interpretar(corto)?.takeIf { sirve(it, corto) } ?: interpretar(desde)?.takeIf { sirve(it, desde) } ?: continue
            if (o is Orden.Preguntar) { aMedias = aMedias ?: conHoraDeAntes(corto, antes) ?: o; continue }
            return Quiza(o)
        }
        // Una herramienta que entendió la frase entera, de principio a fin, sabe más que las palabras sueltas: «comprime las últimas 2 fotos a menos de 40 kb».
        if (entera is Orden.Propia && entera.datos.values.all { it.split(' ').size <= 4 }) return Quiza(entera)
        // Nadie la dijo con sus palabras, pero hay palabras clave de una herramienta: primero en cada pedazo, que es donde se entiende de qué habla.
        for (x in listOf(t) + pedazos(t)) quiza(x)?.let { return it }
        for ((si, orden) in PISTAS) if (si.all { it.containsMatchIn(t) }) interpretar(orden)?.let { return Quiza(it) }
        aMedias?.let { return Quiza(it) }
        return entera?.takeIf { sirve(it, t) && it !is Orden.CompletarPendiente && it !is Orden.Saber && it !is Orden.Anotar }?.let { Quiza(it) }
    }

    /** ¿Aquí puede empezar una orden? */
    private fun empieza(p: List<String>, i: Int): Boolean {
        if (i == 0) return p[0] in VERBOS || p[0] in CON_QUE || PREGUNTA.containsMatchIn(p.take(6).joinToString(" "))
        val previa = p[i - 1]; val resto = p.subList(i, minOf(p.size, i + 6)).joinToString(" ")
        if (PREGUNTA.containsMatchIn(resto)) return previa != "no" && previa != "ni"
        if (p[i] in CON_QUE) return previa in PIDE || p.subList(maxOf(0, i - 2), i).joinToString(" ").let { it.endsWith("que me") || it.endsWith("que le") || it.endsWith("que nos") || it.endsWith("puedes me") }
        if (p[i] !in VERBOS) return false
        // «el que abre la puerta», «mi hermano sube el volumen»: cuentan algo, no lo piden.
        if (previa in NO_PIDE && !(previa == "que" && i > 1 && p[i - 2] == "asi")) return false
        if (previa in DE_ALGUIEN && p[i] in TAMBIEN_CUENTA) return false
        return !(p[i] in TAMBIEN_CUENTA && i <= 3 && SUJETO.matches(p.subList(0, i).joinToString(" ")))
    }

    /** «Que me despiertes» → «despiertame», para que lo entienda quien ya sabe de órdenes cortas. */
    private fun derecho(t: String): String { val v = t.substringBefore(' '); return CON_QUE[v]?.let { it + t.drop(v.length) } ?: t }

    /** «Tengo que tomarme la pastilla, recuérdamelo a las 10»: el «lo» está en lo que se dijo antes. */
    private fun conLoDeAntes(t: String, antes: String): Orden? {
        if (antes.isBlank()) return null
        Regex("^(?:recuerdamelo|recuerdame eso|avisame de eso|acuerdame) (.+)$").find(t)?.let { m -> val que = antes.replace(RELLENO, "").replace(Regex("^(?:tengo que|debo|necesito|hay que|me toca) "), "").replace(Regex("^(\\w+)me "), "$1me "); return interpretar("recuerdame ${COLA.replace(m.groupValues[1], "")} $que").takeIf { it is Orden.Recordatorio } }
        if (Regex("^(?:anotalo|apuntalo|anotamelo|apuntamelo)\\b").containsMatchIn(t)) return Orden.Anotar(antes.replace(RELLENO, ""))
        // «Tengo un montón de notificaciones, bórralas»: de qué habla se dijo antes.
        if (Regex("^[a-zñ]+l[aoe]s?\\b").containsMatchIn(t)) for ((verbo, cosas) in DE_ESO) if (verbo.containsMatchIn(t)) for ((cosa, orden) in cosas) if (cosa.containsMatchIn(antes)) interpretar(orden)?.let { return it }
        Regex("^cuanto es en pesos").find(t)?.let { Regex("(\\d+(?:\\.\\d+)? (?:dolares|euros|yenes|libras|quetzales)(?: canadienses)?)").find(antes)?.let { m -> return interpretar("${m.value} a pesos") } }
        Regex("^busca(?:me)?(?:l[ao]s?)? en (google|youtube|maps|internet|mercado libre|amazon)\\b").find(t)?.let { m -> OBJETO.find(antes)?.groupValues?.get(1)?.let { return Orden.Buscar(it, m.groupValues[1].replace("internet", "google")) } }
        return null
    }

    /** «Necesito levantarme a las seis, pon la alarma»: la hora se dijo antes. */
    private fun conHoraDeAntes(t: String, antes: String): Orden? = if (!t.contains("alarma")) null else Regex("\\ba las? \\d{1,2}(?: y (?:media|cuarto|\\d{1,2})| \\d{2})?(?: de la (?:mañana|tarde|noche|madrugada))?").findAll(antes).lastOrNull()?.let { interpretar("pon una alarma ${it.value}") }?.takeIf { it is Orden.Alarma }

    private fun sirve(o: Orden, t: String): Boolean = when (o) {
        is Orden.Preguntar -> t.split(' ').size <= 8; is Orden.PreguntarIA, is Orden.UsarIA -> true
        is Orden.AbrirApp -> hayApp(o.nombre) || mx.digipyme.bark.encima.Paginas.de(o.nombre) != null || o.nombre in FUNCIONES
        is Orden.CerrarApp -> o.nombre.isEmpty() && t.split(' ').size <= 4 || o.nombre.isNotEmpty() && hayApp(o.nombre)
        is Orden.PonerMusica -> o.busqueda.split(' ').size <= 9; is Orden.Buscar -> o.consulta.split(' ').size <= 14
        is Orden.CompletarPendiente, is Orden.Olvidar, is Orden.Recordar, is Orden.MiNombre, is Orden.MiCiudad -> t.split(' ').size <= 9
        is Orden.Callar, is Orden.Repetir -> t.split(' ').size <= 3
        is Orden.Saber -> o.tema.split(' ').size <= 6
        is Orden.Clima -> !FIGURADO.containsMatchIn(t) && (t.split(' ').size < MINIMO || PIDE_CLIMA.containsMatchIn(t))
        is Orden.Bateria -> !Regex("\\b(?:carro|coche|moto|laptop|computadora|control|reloj|camara|bocina)\\b").containsMatchIn(t)
        is Orden.Volumen, is Orden.Brillo -> !AJENO.containsMatchIn(t)
        else -> true
    }
    private fun dictado(o: Orden) = o is Orden.Anotar || o is Orden.Recordatorio || o is Orden.Mensaje || o is Orden.Recordar || o is Orden.Ensenar || o is Orden.PreguntarIA || o is Orden.GuardarContacto
    private fun pedazos(t: String) = t.split(Regex(" (?:porque|entonces|asi que|y|pero|es que|pues|que ya) ")).filter { it.split(' ').size in 3..16 }.reversed()

    private companion object {
        const val MINIMO = 7
        private fun l(t: String) = t.split(' ').toSet()
        /** En imperativo. Fuera quedan los que se escriben igual que algo ya hecho: «apague», «subi», «baje». */
        val VERBOS = l("pon ponme ponle ponla ponlo abre abreme abrela prende prendeme prendela enciende enciendela encendela apaga apagame apagala apagalo sube subele subelo baja bajale bajalo quita quitale quitame quitala activa activame desactiva cierra cierrame cierralas cierralos " +
            "busca buscame buscala buscalo buscalos buscalas anota anotame anotalo apunta apuntame apuntalo apuntamelo recuerdame recuerdamelo avisame despiertame levantame agrega agregame añade reproduce reproduceme toca tocame pausa pausale cambia cambiale pasa pasala pasalo salta saltala saltatela sigue siguele " +
            "dime dame lee leeme copia copiame escanea escaneame traduce traduceme resume resumelo resumeme toma tomame graba grabame transcribe transcribela transcribelo escribela resumela traducelo traducela leelo leela leelas anotamelo escaneala escanealo prendelo cambiala apagatela bloquea bloqueame regresa regresame borra borrame borralas borralos limpia limpiame libera revisa revisame checa checame muestrame enseñame llama llamale marca marcale manda mandale silencia calcula convierte entra ve echa echame deja callate duermete apagate comparte crea ayudame hazme modo")
        /** También son «él abre», «ella sube». */
        val TAMBIEN_CUENTA = l("abre prende apaga sube baja quita activa cierra busca anota apunta agrega toca pausa cambia pasa salta sigue lee copia toma graba borra limpia revisa checa llama marca manda deja crea entra enciende reproduce")
        val CON_QUE = mapOf("pongas" to "pon", "prendas" to "prende", "enciendas" to "enciende", "apagues" to "apaga", "abras" to "abre", "cierres" to "cierra", "busques" to "busca", "digas" to "dime", "despiertes" to "despiertame", "levantes" to "despiertame", "recuerdes" to "recuerdame", "avises" to "avisame", "subas" to "sube", "bajes" to "baja", "leas" to "lee", "copies" to "copia", "anotes" to "anota", "apuntes" to "apunta", "quites" to "quita", "actives" to "activa", "toques" to "toca", "reproduzcas" to "reproduce", "borres" to "borra", "agregues" to "agrega", "escanees" to "escanea", "traduzcas" to "traduce", "transcribas" to "transcribe", "cambies" to "cambia", "bloquees" to "bloquea", "tomes" to "toma", "grabes" to "graba", "limpies" to "limpia", "liberes" to "libera",
            "decir" to "dime", "poner" to "pon", "abrir" to "abre", "buscar" to "busca", "prender" to "prende", "apagar" to "apaga", "leer" to "lee", "copiar" to "copia", "subir" to "sube", "bajar" to "baja", "checar" to "checa", "decirme" to "dime", "ponerme" to "ponme", "abrirme" to "abreme", "buscarme" to "buscame", "leerme" to "leeme", "despertarme" to "despiertame", "recordarme" to "recuerdame")
        val DE_ALGUIEN = l("me te le les se nos")
        val DICTA = Regex("^(?:anota|anotame|apunta|apuntame|recuerdame|avisame|manda|mandale|agrega|agregame|añade)\\b")
        /** El volumen de la tele o de los demás no es el del teléfono. */
        val AJENO = Regex("\\b(?:tele|television|vecin[oa]s?|radio|estereo|la gente|camion|le subio|le bajo|bocina del vecino)\\b")
        /** Verbo con «lo» o «la» → de qué se venía hablando → la orden completa. */
        val DE_ESO: List<Pair<Regex, List<Pair<Regex, String>>>> = listOf(
            Regex("^(?:borra|quita|elimina|limpia)l[aoe]s?\\b") to listOf(Regex("\\bnotificaciones|\\bavisos\\b") to "borra las notificaciones", Regex("\\bnotas\\b") to "borra mis notas"),
            Regex("^(?:cierra|quita)l[ao]s\\b") to listOf(Regex("\\b(?:apps|aplicaciones|pestañas|ventanas)\\b") to "cierra todas las apps"),
            Regex("^apagal[ao]\\b") to listOf(Regex("\\b(?:lampara|linterna|luz)\\b") to "apaga la linterna", Regex("\\b(?:musica|cancion|rola)\\b") to "pausa la musica", Regex("\\balarma\\b") to "abre las alarmas"),
            Regex("^(?:prende|enciende)l[ao]\\b") to listOf(Regex("\\b(?:lampara|linterna|luz)\\b") to "prende la linterna"),
            Regex("^(?:salta|sáltate|saltate|cambia|pasa|quita)l[ao]\\b(?! a texto)") to listOf(Regex("\\b(?:musica|cancion|rola|canciones)\\b") to "siguiente cancion"),
            Regex("^(?:transcribe|pasa|convierte|escribe)l[ao]s?\\b") to listOf(Regex("\\b(?:nota de voz|audio|grabe|clase|junta|grabacion|mensaje de voz)\\b") to "pasa a texto mi ultimo audio"),
            Regex("^resumel[ao]\\b") to listOf(Regex("\\b(?:articulo|pagina|noticia|texto|mensaje|publicacion)\\b") to "resume esta pagina"), Regex("^traducel[ao]\\b") to listOf(Regex("\\b(?:ingles|frances|idioma|texto|mensaje|pagina|articulo)\\b") to "traduce la pantalla"),
            Regex("^(?:lee|leeme)l[ao]s?\\b") to listOf(Regex("\\bnotas\\b") to "lee mis notas", Regex("\\bpendientes\\b") to "lee mis pendientes", Regex("\\b(?:mensaje|pantalla|articulo|noticia|texto)\\b") to "leeme la pantalla", Regex("\\b(?:qr|codigo)\\b") to "lee el codigo qr"),
            Regex("^(?:escanea|lee)l[ao]\\b") to listOf(Regex("\\bqr\\b") to "lee el codigo qr", Regex("\\b(?:hoja|documento|credencial|papel)\\b") to "escanea una hoja"))
        /** Palabras clave que juntas solo pueden ser una herramienta, aunque nadie haya dicho la orden. */
        val PISTAS: List<Pair<List<Regex>, String>> = listOf(
            listOf(Regex("\\bescane\\w+"), Regex("\\b(?:hojas?|documentos?|papel(?:es)?|tarea|credencial|recibos?)\\b")) to "escanea una hoja",
            listOf(Regex("\\b(?:juntar|unir|combinar|junta|une)\\b"), Regex("\\bpdfs?\\b")) to "une varios pdf",
            listOf(Regex("\\b(?:crear|hacer|haz|crea)\\b"), Regex("\\b(?:documento|archivo) (?:de|en) word\\b")) to "crea un documento de word",
            listOf(Regex("\\b(?:calendario|agenda)\\b"), Regex("\\bque (?:tengo|hay)\\b"), Regex("\\bmañana\\b")) to "que tengo mañana en mi calendario",
            listOf(Regex("\\b(?:calendario|agenda)\\b"), Regex("\\bque (?:tengo|hay)\\b")) to "que tengo hoy en mi calendario",
            listOf(Regex("\\bqr\\b"), Regex("\\b(?:lee\\w*|escane\\w*|abr\\w*|que dice|a donde)\\b")) to "lee el codigo qr",
            listOf(Regex("\\b(?:memoria|espacio|almacenamiento)\\b"), Regex("\\b(?:que puedo borrar|que borro|ya no (?:tengo|hay|tiene|cabe)|sin|llen[oa]|liber\\w+)\\b"), Regex("\\b(?:celular|telefono|cel|fotos|apps|borrar|borro)\\b")) to "libera espacio")
        val PIDE = l("que puedes puede podrias podras me quisieras")
        val NO_PIDE = l("no ni que se el la los las quien quienes nadie alguien siempre nunca nos lo un una mi su como cuando donde si")
        val SUJETO = Regex("(?:mi|el|la|su|un|una|tu)(?: [a-zñ]+){1,2}")
        /** Preguntas que ya sé contestar, dichas a media oración. */
        val PREGUNTA = Regex("^(?:que (?:hora es(?! (?:mi|el|la|tu|su)\\b)|horas son|dia es|fecha es|dia estamos|temperatura|clima|noticias|pendientes tengo|tengo (?:hoy|mañana|en (?:mi|el) calendario|que hacer)|hay en (?:mi calendario|la pantalla|mi agenda)|dice (?:aqui|la pantalla))|cuant[oa]s? (?:es|son|bateria|pila|espacio|esta el)|a (?:como|cuanto) (?:esta|anda)|como (?:va a estar|esta|estara) el (?:clima|tiempo|dolar)|(?:si )?(?:va a|vaya a|ira a) (?:llover|hacer (?:mucho )?(?:frio|calor|viento))|si (?:llueve|hace (?:frio|calor))|(?:haga|hara) (?:mucho )?(?:frio|calor|viento)|(?:llueva|llovera)\\b|cuales son (?:las (?:ultimas )?noticias|mis (?:pendientes|notas))|quien (?:fue|es|era) (?!el que|la que|mi|tu)|que es (?:el |la |un |una |los |las )?[a-zñ]+$|la hora$|cual es la hora)")
        /** Lo que sobra después de la orden: la explicación. */
        val COLA = Regex(" (?:porque|por que ya|ya que|es que|para (?:que|poder|tomar\\w*|ver|ir|no|mandar\\w*|concentrar\\w*|estudiar|hacer|dormir\\w*|entregar\\w*)|si no|antes de que|que se me|que ya|y asi|gracias|por favor|un momento|un ratito|un rato|de una vez|vamos a|que (?:me|le|nos) )\\b.*$| (?:ya|ahi|pues|bark)$")
        val RELLENO = Regex("^(?:(?:oye|bueno|mira|fijate(?: que)?|es que|hijole|a ver|pues|ay|este) )+")
        val NO_ANTES = Regex("(?:\\bno (?:me |le |quiero que |vayas a )?|\\bnunca |\\b(?:me|le|nos|les) (?:dijo|dijeron|pidio|pidieron|dice|dicen) que |\\b(?:cada vez|siempre) que )$")
        val OBJETO = Regex("(?:llegar a|ir a|encontrar|comprar(?:me)?|saber (?:de|sobre)|buscando|buscar|busco|visitar|conocer) (?:el |la |los |las |un |una |unos |unas )?(.+)$")
        val FUNCIONES = setOf("camara", "calculadora", "galeria", "fotos", "contactos", "telefono", "reloj", "calendario", "navegador", "internet", "mensajes", "correo", "mapas", "musica")
        const val ALGO = "(?:un |una |unos |unas |el |la |los |las |\\d+ )?(?:\\w+ )?"
        /** Pide que se escriba o se invente algo. Para documentos ya está su herramienta. */
        val CREAR = Regex("\\b(?:escribe(?:me)?|inventa(?:me)?|cuentame|redacta(?:me)?|haz(?:me)?|dame|platicame|imagina) $ALGO(?:cuento|historia|poema|cancion sobre|carta de amor|ideas?|lista de (?:temas|ideas)|introduccion|consejos?|ejemplos?|opinion|chiste sobre|frases?|rutina|receta)\\b")
        /** Se platica, se opina, se cuenta algo o se pide consejo: es para la IA. */
        val PLATICA = Regex(CREAR.pattern + "|\\b(?:que (?:opinas|piensas|harias|me (?:recomiendas|aconsejas|conviene)|se siente|le digo|le contesto)|(?:a )?tu (?:que (?:opinas|piensas|harias)|crees que)|como (?:le hago (?:para|si)|puedo (?:convencer|decirle|pedirle|hacerle|mejorar)|me (?:quito|animo))|por donde empiezo|dame (?:un )?consejo|necesito (?:un )?consejo|si (?:tuviera|pudieras|fueras|yo fuera|hubiera)|explicame (?:la diferencia|por que|como)|ayudame a (?:pensar|decidir|entender|redactar|escribirle|estudiar|preparar)|ayudar a (?:redactar|escribir|pensar|decidir|entender)|que significa soñar|de veras|solo quiero (?:platicar|hablar|que me escuches))\\b|^(?:por que|cual es (?:el|la) mejor)\\b|\\bque hago$|^que hago (?:si|cuando|para)\\b")
        /** «Hace mucho calor en el salón» lo cuenta; «¿va a hacer calor?» lo pregunta. */
        val PIDE_CLIMA = Regex("\\b(?:va(?:ya)? a|ira a|crees|sabes|sabras|dime|checa|checame|como|que|cuant[oa]s?|quiero saber|necesito saber|si|no se|haga|llueva|llovera|hara|pronostico|necesito|llevo)\\b")
        val FIGURADO = Regex("\\bclima (?:de (?:mi|la|el|nuestra) (?:casa|familia|oficina|trabajo|salon|equipo|empresa|negocio)|laboral|politico|social)|cambio climatico|\\b(?:ayer|anoche|antier|estuvo|llovio|hizo|hacia|la semana pasada)\\b")
    }
}
