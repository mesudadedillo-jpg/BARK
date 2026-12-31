package mx.digipyme.bark.limpieza

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Recorre el almacenamiento carpeta por carpeta, también lo que Android no pone en su índice: archivos ocultos, cachés, registros y carpetas vacías.
 * Solo mira y clasifica; no borra nada. Sin Android de por medio, para poder probarlo en la PC.
 */
object Rastreo {
    /** [marcado]: casi nadie lo extraña y ya sale elegido. Lo demás se enseña, pero lo elige la persona. */
    enum class Clase(val titulo: String, val marcado: Boolean) {
        TEMPORALES("Temporales y descargas a medias", true), CACHE("Miniaturas y caché", true), REGISTROS("Registros de errores", true), VACIOS("Archivos y carpetas vacías", true),
        INSTALADORES("Instaladores · la app instalada no se toca", false), RESTOS("De apps que ya no veo instaladas", false), ESTADOS("Estados que viste en WhatsApp", false), CAPTURAS("Capturas de hace más de dos meses", false),
    }

    class Suelto(val ruta: String, val tamano: Long, val fecha: Long, val carpeta: Boolean = false)
    class Reporte(val basura: Map<Clase, List<Suelto>>, val archivos: List<Suelto>) { val bytes get() = basura.values.sumOf { l -> l.sumOf { it.tamano } } }

    private const val DIA = 86_400_000L
    private val PARTES = setOf("tmp", "temp", "crdownload", "part", "partial", "opdownload", "download"); private val PAQUETES = setOf("apk", "apks", "xapk", "apkm"); private val REGISTRO = setOf("log", "dmp", "hprof", "stacktrace")
    private val DE_CACHE = setOf(".cache", "cache", "caches", ".caches", ".thumbnails", ".thumbs", ".thumbcache"); private val DE_ERRORES = setOf("debug_log", "crash", "crashes", "crashlog", "crash_log")
    private val IMAGEN = setOf("png", "jpg", "jpeg", "webp", "mp4"); private val CAPTURA = Regex("screenshots?|capturas?|screen_?record", RegexOption.IGNORE_CASE)
    /** Partes del sistema que no siempre se dejan ver: nunca se toman por desinstaladas. */
    private val DEL_SISTEMA = Regex("(?:com\\.(?:google|android|miui|xiaomi|qualcomm|samsung|motorola)|android)(?:\\..*)?")

    /** [rel]: la ruta desde la raíz del almacenamiento, con su diagonal al principio. null = no es basura. */
    fun clase(rel: String, tamano: Long, edad: Long, instalada: (String) -> Boolean): Clase? {
        val p = rel.lowercase().split('/').drop(1); val nombre = p.last(); val dirs = p.dropLast(1); val ext = nombre.substringAfterLast('.', "")
        if (nombre.startsWith(".trashed-") || nombre.startsWith(".pending-") || nombre == ".nomedia") return null // eso ya es la papelera de Android, o una señal
        if (dirs.size >= 3 && dirs[0] == "android" && dirs[1] == "media") { val app = rel.split('/')[3]; if ('.' in app && !DEL_SISTEMA.matches(app) && !instalada(app)) return Clase.RESTOS }
        if (ext in PAQUETES) return Clase.INSTALADORES
        if (edad < DIA) return null // lo de hoy puede estar en uso
        return when {
            ".statuses" in dirs -> Clase.ESTADOS
            ext in PARTES || nombre.startsWith("~$") || nombre == "thumbs.db" || nombre == ".ds_store" || dirs.any { it == ".tmp" || it == ".temp" } -> Clase.TEMPORALES
            dirs.any { it in DE_CACHE } || nombre.startsWith(".thumbdata") -> Clase.CACHE
            ext in REGISTRO || dirs.any { it in DE_ERRORES } -> Clase.REGISTROS
            tamano == 0L && !nombre.startsWith(".") -> Clase.VACIOS
            ext in IMAGEN && edad > 60 * DIA && dirs.any { CAPTURA.containsMatchIn(it) } -> Clase.CAPTURAS
            else -> null
        }
    }

    /** Android no deja ver los datos internos de otras apps, ni con todos los permisos: esas dos carpetas se saltan. */
    private fun cerrada(rel: String) = rel.equals("/Android/data", true) || rel.equals("/Android/obb", true)

    fun recorrer(raices: List<File>, instalada: (String) -> Boolean, ahora: Long = System.currentTimeMillis(), avance: (Int, Long) -> Unit = { _, _ -> }, seguir: () -> Boolean = { true }): Reporte {
        val n = AtomicInteger(); val b = AtomicLong(); val basura = HashMap<Clase, ArrayList<Suelto>>(); val todos = ArrayList<Suelto>(); val apps = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        val esta = { p: String -> apps.getOrPut(p) { instalada(p) } }
        // Las carpetas de primer nivel se reparten entre varios hilos: casi todo el tiempo se va en esperar al almacenamiento.
        val grupo = Executors.newFixedThreadPool(4)
        for (raiz in raices) {
            val base = raiz.path.length
            fun ver(f: File) = grupo.execute {
                val mia = HashMap<Clase, ArrayList<Suelto>>(); val aqui = ArrayList<Suelto>(); val hijos = ArrayDeque<IntArray>()
                fun anota(c: Clase, s: Suelto) { mia.getOrPut(c) { ArrayList() } += s; b.addAndGet(s.tamano) }
                runCatching { Files.walkFileTree(f.toPath(), object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(d: Path, a: BasicFileAttributes): FileVisitResult {
                        if (!seguir()) return FileVisitResult.TERMINATE
                        hijos.lastOrNull()?.let { it[0]++ }; if (cerrada(d.toString().substring(base))) return FileVisitResult.SKIP_SUBTREE
                        hijos.addLast(intArrayOf(0)); return FileVisitResult.CONTINUE
                    }
                    override fun visitFile(x: Path, a: BasicFileAttributes): FileVisitResult {
                        hijos.lastOrNull()?.let { it[0]++ }; if (!a.isRegularFile) return FileVisitResult.CONTINUE
                        val s = Suelto(x.toString(), a.size(), a.lastModifiedTime().toMillis()); aqui += s; clase(s.ruta.substring(base), s.tamano, ahora - s.fecha, esta)?.let { anota(it, s) }
                        val k = n.incrementAndGet(); if (k % 250 == 0) avance(k, b.get()); return if (seguir()) FileVisitResult.CONTINUE else FileVisitResult.TERMINATE
                    }
                    override fun visitFileFailed(x: Path, e: IOException): FileVisitResult { hijos.lastOrNull()?.let { it[0]++ }; return FileVisitResult.CONTINUE }
                    override fun postVisitDirectory(d: Path, e: IOException?): FileVisitResult {
                        val k = hijos.removeLastOrNull() ?: return FileVisitResult.CONTINUE; val rel = d.toString().substring(base); val fecha = d.toFile().lastModified()
                        // Las de primer nivel (DCIM, Music…) y las de Android se quedan aunque estén vacías.
                        if (e == null && k[0] == 0 && rel.count { it == '/' } > 1 && !rel.startsWith("/Android/", true) && ahora - fecha > DIA) anota(Clase.VACIOS, Suelto(d.toString(), 0, fecha, true))
                        return FileVisitResult.CONTINUE
                    }
                }) }
                synchronized(todos) { todos += aqui; for ((c, l) in mia) basura.getOrPut(c) { ArrayList() } += l }
            }
            raiz.listFiles()?.forEach { ver(it) }
        }
        grupo.shutdown(); while (!grupo.awaitTermination(200, TimeUnit.MILLISECONDS)) if (!seguir()) grupo.shutdownNow()
        avance(n.get(), b.get())
        return Reporte(Clase.entries.filter { it in basura }.associateWith { c -> basura[c]!!.sortedByDescending { it.tamano } }, todos)
    }
}
