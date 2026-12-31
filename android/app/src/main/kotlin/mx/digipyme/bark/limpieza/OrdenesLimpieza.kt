package mx.digipyme.bark.limpieza

import android.content.Intent
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Quiza
import mx.digipyme.bark.cerebro.Taller
import mx.digipyme.bark.limpieza.Criba.Lista

/** «Limpia mi teléfono», «busca archivos repetidos», «¿tengo virus?». Abre la lista; borrar siempre se confirma viéndola. */
object OrdenesLimpieza : Modulo {
    override val nombre = "limpieza"
    override val tema = "Limpiar y acelerar"

    private const val VER = "(?:abre|abreme|busca|buscame|buscar|encuentra|encuentrame|muestra|muestrame|enseñame|ver|quiero ver|dime|revisa|revisame|checa|checame|cheques?|chequea|hay|tengo|que hay|cuales son|cual es|analiza|escanea|detecta|dame)"
    private const val BORRA = "(?:borra|borrame|borrar|elimina|eliminame|eliminar|quita|quitame|quitar|limpia|limpiame|limpiar|deshazte de|tira|quiero borrar|quiero eliminar|ayudame a borrar|selecciona)"
    private const val HACE = "(?:$VER|$BORRA)"
    private const val ART = "(?:(?:todos|todas|mis|mi|los|las|el|la|unos|unas|de|si|que|algunos|algunas|algun|alguna|un|una|hay|tengo|cuales|son|cuantos|cuantas|esos|esas) )*"
    private const val TEL = "(?:telefono|celular|dispositivo|aparato|almacenamiento|equipo|memoria interna|movil)"
    private const val LENTO = "lent[oa]|lentisimo|alentad[oa]|trabad[oa]|traba|trabando|trabe|pasmad[oa]|pasma|cicl[ao]|ciclad[oa]|ciclando|congelad[oa]|congela|congelando|atorad[oa]|atora|pega|pegado|laguead[oa]|lagueando|laguea|con lag|tarda(?:ndo)?(?: (?:mucho|demasiado|en .*))?|tardad[oa]|calienta|calentando|caliente|no responde|responde lento|arrastrando|torpe"
    private const val FIN = "(?: (?:del?|en|de|que tengo|que hay|hay|tengo|que tenga|que tengas|guardad[oa]s|viej[oa]s|en total|(?:el|mi|la|este) ?$TEL|(?:el|mi) sistema|$TEL|sistema|la galeria|mi galeria|galeria|ahi|por favor|para borrar(?:los|las)?|y borral[oa]s|y eliminal[oa]s|para liberar espacio))*"

    private val FORMAS: List<Pair<Regex, String>> = listOf(
        "$HACE $ART(?:(?:archivos|fotos|imagenes|videos|documentos|canciones|cosas|elementos|datos|ficheros) )?(?:repetid[oa]s|duplicad[oa]s|iguales|clonad[oa]s)$FIN|(?:archivos|fotos|videos)? ?(?:repetid[oa]s|duplicad[oa]s)|$HACE ${ART}(?:copias|duplicados) (?:de (?:archivos|fotos))$FIN" to "repetidos",
        "$HACE $ART(?:(?:archivos|cosas|videos|fotos|documentos|elementos) )?(?:(?:mas |muy )?(?:pesad[oa]s|grandes)|gigantes|enormes|que (?:mas )?(?:pesan|ocupan|pesen|ocupen|gastan)(?: (?:mas|mucho|mas espacio|mucho espacio|espacio))?)$FIN|(?:que )?(?:es lo que )?(?:(?:me |mas |esta )*(?:ocupa|ocupando|gasta|pesa|llena|llenando|quita)) ?(?:(?:mas|tanto|mucho|el|mi) )*(?:espacio|memoria|almacenamiento)?$FIN|que (?:archivos|cosas) (?:pesan|ocupan) mas$FIN|(?:archivos|videos) (?:mas )?(?:pesados|grandes)" to "pesados",
        "$BORRA $ART(?:fotos|foto|imagenes|galeria)$FIN" to "fotos",
        "$BORRA $ART(?:videos|video)$FIN" to "videos",
        "$BORRA $ART(?:audios|notas de voz|grabaciones)$FIN" to "audios",
        "$BORRA $ART(?:documentos|archivos|pdfs?)$FIN" to "documentos",
        "$HACE $ART(?:capturas(?: de pantalla)?|screenshots|pantallazos)$FIN" to "capturas",
        "$HACE $ART(?:(?:archivos|fotos|videos|imagenes|audios|cosas|basura|memes) )+(?:de|del|que (?:llegaron|me mandaron|mandan) por|por) whatsapp$FIN|(?:limpia|vacia) (?:el )?whatsapp" to "whatsapp",
        "$BORRA $ART(?:descargas|carpeta de descargas)$FIN|vacia (?:las |mis )?descargas" to "descargas",
        "$HACE $ART(?:instaladores|apks?|archivos apk|descargas a medias|sobras)$FIN" to "sobras",
        "(?:$VER|ve a) ?(?:la |mi )?(?:papelera|papelera de reciclaje|bote de basura)$FIN|(?:que hay en la|la) papelera|(?:recupera|restaura|regresa|recuperar|restaurar) $ART(?:foto|fotos|archivos?|videos?|documentos?|lo que borr[ea]|lo borrado|borrad[oa]s)(?: (?:borrad[oa]s?|eliminad[oa]s?|que borr[ea]|que elimine))*$FIN|(?:vacia|vaciar|limpia) (?:la |mi )?papelera$FIN" to "papelera",
        "(?:$VER )?(?:si )?(?:(?:hay|tengo|tiene|tenga|esta) )?$ART(?:(?:algun|un) )?(?:virus|malware|troyanos?|software malicioso|spyware|apps? (?:sospechosas?|raras?|peligrosas?|maliciosas?|extrañas?|espias?)|aplicacion(?:es)? (?:sospechosas?|raras?|peligrosas?|maliciosas?|extrañas?|espias?)|procesos (?:sospechosos|raros|extraños|maliciosos))$FIN|(?:revisa|checa|analiza|escanea|cheques?) $ART(?:apps|aplicaciones|seguridad)$FIN|(?:me |ya me |creo que me )?(?:hackearon|estan espiando|espian)(?: el $TEL)?|$TEL (?:infectado|hackeado)" to "apps",
        "(?:cierra|cerrar|mata|deten|termina|elimina|quita|borra) (?:los |todos los |el |esos |cualquier )?(?:virus|malware|troyanos?|procesos? (?:que .*|sospechosos?|raros?|extraños?|maliciosos?|infectados?))$FIN" to "procesos",
        "(?:borra|limpia|vacia|elimina|quita)(?:r|me)? (?:la |el |toda la |todo el )?cache(?: de (?:las |mis |todas las )?(?:apps|aplicaciones))?$FIN" to "cache",
        "(?:(?:por ?que|porque|a que se debe que|que tiene|que le pasa a|sabes por ?que) )(?:.* )?(?:(?:mi |el |este )?$TEL )?(?:esta |anda |va |se siente |se pone |es |se |tan )*(?:$LENTO)(?: .*)?|(?:mi |el |este )?$TEL (?:me )?(?:esta |anda |va |ya esta |se siente |se pone |se |ya se |siempre |a cada rato )*(?:muy |bien |todo |super |demasiado |mas |tan )*(?:$LENTO)(?: (?:mucho|muy feo|bastante|ultimamente|hoy|ya|demasiado|de repente|a cada rato|cuando .*))*|(?:esta |anda |va |se siente |ya esta )(?:muy |bien |todo |super )*(?:lent[oa]|trabad[oa]|pasmad[oa]|alentad[oa]) (?:mi |el |este )$TEL|(?:que |que cosa |quien )(?:esta |me esta )?(?:hace|pone|haciendo|poniendo|alenta|alenta|frena|frenando|alentando)(?: que)? (?:mas )?(?:lento )?(?:a |al )?(?:mi |el |este )?$TEL(?: lento)?|(?:revisa|checa|diagnostica|analiza|dime|haz(?:me)? un diagnostico|diagnostico|que tan rapido (?:va|esta))(?: (?:de|del|a|al|como (?:esta|anda|va)|el estado|la salud|la velocidad|el rendimiento|mi|el|este))* $TEL|(?:como (?:esta|anda|va)|estado|salud) (?:de |del )?(?:mi |el )?$TEL" to "lento",
        "(?:optimiza(?:r|me|lo)?|optimizacion|acelera(?:r|me|lo)?|agiliza(?:r|me|lo)?|haz(?:me|lo)? (?:que )?(?:vaya |mas rapido |que vaya mas rapido )?|mejora(?:r|me)?(?: la velocidad| el rendimiento)?|ponme|pon|deja(?:me)?|arregla(?:r|me|lo)?|repara(?:r|me)?|dale (?:una )?(?:optimizada|arreglada|mantenimiento))(?: (?:de|del|al?|mi|el|este|la|velocidad|rendimiento|lentitud|que|vaya|abra|las|cosas|apps|mas|rapido|un poco|bien|$TEL))* ?(?:$TEL(?: (?:mas )?(?:rapido|lento|veloz))?|mas rapido|la lentitud|rendimiento)|optimiza(?:r|me|lo|cion)?|(?:(?:quiero|necesito) )?(?:que )?(?:(?:mi |el )?$TEL )?(?:vaya|sea|este|abra|ande)(?: (?:mi |el )?$TEL)?(?: (?:las |mis )?(?:cosas|apps|aplicaciones))? mas rapido(?: (?:mi |el )?$TEL)?|(?:quitale|quita) lo lento(?: .*)?|(?:libera|limpia) (?:la )?memoria ram" to "optimizar",
        "(?:$VER|elimina|borra|quita|desinstala) ?$ART(?:apps?|aplicaciones?) (?:que (?:ya )?no (?:uso|ocupo|abro|utilizo)|sin usar|olvidadas?|viejas?)$FIN|(?:que|cuales|cuales son las) (?:apps|aplicaciones) (?:son las )?(?:que )?(?:ya )?no (?:uso|ocupo|abro|utilizo)$FIN" to "sin_usar",
        "(?:saca|quita|quitale|borra|borrale|tira|limpia|elimina|busca) (?:toda )?(?:la |el |las |los )?(?:basura|chatarra|cochinero|sobras|porqueria) (?:a|al|de|del|en|que tiene|que hay en) (?:todo )?(?:mi |el |este )?$TEL|$HACE $ART(?:archivos temporales|temporales|(?:archivos )?basura|archivos inutiles|archivos ocultos|carpetas vacias|cochinero)$FIN|lo mas facil de borrar|que puedo borrar$FIN|que me sugieres borrar" to "faciles",
        "(?:limpia(?:r|me|dor)?|limpieza|haz(?:me)? (?:una )?limpieza|dale (?:una )?limpieza)(?: (?:de|del|al?|en|a fondo|general|profunda|completa|un poco|bien|el|mi|este|$TEL))*|(?:libera(?:r|me)?|hazme|haz|recupera|consigue|necesito|quiero|falta|me falta|ocupo|gana) (?:mas |un poco de |algo de )?(?:espacio|almacenamiento)$FIN|(?:mi |el |este )?$TEL (?:esta |anda |ya esta |se siente )?(?:muy |bien |todo )?(?:lleno|saturado)|(?:esta |ya esta |tengo )(?:llena|lleno) (?:la |el |mi )?(?:memoria|almacenamiento|$TEL)|(?:(?:ya )?(?:no )?(?:me )?(?:queda|cabe|tengo) (?:nada|mas espacio|espacio))|(?:la |mi )?memoria (?:esta |ya esta )?llena|(?:esta )?llena la memoria" to "inicio",
    ).map { Regex("(?:${it.first})") to it.second }

    override fun entender(t: String): Orden? {
        if (t.length > 90 || t.contains("cierra") && t.contains(Regex("\\b(?:apps|aplicaciones|pestañas)\\b"))) return null
        return FORMAS.firstOrNull { it.first.matches(t) }?.let { Orden.Propia(nombre, it.second) }
    }

    override val ejemplos = listOf("limpia mi teléfono", "por qué está lento mi teléfono", "optimiza mi teléfono", "qué apps no uso", "busca archivos repetidos", "qué archivos pesan más", "borra fotos", "borra videos", "borra documentos", "borra las capturas", "borra fotos de whatsapp", "borra las descargas", "busca instaladores", "abre la papelera", "revisa si tengo virus", "borra la caché", "libera espacio")

    override val guias = listOf(
        Guia("Limpiar el teléfono", listOf("limpiar", "limpieza", "limpiar el telefono", "liberar espacio", "borrar fotos", "borrar archivos", "archivos pesados", "papelera"), listOf("Di «limpia mi teléfono» y verás qué ocupa tu espacio.", "Entra a una lista, toca lo que ya no quieras y revisa abajo cuánto pesa.", "Toca «Borrar». Te enseño cuántos son antes de hacerlo y van a la papelera 30 días.", "Para ganar el espacio de una vez, vacía la papelera."), listOf("limpia mi teléfono", "qué archivos pesan más", "borra las capturas", "abre la papelera"), "limpia mi teléfono"),
        Guia("Hacer que el teléfono vaya más rápido", listOf("telefono lento", "optimizar", "optimizar el telefono", "acelerar", "velocidad", "diagnostico"), listOf("Di «por qué está lento mi teléfono» y reviso espacio, memoria, temperatura, ahorro de batería y días sin reiniciar.", "Cada cosa que lo frena trae su motivo y un botón: lo que puedo arreglar lo hago yo, y para lo demás abro la pantalla exacta.", "«Optimizar» suelta mi propia memoria y, si queda poca, cierra tus apps abiertas. No borra nada y te digo cuánto cambió.", "Yo te aviso cada semana si encuentro algo. Ahí mismo cambias cada cuánto, o lo apagas."), listOf("por qué está lento mi teléfono", "optimiza mi teléfono", "qué apps no uso"), "por qué está lento mi teléfono"),
        Guia("Archivos repetidos", listOf("repetidos", "duplicados", "fotos repetidas", "archivos duplicados"), listOf("Di «busca archivos repetidos» y espera a que compare el contenido.", "Las copias ya salen marcadas y siempre se queda una.", "Toca la foto para verla en grande y desmarca lo que quieras conservar."), listOf("busca archivos repetidos", "borra fotos repetidas"), "busca archivos repetidos"),
        Guia("Revisar tus apps", listOf("virus", "seguridad", "apps sospechosas", "revisar apps", "antivirus"), listOf("Di «revisa si tengo virus» y te enseño las apps que conviene mirar, con el motivo.", "No soy un antivirus: que una app salga ahí no quiere decir que sea mala.", "Desde ahí puedes detenerla o desinstalarla, y abrir Play Protect, que sí la analiza."), listOf("revisa si tengo virus", "revisa mis apps"), "revisa mis apps"),
    )

    private val DICE = mapOf(
        "inicio" to "Aquí está lo que ocupa tu espacio.", "sin_usar" to "Estas son las apps que no abres hace más de un mes.", "faciles" to "Esto es lo más fácil de borrar.", "repetidos" to "Busco los repetidos comparando su contenido.", "pesados" to "Estos son los que más pesan.", "fotos" to "Elige las fotos que ya no quieras.", "videos" to "Elige los videos que ya no quieras.",
        "audios" to "Elige los audios que ya no quieras.", "documentos" to "Elige los documentos que ya no quieras.", "capturas" to "Aquí están tus capturas, las más viejas primero.", "whatsapp" to "Esto llegó por WhatsApp.", "descargas" to "Aquí están tus descargas.", "sobras" to "Instaladores y descargas a medias, casi siempre sobran.",
        "papelera" to "Aquí está la papelera.", "apps" to "Estas son las apps que conviene mirar, con el motivo. No soy un antivirus.", "cache" to "Android limpia la caché en su propia ventana. Ahí lo confirmas.",
        "procesos" to "Android no me deja ver ni cerrar los procesos de otras apps. Lo que sí puedo es revisar tus apps y decirte cuáles conviene mirar.")
    private val PREGUNTAS = mapOf("lento" to "¿Quieres que revise por qué va lento tu teléfono?", "optimizar" to "¿Quieres que optimice tu teléfono?", "inicio" to "¿Quieres que te enseñe qué limpiar del teléfono?", "repetidos" to "¿Busco archivos repetidos?", "apps" to "¿Reviso tus apps?", "faciles" to "¿Te enseño lo más fácil de borrar?", "pesados" to "¿Te enseño qué pesa más?")
    override val frases = DICE.values.toList() + listOf("Te queda poco espacio.", "Tu teléfono se está quedando sin espacio. Di «limpia mi teléfono» y te ayudo.", "Listo, a la papelera.", "Listo, borrado.", Diagnostico.UNA, Diagnostico.VARIAS, Diagnostico.NADA, Diagnostico.ENSENO, Diagnostico.CONSEJO, "Va, lo reviso y lo optimizo.", "No había nada que yo pudiera arreglar solo.", "Para cerrar tus apps me falta el permiso de accesibilidad.",
        "Aquí sigo, hablando.", "Listo, ya te hablo otra vez.") + Freno.entries.map { it.frase }.filter { it.isNotEmpty() } + PREGUNTAS.values

    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta {
        if (o.accion == "lento") { val d = Diagnostico.revisar(Diagnostico(taller.ctx).medir(false)); return taller.abrir(pantalla(taller).putExtra("ver", "inicio"), "la revisión", Diagnostico.decir(d)).let { Respuesta(it) } }
        if (o.accion == "optimizar") return Respuesta(taller.abrir(pantalla(taller).putExtra("ver", "optimizar"), "la optimización", "Va, lo reviso y lo optimizo."))
        val a = if (o.accion == "procesos") "apps" else o.accion
        val r = taller.abrir(pantalla(taller).putExtra("ver", a), "la limpieza", DICE[o.accion]!!)
        return Respuesta(if (a == "inicio" && r == DICE["inicio"] && Almacen(taller.ctx).espacio().lleno) "Te queda poco espacio. $r" else r)
    }

    private fun pantalla(t: Taller) = Intent(t.ctx, LimpiarActivity::class.java)

    // ------------------------------------------------------------ frases parecidas y palabras sueltas
    private val DEL_TEL = Regex("\\b(?:telefono|telefon|celular|cel|celu|movil|aparato|equipo|dispositivo|android|redmi|xiaomi|apps?|aplicaciones|almacenamiento|bark|pantalla|galeria)\\b")
    /** De lo que se habla no es del teléfono. */
    private val DE_OTRA_COSA = Regex("\\b(?:internet|wifi|red|datos|carro|coche|moto|compu|computadora|laptop|pc|tele|television|consola|juego|cancion|musica|video|perro|gato|novi[oa]|mama|papa|casa|cuarto|cocina|ropa|cafe|comida|agua|clima|calor|dia|trafico|maestr[oa]|profe|tarea|receta|pelicula|libro|estoy|ando|me siento|soy|vas|hablas|habla|cancha|zapatos|mesa|baño|plato|patio|corazon|alma|alarma|volumen|brillo|temporizador|nota|notas|recordatorio|pendiente|pendientes|notificacion|notificaciones|pestañas?|historial|contactos?|llamadas?|recomiend[a-z]*|compr[a-z]+|vend[a-z]+|cuestan?|marcas?|cita|citas|evento)\\b")
    private val PISTAS = listOf(
        "repetidos" to Regex("\\b(?:repetid|duplicad|clonad|repitid|reptid)"),
        "apps" to Regex("\\b(?:virus|birus|biru|malware|malwer|troyan|hacke|jacke|espiando|spyware|espayware)"),
        "optimizar" to Regex("\\b(?:optimi[zscv]|optimic|octimi|obtimi|optimo|aceler|aseler|agili[zsc]|ajili|mantenimiento|rendimiento|mas rapid|mas veloz|fluid)"),
        "lento" to Regex("\\b(?:lent[oai]|lente\\b|lentisim|alenta|trab[ae]\\b|trabad|trabando|trava|pasmad|pasma\\b|cicla|sicla|congel|conjel|atorad|atora\\b|laguea|lageado|lag\\b|lagg|tardad|tarda (?:mucho|demasiado|un monton|en (?:abrir|cargar|responder))|no responde|no reacciona|calient|calenta|despacio|arrastr|tortuga)"),
        "pesados" to Regex("\\b(?:pesad[oa]s|que (?:mas )?pesa|que (?:mas )?ocupa)"),
        "faciles" to Regex("\\b(?:basura|vasura|sobras|inservibles?|inutil|chatarra|cochinero|tiradero)"),
        "inicio" to Regex("\\b(?:limpi[ae]|limpie(?:za|sa|cita)|linpi|limpea|limpiad|depura|desocupa|libera|livera|espacio|espasio|almacenamiento|sin memoria|memoria llena|llen[oa]\\b|saturad)"),
    )
    private val SOLO_MIRAR = Regex("^no (?:limpi|borr|optim|revis|quier|hagas|elimin)")

    override fun quiza(t: String): Quiza? {
        val n = t.split(' ').size
        if (n > 16 || SOLO_MIRAR.containsMatchIn(t) || DE_OTRA_COSA.containsMatchIn(t)) return null
        val a = PISTAS.firstOrNull { it.second.containsMatchIn(t) }?.first ?: return null
        val o = Orden.Propia(nombre, a)
        return when { DEL_TEL.containsMatchIn(t) && n > 1 -> Quiza(o); n <= 4 -> Quiza(o, PREGUNTAS[a]); else -> null }
    }

    fun lista(id: String) = Lista.entries.firstOrNull { it.id == id }
}
