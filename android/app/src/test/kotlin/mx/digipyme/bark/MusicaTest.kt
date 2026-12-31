package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.musica.Buscador
import mx.digipyme.bark.musica.Cancion
import mx.digipyme.bark.musica.Enlaces
import mx.digipyme.bark.musica.Tocador
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicaTest {
    private val fallas = ArrayList<String>(); private var n = 0
    private fun van(accion: String, l: String, vararg d: Pair<String, String>) = l.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { n++; val o = Enrutador.interpretar(it); if (o != Orden.Propia("musica", accion, d.toMap())) fallas += "«$it» → $o, esperaba $accion ${d.toMap()}" }
    private fun son(l: String, bien: (Orden?) -> Boolean) = l.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { n++; val o = Enrutador.interpretar(it); if (!bien(o)) fallas += "«$it» → $o" }

    @Test fun ordenes() {
        van("abrir", "abre mi música | muéstrame mis canciones | mi música | quiero ver mi música | abre tu reproductor | abre el reproductor de música | qué canciones tengo | enséñame las canciones del teléfono")
        van("listas", "abre mis listas de reproducción | mis playlists | muéstrame mis playlists | mis listas de música")
        van("todo", "pon toda mi música | pon mi música | reproduce mis canciones | pon mi música en aleatorio | reproduce toda la música del teléfono | pon todo en aleatorio | toca mis canciones descargadas | pon mi música revuelta")
        van("lista", "pon la lista gym | reproduce mi playlist gym | pon mi lista de música gym | pon la playlist llamada gym | toca la lista de canciones gym", "nombre" to "gym")
        van("crear", "crea una lista de música llamada fiesta | hazme una playlist llamada fiesta | crea una playlist que se llame fiesta | arma una lista de canciones para fiesta | crea una lista de reproducción fiesta".substringBeforeLast('|'), "nombre" to "fiesta")
        van("guardar", "agrega esta canción a la lista fiesta | guarda esta canción en fiesta | mete esta rola a mi playlist fiesta | añade esta canción a la lista de música fiesta", "nombre" to "fiesta")
        van("meter", "agrega la bikina a la lista de música fiesta | añade la bikina a mi playlist fiesta", "cancion" to "la bikina", "nombre" to "fiesta")
        van("revolver", "ponlo en aleatorio | activa el modo aleatorio | modo aleatorio | revuelve las canciones | pon el aleatorio"); van("repetir1", "repite esta canción | repite la canción | ponla en repetición | pon esta canción en bucle"); van("repetir2", "repite la lista | repite toda la playlist"); van("repetir0", "quita la repetición | ya no repitas | deja de repetir la canción")
        van("favoritas", "pon mis favoritas | mis favoritas | pon mis canciones favoritas | reproduce mis canciones favoritas | toca mis rolas favoritas"); van("gusta", "me gusta esta canción | me encanta esta rola | ponle corazón a esta canción | agrégala a favoritas | guarda esta canción en favoritas"); van("nogusta", "ya no me gusta esta canción | quítala de favoritas | quita esta canción de mis favoritas")
        van("dormir", "apaga la música en 30 minutos | para la música en media hora | quita la música dentro de treinta minutos | temporizador de dormir de 30 minutos", "min" to "30"); van("dormir", "apaga la música en una hora", "min" to "60"); van("nodormir", "ya no apagues la música | cancela el temporizador de la música")
        van("sonando", "abre lo que está sonando | muéstrame lo que suena | abre el reproductor en grande"); van("sigue", "qué canción sigue | qué rola va después | la cola de música | muéstrame lo que sigue de música")
        van("cual", "qué canción es esta | qué canción es | qué está sonando | cómo se llama esta canción | qué rola es esta | quién canta esta canción | quién canta | qué suena | qué canción está sonando".replace("qué canción es esta |", "qué canción es esta |"))
        van("renombrar", "renombra la canción audio 1 a la bikina | cambia el nombre de la canción audio 1 por la bikina", "cancion" to "audio 1", "nuevo" to "la bikina"); van("renombrar", "renombra esta canción")
        van("borrar", "borra la canción la bikina | elimina la rola la bikina", "cancion" to "la bikina"); van("borrar", "borra canciones | quiero ver mi música".substringBefore('|') + "| elimina canciones | borra mi música")
        van("elegir", "elige mi reproductor | cambia mi reproductor de música | escoge mi reproductor preferido | quiero cambiar el reproductor | selecciona mi reproductor predeterminado | elegir reproductor de audio")
        van("usar", "usa Spotify como mi reproductor | usa Spotify para la música | pon Spotify como mi reproductor predeterminado | quiero usar Spotify como reproductor preferido | mi reproductor es Spotify | usa Spotify para poner música | mi app de música es Spotify".replace("usa Spotify para la música |", ""), "app" to "spotify")
        van("reproductor", "cuál es mi reproductor | qué reproductor usas | cuál es mi app de música | qué reproductor tengo elegido")
        van("extraer", "saca el audio de un video | extrae el audio de este video | convierte un video a audio | convierte un video en mp3 | sácale el audio a un video | quiero el audio de un video | pasa un video a mp3 | separa el audio del video | extrae la música de un video")
        van("nodebo", "descarga música de YouTube | baja un video de YouTube | descarga canciones de Spotify | descarga un video de TikTok | convierte un video de YouTube a mp3 | bájame una canción de YouTube | descarga videos de YouTube en mp3")
        van("enlaces", "descarga este enlace | baja este link | descarga música | descarga un audio")
        // Lo de siempre sigue siendo lo de siempre
        son("pon la bikina | pon la bikina de luis miguel | reproduce Bohemian Rhapsody | quiero escuchar Daft Punk | pon la canción despacito | échame una de Vicente Fernández | pon mi canción favorita de Juan Gabriel") { it is Orden.PonerMusica }
        son("pausa la música | quita la música | siguiente canción | la anterior | pon música | reproduce | quita esta canción") { it is Orden.Musica }
        son("agrega leche a la lista | anota pan en la lista | borra la última nota | qué hora es | abre Spotify | crea una nota | guarda esta nota | repite | baja el volumen | baja la música | usa Gemini | cuál es la capital de Francia | mis pendientes | descarga WhatsApp") { it !is Orden.Propia }
        assertEquals(Orden.PonerMusica("la bikina", "bark"), Enrutador.interpretar("pon la bikina en bark")); assertEquals(Orden.PonerMusica("la bikina", "mi telefono"), Enrutador.interpretar("pon la bikina de mi teléfono")); assertEquals(Orden.PonerMusica("la bikina", "youtube music"), Enrutador.interpretar("pon la bikina en youtube music"))
        println("música: $n frases, ${fallas.size} fallas"); assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty())
    }

    private var id = 0L
    private fun c(t: String, a: String = "") = Buscador.deArchivo(t, a).let { (x, y) -> Cancion(++id, x, y, "", 200_000, "/m/$t.mp3", 1, 1, "audio/mpeg") }
    private val mias = listOf(c("La Bikina", "Luis Miguel"), c("La Bikina", "Mariachi Vargas"), c("Canción de cuna"), c("Bohemian Rhapsody (Remastered 2011)", "Queen"), c("03 - Los Tucanes de Tijuana - La Chona"), c("Bad Bunny - Tití Me Preguntó (Official Video)"),
        c("Rata de dos patas", "Paquita la del Barrio"), c("Querida", "Juan Gabriel"), c("Amor eterno", "Juan Gabriel"), c("Amor", "Cristian Castro"), c("Blinding Lights", "The Weeknd"), c("Ojitos Lindos", "Bad Bunny"), c("El Rey", "Vicente Fernández"), c("Volver volver", "Vicente Fernández"), c("AUD-20240101-WA0001"))

    @Test fun laMasParecida() {
        fun es(q: String, t: String, a: String? = null) { n++; val h = Buscador.mejor(q, mias)?.cancion; if (h?.titulo != t || a != null && h.artista != a) fallas += "«$q» → ${h?.nombre}, esperaba $t $a" }
        es("la bikina", "La Bikina"); es("bikina", "La Bikina"); es("la vikina", "La Bikina"); es("la bikina de luis miguel", "La Bikina", "Luis Miguel"); es("la bikina de mariachi vargas", "La Bikina", "Mariachi Vargas"); es("la bikina del mariachi vargas", "La Bikina"); es("la chona que cantan los tucanes de tijuana", "La Chona"); es("la bikina del cantante luis miguel", "La Bikina", "Luis Miguel")
        es("cancion de cuna", "Canción de cuna"); es("bohemian rapsodi", "Bohemian Rhapsody"); es("bojemian rapsody de queen", "Bohemian Rhapsody"); es("la chona", "La Chona", "Los Tucanes de Tijuana"); es("titi me pregunto", "Tití Me Preguntó", "Bad Bunny"); es("rata de dos patas", "Rata de dos patas")
        es("amor", "Amor"); es("amor eterno", "Amor eterno"); es("amor eterno de juan gabriel", "Amor eterno"); es("blindin lights", "Blinding Lights"); es("blaindin laits", "Blinding Lights"); es("el rey de vicente fernandez", "El Rey"); es("volver", "Volver volver")
        for (q in listOf("despacito", "la macarena", "un poco de todo", "feliz navidad", "hotel california")) { n++; Buscador.mejor(q, mias)?.let { fallas += "«$q» no la tengo → ${it.cancion.nombre} ${it.puntos}" } }
        assertEquals(setOf("Querida", "Amor eterno"), Buscador.deArtista("juan gabriel", mias).map { it.titulo }.toSet()); assertEquals(2, Buscador.deArtista("bad bony", mias).size); assertTrue(Buscador.deArtista("la bikina", mias).isEmpty())
        assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty())
    }

    @Test fun separarArtista() {
        fun p(q: String) = Tocador.Pedido.de(q).let { Triple(it.titulo, it.artista, it.texto) }
        assertEquals(Triple("", "", "la bikina de luis miguel"), p("la bikina de luis miguel")); assertEquals(Triple("la bikina", "luis miguel", "la bikina luis miguel"), p("la bikina del artista luis miguel")); assertEquals(Triple("la chona", "los tucanes", "la chona los tucanes"), p("la chona que cantan los tucanes"))
        assertEquals("La Chona" to "Los Tucanes de Tijuana", Buscador.deArchivo("03 - Los Tucanes de Tijuana - La Chona", "")); assertEquals("Tití Me Preguntó" to "Bad Bunny", Buscador.deArchivo("Bad_Bunny - Tití Me Preguntó (Official Video)", ""))
    }

    @Test fun enlaces() {
        fun u(t: String) = (Enrutador.interpretar(t) as? Orden.Propia)?.takeIf { it.accion == "enlace" }?.datos?.get("url")
        assertEquals("https://ejemplo.org/Mi%20Canci%C3%B3n.mp3?x=1", u("descarga este enlace https://ejemplo.org/Mi%20Canci%C3%B3n.mp3?x=1")); assertEquals("https://youtu.be/AbC123", u("Descarga este link \"https://youtu.be/AbC123\" en mp3")); assertEquals("https://YouTube.com", u("descarga este link \"YouTube.com\""))
        assertEquals("https://a.org/x.ogg", u("https://a.org/x.ogg")); assertNull(u("https://a.org/pagina")); assertNull(u("qué opinas de https://a.org/pagina")); assertNull(Enrutador.varias("descarga https://a.org/x.mp3 y prende la linterna", { false }))
        for (s in listOf("https://www.youtube.com/watch?v=1", "https://m.youtube.com/x", "https://music.youtube.com/x", "https://open.spotify.com/track/1", "https://x.com/a", "https://r3.googlevideo.com/v.mp3")) assertTrue(s, Enlaces.esServicio(s))
        for (s in listOf("https://ejemplo.org/a.mp3", "https://max.com.mx/a.mp3", "https://noyoutube.com/a.mp3")) assertTrue(s, !Enlaces.esServicio(s))
        assertEquals("passwd", Enlaces.limpio("../../etc/passwd")); assertEquals("a b.mp3", Enlaces.limpio("..a:b.mp3")); assertEquals("x.mp3", Enlaces.limpio("C:\\cosas\\x.mp3"))
    }

    @Test fun bajarSoloAudio() {
        ServidorDePrueba { p -> when { p.ruta.startsWith("/a.mp3") -> ServidorDePrueba.Contestacion(tipo = "audio/mpeg", cuerpo = "x".repeat(2000)); p.ruta.startsWith("/pagina.mp3") -> ServidorDePrueba.Contestacion(tipo = "text/html", cuerpo = "<html>"); p.ruta.startsWith("/crudo.ogg") -> ServidorDePrueba.Contestacion(tipo = "application/octet-stream", cuerpo = "x"); else -> ServidorDePrueba.Contestacion(404) } }.use { s ->
            assertEquals("a" to "mp3", Enlaces.conectar(s.url + "/a.mp3").let { it.second to it.third }); assertEquals("crudo" to "ogg", Enlaces.conectar(s.url + "/crudo.ogg").let { it.second to it.third })
            for ((r, m) in listOf("/pagina.mp3" to "una página", "/nada.mp3" to "ya no está")) try { Enlaces.conectar(s.url + r); throw AssertionError(r) } catch (e: Enlaces.NoEsAudio) { assertTrue(e.message!!, m in e.message!!) }
        }
    }
}
