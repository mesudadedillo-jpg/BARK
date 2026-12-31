package mx.digipyme.bark.encima

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import mx.digipyme.bark.Centro
import mx.digipyme.bark.R
import mx.digipyme.bark.acciones.Acciones
import mx.digipyme.bark.cerebro.Arreglos
import mx.digipyme.bark.cerebro.Cerebro
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Taller
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.sistema
import mx.digipyme.bark.texto.Texto
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * «Abre Melaleuca», y Bark no sabe qué es: pregunta con cuál navegador, le pegas la dirección o la busca él, y se lo aprende.
 * Nunca guarda ni abre una página que encontró él sin enseñártela antes.
 */
object Nombres : Modulo {
    override val nombre = "nombres"
    override val tema = "Enseñarme cosas"

    // ------------------------------------------------------------ lo que ya le enseñaste
    /** Cómo se guarda un nombre: sin acentos, sin artículo y sin espacios, para que «mela leuca» sea lo mismo que «Melaleuca». */
    fun clave(t: String) = Texto.plano(t).replace(Regex("^(?:(?:el|la|los|las|mi|mis|pagina|sitio|web|app|de|del) )+(?=.)"), "").replace(Regex("[^a-z0-9ñ]"), "")
    fun elegir(l: List<Memoria.Sitio>, dicho: String): Memoria.Sitio? { val k = clave(dicho); if (k.length < 2) return null
        return l.firstOrNull { it.clave == k } ?: if (k.length < 5) null else l.map { it to Texto.parecido(it.clave, k) }.filter { it.second >= 0.84 }.maxByOrNull { it.second }?.first }
    fun de(m: Memoria, dicho: String) = elegir(m.sitios(), dicho)
    private fun de(ctx: Context, dicho: String) = Memoria(ctx).use { de(it, dicho) }

    fun abrir(taller: Taller, s: Memoria.Sitio, con: String = "", dice: String = ""): Respuesta =
        if (s.url.startsWith(APP)) Respuesta(Acciones(taller.ctx).abrirApp(s.url.removePrefix(APP)))
        else Respuesta(taller.abrir(Paginas.intento(taller.ctx, s.url, con.ifEmpty { s.navegador }), s.dicho, dice.ifEmpty { "La abro." }))
    const val APP = "app:"

    // ------------------------------------------------------------ navegadores
    class Navegador(val paquete: String, val nombre: String)
    fun navegadores(ctx: Context): List<Navegador> { val pm = ctx.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE), android.content.pm.PackageManager.MATCH_ALL).map { Navegador(it.activityInfo.packageName, it.loadLabel(pm).toString()) }.distinctBy { it.paquete } }

    private val MARCAS = listOf("com.android.chrome" to "(?:google )?(?:chrome|crome|cromo|crom|chrom|krome)", "com.brave.browser" to "(?:brave|breiv|brei|breive|bravo|breif)", "org.mozilla.firefox" to "(?:firefox|fire fox|fairfox|fayerfox|mozilla)", "com.microsoft.emmx" to "(?:microsoft )?edge|(?:ech|edch)",
        "com.opera.browser" to "opera(?: mini| gx)?", "com.sec.android.app.sbrowser" to "(?:samsung(?: internet)?|internet de samsung)", "com.mi.globalbrowser" to "(?:mi (?:browser|navegador)|navegador de xiaomi|xiaomi)", "com.duckduckgo.mobile.android" to "(?:duck ?duck ?go|dac dac go)").map { it.first to Regex(it.second) }
    private val CUALQUIERA = Regex("(?:mi |el |tu )?(?:navegador|internet|web|google)(?: (?:predeterminado|de siempre|normal|que (?:uso|tengo|sea)))?|(?:el |en el )?(?:de siempre|predeterminado|normal|que (?:sea|quieras|gustes|tengas))|cualquiera|donde sea|da igual|me da igual|tu elige")
    private val ANTES = Regex("^(?:(?:pues|mejor|abre|abreme|abrelo|abrela|abrir|usa|usalo|con|en|desde|por|el|la|a|navegador|de|que sea|quiero|entra|metete|si) )+(?=\\S)")
    /** El navegador que dijiste: su paquete, «» para el de siempre, o null si no hablaste de uno. */
    fun navegador(dicho: String, l: List<Navegador>): String? {
        val t = Texto.plano(dicho).trimEnd('.'); val q = t.replace(ANTES, "").replace(Regex(" (?:por favor|bark|mejor|siempre|y ya)$"), "")
        for (x in listOf(q, t)) { if (CUALQUIERA.matches(x)) return ""; MARCAS.firstOrNull { it.second.matches(x) }?.let { m -> return l.firstOrNull { it.paquete.startsWith(m.first) }?.paquete ?: NO_ESTA }
            l.firstOrNull { val n = Texto.plano(it.nombre); n == x || Texto.parecido(n, x) >= 0.8 }?.let { return it.paquete } }
        return null
    }
    /** Lo nombraste, pero no lo tienes instalado. */
    const val NO_ESTA = "?"

    // ------------------------------------------------------------ direcciones, escritas o dichas
    private val SUELTA = Regex("(?i)(?:https?://)?(?:[a-z0-9ñ-]+\\.)+[a-z]{2,}(?::\\d+)?(?:[/?#]\\S*)?")
    fun direccion(dicho: String): String? {
        val t = dicho.trim().trim('«', '»', '"', '<', '>').trimEnd('.', ',', '!'); if (t.length > 800) return null
        SUELTA.findAll(t).firstOrNull { !it.value.contains("..") && (it.range.first == 0 || t[it.range.first - 1].isWhitespace()) }?.let { m -> return (if (m.value.contains("://")) m.value else "https://" + m.value).let { u -> u.substringBefore("://").lowercase() + "://" + u.substringAfter("://").let { r -> val i = r.indexOfAny(charArrayOf('/', '?', '#')); if (i < 0) r.lowercase() else r.take(i).lowercase() + r.drop(i) } } }
        return Paginas.dicha(Arreglos.limpiar(dicho))
    }

    private const val VERBO = "(?:aprende(?:te)?|aprendetela|recuerda|guarda(?:me)?|memoriza|acuerdate|agrega|registra)"
    /** «Melaleuca es melaleuca.com», «la página de la escuela es upt.edu.mx en Brave». Necesita la frase tal cual, porque al limpiarla se pierden los puntos. */
    private val ES = Regex("(?i)^(?:(?:oye |hey |ey )?bark,? )?(?:$VERBO (?:de )?que )?(?:la (?:p[aá]gina|direcci[oó]n|web|liga|url) (?:de |del |de la )?)?(.{2,40}?),? (?:es|est[aá] en|se abre en|=) ((?:https?://)?(?:[a-z0-9ñ-]+\\.)+[a-z]{2,}(?:[/?#]\\S*)?)(?:,? (?:y se abre |[aá]brela )?(?:en|con) (.{3,24}))?[.!]?$")
    private val COMO = Regex("(?i)^(?:(?:oye |hey |ey )?bark,? )?(?:$VERBO) (?:la (?:p[aá]gina|direcci[oó]n) )?((?:https?://)?(?:[a-z0-9ñ-]+\\.)+[a-z]{2,}(?:[/?#]\\S*)?) (?:como|con el nombre(?: de)?) (.{2,40}?)[.!]?$")
    private val NO_ES_NOMBRE = Regex("^(?:que|cual|cuanto|como|quien|donde|esto|eso|esta|este|si|no|mi correo|su correo|el correo|correo|mi ip|la ip)\\b.*")
    fun escrita(dicho: String): Orden? {
        if (dicho.length > 600 || !dicho.contains('.')) return null
        val (n, u, con) = ES.find(dicho.trim())?.let { Triple(it.groupValues[1], it.groupValues[2], it.groupValues[3]) } ?: COMO.find(dicho.trim())?.let { Triple(it.groupValues[2], it.groupValues[1], "") } ?: return null
        if (NO_ES_NOMBRE.matches(Texto.plano(n)) || clave(n).length < 2) return null
        return Orden.Propia(nombre, "guardar", mapOf("titulo" to n.trim(), "url" to (direccion(u) ?: return null), "con" to con))
    }

    private val ESTA = Regex("$VERBO (?:de )?(?:esta|la|mi) (?:pagina|direccion|web|liga)(?: (?:actual|que (?:tengo|esta|estoy viendo|veo)(?: abierta| aqui)?))?(?: (?:como|y (?:dile|llamala|ponle|se llama)|con el nombre(?: de)?|que es(?: de)?)(?: (.{2,40}))?)?")
    private val OLVIDA = Regex("(?:olvida(?:te)?|borra|quita|elimina)(?: de)? (?:la (?:pagina|direccion|web|liga)|lo que te enseñe) (?:de |del |de la |que se llama )(.{2,40})")
    private val CUALES = Regex("(?:que|cuales) (?:paginas|sitios|direcciones|nombres) (?:te (?:he enseñado|enseñe)|(?:te )?sabes|has aprendido|aprendiste|conoces|tienes (?:guardad[ao]s|aprendid[ao]s))|(?:muestrame|dime|enseñame) (?:las paginas|los sitios) que te enseñe")
    private val CAMBIA = Regex("(?:abre siempre|abreme siempre|quiero que abras|cambia) (?:la pagina de |la direccion de )?(.{2,40}?) (?:siempre )?(?:en|con|a) ($NAVEGA)(?: siempre)?")
    private const val NAVEGA = "chrome|crome|brave|firefox|edge|opera|el navegador de siempre"

    override fun entender(t: String): Orden? {
        if (t.length > 120) return null
        ESTA.matchEntire(t)?.groupValues?.get(1)?.let { n -> return if (n.isBlank()) Orden.Preguntar("¿Con qué nombre me la vas a pedir?", "aprendete esta pagina como ") else Orden.Propia(nombre, "esta", mapOf("titulo" to n)) }
        OLVIDA.matchEntire(t)?.let { return Orden.Propia(nombre, "olvidar", mapOf("titulo" to it.groupValues[1]), pide = true) }
        if (CUALES.matches(t)) return Orden.Propia(nombre, "lista")
        CAMBIA.matchEntire(t)?.let { return Orden.Propia(nombre, "cambiar", mapOf("titulo" to it.groupValues[1], "con" to it.groupValues[2])) }
        Regex("(?:$VERBO (?:de )?que )?(?:la (?:pagina|direccion|web) (?:de |del )?)?(.{2,40}?) (?:es|esta en|se abre en) (.+ punto .+)").matchEntire(t)?.let { m -> Paginas.dicha(m.groupValues[2])?.let { u -> if (!NO_ES_NOMBRE.matches(m.groupValues[1])) return Orden.Propia(nombre, "guardar", mapOf("titulo" to m.groupValues[1], "url" to u, "con" to "")) } }
        return null
    }

    override val ejemplos = listOf("NOMBRE es DIRECCIÓN punto com", "apréndete esta página como NOMBRE", "qué páginas te he enseñado", "olvida la página de NOMBRE", "abre siempre NOMBRE en Brave")
    override val guias = listOf(Guia("Enseñarme páginas y nombres", listOf("enseñar paginas", "paginas que no conoces", "nombres", "aprender una pagina", "melaleuca", "guardar una direccion"),
        listOf("Pídeme algo que no conozca, como «abre Melaleuca». Te pregunto con cuál navegador, y luego me pegas la dirección o la busco yo.", "Si la busco yo, primero te enseño lo que encontré. La abro y me la aprendo solo si dices que sí.", "También puedes decirme «Melaleuca es melaleuca punto com», o abrir la página y decir «apréndete esta página como Melaleuca».", "Lo que me enseñes se ve, se cambia y se borra en Ajustes, en «Lo que me enseñaste»."),
        listOf("abre Melaleuca", "qué páginas te he enseñado")))

    private const val CUAL = "Eso no me lo sé. ¿Con cuál navegador lo abro?"
    private const val PEGAS = "Eso no me lo sé. ¿Me pegas la dirección, o la busco yo?"
    private const val PEGAS2 = "Va. ¿Me pegas la dirección, o la busco yo?"
    private const val PEGALA = "Pégala o escríbela, o dímela como ejemplo punto com."
    private const val ES_ESTA = "Encontré esta. ¿Es la que quieres?"
    private const val VARIAS = "Encontré varias. ¿Cuál es?"
    private const val NADA = "No encontré su página. Pégame la dirección, o te la busco en Google."
    private const val SIN_RED = "No hay internet para buscarla. Pégame la dirección."
    private const val ENTONCES = "Entonces pégame la dirección, o te la busco en Google."
    private const val NO_PARECE = "Eso no parece una dirección. Pégamela completa, o dímela como ejemplo punto com."
    private const val LISTO = "Listo, ya me lo sé. La abro."
    private const val LISTO2 = "Listo, ya me lo sé."
    private const val GOOGLE = "Te la busqué en Google. Cuando estés en la página, llámame y di «apréndete esta página»."
    private const val NO_TIENES = "Ese navegador no lo tienes. ¿Con cuál otro?"
    private const val VA = "Va, lo dejamos."
    override val frases = listOf(CUAL, PEGAS, PEGAS2, PEGALA, ES_ESTA, VARIAS, NADA, SIN_RED, ENTONCES, NO_PARECE, LISTO, LISTO2, GOOGLE, NO_TIENES, VA, "La abro.", "No copiaste ninguna dirección.", "Ya no la recuerdo.", "Esa no me la has enseñado.", "Todavía no me enseñas ninguna página.", "No supe la dirección de esta página.", "Listo, desde ahora la abro ahí.", "Estas son las que me enseñaste.")

    // ------------------------------------------------------------ hacer
    override fun pregunta(taller: Taller, o: Orden.Propia): String? = de(taller.ctx, o["titulo"])?.let { "¿Olvido la página de ${it.dicho}?" }

    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta { val ctx = taller.ctx; return when (o.accion) {
        "guardar" -> { val con = o["con"].let { c -> if (c.isBlank()) "" else navegador(c, navegadores(ctx))?.takeIf { it != NO_ESTA }.orEmpty() }; val s = guardar(ctx, o["titulo"], o["url"], con); ensenar(taller, s); Respuesta(LISTO2) }
        "esta" -> { val p = Encima.mirar()?.pagina.orEmpty(); if (p.isEmpty()) Respuesta("No supe la dirección de esta página.") else { ensenar(taller, guardar(ctx, o["titulo"], p, "")); Respuesta(LISTO2) } }
        "olvidar" -> Memoria(ctx).use { m -> de(m, o["titulo"])?.let { m.olvidarSitio(it.clave); Respuesta("Ya no la recuerdo.") } ?: Respuesta("Esa no me la has enseñado.") }
        "cambiar" -> { val s = de(ctx, o["titulo"]) ?: return Respuesta("Esa no me la has enseñado."); val con = navegador(o["con"], navegadores(ctx)); if (con == null || con == NO_ESTA) Respuesta("Ese navegador no lo tienes.") else { guardar(ctx, s.dicho, s.url, con); Respuesta("Listo, desde ahora la abro ahí.") } }
        else -> { val l = Memoria(ctx).use { it.sitios() }; if (l.isEmpty()) Respuesta("Todavía no me enseñas ninguna página.") else { Centro.ensenar(l.takeLast(20).map { carta(taller, it) }); Respuesta("Estas son las que me enseñaste.") } }
    } }

    private fun guardar(ctx: Context, dicho: String, url: String, con: String): Memoria.Sitio = Memoria.Sitio(clave(dicho), dicho.trim().replaceFirstChar { it.uppercase() }, url, con).also { s -> Memoria(ctx).use { it.guardarSitio(s) } }
    private fun carta(taller: Taller, s: Memoria.Sitio) = Centro.Tarjeta(s.dicho, if (s.url.startsWith(APP)) "App: " + s.url.removePrefix(APP) else Codigos.sitio(s.url), R.drawable.i_mundo, acciones = listOf("Abrir" to { abrir(taller, s); Unit }))
    private fun ensenar(taller: Taller, s: Memoria.Sitio) = Centro.ensenar(listOf(carta(taller, s)))

    // ------------------------------------------------------------ la plática para aprender
    private fun decir(ctx: Context, t: String): () -> Unit = { ServicioBark.actual?.atender(t, null) ?: ServicioBark.texto(ctx, t); Unit }
    private val BUSCALA = Regex("(?:si |pues |mejor |tu |no )*(?:busca(?:la|lo|melo|mela|r)?|buscala tu|encuentrala|tu|hazlo tu|la busques|que la busques|quiero que la busques|no (?:me )?(?:la|lo) (?:se|tengo)|no se|si|sip|dale|hazlo)(?: (?:tu|por favor|en internet|tu mismo|bark|solo))*")
    private val GOOGLEALA = Regex("(?:si |pues |mejor )*(?:busca(?:la|lo|mela|melo)?|googleala|googlealo|en google|google)(?: en google| en internet)?|si|dale|va")
    private val PEGO = Regex("(?:yo |si |pues |mejor )*(?:te la (?:pego|escribo|paso|digo|dicto)|pego|pegar(?:la)?|la pego|yo|escribirla|dictar(?:la)?)(?: yo)?")
    private val NO = Regex("(?:no|nada|ninguno|ninguna|dejalo|olvidalo|asi dejalo|mejor no|ya no|cancela)(?: gracias| importa| ya)*")

    /** Nadie sabe qué es [que]. [con]: el navegador, si ya se dijo («» = el de siempre). [pagina]: pidió una página, así que no es una app. */
    fun desconocido(taller: Taller, que: String, con: String? = null): Respuesta {
        val ctx = taller.ctx; val l = navegadores(ctx); val quien = que.trim().replaceFirstChar { it.uppercase() }
        val elegido = con ?: if (l.size <= 1) "" else taller.ajustes.navegador.takeIf { n -> n == "" && taller.ajustes.navegadorElegido || l.any { it.paquete == n } }
        if (elegido != null) return pedir(taller, quien, elegido, PEGAS)
        return cual(taller, quien, l, CUAL)
    }

    private fun cual(taller: Taller, quien: String, l: List<Navegador>, dice: String): Respuesta {
        val ctx = taller.ctx
        Centro.ensenar(listOf(Centro.Tarjeta(quien, "Me lo aprendo para la próxima. Si es una app con otro nombre, dime cómo se llama.", R.drawable.i_mundo, acciones = l.take(6).map { it.nombre to decir(ctx, it.nombre) })))
        return Respuesta(dice, seguir = true, luego = { t ->
            val p = Texto.plano(t); val n = navegador(t, l)
            when {
                NO.matches(p) -> Respuesta(VA)
                n == NO_ESTA -> cual(taller, quien, l, NO_TIENES)
                n != null -> { taller.ajustes.navegador = n; taller.ajustes.navegadorElegido = true; pedir(taller, quien, n, PEGAS2) }
                direccion(t) != null -> aprendido(taller, quien, direccion(t)!!, "")
                else -> app(ctx, p)?.let { a -> val s = guardar(ctx, quien, APP + a, ""); abrir(taller, s) }
            }
        })
    }
    /** «Es la app de Tiendita», «Tiendita»: el nombre de verdad de una app que tienes. */
    private fun app(ctx: Context, p: String): String? { val q = p.replace(Regex("^(?:(?:es|una|la|el|app|aplicacion|de|que|se|llama|abre|esta|como) )+(?=\\S)"), ""); val a = Acciones(ctx); return if (a.esApp(q)) a.elegida(q) else null }

    private fun pedir(taller: Taller, quien: String, con: String, dice: String): Respuesta {
        val ctx = taller.ctx
        Centro.ensenar(listOf(Centro.Tarjeta(quien, if (taller.ajustes.datosEnVivo) "Si la busco, sale a internet solo ese nombre." else "", R.drawable.i_mundo, acciones = listOf("Búscala tú" to decir(ctx, "búscala tú"), "Pegar lo que copié" to { pegar(ctx) }, "Escribirla" to decir(ctx, "te la escribo")))))
        return Respuesta(dice, seguir = true, luego = { t -> esperando(taller, quien, con, t, google = false) })
    }

    /** Lo que contestas cuando ya solo falta la dirección. null = hablaste de otra cosa. */
    private fun esperando(taller: Taller, quien: String, con: String, t: String, google: Boolean): Respuesta? {
        val p = Texto.plano(t)
        fun otra(dice: String, g: Boolean = google) = Respuesta(dice, seguir = true, luego = { x -> esperando(taller, quien, con, x, g) })
        direccion(t)?.let { return aprendido(taller, quien, it, con) }
        return when {
            NO.matches(p) -> Respuesta(VA)
            PEGO.matches(p) -> otra(PEGALA)
            google && GOOGLEALA.matches(p) || p.contains("google") -> { Respuesta(GOOGLE.also { taller.abrir(Paginas.intento(taller.ctx, "https://www.google.com/search?q=" + Uri.encode(quien), con), quien, it) }) }
            BUSCALA.matches(p) -> buscar(taller, quien, con)
            Enrutador.interpretar(t) == null && p.split(' ').size == 1 && p.length > 3 -> otra(NO_PARECE)
            else -> null
        }
    }

    private fun aprendido(taller: Taller, quien: String, url: String, con: String) = abrir(taller, guardar(taller.ctx, quien, url, con), dice = LISTO)

    private fun pegar(ctx: Context) { val c = runCatching { ctx.sistema<ClipboardManager>().primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString() }.getOrNull().orEmpty().trim(); if (direccion(c) == null || c.length > 800) Centro.responde("No copiaste ninguna dirección.") else decir(ctx, c)() }

    private fun buscar(taller: Taller, quien: String, con: String): Respuesta {
        val ctx = taller.ctx; fun sigue(dice: String) = Respuesta(dice, seguir = true, luego = { t -> esperando(taller, quien, con, t, google = true) })
        val red = ctx.sistema<ConnectivityManager>().activeNetwork != null; if (!red) return sigue(SIN_RED)
        val l = if (taller.ajustes.datosEnVivo) hallar(quien) else emptyList()
        if (l.isEmpty()) { Centro.ensenar(listOf(Centro.Tarjeta(quien, "", R.drawable.i_mundo, acciones = listOf("Buscar en Google" to decir(ctx, "búscala en Google"), "Pegar lo que copié" to { pegar(ctx) })))); return sigue(NADA) }
        Centro.ensenar(l.mapIndexed { i, h -> Centro.Tarjeta(h.titulo, Codigos.sitio(h.url), R.drawable.i_mundo, Codigos.sospecha(h.url), if (l.size == 1) emptyList() else listOf("Es esta" to decir(ctx, "la ${i + 1}"))) })
        return Respuesta(if (l.size == 1) ES_ESTA else VARIAS, seguir = true, siNo = l.size == 1, luego = { t ->
            val p = Texto.plano(t); val si = Cerebro.siONo(t); val n = Regex("(?:es )?(?:la |el |numero |opcion )*(1|2|3|primera|segunda|tercera|una|uno|dos|tres|ultima)").matchEntire(p)?.groupValues?.get(1)?.let { when (it) { "1", "primera", "una", "uno" -> 0; "2", "segunda", "dos" -> 1; "ultima" -> l.size - 1; else -> 2 } }
            when {
                direccion(t) != null -> aprendido(taller, quien, direccion(t)!!, con)
                n != null && n < l.size -> aprendido(taller, quien, l[n].url, con)
                si == true && l.size == 1 -> aprendido(taller, quien, l[0].url, con)
                si == false || p.matches(Regex("(?:ninguna|esa no|no es|otra)(?: .*)?")) -> { Centro.ensenar(listOf(Centro.Tarjeta(quien, "", R.drawable.i_mundo, acciones = listOf("Buscar en Google" to decir(ctx, "búscala en Google"), "Pegar lo que copié" to { pegar(ctx) })))); sigue(ENTONCES) }
                else -> null
            }
        })
    }

    // ------------------------------------------------------------ buscarla
    class Hallada(val titulo: String, val url: String)
    private const val TOPE = 90_000
    private class Bajada(val url: String, val cuerpo: String)

    /** Prueba el sitio oficial que dice Wikidata y las direcciones que casi siempre se usan en México. Solo cuenta si la página de verdad se llama así. */
    fun hallar(quien: String): List<Hallada> {
        val k = clave(quien).replace("ñ", "n"); if (k.length !in 2..40) return emptyList()
        val h = Executors.newFixedThreadPool(4)
        try {
            val tareas = listOf("https://www.$k.com.mx/", "https://www.$k.com/", "https://$k.mx/").map { u -> Callable { runCatching { bajar(u) }.getOrNull()?.let { b -> revisar(quien, b.url, b.cuerpo) } } } + Callable { runCatching { oficial(quien) }.getOrNull() }
            val r = h.invokeAll(tareas, 9, TimeUnit.SECONDS).map { f -> if (f.isCancelled) null else runCatching { f.get() }.getOrNull() }
            return juntar(listOf(r[0], r[3], r[1], r[2]).filterNotNull())
        } finally { h.shutdownNow() }
    }
    /** La misma página por dos caminos cuenta una vez. */
    fun juntar(l: List<Hallada>) = l.distinctBy { Codigos.sitio(it.url).removePrefix("www.") }.take(3)

    private fun bajar(url: String): Bajada {
        val c = URL(url).openConnection() as HttpURLConnection
        try { c.connectTimeout = 3500; c.readTimeout = 4500; c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130 Mobile Safari/537.36"); c.setRequestProperty("Accept-Language", "es-MX,es;q=0.9")
            if (c.responseCode !in 200..299) error("respondió ${c.responseCode}")
            val b = java.io.ByteArrayOutputStream(); val x = ByteArray(8192); c.inputStream.use { while (b.size() < TOPE) { val n = it.read(x); if (n < 0) break; b.write(x, 0, n) } }
            return Bajada(c.url.toString(), b.toByteArray().decodeToString())
        } finally { c.disconnect() }
    }

    private val EN_VENTA = Regex("(?i)domain (?:is |may be |name )?(?:for sale|parked)|dominio (?:est[aá] )?(?:en venta|estacionado)|buy this domain|this domain|hugedomains|sedoparking|afternic|dan\\.com|parkingcrew|godaddy\\.com/forsale")
    /** null si la página no se llama así o si solo venden la dirección. */
    fun revisar(quien: String, url: String, html: String): Hallada? {
        if (EN_VENTA.containsMatchIn(html.take(20_000)) || EN_VENTA.containsMatchIn(url)) return null
        fun meta(r: String) = Regex(r, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(html)?.groupValues?.get(1)?.let(::limpio)?.takeIf { it.length > 1 }
        val titulo = meta("<title[^>]*>(.*?)</title>") ?: meta("<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"'](.*?)[\"']") ?: return null
        val sitio = meta("<meta[^>]+property=[\"']og:site_name[\"'][^>]+content=[\"'](.*?)[\"']").orEmpty()
        val k = clave(quien); if (!clave(titulo).contains(k) && !clave(sitio).contains(k) && !clave(html.take(TOPE).replace(Regex("<[^>]+>"), " ")).contains(k)) return null
        return Hallada(titulo.take(90), url.substringBefore('?').substringBefore('#'))
    }
    private fun limpio(t: String) = t.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace("&ntilde;", "ñ").replace(Regex("&([aeiouAEIOU])acute;")) { val i = "aeiouAEIOU".indexOf(it.groupValues[1]); "áéíóúÁÉÍÓÚ"[i].toString() }
        .replace(Regex("&#(x?)([0-9a-fA-F]+);")) { m -> runCatching { m.groupValues[2].toInt(if (m.groupValues[1].isEmpty()) 10 else 16).takeIf { it in 32..0xFFFF }?.toChar()?.toString() }.getOrNull().orEmpty() }.replace(Regex("\\s+"), " ").trim()

    /** El sitio oficial, según Wikidata. */
    private fun oficial(quien: String): Hallada? {
        val api = "https://www.wikidata.org/w/api.php?format=json&action="
        val ids = JSONObject(bajar(api + "wbsearchentities&language=es&uselang=es&limit=6&search=" + Uri.encode(quien)).cuerpo).getJSONArray("search").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("id") } }
        if (ids.isEmpty()) return null
        return deWikidata(quien, ids, JSONObject(bajar(api + "wbgetentities&props=claims%7Clabels%7Cdescriptions%7Caliases&languages=es%7Cen&languagefallback=1&ids=" + ids.joinToString("%7C")).cuerpo))
    }
    fun deWikidata(quien: String, ids: List<String>, j: JSONObject): Hallada? {
        val k = clave(quien)
        for (id in ids) { val e = j.optJSONObject("entities")?.optJSONObject(id) ?: continue
            val u = e.optJSONObject("claims")?.optJSONArray("P856")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.sortedBy { if (it.optString("rank") == "preferred") 0 else 1 }.firstOrNull { it.optString("rank") != "deprecated" } }?.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optString("value").orEmpty()
            if (!u.startsWith("http")) continue
            val n = listOf("es", "en").firstNotNullOfOrNull { e.optJSONObject("labels")?.optJSONObject(it)?.optString("value") }.orEmpty(); if (!clave(n).contains(k) && !clave(Codigos.sitio(u)).contains(k)) continue
            val d = listOf("es", "en").firstNotNullOfOrNull { e.optJSONObject("descriptions")?.optJSONObject(it)?.optString("value") }.orEmpty()
            return Hallada(if (d.isEmpty()) n else "$n, $d", u) }
        return null
    }
}
