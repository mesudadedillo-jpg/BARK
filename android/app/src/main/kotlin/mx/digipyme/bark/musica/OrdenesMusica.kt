package mx.digipyme.bark.musica

import android.content.Intent
import android.os.Handler
import android.os.Looper
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Taller

/** La música del teléfono, tus listas, el reproductor preferido, sacar audio de un video y bajar enlaces directos. */
object OrdenesMusica : Modulo {
    override val nombre = "musica"
    override val tema = "Música"
    private const val ABRE = "(?:abre|abreme|muestra|muestrame|ver|enseñame|quiero ver|ve a|dejame ver|entra a)"
    private const val PON = "(?:pon|ponme|reproduce|reproduceme|toca|tocame|quiero (?:oir|escuchar)|escuchar)"
    private const val ROLA = "(?:cancion|rola|musica|pista)"
    private const val ROLAS = "(?:canciones|rolas|musica|pistas)"
    private const val LISTA = "(?:lista|playlist|play list)"
    private const val DE = "(?: de (?:reproduccion|musica|canciones|rolas))?"
    private const val PREF = "(?: (?:preferid[oa]|predeterminad[oa]|favorit[oa]|principal|por defecto|de siempre|de musica|de audio))*"
    private const val APP = "(?:reproductor|app de musica|aplicacion de musica|app para (?:la )?musica|app para poner musica)"
    private const val RED = "(?:youtube|yutub|you tube|spotify|tiktok|tik tok|instagram|facebook|soundcloud|deezer|vimeo|twitter)"
    private const val BAJA = "(?:descarga|descargame|descargar|baja|bajame|bajar|convierte|convierteme|guarda)"

    private class Forma(patron: String, val accion: String, vararg val campos: String) { val r = Regex("(?:$patron)") }
    private val FORMAS = listOf(
        Forma("$ABRE (?:mi |mis |la |las |toda mi )(?:musica|canciones|rolas|biblioteca de musica)(?: del telefono| que tengo)?|(?:mi musica|mis canciones|mis rolas)|$ABRE (?:tu |el |mi )reproductor(?: de (?:musica|bark))?|que (?:musica|canciones) tengo(?: en el telefono)?", "abrir"),
        Forma("$ABRE (?:mis |las )(?:listas de (?:reproduccion|musica|canciones)|playlists?)|(?:mis playlists?|mis listas de (?:reproduccion|musica|canciones))|que (?:playlists?|listas de (?:musica|reproduccion)) tengo", "listas"),
        Forma("$PON (?:toda |todas )?(?:mi|mis|la|las) (?:musica|canciones|rolas)(?: (?:del|de mi|en mi) telefono| que tengo| descargadas?)?(?: (?:en |de forma |en modo )?(?:aleatori[oa]|revuelt[oa]s?|al azar|shuffle|mezclad[oa]s?))?|$PON todo en aleatorio", "todo"),
        Forma("(?:$PON |$ABRE )?(?:mis |las )(?:$ROLAS )?favorit[oa]s(?: de musica)?|$PON (?:mis |las )?$ROLAS favorit[oa]s", "favoritas"),
        Forma("$ABRE (?:lo que (?:esta sonando|suena)|la pantalla del reproductor)|(?:pon|ponme|abre) el reproductor (?:grande|en grande|completo)", "sonando"),
        Forma("(?:$ABRE )?(?:la cola|lo que sigue|la fila)(?: de (?:musica|canciones|reproduccion))|que (?:cancion |rola )(?:sigue|va despues)", "sigue"),
        Forma("(?:me (?:gusta|encanta)|amo) (?:mucho )?(?:esta|la) (?:cancion|rola|pista)(?: que suena)?|(?:ponle|dale) (?:un )?(?:corazon|me gusta|like)(?: a (?:esta|la) $ROLA)?|(?:agrega|agregala|guarda|guardala|ponla|mete|metela) (?:(?:esta|la) $ROLA )?(?:a|en) (?:mis |las )?favorit[oa]s", "gusta"),
        Forma("(?:ya no me gusta (?:esta|la) $ROLA|(?:quita|quitala|saca|sacala) (?:(?:esta|la) $ROLA )?de (?:mis |las )?favorit[oa]s)", "nogusta"),
        Forma("(?:apaga|para|quita|pausa|deten|corta) (?:la |mi )?musica (?:en|dentro de) (.+)|(?:pon |ponle )?(?:un )?temporizador (?:para |de )(?:dormir|la musica)(?: (?:de|en) (.+))?", "dormir", "en", "en2"),
        Forma("(?:ya no apagues la musica|(?:cancela|quita) (?:el )?(?:temporizador de (?:dormir|la musica)|apagado de (?:la )?musica))", "nodormir"),
        Forma("$PON (?:la |mi |una )?$LISTA$DE(?: de| llamada| que se llama)? (.+)", "lista", "nombre"),
        Forma("(?:crea|creame|haz|hazme|arma|armame|nueva|agrega|quiero) (?:una )?(?:nueva )?(?:$LISTA de (?:reproduccion|musica|canciones|rolas)|playlist)(?: nueva)?(?: (?:llamada|que se llame|de nombre|con el nombre(?: de)?|para|de) (.+))?", "crear", "nombre"),
        Forma("(?:agrega|agregame|añade|mete|pon|guarda) (?:esta|la) $ROLA(?: que (?:suena|esta sonando))? (?:a|en) (?:la |mi |una )?(?:$LISTA$DE )?(?:de |llamada )?(.+)", "guardar", "nombre"),
        Forma("(?:agrega|agregame|añade|mete) (.+) a (?:la |mi )(?:$LISTA de (?:musica|reproduccion|canciones)|playlist) (?:de |llamada )?(.+)", "meter", "cancion", "nombre"),
        Forma("(?:(?:pon|ponlo|ponla|ponlas|activa|prende) )?(?:en |el |la |el modo |modo )?(?:aleatorio|shuffle|reproduccion aleatoria)|(?:revuelve|mezcla) (?:la|las|mi|mis) (?:lista|musica|canciones|rolas)", "revolver"),
        Forma("(?:repite|repiteme) (?:esta|la|esa) $ROLA(?: (?:siempre|una y otra vez|en bucle|otra vez))?|pon(?:la)? (?:esta $ROLA )?en (?:repeticion|bucle|loop)", "repetir1"),
        Forma("repite (?:toda )?(?:la|mi) (?:lista|playlist)", "repetir2"), Forma("(?:quita|desactiva|apaga) (?:la |el )?(?:repeticion|bucle|loop)|(?:ya no|deja de) repetir (?:la )?(?:$ROLA|lista)|ya no repitas", "repetir0"),
        Forma("(?:como se llama|que|cual|cual es|dime que) (?:es )?(?:esta |la )?$ROLA(?: (?:es|es esta|esta sonando|suena|que suena|que esta sonando|estoy escuchando|esta puesta))?(?: ahorita| ahora)?|que (?:esta sonando|suena|estoy escuchando)(?: ahorita| ahora)?|quien (?:la )?canta(?: esta (?:cancion|rola)| esto)?", "cual"),
        Forma("(?:renombra|renombrar|cambia(?:le)? el nombre (?:a|de)) (?:la |una |esta |mi )?$ROLA(?: (?:llamada )?(.+?))?(?: (?:a|como|por) (.+))?", "renombrar", "cancion", "nuevo"),
        Forma("(?:borra|borrame|elimina|eliminame|borrar|eliminar) (?:la |una |unas |mis |mi |esta |las |algunas )?(?:$ROLA|$ROLAS)(?: (?:llamada |de )?(.+))?", "borrar", "cancion"),
        Forma("(?:elige|elegir|cambia|cambiar|escoge|escoger|selecciona|seleccionar|configura|quiero (?:elegir|cambiar|escoger)) (?:de )?(?:mi |el |la )?$APP$PREF", "elegir"),
        Forma("(?:usa|usar|utiliza|pon|quiero usar|quiero|elige|selecciona|escoge|deja) (?:a )?(.+?) (?:como|de|para) (?:mi |el |la |tu )?(?:$APP|(?:poner |escuchar |reproducir )(?:la |mi )?musica)$PREF", "usar", "app"),
        Forma("mi $APP$PREF es (.+)", "usar", "app"), Forma("(?:cual|que) (?:es )?(?:mi |el )?$APP$PREF(?: (?:tengo|uso|usas|estas usando))?(?: elegid[oa]| puest[oa])?", "reproductor"),
        Forma("(?:saca|sacale|sacame|extrae|extraele|separa|quitale|obten|copia) (?:el |la |solo el )?(?:audio|sonido|musica|mp3|voz) (?:a|de|del|al) (?:un |una |mi |este |ese |unos |el )?(?:video|videos|grabacion|pelicula|clip)(?: .*)?|(?:convierte|convierteme|pasa|pasame|cambia) (?:un |mi |este |ese |el )?video(?: que tengo)? (?:a|en) (?:un )?(?:audio|mp3|musica|cancion|m4a)(?: .*)?|(?:quiero |necesito )?(?:solo )?el audio de (?:un |mi |este |ese )video", "extraer"),
        Forma("$BAJA (?:un |una |unos |unas |el |la |los |las |ese |este |mi )?(?:(?:video|videos|musica|cancion|canciones|audio|audios|mp3|rola|rolas|enlace|link|playlist)(?: .*)?(?:de|desde|en|del?) )$RED(?: .*)?|$BAJA (?:de|desde) $RED(?: .*)?", "nodebo"),
        Forma("$BAJA (?:este |ese |un |el |una )?(?:enlace|link|url|liga|direccion)(?: .*)?|$BAJA (?:musica|canciones|una cancion|un audio|audios|mp3)", "enlaces"),
    )

    override fun entender(t: String): Orden? {
        if (t.length > 160) return null
        for (f in FORMAS) { val m = f.r.matchEntire(t) ?: continue
            val d = f.campos.mapIndexedNotNull { i, c -> m.groupValues[i + 1].trim().takeIf { it.isNotEmpty() }?.let { c to it } }.toMap()
            if (f.accion == "dormir") { val x = d["en"] ?: d["en2"] ?: return Orden.Preguntar("¿En cuántos minutos la apago?", "apaga la musica en "); val s = mx.digipyme.bark.cerebro.Fechas.duracion(x)?.takeIf { it.second.isEmpty() }?.first ?: continue; return Orden.Propia(nombre, "dormir", mapOf("min" to ((s + 59) / 60).toString())) }
            if (f.accion == "crear" && d.isEmpty()) return Orden.Preguntar("¿Cómo se va a llamar la lista?", "crea una lista de musica llamada ")
            if (f.accion == "usar" && d["app"].orEmpty().let { a -> a.length > 40 || a.startsWith("que ") || a in setOf("algo", "musica", "volumen", "el volumen") }) continue
            if (f.accion == "guardar" && d["nombre"].orEmpty().contains(Regex("^(?:spotify|youtube|pausa|bucle|loop|repeticion|aleatorio|favorit[oa]s de spotify)"))) continue
            return Orden.Propia(nombre, f.accion, d)
        }
        return null
    }

    /** «Descarga este enlace https://…». Llega aparte porque [entender] recibe el texto sin signos. */
    private val URL = Regex("(?:https?://|www\\.|(?:m\\.)?youtube\\.com|youtu\\.be/)\\S*", RegexOption.IGNORE_CASE)
    fun enlace(crudo: String): Orden? {
        val m = URL.find(crudo) ?: return null; val u = m.value.trim('"', '\'', '»', '«', '”', '“', ')', ',', '.', ';').let { if (it.startsWith("http", true)) it else "https://$it" }
        val resto = crudo.removeRange(m.range).trim()
        return if (resto.contains(Regex("\\b(?:descarg|baj[ae]|conviert|guard|saca|mp3|audio)", RegexOption.IGNORE_CASE)) || resto.isEmpty() && Enlaces.pareceAudio(u)) Orden.Propia(nombre, "enlace", mapOf("url" to u)) else null
    }

    override val ejemplos = listOf("abre mi música", "pon toda mi música", "pon la lista de música NOMBRE", "crea una lista de música llamada NOMBRE", "agrega esta canción a la lista NOMBRE", "ponlo en aleatorio", "repite esta canción", "qué canción es esta", "me gusta esta canción", "pon mis favoritas", "apaga la música en 30 minutos", "abre lo que está sonando", "qué canción sigue", "renombra la canción CANCION", "borra la canción CANCION", "elige mi reproductor", "usa APP como mi reproductor", "saca el audio de un video", "descarga este enlace ENLACE")

    override val guias = listOf(
        Guia("Música del teléfono", listOf("musica", "mi musica", "canciones", "reproductor", "listas de musica", "listas de reproduccion", "playlist", "playlists"), listOf("Di «abre mi música» para ver todas tus canciones, sin anuncios.", "Toca una para oírla. Con los tres puntos la renombras, la metes a una lista o la borras.", "Toca el renglón de abajo para ver en grande lo que suena: ahí están el corazón, lo que sigue y apagarla en un rato.", "Deja presionada una para elegir varias a la vez.", "Di «crea una lista de música llamada fiesta» y luego «pon la lista fiesta»."), listOf("abre mi música", "pon toda mi música en aleatorio", "crea una lista de música llamada fiesta", "agrega esta canción a la lista fiesta", "me gusta esta canción", "pon mis favoritas", "apaga la música en 30 minutos"), "abre mi música"),
        Guia("Elegir tu reproductor", listOf("reproductor preferido", "elegir reproductor", "spotify", "app de musica", "cambiar reproductor"), listOf("Di «elige mi reproductor» y toca el que uses: Spotify, tu app o el mío.", "Desde ahí «pon» y el nombre de la canción la busca en esa app.", "Puedes decir el artista: «pon La bikina de Luis Miguel».", "Si tu app no acepta que le pidan canciones, te lo digo y la abro."), listOf("elige mi reproductor", "usa Spotify como mi reproductor", "pon La bikina de Luis Miguel"), "elige mi reproductor"),
        Guia("Audio de un video", listOf("sacar audio", "audio de un video", "extraer audio", "convertir video", "mp3", "video a mp3"), listOf("Di «saca el audio de un video» y elige uno de tu teléfono.", "También puedes compartir un video a Bark desde la galería.", "Lo guardo en Música, en la carpeta Bark, con la misma calidad del video."), listOf("saca el audio de un video", "convierte un video a audio"), "saca el audio de un video"),
        Guia("Descargar un enlace", listOf("descargar", "descargar musica", "descargar enlace", "bajar musica", "bajar audio", "descargar audio"), listOf("Escríbeme «descarga» y pega un enlace que vaya directo a un audio.", "Sirve con archivos que el sitio ofrece, como podcasts o música libre.", "De YouTube, Spotify y parecidos no descargo: no lo permiten. Esos te los abro en su app."), listOf("descarga este enlace"), "descarga este enlace"),
    )

    private const val NO_DEBO = "De ahí no descargo, porque el sitio no lo permite."
    private const val PEGA = "Pégame un enlace que vaya directo a un archivo de audio y lo guardo en tu música."
    override val frases = listOf("Aquí está tu música.", "Aquí están tus listas.", "Va, tu música.", "Va, en aleatorio.", "La repito hasta que me digas.", "Repito la lista.", "Ya no repito.", "Elige con cuál quieres que ponga la música.", "Elige el video.", "Aquí la tienes. Confírmalo en la pantalla.", "No estoy tocando nada.", "La puse en tus favoritas.", "La quité de tus favoritas.", "Esa ya está en tus favoritas.", "Esa no está en tus favoritas.", "Van tus favoritas.", "Todavía no tienes favoritas. Cuando suene una que te guste, dime «me gusta esta canción».", "Ya no la apago.", "Es la última.", "Aquí está lo que suena.", NO_DEBO, PEGA, "Lo estoy bajando. Te aviso cuando esté.", "Listo, la música la pongo yo.", "Primero necesito tu permiso para ver tu música. Te lo pido aquí.")

    override fun pregunta(taller: Taller, o: Orden.Propia) = when (o.accion) { "enlace" -> "¿Bajo el audio de ${Enlaces.sitio(o.datos["url"].orEmpty())}?"; else -> "¿Lo hago?" }

    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta {
        val ctx = taller.ctx; val d = o.datos; val b = Biblioteca(ctx); val r = Reproductor.actual
        fun pantalla(ver: String, dice: String, vararg x: Pair<String, String>) = Respuesta(taller.abrir(Intent(ctx, MusicaActivity::class.java).putExtra("ver", ver).apply { x.forEach { putExtra(it.first, it.second) } }, "tu música", dice))
        fun permiso() = pantalla("canciones", "Primero necesito tu permiso para ver tu música. Te lo pido aquí.")
        fun ya(f: (Reproductor) -> Unit) = Handler(Looper.getMainLooper()).post { r?.let(f) }
        return when (o.accion) {
            "abrir" -> pantalla("canciones", "Aquí está tu música.")
            "listas" -> pantalla("listas", "Aquí están tus listas.")
            "todo" -> { if (!b.conPermiso) return permiso(); val l = b.canciones(); if (l.isEmpty()) Respuesta("No encontré canciones guardadas en tu teléfono.") else { Reproductor.tocar(ctx, l, revuelto = true); Respuesta("Va, tu música.") } }
            "lista" -> {
                if (!b.conPermiso) return permiso()
                val l = Listas(ctx).use { it.todas() }.map { it to Buscador.parecido(d["nombre"]!!, it.nombre) }.filter { it.second >= 0.7 }.maxByOrNull { it.second }?.first
                if (l == null) { val t = Tocador(ctx, taller::abrir); if (t.elegido != Tocador.BARK) return Respuesta(t.poner("playlist ${d["nombre"]}", "") ?: "No tengo esa lista."); return Respuesta("No tengo una lista que se llame ${d["nombre"]}.") }
                val ids = Listas(ctx).use { it.de(l.id) }; val c = b.canciones().associateBy { it.id }; val x = ids.mapNotNull { c[it] }
                if (x.isEmpty()) Respuesta("La lista ${l.nombre} está vacía.") else { Reproductor.tocar(ctx, x); Respuesta("Va, la lista ${l.nombre}.") }
            }
            "crear" -> { val n = d["nombre"]!!.replaceFirstChar { it.uppercase() }; Listas(ctx).use { it.crear(n) }; Respuesta("Listo, hice la lista $n. Di «abre mi música» para llenarla.") }
            "guardar" -> { val c = Reproductor.cancion; if (r == null || c == null) return Respuesta("No estoy tocando nada."); Respuesta(meter(ctx, listOf(c), d["nombre"]!!)) }
            "meter" -> { if (!b.conPermiso) return permiso(); val c = Buscador.mejor(d["cancion"]!!, b.canciones())?.cancion ?: return Respuesta("No tengo ${d["cancion"]} en tu teléfono."); Respuesta(meter(ctx, listOf(c), d["nombre"]!!)) }
            "favoritas" -> { if (!b.conPermiso) return permiso(); val ids = Listas(ctx).use { l -> l.todas().firstOrNull { it.nombre == Listas.FAVORITAS }?.let { l.de(it.id) } }.orEmpty(); val c = b.canciones().associateBy { it.id }; val x = ids.mapNotNull { c[it] }
                if (x.isEmpty()) Respuesta("Todavía no tienes favoritas. Cuando suene una que te guste, dime «me gusta esta canción».") else { Reproductor.tocar(ctx, x); Respuesta("Van tus favoritas.") } }
            "gusta", "nogusta" -> { val c = Reproductor.cancion; if (r == null || c == null) return Respuesta("No estoy tocando nada."); val si = o.accion == "gusta"; val ya = Listas(ctx).use { l -> l.gusta(c.id).also { if (it != si) l.gustar(c.id) } }; ya { it.refrescar() }
                Respuesta(if (si) (if (ya) "Esa ya está en tus favoritas." else "La puse en tus favoritas.") else if (ya) "La quité de tus favoritas." else "Esa no está en tus favoritas.") }
            "dormir" -> { if (r == null) return Respuesta("No estoy tocando nada."); val m = d["min"]!!.toInt().coerceIn(1, 720); ya { it.apagarEn(m) }; Respuesta("Apago la música en ${if (m % 60 == 0) (if (m == 60) "una hora" else "${m / 60} horas") else if (m == 1) "un minuto" else "$m minutos"}.") }
            "nodormir" -> { if (r == null) return Respuesta("No estoy tocando nada."); ya { it.apagarEn(0) }; Respuesta("Ya no la apago.") }
            "sonando" -> if (r == null) Respuesta("No estoy tocando nada.") else pantalla("sonando", "Aquí está lo que suena.")
            "sigue" -> { if (r == null) return Respuesta("No estoy tocando nada."); val c = Reproductor.cola.getOrNull(Reproductor.indice + 1); Respuesta(if (c == null) "Es la última." else "Sigue ${c.nombre}.") }
            "revolver" -> { if (r != null && Reproductor.cola.size > 1) { if (Reproductor.aleatorio) ya { Reproductor.revolver(false); Reproductor.revolver(true) } else ya { Reproductor.revolver(true) }; return Respuesta("Va, en aleatorio.") }; val l = if (r != null) Reproductor.cola else b.canciones(); if (l.isEmpty()) return if (!b.conPermiso) permiso() else Respuesta("No estoy tocando nada."); Reproductor.tocar(ctx, l, revuelto = true); Respuesta("Va, en aleatorio.") }
            "repetir0", "repetir1", "repetir2" -> { if (r == null) return Respuesta("Eso solo lo puedo hacer con la música que pongo yo."); Reproductor.repetir = o.accion.last().digitToInt(); ya { }; Respuesta(listOf("Ya no repito.", "La repito hasta que me digas.", "Repito la lista.")[Reproductor.repetir]) }
            "cual" -> Respuesta(Reproductor.cancion?.takeIf { Reproductor.puesta }?.let { "Es ${it.nombre}." } ?: "Solo sé qué suena cuando la música la pongo yo.")
            "renombrar", "borrar" -> {
                if (!b.conPermiso) return permiso()
                val c = d["cancion"]?.let { q -> Buscador.mejor(q, b.canciones())?.cancion ?: return Respuesta("No tengo $q en tu teléfono.") } ?: Reproductor.cancion?.takeIf { r != null && o.accion == "renombrar" }
                pantalla(if (c == null) "canciones" else o.accion, if (c == null) "Aquí está tu música." else "Aquí la tienes. Confírmalo en la pantalla.", "cancion" to (c?.id?.toString() ?: ""), "nuevo" to d["nuevo"].orEmpty())
            }
            "elegir" -> pantalla("elegir", "Elige con cuál quieres que ponga la música.")
            "usar" -> Respuesta(Tocador(ctx, taller::abrir).elegir(d["app"]!!))
            "reproductor" -> Respuesta("Pongo la música en ${Tocador(ctx, taller::abrir).nombreElegido}. Para cambiarlo di «elige mi reproductor».")
            "extraer" -> Respuesta(taller.abrir(Intent(ctx, AudioActivity::class.java).putExtra("elegir", true), "sacar el audio", "Elige el video."))
            "enlace" -> Respuesta(Enlaces.pedir(taller, d["url"]!!))
            "nodebo" -> Respuesta("$NO_DEBO Si quieres, te abro la app.")
            else -> Respuesta(PEGA)
        }
    }

    private fun meter(ctx: android.content.Context, c: List<Cancion>, dicho: String): String = Listas(ctx).use { l ->
        val x = l.todas().map { it to Buscador.parecido(dicho, it.nombre) }.filter { it.second >= 0.75 }.maxByOrNull { it.second }?.first
        val n = x?.nombre ?: dicho.replaceFirstChar { it.uppercase() }; l.agregar(x?.id ?: l.crear(n), c.map { it.id })
        if (x == null) "Hice la lista $n y ahí la puse." else "Agregada a $n."
    }
}
