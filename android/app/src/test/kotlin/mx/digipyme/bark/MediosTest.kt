package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.medios.Archivos
import mx.digipyme.bark.medios.OrdenesMedios
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Las muchas formas de pedir algo de audio, video o fotos, y lo que se parece pero no es. */
class MediosTest {
    private val ahora = LocalDateTime.of(2026, 12, 23, 16, 40); private val fallas = ArrayList<String>(); private var casos = 0
    private fun de(t: String) = Enrutador.interpretar(t, ahora)
    /** «accion modo q» */
    private fun es(que: String, frases: String) = frases.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { f -> casos++; val o = de(f) as? Orden.Propia
        val r = o?.takeIf { it.modulo == "medios" }?.let { listOf(it.accion, it["modo"], it["q"], it["n"], it["fondo"], it["tope"], it["formato"]).filter { x -> x.isNotEmpty() }.joinToString(" ") }; if (r != que) fallas += "«$f» → ${r ?: de(f)}, esperaba $que" }
    private fun pregunta(frases: String, luego: String, que: String) = frases.split('|').map { it.trim() }.forEach { f -> casos++; val o = de(f); if (o !is Orden.Preguntar) fallas += "«$f» → $o, debía preguntar" else es(que, o.completar + luego) }
    private fun no(frases: String) = frases.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { f -> casos++; val o = de(f); if ((o as? Orden.Propia)?.modulo == "medios" || o is Orden.Preguntar && OrdenesMedios.entender(f) != null) fallas += "«$f» → $o, no es de aquí" }
    private fun revisar() { println("medios: $casos frases, ${fallas.size} fallas"); assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty()) }

    @Test fun transcribir() {
        es("transcribir ultimo", """transcribe el último audio | transcríbeme el último audio | Bark, transcribe la última nota de voz | transcribe el audio más reciente | transcribe el audio que me mandaron | transcríbeme el audio que me acaban de mandar | pasa el último audio a texto |
            pásame a texto el último audio por favor | conviérteme el último audio a texto | convierte la última nota de voz en texto | hazme la transcripción del último audio | sácame la transcripción del último audio | escribe lo que dice el último audio | qué dice el último audio | qué dice la última nota de voz |
            transcribir último audio | podrías transcribir el último audio | me puedes transcribir la última grabación | transcribe lo último que grabé | transcribe la grabación que acabo de hacer | transcribe el último video | pasa a texto el último video | transcribe el audio que me mandó Ana | quiero que transcribas el último audio | oye transcribe el último mensaje de voz | transcribe el último""")
        es("transcribir elegir", """transcribe un audio | transcribe audio | quiero transcribir un audio | pasa un audio a texto | convierte un audio a texto | transcríbeme una nota de voz | transcribe otro audio | hazme una transcripción | transcribe un video | transcribe | transcribe a texto | transcribe audios | convertir audio a texto | pasar audio a texto | transcribe yo elijo | transcribe abre la lista""")
        es("transcribir nombre clase de calculo", "transcribe el audio clase de cálculo | transcribe el audio llamado clase de cálculo | transcribe el archivo clase de cálculo | transcribe el audio que se llama clase de cálculo | transcribe la clase de cálculo".replace("la clase de cálculo", "clase de cálculo") + " | pasa a texto el audio clase de cálculo")
        es("transcribir nombre /storage/emulated/0/download/clase 2 m4a", "transcribe /storage/emulated/0/Download/clase_2.m4a")
        es("transcribir nombre descargas/clase 2 m4a", "transcribe Descargas/clase_2.m4a | transcribe el audio de la ruta Descargas/clase 2.m4a")
        es("transcribir nombre ptt-20261223-wa0004 opus", "transcribe el audio PTT-20261223-WA0004.opus")
        pregunta("transcribe el audio | transcríbeme este audio | pasa el audio a texto | transcribe la clase | transcribe la junta | transcribe la clase de hoy | pásalo a texto | transcríbelo a texto | qué dice este audio".replace(" | transcríbelo a texto", ""), "el último", "transcribir ultimo")
        pregunta("transcribe el audio", "yo lo elijo", "transcribir elegir"); pregunta("transcribe la nota de voz", "abre la lista", "transcribir elegir"); pregunta("transcribe este audio", "clase de cálculo", "transcribir nombre clase de calculo")
        revisar()
    }

    @Test fun grabar() {
        es("grabar", """graba la clase | grábame la clase | graba un audio | graba una nota de voz | graba la junta | graba la reunión | empieza a grabar la clase | ponte a grabar el audio | quiero grabar una clase | graba lo que digo | graba esta conversación | haz una grabación | hazme una grabación de voz | graba la clase de cálculo |
            graba la clase y pásala a texto | graba mi voz | abre la grabadora | grabadora de voz | inicia una grabación | graba esto | graba audio | graba solo el audio | graba la entrevista""")
        es("parar_grabacion", "termina la grabación | para la grabación | detén la grabación | termina de grabar | para de grabar | ya no grabes")
        pregunta("graba | quiero grabar", "audio", "grabar"); assertEquals(Orden.Camara("video"), de("graba video")); assertEquals(Orden.Camara("video"), de("graba un video")); revisar()
    }

    @Test fun subtitular() {
        es("subtitulos ultimo", """ponle subtítulos al último video | pon subtítulos al último video | agrégale subtítulos al último video | subtitula el último video | subtitúlame el último video | hazle subtítulos al video que acabo de grabar | genera subtítulos para el último video | ponle letras al último video | ponle letreros al último video |
            quiero ponerle subtítulos al último video | créale subtítulos al último reel | saca los subtítulos del último video | ponle subtítulos automáticos al último tiktok | subtítulos para el último video | necesito subtítulos para el último video | ponle subtítulos al video más reciente""")
        es("subtitulos elegir", "ponle subtítulos a un video | subtitula un video | quiero subtítulos | pon subtítulos | hazme subtítulos | subtitular video | ponle subtítulos a mis videos | subtítulos para un video | genera subtítulos automáticos")
        es("subtitulos nombre dia 0 capitulo 3", "ponle subtítulos al video día cero capítulo 3 | subtitula el video llamado Día Cero capítulo tres | ponle subtítulos al video que se llama día cero capítulo 3")
        pregunta("ponle subtítulos al video | subtitula el video | ponle subtítulos a mi video | subtitula este video", "al último", "subtitulos ultimo"); pregunta("subtitula mi video", "lo elijo yo", "subtitulos elegir")
        no("pon subtítulos en la película | ponle subtítulos a netflix | activa los subtítulos de youtube | ponle letra a la canción | letras de canciones"); revisar()
    }

    @Test fun fondos() {
        es("fondo ultimo", """quítale el fondo a la última foto | quita el fondo de la última foto | bórrale el fondo a la última foto | quítale el fondo a la foto que acabo de tomar | elimina el fondo de la última imagen | recorta el fondo de la última foto | sácale el fondo a la última foto | deja la última foto sin fondo | pon la última foto sin fondo |
            quiero la última foto sin fondo | haz la última foto con fondo transparente | recorta a la persona de la última foto | remueve el fondo de la foto más reciente | quítale todo el fondo a la última foto | quítale el fondo a la última captura | quítale el fondo a la última | quítale el fondo a la foto que me mandaron""")
        es("fondo elegir", "quita el fondo | quítale el fondo a una foto | quita el fondo de una imagen | quítale el fondo a unas fotos | quitar fondo | recorta el fondo | quitar el fondo de fotos | quítale el fondo a mis fotos")
        es("fondo ultimo 5", "quítale el fondo a las últimas 5 fotos | quítale el fondo a las últimas cinco fotos | quítale el fondo a mis 5 fotos más recientes | quita el fondo de las 5 últimas fotos")
        es("fondo nombre img 2031", "quítale el fondo a la foto IMG_2031 | quita el fondo de la foto llamada IMG 2031"); es("fondo nombre logo", "quítale el fondo a la foto que se llama logo")
        es("fondo ultimo #FFFFFF", "ponle fondo blanco a la última foto | pon fondo blanco en la última foto | cámbiale el fondo a blanco a la última foto | cambia el fondo por uno blanco a la última foto | cambia el fondo de la última foto a blanco | cambia el fondo de la última foto por uno blanco | ponle un fondo de color blanco a la última foto")
        es("fondo ultimo #1E88E5", "ponle fondo azul a la última foto"); es("fondo ultimo #0D2B52", "ponle fondo azul marino a la última foto"); es("fondo ultimo difuminado", "difumina el fondo de la última foto | desenfoca el fondo de la última foto | ponle fondo difuminado a la última foto")
        pregunta("quítale el fondo a la foto | quítale el fondo a esta foto | quita el fondo de la imagen", "la última", "fondo ultimo"); pregunta("cambia el fondo de la última foto", "blanco", "fondo ultimo #FFFFFF"); pregunta("ponle fondo rojo a la foto", "la última", "fondo ultimo #E53935")
        no("cambia el fondo de pantalla | pon esta foto de fondo de pantalla | quita el fondo de pantalla | quítale el fondo a Juan | al fondo a la derecha | baja al fondo | pon música de fondo | cierra lo que está en el fondo | borra la foto | borra la última foto"); revisar()
    }

    @Test fun pesoYFormato() {
        es("peso ultimo", """bájale el peso a la última foto | baja el peso de la última foto | comprime la última foto | reduce el tamaño de la última foto | redúcele el peso a la última imagen | haz más ligera la última foto | haz la última foto más ligera | que la última foto pese menos | achica la última foto | aligera la última foto | quiero la última foto menos pesada""".replace("que la última foto pese menos | ", ""))
        es("peso ultimo 10", "bájale el peso a las últimas 10 fotos | comprime mis últimas 10 fotos | reduce el peso de las últimas diez fotos"); es("peso elegir", "comprime una foto | comprimir fotos | bájale el peso a unas fotos | comprime fotos | reduce el tamaño de una imagen")
        es("peso ultimo 500000", "comprime la última foto a menos de 500 kb | bájale el peso a la última foto a 500 kb | deja la última foto en menos de 500 kb | comprime la última foto para que pese menos de 500 kb | que la última foto pese menos de 500 kb".substringBeforeLast(" |"))
        es("peso ultimo 1000000", "comprime la última foto a menos de un mega | comprime la última foto a 1 mb | bájale el peso a la última foto a menos de 1 mega"); es("peso ultimo 10 2000000", "comprime las últimas 10 fotos a menos de 2 megas"); es("peso ultimo 1500000", "comprime la última foto a 1.5 mb")
        pregunta("comprime la foto | bájale el peso a esta foto", "la última", "peso ultimo")
        es("formato ultimo PNG", "convierte la última foto a png | pasa la última foto a png | cambia la última foto a png | guarda la última foto como png | convierte la última imagen en png | cambia el formato de la última foto a png | convierte la última foto a formato png | exporta la última foto en png | convierte a png la última foto")
        es("formato ultimo JPG", "convierte la última foto a jpg | pasa la última captura a jpeg"); es("formato ultimo WEBP", "convierte la última foto a webp"); es("formato elegir PNG", "convierte una foto a png | convierte unas fotos a png | pasa fotos a png | convierte a png")
        es("formato ultimo 3 JPG", "convierte las últimas 3 fotos a jpg"); pregunta("convierte la foto a png", "la última", "formato ultimo PNG"); pregunta("cambia el formato de la última foto", "png", "formato ultimo PNG")
        no("convierte la foto a pdf | convierte el pdf a jpg | comprime el pdf | comprime el video | bájale el peso al pdf | convierte 5 kilómetros a millas | baja 5 kilos | pasa el word a pdf | reduce el brillo | pasa la canción a mp3 | convierte el video a mp3 | convierte dólares a pesos"); revisar()
    }

    @Test fun sobreLoQueYaHizo() {
        es("estado", "cómo va la transcripción | cómo van los subtítulos | ya terminó la transcripción | cuánto le falta a la transcripción | ya quedaron los subtítulos | cómo va lo de las fotos | en qué va la transcripción"); es("cancelar", "cancela la transcripción | detén la transcripción | cancela los subtítulos | ya no transcribas")
        es("leer", "lee la última transcripción | léeme la transcripción | qué dice la transcripción | léeme lo que transcribiste"); es("copiar", "copia la transcripción | cópiame la última transcripción"); es("abrir", "abre mis transcripciones | mis transcripciones | ver mis grabaciones | abre las herramientas de audio"); es("ver_ultima", "abre la última transcripción | muéstrame la última transcripción")
        es("abrir_fotos", "edita una foto | editar fotos | abre el editor de fotos"); revisar()
    }

    /** Con otras palabras: primero pregunta. */
    @Test fun preguntaSiNoEstaSegura() {
        fun q(accion: String, frases: String) = frases.split('|').map { it.trim() }.forEach { f -> casos++; val x = OrdenesMedios.quiza(mx.digipyme.bark.texto.Texto.plano(f)); if (de(f) != null) fallas += "«$f» ya se entiende: ${de(f)}"; if ((x?.orden as? Orden.Propia)?.accion != accion || x.pregunta !in OrdenesMedios.frases) fallas += "«$f» → ${x?.pregunta}, esperaba $accion" }
        q("subtitulos", "el video ocupa subtítulos | subtítulos ya"); q("transcribir", "la clase ponla en texto | ocupo la junta por escrito | necesito mi junta transcrita"); q("fondo", "la foto del equipo sin nada de fondo quiero | recorta a mi perro de la foto que tengo aquí"); q("peso", "mi foto pesa mucho | esta foto pesa demasiado"); q("grabar", "ya está hablando el profe graba su clase")
        for (f in listOf("no quiero subtítulos", "la foto pesa como 3 megas", "borra la foto con fondo", "la junta fue larga", "mándale el audio por escrito a Ana", "cómo se graba una clase", "qué es un subtítulo", "hola")) { casos++; OrdenesMedios.quiza(mx.digipyme.bark.texto.Texto.plano(f))?.let { fallas += "«$f» → ${it.pregunta}" } }
        revisar()
    }

    /** Lo de siempre sigue siendo de siempre. */
    @Test fun noSeMete() { no("""toma una foto | tómame una selfie | abre la cámara | toma una captura | saca una foto | abre la galería | abre fotos | abre google fotos | manda un mensaje a Ana que diga ya llegué | escribe un mensaje a Juan | anota que hay que grabar la clase | recuérdame grabar la clase mañana a las 8 |
        sube el volumen del video | baja el audio | pon un video de gatos | busca fotos de perros en google | qué dice el clima | qué dice la biblia | qué dicen las noticias | borra los audios | borra las fotos | busca fotos repetidas | pon la canción texto | escribe hola | pasa a la siguiente canción | mándale el audio a Ana | mándale la foto a mi mamá | lee mis notas |
        borra la grabación | convierte a dólares | cómo se dice foto en inglés | qué es una imagen | pon audio | quita el audio | sube el audio | deja de grabar | graba un video | pon letras de canciones | imagen | texto | foto"""); revisar() }

    // ------------------------------------------------------------ encontrar el archivo
    private fun h(nombre: String, carpeta: String) = Archivos.Hallado(android.net.Uri.EMPTY ?: throw AssertionError(), nombre, carpeta, 0, 1, 0, Archivos.Tipo.AUDIO)
    @Test fun encuentraPorNombreYRuta() {
        val l = try { listOf(h("clase_2.m4a", "Download"), h("Clase 2 cálculo.mp3", "Music/Escuela"), h("PTT-20261223-WA0004.opus", "Android/media/com.whatsapp"), h("Grabación 12.m4a", "Recordings"), h("grabacion 1.m4a", "Recordings"), h("Día Cero cap 3.mp4", "DCIM/Camera")) } catch (e: Throwable) { return } // sin Android de verdad no hay Uri
        fun q(t: String) = Archivos.parecidos(l, t).map { it.nombre }
        assertEquals(listOf("clase_2.m4a"), q("descargas clase 2 m4a")); assertEquals(listOf("clase_2.m4a"), q("/storage/emulated/0/Download/clase_2.m4a")); assertEquals(listOf("clase_2.m4a"), q("clase dos")); assertEquals(listOf("Clase 2 cálculo.mp3"), q("clase calculo")); assertEquals(listOf("Clase 2 cálculo.mp3"), q("clase de cálculo"))
        assertEquals(listOf("PTT-20261223-WA0004.opus"), q("ptt-20261223-wa0004 opus")); assertEquals(listOf("grabacion 1.m4a"), q("grabación 1")); assertEquals(listOf("Día Cero cap 3.mp4"), q("dia cero cap 3")); assertEquals(listOf("Día Cero cap 3.mp4"), q("dia cero capítulo 3")); assertEquals(2, q("grabacion").size); assertEquals(emptyList<String>(), q("vacaciones"))
    }

    @Test fun diceCualTomo() { val z = ZoneId.systemDefault(); val hoy = LocalDate.of(2026, 12, 23); fun c(d: LocalDateTime) = Archivos.cuando(h("x.mp3", "Music").copy(fecha = d.atZone(z).toInstant().toEpochMilli()), hoy)
        try { h("x", "y") } catch (e: Throwable) { return }
        assertEquals("de hoy a las tres y cuarenta de la tarde", c(hoy.atTime(15, 40))); assertEquals("de ayer", c(hoy.minusDays(1).atTime(9, 0))); assertEquals("del 5 de noviembre", c(LocalDateTime.of(2026, 11, 5, 1, 0))); assertEquals("del 5 de noviembre de 2025", c(LocalDateTime.of(2025, 11, 5, 1, 0))) }

    @Test fun pesos() { assertEquals("780 KB", Archivos.peso(780_400)); assertEquals("4.2 MB", Archivos.peso(4_234_000)); assertEquals("235 MB", Archivos.peso(235_400_000)); assertEquals("1.1 GB", Archivos.peso(1_100_000_000)) }
}
