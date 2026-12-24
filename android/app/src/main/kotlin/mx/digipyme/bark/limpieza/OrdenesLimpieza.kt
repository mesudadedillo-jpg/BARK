package mx.digipyme.bark.limpieza

import android.content.Intent
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Taller
import mx.digipyme.bark.limpieza.Criba.Lista

/** «Limpia mi teléfono», «busca archivos repetidos», «¿tengo virus?». Abre la lista; borrar siempre se confirma viéndola. */
object OrdenesLimpieza : Modulo {
    override val nombre = "limpieza"

    private const val VER = "(?:abre|abreme|busca|buscame|buscar|encuentra|encuentrame|muestra|muestrame|enseñame|ver|quiero ver|dime|revisa|revisame|checa|checame|cheques?|chequea|hay|tengo|que hay|cuales son|cual es|analiza|escanea|detecta|dame)"
    private const val BORRA = "(?:borra|borrame|borrar|elimina|eliminame|eliminar|quita|quitame|quitar|limpia|limpiame|limpiar|deshazte de|tira|quiero borrar|quiero eliminar|ayudame a borrar|selecciona)"
    private const val HACE = "(?:$VER|$BORRA)"
    private const val ART = "(?:(?:todos|todas|mis|mi|los|las|el|la|unos|unas|de|si|que|algunos|algunas|algun|alguna|un|una|hay|tengo|cuales|son|cuantos|cuantas|esos|esas) )*"
    private const val TEL = "(?:telefono|celular|dispositivo|aparato|almacenamiento|equipo|memoria interna|movil)"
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
        "$HACE $ART(?:instaladores|apks?|archivos apk|descargas a medias|archivos temporales|temporales|archivos basura|basura|archivos inutiles|sobras)$FIN" to "sobras",
        "(?:$VER|ve a) ?(?:la |mi )?(?:papelera|papelera de reciclaje|bote de basura)$FIN|(?:que hay en la|la) papelera|(?:recupera|restaura|regresa|recuperar|restaurar) $ART(?:foto|fotos|archivos?|videos?|documentos?|lo que borr[ea]|lo borrado|borrad[oa]s)(?: (?:borrad[oa]s?|eliminad[oa]s?|que borr[ea]|que elimine))*$FIN|(?:vacia|vaciar|limpia) (?:la |mi )?papelera$FIN" to "papelera",
        "(?:$VER )?(?:si )?(?:(?:hay|tengo|tiene|tenga|esta) )?$ART(?:(?:algun|un) )?(?:virus|malware|troyanos?|software malicioso|spyware|apps? (?:sospechosas?|raras?|peligrosas?|maliciosas?|extrañas?|espias?)|aplicacion(?:es)? (?:sospechosas?|raras?|peligrosas?|maliciosas?|extrañas?|espias?)|procesos (?:sospechosos|raros|extraños|maliciosos))$FIN|(?:revisa|checa|analiza|escanea|cheques?) $ART(?:apps|aplicaciones|seguridad)$FIN|(?:me |ya me |creo que me )?(?:hackearon|estan espiando|espian)(?: el $TEL)?|$TEL (?:infectado|hackeado)" to "apps",
        "(?:cierra|cerrar|mata|deten|termina|elimina|quita|borra) (?:los |todos los |el |esos |cualquier )?(?:virus|malware|troyanos?|procesos? (?:que .*|sospechosos?|raros?|extraños?|maliciosos?|infectados?))$FIN" to "procesos",
        "(?:borra|limpia|vacia|elimina|quita)(?:r|me)? (?:la |el |toda la |todo el )?cache(?: de (?:las |mis |todas las )?(?:apps|aplicaciones))?$FIN" to "cache",
        "(?:limpia(?:r|me|dor)?|limpieza|optimiza(?:r|me)?|acelera(?:r|me)?|agiliza(?:r|me)?|haz(?:me)? (?:una )?limpieza|dale (?:una )?limpieza)(?: (?:de|del|al?|en|a fondo|general|profunda|completa|un poco|bien|el|mi|este|$TEL))*|(?:libera(?:r|me)?|hazme|haz|recupera|consigue|necesito|quiero|falta|me falta|ocupo|gana) (?:mas |un poco de |algo de )?(?:espacio|almacenamiento)$FIN|(?:mi |el |este )?$TEL (?:esta |anda |va |ya esta |se siente )?(?:muy |bien |todo )?(?:lento|lleno|trabado|saturado)|(?:esta |ya esta |tengo )(?:llena|lleno) (?:la |el |mi )?(?:memoria|almacenamiento|$TEL)|(?:(?:ya )?(?:no )?(?:me )?(?:queda|cabe|tengo) (?:nada|mas espacio|espacio))|(?:la |mi )?memoria (?:esta |ya esta )?llena|(?:esta )?llena la memoria" to "inicio",
    ).map { Regex("(?:${it.first})") to it.second }

    override fun entender(t: String): Orden? {
        if (t.length > 90 || t.contains("cierra") && t.contains(Regex("\\b(?:apps|aplicaciones|pestañas)\\b"))) return null
        return FORMAS.firstOrNull { it.first.matches(t) }?.let { Orden.Propia(nombre, it.second) }
    }

    override val ejemplos = listOf("limpia mi teléfono", "busca archivos repetidos", "qué archivos pesan más", "borra fotos", "borra videos", "borra documentos", "borra las capturas", "borra fotos de whatsapp", "borra las descargas", "busca instaladores", "abre la papelera", "revisa si tengo virus", "borra la caché", "libera espacio")

    override val guias = listOf(
        Guia("Limpiar el teléfono", listOf("limpiar", "limpieza", "limpiar el telefono", "liberar espacio", "borrar fotos", "borrar archivos", "archivos pesados", "papelera"), listOf("Di «limpia mi teléfono» y verás qué ocupa tu espacio.", "Entra a una lista, toca lo que ya no quieras y revisa abajo cuánto pesa.", "Toca «Borrar». Te enseño cuántos son antes de hacerlo y van a la papelera 30 días.", "Para ganar el espacio de una vez, vacía la papelera."), listOf("limpia mi teléfono", "qué archivos pesan más", "borra las capturas", "abre la papelera"), "limpia mi teléfono"),
        Guia("Archivos repetidos", listOf("repetidos", "duplicados", "fotos repetidas", "archivos duplicados"), listOf("Di «busca archivos repetidos» y espera a que compare el contenido.", "Las copias ya salen marcadas y siempre se queda una.", "Toca la foto para verla en grande y desmarca lo que quieras conservar."), listOf("busca archivos repetidos", "borra fotos repetidas"), "busca archivos repetidos"),
        Guia("Revisar tus apps", listOf("virus", "seguridad", "apps sospechosas", "revisar apps", "antivirus"), listOf("Di «revisa si tengo virus» y te enseño las apps que conviene mirar, con el motivo.", "No soy un antivirus: que una app salga ahí no quiere decir que sea mala.", "Desde ahí puedes detenerla o desinstalarla, y abrir Play Protect, que sí la analiza."), listOf("revisa si tengo virus", "revisa mis apps"), "revisa mis apps"),
    )

    private val DICE = mapOf(
        "inicio" to "Aquí está lo que ocupa tu espacio.", "repetidos" to "Busco los repetidos comparando su contenido.", "pesados" to "Estos son los que más pesan.", "fotos" to "Elige las fotos que ya no quieras.", "videos" to "Elige los videos que ya no quieras.",
        "audios" to "Elige los audios que ya no quieras.", "documentos" to "Elige los documentos que ya no quieras.", "capturas" to "Aquí están tus capturas, las más viejas primero.", "whatsapp" to "Esto llegó por WhatsApp.", "descargas" to "Aquí están tus descargas.", "sobras" to "Instaladores y descargas a medias, casi siempre sobran.",
        "papelera" to "Aquí está la papelera.", "apps" to "Estas son las apps que conviene mirar, con el motivo. No soy un antivirus.", "cache" to "Android limpia la caché en su propia ventana. Ahí lo confirmas.",
        "procesos" to "Android no me deja ver ni cerrar los procesos de otras apps. Lo que sí puedo es revisar tus apps y decirte cuáles conviene mirar.")
    override val frases = DICE.values.toList() + listOf("Te queda poco espacio.", "Tu teléfono se está quedando sin espacio. Di «limpia mi teléfono» y te ayudo.", "Listo, a la papelera.", "Listo, borrado.")

    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta {
        val a = if (o.accion == "procesos") "apps" else o.accion
        val r = taller.abrir(Intent(taller.ctx, LimpiarActivity::class.java).putExtra("ver", a), "la limpieza", DICE[o.accion]!!)
        return Respuesta(if (a == "inicio" && r == DICE["inicio"] && Almacen(taller.ctx).espacio().lleno) "Te queda poco espacio. $r" else r)
    }

    fun lista(id: String) = Lista.entries.firstOrNull { it.id == id }
}
