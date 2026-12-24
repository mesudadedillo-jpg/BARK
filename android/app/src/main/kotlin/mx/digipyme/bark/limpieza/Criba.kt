package mx.digipyme.bark.limpieza

import java.io.InputStream
import java.security.MessageDigest

/** Decide qué va en cada lista. Sin Android de por medio, para poder probarlo en la PC. */
object Criba {
    enum class Lista(val id: String, val titulo: String, val nota: String) {
        PESADOS("pesados", "Archivos pesados", "Los que más ocupan, de mayor a menor."),
        REPETIDOS("repetidos", "Archivos repetidos", "Copias idénticas, comparadas por su contenido. Marqué las copias y dejé una de cada una."),
        FOTOS("fotos", "Fotos", ""), VIDEOS("videos", "Videos", ""), AUDIOS("audios", "Audios", ""), DOCUMENTOS("documentos", "Documentos", ""),
        CAPTURAS("capturas", "Capturas de pantalla", "Las más viejas primero."),
        WHATSAPP("whatsapp", "Lo que llegó por WhatsApp", "Si lo borras aquí, también deja de verse en el chat."),
        DESCARGAS("descargas", "Descargas", ""),
        SOBRAS("sobras", "Instaladores y descargas a medias", "Los instaladores ya usados se pueden borrar: la app instalada no se toca."),
        FACILES("faciles", "Lo más fácil de borrar", "Capturas de hace más de dos meses, instaladores y descargas a medias. Revisa antes de borrar."),
        PAPELERA("papelera", "Papelera", "Android borra solo lo que lleva 30 días aquí. Hasta entonces sigue ocupando espacio."),
    }

    fun lista(cual: Lista, l: List<Cosa>): List<Cosa> = when (cual) {
        Lista.PESADOS -> l.filter { it.tamano >= 20_000_000 }.sortedByDescending { it.tamano }.take(300)
        Lista.FOTOS -> l.filter { it.tipo == Tipo.FOTO }.sortedByDescending { it.fecha }
        Lista.VIDEOS -> l.filter { it.tipo == Tipo.VIDEO }.sortedByDescending { it.tamano }
        Lista.AUDIOS -> l.filter { it.tipo == Tipo.AUDIO }.sortedByDescending { it.tamano }
        Lista.DOCUMENTOS -> l.filter { it.tipo == Tipo.DOCUMENTO }.sortedByDescending { it.fecha }
        Lista.CAPTURAS -> l.filter { (it.tipo == Tipo.FOTO || it.tipo == Tipo.VIDEO) && CAPTURA.containsMatchIn(it.ruta) }.sortedBy { it.fecha }
        Lista.WHATSAPP -> l.filter { "whatsapp" in it.ruta.lowercase() }.sortedByDescending { it.tamano }
        Lista.DESCARGAS -> l.filter { Regex("/downloads?/", RegexOption.IGNORE_CASE).containsMatchIn(it.ruta) }.sortedByDescending { it.tamano }
        Lista.SOBRAS -> l.filter { it.ruta.substringAfterLast('.', "").lowercase() in SOBRAS || it.mime == "application/vnd.android.package-archive" }.sortedByDescending { it.tamano }
        Lista.FACILES -> faciles(l, System.currentTimeMillis()).sortedByDescending { it.tamano }
        else -> l.sortedByDescending { it.tamano }
    }

    /** Lo que casi nadie extraña: capturas de hace más de dos meses, instaladores y descargas a medias. Solo se sugiere; se elige y se confirma igual. */
    fun faciles(l: List<Cosa>, ahora: Long): List<Cosa> = (lista(Lista.SOBRAS, l) + lista(Lista.CAPTURAS, l).filter { ahora - it.fecha > 60 * 86_400_000L }).distinctBy { it.id }

    /**
     * Grupos de archivos con exactamente el mismo contenido, los que más espacio devuelven primero. El primero de cada grupo es el que conviene conservar.
     * Va de lo barato a lo caro: mismo tamaño, mismo principio, y solo entonces el archivo completo.
     */
    fun repetidos(l: List<Cosa>, abrir: (Cosa) -> InputStream?, avance: (Int) -> Unit = {}, seguir: () -> Boolean = { true }): List<List<Cosa>> {
        fun grupos(g: List<List<Cosa>>, clave: (Cosa) -> String?, desde: Int, hasta: Int): List<List<Cosa>> {
            val total = g.sumOf { it.size }.coerceAtLeast(1); var n = 0
            return g.flatMap { x -> x.groupBy { c -> if (!seguir()) null else clave(c).also { avance(desde + (hasta - desde) * ++n / total) } }.filterKeys { it != null }.values.filter { it.size > 1 } }
        }
        val mismoTamano = l.filter { it.tamano >= 4096 }.distinctBy { it.ruta }.groupBy { it.tamano }.values.filter { it.size > 1 }
        val mismoInicio = grupos(mismoTamano, { huella(it, abrir, 64 * 1024) }, 0, 30)
        val iguales = grupos(mismoInicio, { if (it.tamano <= 64 * 1024) "corto" else huella(it, abrir, Long.MAX_VALUE, seguir) }, 30, 100)
        return iguales.map { it.sortedWith(CONSERVAR) }.sortedByDescending { it[0].tamano * (it.size - 1) }
    }

    /** null si no se pudo leer: lo que no se comprobó nunca cuenta como repetido. */
    private fun huella(c: Cosa, abrir: (Cosa) -> InputStream?, tope: Long, seguir: () -> Boolean = { true }): String? = runCatching {
        abrir(c)!!.use { e ->
            val m = MessageDigest.getInstance("SHA-256"); val b = ByteArray(64 * 1024); var n = 0L
            while (n < tope) { if (!seguir()) return null; val k = e.read(b, 0, minOf(b.size.toLong(), tope - n).toInt()); if (k < 0) break; m.update(b, 0, k); n += k }
            if (n != minOf(c.tamano, tope)) return null // cambió mientras se leía, o vino incompleto
            m.digest().joinToString("") { "%02x".format(it) }
        }
    }.getOrNull()

    private val CAPTURA = Regex("screenshots?|captura|screen_?record|grabaci[oó]n(?:es)? de pantalla", RegexOption.IGNORE_CASE)
    private val SOBRAS = setOf("apk", "apks", "xapk", "apkm", "crdownload", "part", "partial", "tmp", "download")
    private val COPIA = Regex("\\(\\d+\\)|\\bcopi?a\\b|\\bcopy\\b|-\\d$", RegexOption.IGNORE_CASE)
    /** Se conserva el que no parece copia, el de la cámara antes que el de un chat, y si no el más antiguo. */
    private val CONSERVAR = compareBy<Cosa>({ COPIA.containsMatchIn(it.nombre.substringBeforeLast('.')) }, { when { "/DCIM/" in it.ruta -> 0; "whatsapp" in it.ruta.lowercase() -> 2; Regex("/downloads?/", RegexOption.IGNORE_CASE).containsMatchIn(it.ruta) -> 2; else -> 1 } }, { it.fecha }, { it.ruta })
}
