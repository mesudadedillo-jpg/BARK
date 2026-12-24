package mx.digipyme.bark.medios

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import mx.digipyme.bark.texto.Numeros
import mx.digipyme.bark.texto.Texto
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Encontrar lo que pides (lo último, por nombre o por su ruta) y guardar el resultado como copia. El original nunca se abre para escribir. */
object Archivos {
    enum class Tipo(val permiso: String, val uno: String, val varios: String) {
        AUDIO("android.permission.READ_MEDIA_AUDIO", "audio", "audios"), VIDEO("android.permission.READ_MEDIA_VIDEO", "video", "videos"), FOTO("android.permission.READ_MEDIA_IMAGES", "foto", "fotos");
        val tabla: Uri get() = when (this) { AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI; VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI; FOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI }
    }

    data class Hallado(val uri: Uri, val nombre: String, val carpeta: String, val fecha: Long, val peso: Long, val duracionMs: Long, val tipo: Tipo) {
        val titulo get() = nombre.substringBeforeLast('.')
        /** Para comparar con lo que se dijo o se escribió: «Descargas/clase_2.m4a» → «descargas clase 2 m4a». */
        val plano: String by lazy { limpio("$carpeta/$nombre") }
        val soloNombre: String by lazy { limpio(titulo) }
    }

    fun permisos(t: Tipo): Array<String> = when { Build.VERSION.SDK_INT < 33 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        else -> arrayOf(t.permiso) }
    fun puede(ctx: Context, t: Tipo) = ctx.checkSelfPermission(if (Build.VERSION.SDK_INT >= 33) t.permiso else Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun limpio(t: String) = Texto.plano(Numeros.aCifras(Texto.plano(t.replace(Regex("[/_\\-.,:()+]+"), " ")))).replace(Regex("\\bcapitulo\\b"), "cap").trim()

    /** Del más nuevo al más viejo. Lo que hizo Bark no cuenta como «lo último»: si no, la segunda orden caería sobre la copia. */
    fun recientes(ctx: Context, t: Tipo, cuantos: Int = 400, deBark: Boolean = false): List<Hallado> {
        val conCarpeta = Build.VERSION.SDK_INT >= 29
        @Suppress("DEPRECATION") val lugar = if (conCarpeta) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
        val col = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, lugar, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.SIZE) + if (t == Tipo.FOTO) emptyArray() else arrayOf(MediaStore.Audio.AudioColumns.DURATION)
        val r = ArrayList<Hallado>()
        ctx.contentResolver.query(t.tabla, col, "${MediaStore.MediaColumns.SIZE} > 0", null, "${MediaStore.MediaColumns.DATE_ADDED} DESC, ${MediaStore.MediaColumns._ID} DESC")?.use { c ->
            while (c.moveToNext() && r.size < cuantos) {
                val nombre = c.getString(1) ?: continue; val ruta = c.getString(2).orEmpty()
                val carpeta = if (conCarpeta) ruta.trim('/') else ruta.substringBeforeLast('/', "").substringAfter("/emulated/0/").trim('/')
                if (!deBark && carpeta.endsWith("/$CARPETA")) continue
                r += Hallado(ContentUris.withAppendedId(t.tabla, c.getLong(0)), nombre, carpeta, c.getLong(3) * 1000, c.getLong(4), if (t == Tipo.FOTO) 0 else c.getLong(5), t)
            }
        }
        return r
    }

    /**
     * Los que se parecen a lo que dijiste, el mejor primero. Acepta el nombre, parte de él, la carpeta o la ruta completa.
     * Si hay uno claro, viene solo; si varios quedan parejos, vienen todos y Bark pregunta.
     */
    fun parecidos(l: List<Hallado>, dicho: String): List<Hallado> {
        val q = limpio(dicho).replace(Regex("^(?:storage emulated 0|sdcard|almacenamiento interno|memoria interna) ?"), "").let { x -> CARPETAS.entries.fold(x) { a, (k, v) -> a.replace(Regex("\\b$k\\b"), v) } }.replace(Regex("\\bpunto (?=\\w{2,4}$)"), "").trim()
        if (q.isEmpty()) return emptyList()
        val palabras = q.split(' ').filter { it.length > 1 && it !in VACIAS || it.toIntOrNull() != null }
        val p = l.mapNotNull { h ->
            val v = when {
                h.plano == q || h.soloNombre == q || h.plano.endsWith(" $q") -> 1.0
                h.soloNombre.startsWith("$q ") -> 0.93
                palabras.isNotEmpty() && palabras.all { " ${h.plano} ".contains(" $it ") } -> 0.9
                palabras.isNotEmpty() && palabras.all { h.plano.contains(it) } -> 0.8
                else -> Texto.parecido(h.soloNombre, q).let { if (it >= 0.75) it * 0.9 else 0.0 }
            }
            if (v > 0) h to v else null
        }.sortedByDescending { it.second }
        val tope = p.firstOrNull()?.second ?: return emptyList()
        return p.filter { it.second >= tope - 0.001 }.map { it.first }.take(8)
    }

    /** «de hoy a las 3:40 de la tarde», para que sepas cuál tomó. */
    fun cuando(h: Hallado, hoy: LocalDate = LocalDate.now()): String {
        val z = Instant.ofEpochMilli(h.fecha).atZone(ZoneId.systemDefault()); val es = Locale("es", "MX")
        return when (val d = z.toLocalDate()) { hoy -> "de hoy a ${Numeros.hora(z.hour, z.minute)}"; hoy.minusDays(1) -> "de ayer"; else -> "del ${d.dayOfMonth} de ${d.month.getDisplayName(TextStyle.FULL, es)}" + if (d.year != hoy.year) " de ${d.year}" else "" }
    }

    /** Lo que se compartió con Bark o se eligió: nombre y peso, sin necesitar permiso. */
    fun nombre(ctx: Context, u: Uri): Pair<String, Long> {
        if (u.scheme == "file") return File(u.path!!).let { it.name to it.length() }
        return runCatching { ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) (c.getString(0) ?: "") to (if (c.isNull(1)) 0L else c.getLong(1)) else null } }.getOrNull()?.takeIf { it.first.isNotBlank() } ?: ((u.lastPathSegment ?: "archivo").substringAfterLast('/') to 0L)
    }
    fun mime(ctx: Context, u: Uri): String = (if (u.scheme == "file") null else runCatching { ctx.contentResolver.getType(u) }.getOrNull()) ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(nombre(ctx, u).first.substringAfterLast('.', "").lowercase()) ?: ""
    fun abrir(ctx: Context, u: Uri): InputStream = (if (u.scheme == "file") File(u.path!!).inputStream() else ctx.contentResolver.openInputStream(u)) ?: throw NoSePuede("No pude abrir ese archivo.")
    /** Los permisos de lo elegido duran solo mientras la pantalla está abierta, salvo que se pida conservarlos. */
    fun conservar(ctx: Context, u: Uri) { runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }

    const val CARPETA = "Bark"
    class Guardado(val uri: Uri, val nombre: String, val donde: String, val peso: Long)

    /** Guarda algo nuevo en una carpeta «Bark» que se ve en la galería o en Archivos. Nunca pisa nada: si el nombre existe, Android agrega un número. */
    fun guardar(ctx: Context, nombre: String, mime: String, escribir: (OutputStream) -> Unit): Guardado {
        val clase = mime.substringBefore('/'); val padre = when (clase) { "image" -> Environment.DIRECTORY_PICTURES; "video" -> Environment.DIRECTORY_MOVIES; "audio" -> Environment.DIRECTORY_MUSIC; else -> Environment.DIRECTORY_DOCUMENTS }
        if (Build.VERSION.SDK_INT < 29) {
            @Suppress("DEPRECATION") val publica = Environment.getExternalStoragePublicDirectory(padre)
            val d = File(if (ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) publica else ctx.getExternalFilesDir(null), CARPETA).apply { mkdirs() }
            var f = File(d, nombre); var n = 1; while (f.exists()) f = File(d, "${nombre.substringBeforeLast('.')} (${n++}).${nombre.substringAfterLast('.')}")
            f.outputStream().use(escribir); android.media.MediaScannerConnection.scanFile(ctx, arrayOf(f.path), arrayOf(mime), null)
            return Guardado(Uri.fromFile(f), f.name, "$padre/$CARPETA", f.length())
        }
        val r = ctx.contentResolver
        val tabla = when (clase) { "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI; "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI; "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI; else -> MediaStore.Files.getContentUri("external") }
        val u = r.insert(tabla, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, nombre); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, "$padre/$CARPETA"); put(MediaStore.MediaColumns.IS_PENDING, 1) }) ?: throw NoSePuede("Android no me dejó guardar el archivo.")
        try {
            (r.openOutputStream(u) ?: throw NoSePuede("Android no me dejó guardar el archivo.")).use(escribir)
            r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { r.delete(u, null, null); throw if (e is java.io.IOException && ctx.filesDir.usableSpace < 20_000_000) NoSePuede("Se llenó el almacenamiento. Libera espacio e intenta otra vez.") else e }
        val (n, peso) = nombre(ctx, u); return Guardado(u, n, "$padre/$CARPETA", peso)
    }

    fun compartir(uris: List<Uri>, mime: String): Intent = (if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)))
        .setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uris[0]).also { c -> uris.drop(1).forEach { c.addItem(android.content.ClipData.Item(it)) } } }.let { Intent.createChooser(it, null) }

    fun peso(b: Long): String = when { b >= 1_000_000_000 -> "%.1f GB".format(Locale.ROOT, b / 1e9); b >= 10_000_000 -> "${b / 1_000_000} MB"; b >= 1_000_000 -> "%.1f MB".format(Locale.ROOT, b / 1e6); else -> "${maxOf(1, b / 1000)} KB" }

    private val CARPETAS = mapOf("descargas" to "download", "descarga" to "download", "downloads" to "download", "camara" to "camera", "documentos" to "documents", "musica" to "music", "peliculas" to "movies", "grabaciones" to "recordings", "capturas" to "screenshots")
    private val VACIAS = setOf("de", "del", "la", "el", "los", "las", "en", "que", "se", "llama", "carpeta", "archivo", "mi", "esta", "ruta")
}
