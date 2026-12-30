package mx.digipyme.bark.medios

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Quiza
import mx.digipyme.bark.cerebro.Taller
import mx.digipyme.bark.sistema
import java.util.concurrent.ConcurrentHashMap

/** «Transcribe el último audio», «ponle subtítulos al video», «quítale el fondo a la última foto»: sin modelo, y siempre en una copia. */
object OrdenesMedios : Modulo {
    override val nombre = "medios"
    override val tema = "Audio, video y fotos"
    private val hechos = ConcurrentHashMap<String, Regex>(); private fun r(p: String) = hechos.getOrPut(p) { Regex(p) }
    private fun o(accion: String, vararg d: Pair<String, String>, mira: Boolean = false, ajena: Boolean = false, privada: Boolean = false) = Orden.Propia(nombre, accion, d.toMap().filterValues { it.isNotEmpty() }, mira = mira, ajena = ajena, privada = privada)

    // ------------------------------------------------------------ entender
    private const val AUDIO = "(?:audios?|audio nota|notas? de (?:voz|audio)|mensajes? de voz|grabacion(?:es)?|voice)"
    private const val DICHO = "(?:clase|junta|reunion|entrevista|conferencia|platica|charla|exposicion|podcast|sesion|conversacion|asesoria|ponencia|leccion)"
    private const val VIDEO = "(?:videos?|videito|reels?|tiktoks?|clips?|shorts?)"
    private const val FOTO = "(?:fotos?|imagen(?:es)?|fotografias?|capturas?(?: de pantalla)?|selfies?|picture|pic|png|jpg|logo)"
    private const val NUEVO = "(?:ultim[oa]s?|mas (?:reciente|nuev[oa])s?|recientes?|recien (?:tomada|llegado|grabado)s?|que (?:me )?(?:acab(?:o|an|e|a)|acabamos) de (?:tomar|mandar|grabar|llegar|enviar|pasar|sacar|hacer|descargar|bajar)|que (?:me )?(?:mandaron|enviaron|pasaron|llego|tome|grabe|saque|baje|descargue)(?: (?:hace rato|ahorita|hoy|ayer|al ultimo))?|de (?:hace rato|ahorita|hace un momento))"
    private const val ELIJO = "(?:(?:yo )?(?:la |lo |el |los |las )?(?:elijo|escojo|elegir(?:lo|la)?|escoger(?:lo|la)?|selecciono|busco)(?: yo)?|(?:abre|abreme|muestrame|enseñame|dame)(?: la| mi)? (?:lista|galeria|carpeta)|la lista|la galeria|uno por uno|yo te digo|deja(?:me)? (?:elegir|escoger|buscar)(?:lo|la)?)"

    /** Cuál archivo: lo último, uno por su nombre o su ruta, elegirlo a mano, o no se sabe (y se pregunta). */
    private class Cual(val modo: String, val q: String = "", val cuantas: Int = 1, val tipo: Archivos.Tipo? = null)

    private fun cual(resto: String, cosa: String, tipo: (String) -> Archivos.Tipo?): Cual? {
        var x = resto.trim().replace(r("^(?:(?:a|de|en|para|con|sobre|desde) )+"), "").replace(r("^(?:al|del) "), "el ").replace(r(" (?:que (?:tengo|esta|esten|estan)|de|del|en) (?:mi |el |la |aqui en )?(?:telefono|celular|galeria|aparato|dispositivo)$"), ""); val t = tipo(x)
        if (x.isEmpty()) return Cual("elegir", tipo = t)
        if (x.matches(r(ELIJO))) return Cual("elegir", tipo = t)
        r("^(?:mis |las |los |todas las |todos los )?(?:(?:ultim[oa]s|primer[oa]s) (\\d{1,2})|(\\d{1,2}) (?:$cosa )?(?:ultim[oa]s|mas recientes|recientes))(?: $cosa)?(?: $NUEVO)?$").find(x)?.let { return Cual("ultimo", cuantas = (it.groupValues[1] + it.groupValues[2]).toInt().coerceIn(1, 50), tipo = t) }
        if (x.matches(r("(?:(?:el|la|mi|lo|ese|esa|este|esta) )?(?:$NUEVO(?: $cosa)?|$cosa $NUEVO|$NUEVO $cosa $NUEVO|$cosa (?:de )?$NUEVO|$NUEVO $NUEVO)(?: (?:de|que me (?:mando|envio|paso)|de parte de) .{2,30})?|(?:el|la) $cosa que me (?:mando|envio|paso) .{2,30}"))) return Cual("ultimo", tipo = t)
        if (x.matches(r("(?:un|unos?|unas?|algunos?|algunas?|varios|varias|otro|otra|mis|muchas|muchos|1|2|3|4|5|\\d+) $cosa|$cosa"))) return Cual("elegir", tipo = t)
        if (x.matches(r("(?:el|la|los|las|este|esta|estos|estas|ese|esa|esos|esas|mi|eso|esto)(?: $cosa)?"))) return Cual("preguntar", tipo = t)
        // «el audio llamado clase 2», «la foto IMG 2031», «descargas clase 2 m4a»
        val q = x.replace(r("^(?:(?:el|la|los|las|mi|este|esta|un|una) )?(?:$cosa |archivo )?(?:(?:que (?:se llama|dice|esta en|tiene de nombre|tiene por nombre)|llamad[oa]|titulad[oa]|(?:con|de) (?:el )?nombre(?: de)?|en la ruta|de la ruta|con la ruta|cuya ruta es|en la carpeta(?: de)?|nombrad[oa]) )?"), "").trim()
        x = q.ifEmpty { return null }; return if (x.length < 2 || x.split(' ').size > 12) null else Cual("nombre", x, tipo = t)
    }
    private fun oral(x: String) = if (x.contains(r("\\b$VIDEO\\b")) || x.contains(r(" (?:mp4|mov|mkv|3gp|webm)$"))) Archivos.Tipo.VIDEO else Archivos.Tipo.AUDIO

    private fun conCual(accion: String, c: Cual?, pregunta: String, completar: String, vararg d: Pair<String, String>): Orden? = when (c?.modo) {
        null -> null; "preguntar" -> Orden.Preguntar(pregunta, completar)
        else -> o(accion, "modo" to c.modo, "q" to c.q, "n" to if (c.cuantas > 1) "${c.cuantas}" else "", "tipo" to (c.tipo?.name ?: ""), *d)
    }

    override fun entender(t: String): Orden? = if (!t.contains(CLAVE)) null else leer(t) ?: t.replaceFirst(DESEO, "").takeIf { it != t }?.let(::leer)
    private val DESEO = Regex("^(?:(?:quiero|quisiera|necesito|me gustaria|ocupo|ayudame a|me ayudas a|me puedes|puedes|podrias|hay que|vamos a|quiero que me ayudes a|quiero que) )+")
    private fun leer(t: String): Orden? = sobreLoHecho(t) ?: grabar(t) ?: subtitulos(t) ?: transcribir(t) ?: foto(t) ?: abrir(t)
    /** Descarta al instante lo que no tiene ni una palabra nuestra. */
    private val CLAVE = Regex("transcri|texto|audio|grab[ae]|peso|comprim|aliger|subtit|letras|letreros|fondo|foto|imagen|fotograf|captura|selfie|png|jpg|jpeg|webp|escribe(?:me)? lo que|que dic|nota de voz|notas de voz")

    private fun sobreLoHecho(t: String): Orden? {
        val cosa = "(?:la |las |mi |mis |el |los |lo del? |lo de las? )?(?:ultima )?(?:transcripcion(?:es)?|subtitul(?:os|ado)|video con subtitulos|fotos|audio a texto|texto del audio)"
        if (t.matches(r("(?:como va(?:n|s)?(?: con)?|ya (?:termino|terminaste|acabo|acabaste|quedo|quedaron|esta|estan)(?: con| de hacer)?|cuanto (?:le )?falta(?:n)?(?: a| para| para terminar)?|en que va|a cuanto va|que porcentaje lleva|esta lista|estan listos|ya estan listas) $cosa|$cosa (?:como va(?:n)?|ya quedo|ya quedaron|ya esta(?:n)?(?: list[oa]s?)?)"))) return o("estado", mira = true)
        if (t.matches(r("(?:cancela(?:r|me)?|deten(?:er|me)?|para|interrumpe|ya no hagas|frena|aborta|quita) $cosa|(?:ya no|deja de) (?:transcrib(?:as|ir)|subtitul(?:es|ar))(?: .{0,30})?"))) return o("cancelar")
        if (t.matches(r("(?:lee(?:me|r|rme)?|dime|leer?) (?:la |mi )?(?:ultima )?(?:transcripcion|lo que (?:transcribiste|escribiste del audio))|que (?:dice|decia|dijeron en|dijo) (?:la (?:ultima )?transcripcion|el audio que transcribiste)|lee(?:me)? el texto del audio"))) return o("leer", mira = true, ajena = true, privada = true)
        if (t.matches(r("copia(?:me|r)? (?:la |mi )?(?:ultima )?transcripcion|copia(?:me|r)? (?:el texto del audio|lo que transcribiste)"))) return o("copiar")
        if (t.matches(r("(?:comparte(?:me)?|manda(?:me)?|envia(?:me)?) (?:la |mi )?(?:ultima )?transcripcion(?: .{0,30})?"))) return o("ver_ultima")
        if (t.matches(r("(?:abre(?:me)?|ver|ve|muestra(?:me)?|enseña(?:me)?|quiero ver|donde estan?|busca) (?:la |mi )?ultima transcripcion|(?:abre(?:me)?|muestra(?:me)?|ver) la transcripcion"))) return o("ver_ultima")
        return null
    }

    private fun grabar(t: String): Orden? {
        val que = "(?:(?:el |un |la |una |mi |esta |este |nuestra )?(?:$AUDIO|$DICHO|voz)|lo que (?:diga(?:n|mos)?|dice(?:n)?|digo|dicen aqui|esta diciendo)|(?:el |un |solo |solamente |puro )+audio)"
        if (t.matches(r("(?:(?:graba|grabame|grabar|grabes|grabarme|grabale|registra)|(?:empieza|ponte|comienza|inicia|vamos|quiero|empezar|comenzar) (?:a )?(?:grabar|la grabacion de)|(?:haz|hazme|inicia|nueva|empieza|haz una nueva|quiero hacer)(?: una| la)? (?:grabacion|nota de voz)(?: de)?|toma nota de)(?: $que)(?: de .{2,40}| del? .{2,40}| y (?:pasala|pasalo|transcribela|transcribelo|luego transcribela|conviertela) ?(?:a texto)?)?|(?:haz|hazme|inicia|nueva|empieza|quiero hacer|abre)(?: una| la| el)? (?:grabacion|nota de voz|grabadora)(?: de (?:voz|audio))?|grabadora(?: de (?:voz|audio))?|graba(?:me)? esto"))) return o("grabar")
        if (t.matches(r("graba|grabar|grabame|quiero grabar|grabes"))) return Orden.Preguntar("¿Grabo solo el audio, o abro la cámara para video?", "graba ")
        if (t.matches(r("(?:termina(?:r)?|para(?:r)?|deten(?:er)?|finaliza(?:r)?|acaba|corta|detente de) (?:la |de |mi )?(?:grabar|grabacion|grabadora)(?: .{0,20})?|ya (?:no grabes|deja de grabar|termina de grabar)|hasta ahi la grabacion"))) return o("parar_grabacion")
        return null
    }

    private fun subtitulos(t: String): Orden? {
        val s = "(?:los |unos |sus |mis )?(?:subtitulos?(?: automaticos)?|letreros|letras|captions?|subtitulado)"
        val m = r("^(?:pon(?:le|les|me|er|erle|erles|ga|gale|gas)?|agrega(?:le|r|rle|me)?|añade(?:le)?|mete(?:le)?|haz(?:le|me)?|hacer(?:le)?|crea(?:le|r|me)?|genera(?:le|r|me)?|saca(?:le|r|me)?|quiero(?: ponerle| hacerle| agregarle)?|necesito|dame|escribe(?:le)?) $s(?: automaticos)?(?: (.+))?$").find(t)
            ?: r("^(?:subtitula(?:r|me|rme|lo)?|subtitules)(?: (.+))?$").find(t) ?: r("^subtitulos?(?: automaticos)?(?: ((?:para|al?|del?) .+))$").find(t) ?: return null
        val x = m.groupValues[1].replace(r("^(?:automaticos )?(?:a |en |para |de )?"), "").replace(r(" (?:en|y) español$"), "")
        // «ponle letras a la canción»: solo es un video si lo dice, o si usó la palabra subtítulos.
        if (!t.contains("subtit") && !t.contains("caption") && !x.contains(r("\\b$VIDEO\\b"))) return null
        if (x.contains(r("\\b(?:pelicula|serie|netflix|youtube|tele|capitulo de|disney)\\b"))) return null
        return conCual("subtitulos", cual(x, VIDEO) { Archivos.Tipo.VIDEO }, "¿A cuál video: al último, o lo eliges tú?", "subtitula ")
    }

    private fun transcribir(t: String): Orden? {
        val fin = "(?: (?:a|en|por|como) (?:texto|escrito|letra|palabras|un texto|documento))"
        val x = r("^(?:transcribe(?:me|lo|la|melo|mela)?|transcribir(?:me|lo|la)?|transcribas?|transcripcion|transcriba(?:me)?|desgraba(?:me|r)?)(?:$fin)?(?: (.+?))??(?:$fin)?$").find(t)?.groupValues?.get(1)
            ?: r("^(?:haz(?:me)?|saca(?:me|le)?|dame|hacer|quiero|necesito|genera(?:me)?|crea) (?:la |una )?transcripcion(?: (?:de|del|a|al) (.+))?$").find(t)?.groupValues?.get(1)
            ?: r("^(?:pasa(?:me|r|rme|lo|la)?|convierte(?:me|lo|la)?|convertir|cambia(?:me)?|vuelve|escribe(?:me)?|transforma) (.*?)$fin$").find(t)?.groupValues?.get(1)?.takeIf { it.contains(r("\\b(?:$AUDIO|$DICHO|$VIDEO|voz)\\b")) }
            ?: r("^(?:pasa(?:me|r)?|convierte(?:me)?|convertir|cambia(?:me)?|escribe(?:me)?) (?:a|en|por) (?:texto|escrito) (.+)$").find(t)?.groupValues?.get(1)?.takeIf { it.contains(r("\\b(?:$AUDIO|$DICHO|$VIDEO|voz)\\b")) }
            ?: r("^(?:pasa(?:lo|la|melo|mela)|convierte(?:lo|la|melo|mela))$fin$").find(t)?.let { "este" }
            ?: r("^(?:escribe(?:me)?|anota(?:me)?|saca(?:me)?|dime|pon(?:me)? por escrito) (?:todo )?(?:lo que (?:dicen?|dijeron|dijo|se dice|hablan|se oye)|el texto|que dicen?)(?: en| de| del)? (.+)$").find(t)?.groupValues?.get(1)?.takeIf { it.contains(r("\\b(?:$AUDIO|$VIDEO)\\b")) }
            ?: r("^que (?:dicen?|dijeron|dijo|decia) (?:en )?((?:el|la|este|esta|ese|esa) (?:ultim[oa] )?$AUDIO(?: .+)?)$").find(t)?.groupValues?.get(1) ?: return null
        if (x.contains(r("\\b(?:pdf|word|documento|foto|imagen|hoja|pagina)\\b"))) return null // eso es del escáner
        val c = cual(x.replace(r("^(?:$fin )"), ""), "(?:$AUDIO|$VIDEO)") { oral(x) }
        // «transcribe la clase»: dice qué es, no cómo se llama el archivo.
        if (c?.modo == "nombre" && c.q.matches(r("(?:(?:la|una|mi|esta|el) )?$DICHO(?: de (?:hoy|ayer|ahorita))?"))) return Orden.Preguntar("¿Cuál audio: el último, o lo eliges tú?", "transcribe ")
        return conCual("transcribir", c, "¿Cuál audio: el último, o lo eliges tú?", "transcribe ")
    }

    // ------------------------------------------------------------ fotos
    private fun color(t: String): String? = COLORES.entries.firstOrNull { t.contains(r("\\b${it.key}\\b")) }?.value
    private val COLORES = linkedMapOf("azul marino" to "#0D2B52", "azul claro" to "#90CAF9", "azul cielo" to "#90CAF9", "verde (?:limon|claro)" to "#AEEA00", "blanc[oa]" to "#FFFFFF", "negr[oa]" to "#000000", "roj[oa]" to "#E53935", "azul" to "#1E88E5", "verde" to "#43A047", "amarill[oa]" to "#FDD835", "naranja" to "#FB8C00", "morad[oa]" to "#8E24AA", "rosa" to "#EC407A", "gris" to "#9E9E9E", "beige" to "#EFE3CF",
        "(?:difuminad[oa]|borros[oa]|desenfocad[oa])" to "difuminado", "transparente" to "")

    private fun foto(t: String): Orden? {
        if (t.contains(r("\\b(?:fondo de (?:pantalla|escritorio|bloqueo)|pdf|documento|word|presentacion|diapositivas?|$VIDEO|de perfil de|cancion|musica|a texto)\\b"))) return null
        fun de(accion: String, x: String, completar: String, vararg d: Pair<String, String>): Orden? {
            val y = x.trim(); val c = cual(y, FOTO) { Archivos.Tipo.FOTO } ?: return null
            // Sin decir «foto», solo vale lo último o elegir: «quita el fondo a Juan» no es el nombre de un archivo.
            if (c.modo == "nombre" && !y.contains(r("\\b$FOTO\\b")) && !y.contains(r("\\b(?:img|jpg|jpeg|png|webp|heic|pxl|screenshot|dcim|download|descargas|storage)\\b"))) return null
            return conCual(accion, c, "¿Cuál foto: la última, o la eliges tú?", completar, *d)
        }
        val quita = "(?:quita|quitale|quitales|quitar|quitarle|quites|borra|borrale|borrar|elimina|eliminale|eliminar|remueve|remover|saca|sacale|recorta|recortale|recortar)"
        r("^$quita (?:el |todo el )?fondo(?: (.+))?$").find(t)?.let { return de("fondo", it.groupValues[1], "quitale el fondo a ") }
        r("^(?:deja(?:me)?|pon(?:me)?|haz(?:me)?|quiero|pasa(?:me)?|guarda(?:me)?|dame) (.*?) ?(?:sin(?: el)? fondo|con (?:el )?fondo transparente)$").find(t)?.let { return de("fondo", it.groupValues[1], "quitale el fondo a ") }
        r("^(?:recorta(?:me|r)?|saca(?:me)?|separa(?:me)?) (?:a )?(?:la |el |las |los )?(?:persona|personas|gente|figura|silueta|objeto|producto|animal|perro|gato|cara) (?:de|del|en) (.+)$").find(t)?.let { return de("fondo", it.groupValues[1], "quitale el fondo a ") }
        r("^(?:difumina(?:le|r|me)?|desenfoca(?:le|r|me)?|pon(?:le)? borroso) (?:el )?fondo(?: (.+))?$").find(t)?.let { return de("fondo", it.groupValues[1], "difumina el fondo de ", "fondo" to "difuminado") }
        r("^(?:pon(?:le|er|erle|me)?|cambia(?:le|r|rle|me)?|deja(?:le)?|agrega(?:le)?) (?:el |un )?fondo (?:(?:a|de|en|por)(?: uno?)?(?: color)? )?($COLOR)(?: (.+))?$").find(t)?.let { val k = color(it.groupValues[1]) ?: return null; return de("fondo", it.groupValues[2], "pon fondo ${it.groupValues[1]} a ", "fondo" to k) }
        r("^(?:pon(?:le|er|erle)?|cambia(?:le|r|rle)?) (?:el |un )?fondo (?:a|de) ((?:la |las |mi |mis |una |esta )(?:.*?)$FOTO.*?) (?:a|en|de|por)(?: uno?)?(?: color)? ($COLOR)$").find(t)?.let { val k = color(it.groupValues[2]) ?: return null; return de("fondo", it.groupValues[1], "pon fondo ${it.groupValues[2]} a ", "fondo" to k) }
        r("^cambia(?:le|r|rle|me)? el fondo(?: (.+))?$").find(t)?.let { return Orden.Preguntar("¿De qué color lo pongo? También puede ser transparente o difuminado.", if (it.groupValues[1].isEmpty()) "pon fondo " else "a ${it.groupValues[1].removePrefix("a ").removePrefix("de ")} ponle fondo ").takeIf { _ -> it.groupValues[1].isEmpty() || it.groupValues[1].contains(r("\\b$FOTO\\b")) } }
        r("^a (.+) ponle fondo (?:de |color |de color )?($COLOR)$").find(t)?.let { val k = color(it.groupValues[2]) ?: return null; return de("fondo", it.groupValues[1], "pon fondo ${it.groupValues[2]} a ", "fondo" to k) }

        // Cambiar el formato
        val f = "(?:formato )?(png|jpg|jpeg|webp)"
        fun formato(x: String, k: String) = de("formato", x, "convierte a $k ", "formato" to if (k == "png") "PNG" else if (k == "webp") "WEBP" else "JPG")
        r("^(?:convierte(?:me|la|las)?|convertir|pasa(?:me|la|las|r)?|cambia(?:me|la|las|r)?|guarda(?:me|la|las|r)?|exporta(?:me)?|transforma) (?:(.+?) )?(?:a|en|como|por) $f$").find(t)?.let { return formato(it.groupValues[1].replace(r("^(?:el )?formato(?: de)? ?"), ""), it.groupValues[2]) }
        r("^(?:convierte|convertir|pasa|cambia) (?:a|en) $f (.+)$").find(t)?.let { return formato(it.groupValues[2], it.groupValues[1]) }
        r("^cambia(?:r|le)?(?: de)? (?:el )?formato (?:de |del |a |al )(.*$FOTO.*?)$").find(t)?.takeIf { !it.groupValues[1].contains(r("\\b(?:png|jpe?g|webp)\\b")) }?.let { return Orden.Preguntar("¿A cuál: JPG, PNG o WebP?", "convierte ${it.groupValues[1]} a ") }

        // Bajar el peso
        val tope = r("(?:(?:que|para que) (?:pesen?|quede(?:n)?|no pase(?:n)?|este(?:n)?|ocupen?)|no mayor(?:es)?|menor(?:es)?|en|a|hasta|y que pesen?|con)(?: (?:solo|como|unos|menos|maximo|menos|mas|de|a|en|debajo|abajo|por|un maximo))* (\\d+(?:[.,]\\d+)?|un|medio|una?) ?(kb|k|kilobytes?|kilos|kas|mb|m|megas?|megabytes?)$").find(t)
        val bytes = tope?.let { n -> val v = when (n.groupValues[1]) { "un", "una" -> 1.0; "medio" -> 0.5; else -> n.groupValues[1].replace(',', '.').toDouble() }; (v * if (n.groupValues[2].startsWith("m")) 1_000_000 else 1000).toLong().takeIf { it >= 10_000 } }
        val s = (if (tope != null) t.removeRange(tope.range) else t).trim()
        val x = r("^(?:baja(?:le|les|r|rle|rles|me)?|reduce(?:le|les|me)?|reducir(?:le)?|disminuye(?:le)?|quita(?:le|les)?|aligera(?:le)?) (?:el |de |un poco (?:de |el )?|un poco a )?(?:peso|tamaño|kilos|megas|kb|mb)(?: (.+))?$").find(s)?.groupValues?.get(1)
            ?: r("^(?:comprime(?:me|la|las)?|comprimir|optimiza(?:me)?|aligera(?:me)?|achica(?:me)?|reduce(?:me)?|haz(?:me)? mas (?:ligeras?|livianas?|chicas?|pequeñas?)|deja(?:me)?|quiero|necesito|pon(?:me)?)(?: (.+))?$").find(s)?.groupValues?.get(1)?.takeIf { it.contains(r("\\b$FOTO\\b")) || s.startsWith("comprim") && (it.isEmpty() || tope != null) }?.takeIf { bytes != null || !s.matches(r("^(?:deja|dejame|quiero|necesito|pon|ponme)\\b.*")) }
            ?: r("^(?:haz(?:me)?|deja(?:me)?|pon(?:me)?|quiero)(?: que)? (.*$FOTO.*?) (?:mas (?:ligeras?|livianas?)|menos pesadas?|que pesen? menos|pesen? menos)$").find(s)?.groupValues?.get(1) ?: return null
        return de("peso", x, "bajale el peso a ", "tope" to (bytes?.toString() ?: ""))
    }
    private const val COLOR = "azul marino|azul claro|azul cielo|verde limon|verde claro|blanc[oa]|negr[oa]|roj[oa]|azul|verde|amarill[oa]|naranja|morad[oa]|rosa|gris|beige|difuminad[oa]|borros[oa]|desenfocad[oa]|transparente"

    private fun abrir(t: String): Orden? {
        val ve = "(?:abre(?:me)?|ver|ve a|muestra(?:me)?|enseña(?:me)?|quiero ver|ir a|donde estan)"
        if (t.matches(r("(?:$ve )?(?:las |mis |todas las |todas mis )?(?:transcripciones|grabaciones)(?: guardadas| de bark)?|$ve (?:la |las )?(?:herramientas?|parte|seccion|pantalla) (?:de |para )(?:audio|audios|transcribir|grabar|video|videos|subtitulos|audio video y fotos)"))) return o("abrir")
        if (t.matches(r("(?:$ve )?(?:el |la |las )?(?:editor|herramientas?|seccion|pantalla|parte) (?:de |para )(?:editar )?(?:las |mis )?(?:fotos|imagenes)|(?:edita(?:r|me)?|editar|arregla(?:me)?) (?:una |unas |mis |las )?(?:fotos?|imagen(?:es)?)"))) return o("abrir_fotos")
        return null
    }

    /** Dicho con otras palabras: se pregunta con lo más reciente y, si no era eso, un «no» basta. */
    override fun quiza(t: String): Quiza? {
        if (t.contains(r("\\b(?:no|nunca|borr\\w*|elimin\\w*|manda\\w*|envia\\w*|youtube|netflix|pelicula|serie|pantalla|musica|cancion|pdf|word|documento|que es|como|por que|cuant[oa]s?|recuerdame|anota)\\b"))) return null
        fun hay(p: String) = t.contains(r("\\b(?:$p)"))
        val ultimo = "modo" to "ultimo"
        return when {
            hay("subtit") -> Quiza(o("subtitulos", ultimo, "tipo" to "VIDEO"), "¿Le pongo subtítulos a tu último video?")
            hay("transcri|desgrab") || hay("$AUDIO\\b|$DICHO\\b") && hay("texto\\b|por escrito\\b|escribe|escribir|escrit[oa]\\b") -> Quiza(o("transcribir", ultimo, "tipo" to "AUDIO"), "¿Paso a texto tu último audio?")
            hay("$FOTO\\b") && hay("fondo\\b|recort") -> Quiza(o("fondo", ultimo, "tipo" to "FOTO"), "¿Le quito el fondo a tu última foto?")
            hay("$FOTO\\b") && hay("pesa|peso\\b|liger|livian|comprim|megas?\\b|kb\\b") -> Quiza(o("peso", ultimo, "tipo" to "FOTO"), "¿Le bajo el peso a tu última foto?")
            hay("grab(?:a|e|o)") && hay("$DICHO\\b|$AUDIO\\b|voz\\b") -> Quiza(o("grabar"), "¿Empiezo a grabar el audio?")
            else -> null
        }
    }

    // ------------------------------------------------------------ hacer
    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta = try { hacerlo(taller, o) } catch (e: NoSePuede) { Respuesta(e.message!!) }

    private fun hacerlo(taller: Taller, o: Orden.Propia): Respuesta { val ctx = taller.ctx
        fun medios(hacer: String) = Intent(ctx, MediosActivity::class.java).putExtra("hacer", hacer)
        return when (o.accion) {
            "transcribir", "subtitulos" -> oido(taller, o)
            "grabar" -> if (Tareas.grabando > 0) Respuesta("Ya estoy grabando.") else Respuesta(taller.abrir(medios("grabar"), "la grabadora", "Va, a grabar. Avísale a la gente."))
            "parar_grabacion" -> if (Tareas.grabando == 0L) Respuesta("No estoy grabando nada.") else { ServicioMedios.terminar(ctx); Respuesta("Listo, dejé de grabar. Ahora lo paso a texto.") }
            "fondo", "peso", "formato" -> fotos(taller, o)
            "estado" -> estado()
            "cancelar" -> { val t: Trabajo? = Tareas.actual ?: Tareas.cola.peek(); if (t == null) Respuesta("No estoy haciendo nada de eso.") else { Tareas.cancelar(t); Respuesta("Cancelado.") } }
            "leer", "copiar", "ver_ultima" -> ultima(taller, o.accion)
            "abrir" -> Respuesta(taller.abrir(Intent(ctx, MediosActivity::class.java), "audio, video y fotos", "Aquí están."))
            else -> Respuesta(taller.abrir(Intent(ctx, FotosActivity::class.java).putExtra("elegir", true), "tus fotos", "Elige las fotos."))
        }
    }

    private fun oido(taller: Taller, o: Orden.Propia): Respuesta {
        val ctx = taller.ctx; val sub = o.accion == "subtitulos"; val tipo = if (sub) Archivos.Tipo.VIDEO else runCatching { Archivos.Tipo.valueOf(o["tipo"]) }.getOrDefault(Archivos.Tipo.AUDIO)
        val elegir = Intent(ctx, MediosActivity::class.java).putExtra("hacer", if (tipo == Archivos.Tipo.VIDEO && sub) "video" else "audio"); val buscar = Intent(ctx, MediosActivity::class.java).putExtra("hacer", "buscar").putExtra("tipo", tipo.name).putExtra("cual", o["q"]).putExtra("subtitulos", sub)
        if (o["modo"] == "elegir") return Respuesta(taller.abrir(elegir, "la lista de ${tipo.varios}", if (tipo == Archivos.Tipo.VIDEO) "Elige el video y empiezo." else "Elige el audio y empiezo."))
        if (!Archivos.puede(ctx, tipo)) return Respuesta(taller.abrir(buscar, "tus ${tipo.varios}", "Dame permiso de ver tus ${tipo.varios} y empiezo."))
        val todos = Archivos.recientes(ctx, tipo); val l = if (o["modo"] == "ultimo") todos.take(1) else Archivos.parecidos(todos, o["q"])
        if (l.isEmpty()) return Respuesta(taller.abrir(elegir, "la lista de ${tipo.varios}", if (o["modo"] == "ultimo") "No encontré ${tipo.varios} en tu teléfono. Elígelo tú." else if (tipo == Archivos.Tipo.VIDEO) "No encontré ese video. Elígelo tú." else "No encontré ese audio. Elígelo tú."))
        if (l.size > 1) return Respuesta(taller.abrir(buscar, "los que encontré", "Encontré ${l.size} parecidos. ¿Cuál es? Tócalo en la pantalla."), voz = "Encontré varios parecidos. ¿Cuál es? Tócalo en la pantalla.")
        val h = l[0]; val p = Proyecto.nuevo(ctx, h.titulo, h.uri, tipo == Archivos.Tipo.VIDEO)
        val cuanto = if (h.duracionMs > 0) ", dura ${Subtitulos.minuto(h.duracionMs)}" else ""; val dicho = "Voy con «${h.titulo}», ${Archivos.cuando(h)}$cuanto. Te aviso al terminar."
        val pantalla = if (sub) SubtitulosActivity.de(ctx, p) else TranscripcionActivity.de(ctx, p)
        return try { Tareas.transcribir(ctx, p, sub); taller.abrir(pantalla, "el avance", dicho); Respuesta(dicho, voz = "Voy con ese. Te aviso al terminar.") }
        catch (e: NoSePuede) { Proyecto.olvidar(p); Respuesta(taller.abrir(buscar.putExtra("cual", h.nombre), "el ${tipo.uno}", dicho), voz = "Voy con ese. Te aviso al terminar.") }
    }

    private fun fotos(taller: Taller, o: Orden.Propia): Respuesta {
        val ctx = taller.ctx; val n = o["n"].toIntOrNull() ?: 1; val pantalla = Intent(ctx, FotosActivity::class.java).putExtra("que", when (o.accion) { "fondo" -> "FONDO"; "peso" -> "PESO"; else -> "FORMATO" }).putExtra("fondo", o["fondo"]).putExtra("tope", o["tope"].toLongOrNull() ?: 0L).apply { if (o["formato"].isNotEmpty()) putExtra("formato", o["formato"]) }
        if (o["modo"] == "elegir") return Respuesta(taller.abrir(pantalla.putExtra("elegir", true), "tus fotos", "Elige la foto y empiezo."))
        if (o["modo"] == "nombre") pantalla.putExtra("cual", o["q"]) else pantalla.putExtra("ultimas", n)
        if (!Archivos.puede(ctx, Archivos.Tipo.FOTO)) return Respuesta(taller.abrir(pantalla, "tus fotos", "Dame permiso de ver tus fotos y empiezo."))
        val todas = Archivos.recientes(ctx, Archivos.Tipo.FOTO); val l = if (o["modo"] == "ultimo") todas.take(n) else Archivos.parecidos(todas, o["q"])
        if (l.isEmpty()) return Respuesta(taller.abrir(pantalla.putExtra("elegir", true).apply { removeExtra("cual"); removeExtra("ultimas") }, "tus fotos", "No encontré esa foto. Elígela tú."))
        if (o["modo"] == "nombre" && l.size > 1) return Respuesta(taller.abrir(pantalla, "las que encontré", "Encontré ${l.size} parecidas. ¿Cuál es? Tócala en la pantalla."), voz = "Encontré varias parecidas. ¿Cuál es? Tócala en la pantalla.")
        val pedido = when (o.accion) { "fondo" -> Fotos.Pedido(fondo = o["fondo"]); "peso" -> Fotos.Pedido(bajar = true, topeBytes = o["tope"].toLongOrNull() ?: 0L); else -> Fotos.Pedido(formato = Fotos.Formato.valueOf(o["formato"])) }
        val que = if (l.size == 1) "Voy con ${if (o["modo"] == "ultimo") "tu última foto" else "«${l[0].titulo}»"}, ${Archivos.cuando(l[0])}. Dejo la original como está." else "Voy con tus últimas ${l.size} fotos. Dejo las originales como están."; val voz = if (l.size == 1) "Voy con esa foto. Dejo la original como está." else "Voy con esas fotos. Dejo las originales como están."
        return try { Tareas.poner(ctx, Trabajo.Imagenes(l.map { it.uri }, pedido)); taller.abrir(Intent(ctx, FotosActivity::class.java).putExtra("resultado", true), "tus fotos", que); Respuesta(que, voz = voz) } catch (e: NoSePuede) { Respuesta(taller.abrir(pantalla, "tus fotos", que), voz = voz) }
    }

    private fun estado(): Respuesta {
        if (Tareas.grabando > 0) return Respuesta("Estoy grabando.")
        val t = Tareas.actual ?: Tareas.cola.peek() ?: return Tareas.ultimo?.let { Respuesta(it.falla ?: "Eso ya terminó.") } ?: Respuesta("No estoy haciendo nada de eso.")
        return Respuesta("Va al ${t.avance} por ciento." + (t.falta.ifEmpty { null }?.let { " $it" } ?: ""))
    }

    private fun ultima(taller: Taller, accion: String): Respuesta {
        val ctx = taller.ctx; val p = Proyecto.todos(ctx).firstOrNull { it.palabras.isNotEmpty() } ?: return Respuesta("Todavía no he pasado ningún audio a texto.")
        if (taller.ajustes.privadoBloqueado && ctx.sistema<KeyguardManager>().isKeyguardLocked) return Respuesta("Eso es privado. Desbloquea el teléfono y te lo digo.")
        return when (accion) {
            "leer" -> { val x = p.texto; Respuesta(if (x.length <= 700) x else x.take(650).substringBeforeLast(' ') + "… El resto está en la pantalla de transcripciones.") }
            "copiar" -> { ctx.sistema<ClipboardManager>().setPrimaryClip(ClipData.newPlainText("Bark", p.texto)); Respuesta("Copié la transcripción de «${p.titulo}».", voz = "Copié la transcripción.") }
            else -> Respuesta(taller.abrir(TranscripcionActivity.de(ctx, p), "la transcripción", "Aquí está."))
        }
    }

    // ------------------------------------------------------------ lo que sabe decir y enseñar
    override val ejemplos = listOf("transcribe el último audio", "transcribe un audio", "transcribe el audio NOMBRE", "graba la clase", "ponle subtítulos al último video", "ponle subtítulos al video NOMBRE", "quítale el fondo a la última foto", "ponle fondo blanco a la última foto", "bájale el peso a las últimas 10 fotos", "comprime la última foto a menos de 500 kb", "convierte la última foto a png", "cómo va la transcripción", "lee la última transcripción", "copia la última transcripción", "cancela la transcripción", "abre mis transcripciones")

    override val frases = listOf("Ya estoy grabando.", "Va, a grabar. Avísale a la gente.", "No estoy grabando nada.", "Listo, dejé de grabar. Ahora lo paso a texto.", "No estoy haciendo nada de eso.", "Cancelado.", "Aquí están.", "Aquí está.", "Elige las fotos.", "Elige la foto y empiezo.", "Elige el video y empiezo.", "Elige el audio y empiezo.",
        "Dame permiso de ver tus audios y empiezo.", "Dame permiso de ver tus videos y empiezo.", "Dame permiso de ver tus fotos y empiezo.", "No encontré ese audio. Elígelo tú.", "No encontré ese video. Elígelo tú.", "No encontré esa foto. Elígela tú.", "Encontré varios parecidos. ¿Cuál es? Tócalo en la pantalla.", "Encontré varias parecidas. ¿Cuál es? Tócala en la pantalla.",
        "Voy con ese. Te aviso al terminar.", "Voy con esa foto. Dejo la original como está.", "Voy con esas fotos. Dejo las originales como están.", "Estoy grabando.", "Eso ya terminó.", "Va al", "Faltan unos", "Falta un minuto.", "Falta menos de un minuto.", "Todavía no he pasado ningún audio a texto.", "Copié la transcripción.",
        "¿Le pongo subtítulos a tu último video?", "¿Paso a texto tu último audio?", "¿Le quito el fondo a tu última foto?", "¿Le bajo el peso a tu última foto?", "¿Empiezo a grabar el audio?",
        "¿Cuál audio: el último, o lo eliges tú?", "¿A cuál video: al último, o lo eliges tú?", "¿Cuál foto: la última, o la eliges tú?", "¿Grabo solo el audio, o abro la cámara para video?", "¿De qué color lo pongo? También puede ser transparente o difuminado.", "¿A cuál: JPG, PNG o WebP?",
        "Ya terminé de pasar el audio a texto.", "No oí a nadie hablando en ese audio.", "Ya están los subtítulos. Revísalos antes de ponerlos.", "Tu video con subtítulos ya está listo.", "Listo, le quité el fondo.", "Listo, les quité el fondo a", "fotos.", "Listo, pesaba", "y ahora", "Listo, la pasé a JPG.", "Listo, la pasé a PNG.", "Listo, la pasé a WebP.",
        "Guardé la copia en la carpeta Bark.", "Guardé las copias en la carpeta Bark.", "Esa foto ya está ligera. No hice otra copia.", "Esas fotos ya están ligeras. No hice copias.", "No encontré a nadie ni nada al frente en esa foto.", "Android no me deja empezar desde atrás. Abre Bark y pídemelo otra vez.")

    override val guias = listOf(
        Guia("Pasar audio a texto", listOf("transcribir", "transcripcion", "transcripciones", "audio a texto", "transcribir audios", "pasar audios a texto", "notas de voz"), listOf("Di «transcribe el último audio», o el nombre del archivo.", "Para una nota de voz de WhatsApp: mantenla oprimida, toca compartir y elige Bark.", "Puedes salir de Bark: yo sigo y te aviso al terminar.", "Toca un párrafo para corregirlo, o su minuto para oírlo.", "Con «Guardar» queda un archivo de texto en Documentos, en la carpeta Bark."), listOf("transcribe el último audio", "transcribe un audio", "transcribe el audio clase de cálculo", "cómo va la transcripción", "lee la última transcripción"), "transcribe un audio"),
        Guia("Grabar una clase o una junta", listOf("grabar", "grabadora", "grabar una clase", "grabar clases", "grabar una junta", "grabaciones"), listOf("Di «graba la clase» y acepta el aviso.", "Pide permiso a las personas antes de grabarlas.", "Mientras grabo no escucho mi nombre: para terminar, toca «Terminar» en la notificación.", "Al terminar lo paso a texto solo."), listOf("graba la clase", "graba un audio", "termina la grabación", "abre mis grabaciones"), "graba un audio"),
        Guia("Subtítulos para tus videos", listOf("subtitulos", "subtitular", "poner subtitulos", "subtitular videos", "subtitulos a un video"), listOf("Di «ponle subtítulos al último video», o elige uno.", "Cuando termine de oírlo, toca cada subtítulo para corregir el texto o el tiempo.", "En «Cómo se ven» eliges el estilo, el tamaño y la altura.", "«Hacer el video» deja una copia con los subtítulos puestos; «Guardar SRT» es para YouTube."), listOf("ponle subtítulos al último video", "subtitula un video", "cómo van los subtítulos"), "subtitula un video"),
        Guia("Quitar el fondo y aligerar fotos", listOf("fotos", "quitar el fondo", "fondo de una foto", "quitar fondos", "bajar el peso", "comprimir fotos", "cambiar el formato", "convertir fotos", "editar fotos"), listOf("Di qué le hago y a cuál foto: la última, las últimas 5, o una por su nombre.", "Si el fondo no quedó bien, repasa con el dedo: «Borrar» quita y «Recuperar» regresa.", "Para el peso puedes decir un límite, como «menos de 500 KB».", "Siempre guardo una copia en la carpeta Bark de tu galería. La original no se toca."), listOf("quítale el fondo a la última foto", "ponle fondo blanco a la última foto", "bájale el peso a las últimas 5 fotos", "comprime la última foto a menos de 500 kb", "convierte la última foto a png"), "quítale el fondo a una foto"),
    )
}
