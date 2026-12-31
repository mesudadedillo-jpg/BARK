package mx.digipyme.bark.encima

import android.content.Context
import android.content.Intent
import android.net.Uri
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Taller

/** Páginas de internet en tu navegador de siempre: «abre YouTube en el navegador», «entra a la página del SAT», «abre upt.edu.mx». */
object Paginas : Modulo {
    override val nombre = "paginas"
    override val tema = "Asistente en pantalla"

    /** Se escriben a mano para no adivinar: el nombre se reconoce y la dirección es la oficial. */
    private val SITIOS: Map<String, Pair<String, String>> = HashMap<String, Pair<String, String>>().apply {
        fun s(nombre: String, url: String, vararg otros: String) { val v = nombre to "https://$url"; for (k in listOf(mx.digipyme.bark.texto.Texto.plano(nombre)) + otros) put(k, v) }
        s("YouTube", "www.youtube.com", "yutub", "you tube"); s("Facebook", "www.facebook.com", "face", "fb", "feis"); s("Instagram", "www.instagram.com", "insta", "ig"); s("TikTok", "www.tiktok.com"); s("X", "x.com", "twitter"); s("WhatsApp Web", "web.whatsapp.com", "whatsapp")
        s("Google", "www.google.com"); s("Gmail", "mail.google.com", "correo de google"); s("Google Drive", "drive.google.com", "drive"); s("Google Maps", "www.google.com/maps", "maps", "mapas"); s("Google Fotos", "photos.google.com"); s("Google Classroom", "classroom.google.com", "classroom"); s("Traductor de Google", "translate.google.com", "traductor", "google traductor", "google translate"); s("Google Docs", "docs.google.com", "docs"); s("Google Académico", "scholar.google.com", "google scholar")
        s("Outlook", "outlook.live.com", "hotmail"); s("Wikipedia", "es.wikipedia.org"); s("Amazon", "www.amazon.com.mx"); s("Mercado Libre", "www.mercadolibre.com.mx", "mercadolibre"); s("Netflix", "www.netflix.com"); s("Spotify", "open.spotify.com"); s("YouTube Music", "music.youtube.com"); s("Twitch", "www.twitch.tv"); s("Disney Plus", "www.disneyplus.com", "disney"); s("Prime Video", "www.primevideo.com"); s("Vix", "vix.com")
        s("Reddit", "www.reddit.com"); s("Pinterest", "www.pinterest.com.mx"); s("LinkedIn", "www.linkedin.com", "linked in"); s("Telegram", "web.telegram.org", "telegram web"); s("Discord", "discord.com"); s("GitHub", "github.com", "git hub"); s("Stack Overflow", "stackoverflow.com"); s("Canva", "www.canva.com"); s("Figma", "www.figma.com"); s("Notion", "www.notion.so"); s("ChatGPT", "chatgpt.com", "chat gpt"); s("Gemini", "gemini.google.com"); s("Claude", "claude.ai")
        s("Roblox", "www.roblox.com"); s("Steam", "store.steampowered.com"); s("Epic Games", "store.epicgames.com", "epic"); s("Shein", "www.shein.com.mx"); s("Temu", "www.temu.com"); s("AliExpress", "es.aliexpress.com"); s("Walmart", "www.walmart.com.mx"); s("Bodega Aurrera", "www.bodegaaurrera.com.mx", "aurrera"); s("Liverpool", "www.liverpool.com.mx"); s("Coppel", "www.coppel.com"); s("Elektra", "www.elektra.mx")
        s("Gobierno de México", "www.gob.mx", "gob mx", "gobierno"); s("CURP", "www.gob.mx/curp", "curp"); s("SAT", "www.sat.gob.mx", "sat"); s("IMSS", "www.imss.gob.mx", "seguro social"); s("SEP", "www.gob.mx/sep", "secretaria de educacion"); s("INE", "www.ine.mx"); s("CFE", "www.cfe.mx"); s("Infonavit", "portalmx.infonavit.org.mx"); s("Profeco", "www.gob.mx/profeco"); s("UNAM", "www.unam.mx"); s("IPN", "www.ipn.mx", "politecnico")
        s("Computrabajo", "mx.computrabajo.com"); s("OCC Mundial", "www.occ.com.mx", "occ"); s("Indeed", "mx.indeed.com"); s("Cinépolis", "cinepolis.com"); s("Cinemex", "cinemex.com"); s("Ticketmaster", "www.ticketmaster.com.mx"); s("ADO", "www.ado.com.mx"); s("Volaris", "www.volaris.com"); s("Aeroméxico", "aeromexico.com"); s("Airbnb", "www.airbnb.mx"); s("Estafeta", "www.estafeta.com"); s("DHL", "www.dhl.com/mx-es/home.html")
        s("El Universal", "www.eluniversal.com.mx"); s("Milenio", "www.milenio.com"); s("Aristegui Noticias", "aristeguinoticias.com", "aristegui"); s("Medio Tiempo", "www.mediotiempo.com", "mediotiempo"); s("ESPN", "www.espn.com.mx"); s("Speedtest", "www.speedtest.net", "speed test", "test de velocidad"); s("W3Schools", "www.w3schools.com"); s("Duolingo", "www.duolingo.com"); s("Khan Academy", "es.khanacademy.org"); s("ILovePDF", "www.ilovepdf.com", "i love pdf")
    }
    /** Las que casi todos tienen también como app: la primera vez se pregunta dónde. Los chats y la música siguen abriendo su app. */
    private val DOBLES = setOf("youtube", "facebook", "instagram", "tiktok", "x", "amazon", "mercado libre", "netflix", "reddit", "pinterest", "linkedin", "wikipedia", "github", "canva", "twitch", "shein", "temu")

    fun de(q: String): Pair<String, String>? = SITIOS[mx.digipyme.bark.texto.Texto.plano(q).removePrefix("el ").removePrefix("la ")]
    fun doble(q: String) = de(q)?.let { mx.digipyme.bark.texto.Texto.plano(it.first) in DOBLES } == true

    private const val ABRE = "(?:abre|abreme|abrir|abras|entra(?:r)?|metete|ve|vete|vamos|llevame|muestrame|carga|busca|buscame|pon|ponme|quiero (?:ver|entrar|abrir|ir))"
    private const val NAV = "(?:mi navegador(?: predeterminado| de siempre)?|el navegador(?: predeterminado)?|navegador|internet|la web|chrome|google chrome|el chrome|firefox|edge|brave|opera)"
    private val EN_NAV = Regex("$ABRE (?:a |en |al )?(?:la pagina de |el sitio de |la pagina del |el sitio del )?(?:el |la |los |las )?(.+?) (?:en|desde|por|con) ($NAV)")
    private val PAGINA = Regex("$ABRE (?:a |en |al )?(?:el |la |los |las |un |una )?(?:pagina(?: web| oficial| de internet)?|sitio(?: web| oficial)?|web|portal(?: web)?)(?: web| oficial)? (?:de |del |de la |de el |de los |que se llama |llamada )?(.+?)(?: (?:en|desde|por|con) ($NAV))?")
    /** «facebook punto com», «sep punto gob punto mx». */
    private val DICHA = Regex("(?:$ABRE )?(?:a |en |al )?(?:la pagina |el sitio )?(?:de )?((?:(?:www|triple w|doble u doble u doble u) (?:punto )?)?[a-z0-9ñ]+(?: guion [a-z0-9ñ]+)?(?: punto [a-z0-9ñ]+)* punto (?:com|mx|net|org|edu|gob|io|info|app|dev|tv|co|es|ai|me|shop|store|online)(?: punto (?:mx|com|ar|es|co))?)(?: (?:en|desde) $NAV)?")
    private val ESCRITA = Regex("(?i)(?:^|\\s)((?:https?://)?(?:www\\.)?[a-z0-9][a-z0-9-]*(?:\\.[a-z0-9-]+)*\\.(?:com|mx|net|org|edu|gob|io|info|app|dev|tv|co|es|ai|me|gg|shop|store|online|so|us|xyz)(?:/[^\\s]*)?)$")

    /** Una dirección escrita: necesita la frase tal cual, porque al limpiarla se pierden los puntos. */
    fun direccion(dicho: String): Orden? {
        val t = dicho.trim().trimEnd('.', '!', '?', ',', '»', '"'); if (t.length > 400) return null
        val u = ESCRITA.find(t)?.groupValues?.get(1) ?: return null
        val antes = mx.digipyme.bark.cerebro.Arreglos.limpiar(t.dropLast(u.length)); if (antes.isNotEmpty() && !antes.matches(Regex("(?:.* )?$ABRE(?: (?:a|en|al|la pagina|el sitio|la pagina de|el enlace|el link|este enlace|este link|esta pagina))*|bark"))) return null
        return Orden.Propia(nombre, "ir", mapOf("url" to if (u.contains("://")) u else "https://$u"))
    }

    override fun entender(t: String): Orden? {
        if (t.length > 120) return null
        dicha(t)?.let { return Orden.Propia(nombre, "ir", mapOf("url" to it)) }
        SIEMPRE.matchEntire(t)?.let { m -> return Orden.Propia(nombre, "preferir", mapOf("donde" to if (m.groupValues[1].contains("app")) "app" else "web")) }
        val (q, nav) = EN_NAV.matchEntire(t)?.let { it.groupValues[1] to it.groupValues[2] } ?: PAGINA.matchEntire(t)?.let { it.groupValues[1] to it.groupValues[2] }?.takeIf { it.first !in NO } ?: return null
        val con = if (nav.contains(MARCA)) mapOf("con" to nav) else emptyMap()
        // «abre YouTube en la app» lo contesta quien abre apps; «busca zapatos en internet» es una búsqueda.
        de(q)?.let { return Orden.Propia(nombre, "ir", mapOf("url" to it.second, "nombre" to it.first) + con) }
        if (t.startsWith("busca") && PAGINA.matchEntire(t) == null) return null
        return Orden.Propia(nombre, "buscar", mapOf("que" to q) + con)
    }
    private val MARCA = Regex("chrome|firefox|edge|brave|opera")
    /** Una dirección dicha con palabras: «melaleuca punto com». */
    fun dicha(t: String): String? = DICHA.matchEntire(t)?.groupValues?.get(1)?.let { d -> "https://" + d.replace("doble u doble u doble u", "www").replace("triple w", "www").replace(Regex("^www (?!punto)"), "www punto ").replace(" guion ", "-").replace(" punto ", ".") }
    private val NO = setOf("inicio", "notas", "ajustes", "atras", "anterior", "siguiente", "abajo", "arriba")
    private val SIEMPRE = Regex("(?:abre |abreme )?(?:siempre )?(?:(?:las paginas|los sitios) siempre |siempre )(en la app|con la app|en el navegador|con el navegador)|abre siempre (?:las paginas |los sitios |youtube )?(?:en|con) (?:la app|el navegador)")

    /** «Abre YouTube» y lo tienes como app: ¿dónde? La primera respuesta vale para las que siguen. */
    fun preguntar(q: String): Respuesta { val n = de(q)!!.first; return Respuesta("¿Lo abro en la app o en el navegador? Me lo aprendo para la próxima.", seguir = true, voz = "¿Lo abro en la app o en el navegador? Me lo aprendo para la próxima.", completar = "elijo donde abrir $n: ") }
    private val ELEGIDO = Regex("elijo donde abrir (.+?):? (?:(?:en|con|desde|por|la|el|que|mejor|pues|mi|siempre|si|ahi) )*(app|aplicacion|navegador|internet|web|pagina|chrome|google)(?: .*)?")
    fun eleccion(t: String): Orden? = ELEGIDO.matchEntire(t)?.let { Orden.Propia(nombre, "elegir", mapOf("sitio" to it.groupValues[1], "donde" to if (it.groupValues[2].startsWith("ap")) "app" else "web")) }

    override val ejemplos = listOf("abre SITIO en el navegador", "abre la página de SITIO", "abre facebook punto com")
    override val guias = listOf(
        Guia("Abrir páginas", listOf("paginas de internet", "navegador", "sitios", "abrir una pagina"), listOf("Di «abre la página del SAT» o el nombre del sitio y se abre en el navegador que tengas de siempre.", "Si también tienes la app, como YouTube, la primera vez te pregunto dónde y me lo aprendo.", "Se cambia en Ajustes, en «Asistente en pantalla»."), listOf("abre YouTube en el navegador", "abre la página del SAT", "abre wikipedia punto org")),
    )
    override val frases = listOf("La abro en tu navegador.", "¿Lo abro en la app o en el navegador? Me lo aprendo para la próxima.", "Listo, desde ahora las abro en la app.", "Listo, desde ahora las abro en el navegador.")

    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta {
        // «Abre X en Brave»: ese navegador, si lo tienes; si no, el de siempre.
        val con = o["con"].let { c -> if (c.isEmpty()) null else Nombres.navegador(c, Nombres.navegadores(taller.ctx))?.takeIf { it != Nombres.NO_ESTA }.orEmpty() }
        if (o.accion == "buscar") return mx.digipyme.bark.datos.Memoria(taller.ctx).use { Nombres.de(it, o["que"]) }?.let { Nombres.abrir(taller, it, con.orEmpty()) } ?: Nombres.desconocido(taller, o["que"], con)
        return Respuesta(when (o.accion) {
        "ir" -> taller.abrir(intento(taller.ctx, o["url"], con.orEmpty()), o["nombre"].ifEmpty { Codigos.sitio(o["url"]) }, "La abro en tu navegador.")
        "preferir" -> { taller.ajustes.sitios = o["donde"]; if (o["donde"] == "app") "Listo, desde ahora las abro en la app." else "Listo, desde ahora las abro en el navegador." }
        else -> { taller.ajustes.sitios = o["donde"]; de(o["sitio"])!!.let { (n, u) -> if (o["donde"] == "app") mx.digipyme.bark.acciones.Acciones(taller.ctx).abrirApp(n) else taller.abrir(intento(taller.ctx, u), n, "La abro en tu navegador.") } }
    }) }

    /** Va directo a tu navegador predeterminado: si no, Android manda youtube.com a la app. */
    fun intento(ctx: Context, url: String, con: String = ""): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).apply { (con.ifEmpty { null }?.takeIf { p -> runCatching { ctx.packageManager.getApplicationInfo(p, 0).enabled }.getOrDefault(false) } ?: navegador(ctx))?.let { setPackage(it) } }
    fun navegador(ctx: Context): String? {
        val pm = ctx.packageManager; val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE)
        val elegido = pm.resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf { it != "android" && it != "com.android.internal.app" }
        // Sin uno predeterminado, Android contestaría con su lista: se usa el primero que haya.
        return elegido ?: pm.queryIntentActivities(i, android.content.pm.PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.let { l -> l.firstOrNull { it == "com.android.chrome" } ?: l.firstOrNull() }
    }
    fun donde(a: Ajustes) = a.sitios
}
