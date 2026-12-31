package mx.digipyme.bark.documentos

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import mx.digipyme.bark.texto.Numeros
import mx.digipyme.bark.texto.Texto
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** Leer y guardar documentos con cuidado: el original se respalda antes de cambiarlo y todo lo escrito se vuelve a leer para comprobarlo. */
class Archivero(private val ctx: Context) {
    class Falla(mensaje: String, val tipo: String = "archivo") : Exception(mensaje)
    class Info(val nombre: String, val ext: String, val tam: Long, val escribible: Boolean)

    private val r get() = ctx.contentResolver
    private val datos = ctx.getSharedPreferences("documentos", Context.MODE_PRIVATE)
    private val trabajo = File(ctx.cacheDir, "documentos").apply { mkdirs() }
    private val borradores = File(ctx.filesDir, "borradores").apply { mkdirs() }
    private val respaldos = File(ctx.filesDir, "respaldos").apply { mkdirs() }

    init { val ayer = System.currentTimeMillis() - 86_400_000; trabajo.listFiles()?.forEach { if (it.lastModified() < ayer) it.delete() } }

    fun de(id: String): File { if (!id.matches(Regex("[a-z0-9]{1,24}"))) throw Falla("No encontré ese archivo."); return File(trabajo, id) }
    fun nuevo(): Pair<String, File> { val id = "d" + java.lang.Long.toString(System.nanoTime(), 36) + (cuenta++); mios += id; return id to File(trabajo, id) }
    private val mios = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Los archivos de trabajo pesados se tiran en cuanto dejan de usarse. */
    fun tirar(ids: Collection<String>) = ids.forEach { runCatching { de(it).delete() }; mios -= it }
    fun tirarTodo() = tirar(mios.toList())
    /** ¿Caben [n] bytes más, dejando algo libre para que el teléfono siga trabajando bien? */
    fun cabe(n: Long) = trabajo.usableSpace > n + HOLGURA

    // ------------------------------------------------------------ archivos pesados: se leen y se arman por partes
    /** [n] bytes desde [i]; sin [n], hasta el final. */
    fun rango(id: String, i: Long, n: Long): InputStream { val e = java.io.FileInputStream(de(id)); try { e.channel.position(i) } catch (x: Exception) { e.close(); throw x }; return if (n < 0) e else Tramo(e, n) }
    /** Dónde empiezan los datos de una parte de un ZIP: [pos] es su encabezado. */
    private fun datos(r: java.io.RandomAccessFile, pos: Long): Long { r.seek(pos); val b = ByteArray(30); r.readFully(b); val s = { k: Int -> (b[k].toInt() and 255) or ((b[k + 1].toInt() and 255) shl 8) }; if (s(0) != 0x4b50 || s(2) != 0x0403) throw IOException("sin encabezado"); return pos + 30 + s(26) + s(28) }
    /** Una parte de un ZIP, ya descomprimida. */
    fun parteZip(id: String, pos: Long, c: Long, m: Int): InputStream { val ini = java.io.RandomAccessFile(de(id), "r").use { datos(it, pos) }; val e = rango(id, ini, c); return if (m == 8) java.util.zip.InflaterInputStream(e, java.util.zip.Inflater(true), 1 shl 16) else e }
    fun largoZip(id: String, pos: Long): Long = java.io.RandomAccessFile(de(id), "r").use { datos(it, pos) }
    /** Agrega a [s] un tramo de otro archivo, sin pasarlo por la memoria. */
    fun copiarTramo(s: java.io.FileOutputStream, id: String, pos: Long, mas: Long, n: Long, zip: Boolean) { val ini = (if (zip) largoZip(id, pos) else pos) + mas; java.io.FileInputStream(de(id)).use { e -> val c = e.channel; var i = 0L; while (i < n) { val k = c.transferTo(ini + i, n - i, s.channel); if (k <= 0) throw IOException("se acabó antes"); i += k } } }
    private class Tramo(private val e: InputStream, private var n: Long) : InputStream() {
        override fun read(): Int { if (n <= 0) return -1; val b = e.read(); if (b >= 0) n--; return b }
        override fun read(b: ByteArray, o: Int, l: Int): Int { if (n <= 0) return -1; val k = e.read(b, o, minOf(l.toLong(), n).toInt()); if (k > 0) n -= k; return k }
        override fun available() = minOf(n, Int.MAX_VALUE.toLong()).toInt(); override fun close() = e.close()
    }

    fun info(u: Uri): Info {
        var nombre: String? = null; var tam = -1L; var marcas = 0
        if (u.scheme == "file") { val f = File(u.path!!); return Info(f.name, f.extension.lowercase(), f.length(), f.canWrite()) }
        runCatching { r.query(u, null, null, null, null)?.use { c -> if (c.moveToFirst()) {
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).let { if (it >= 0) nombre = c.getString(it) }; c.getColumnIndex(OpenableColumns.SIZE).let { if (it >= 0 && !c.isNull(it)) tam = c.getLong(it) }; c.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS).let { if (it >= 0) marcas = c.getInt(it) }
        } } }
        val mime = runCatching { r.getType(u) }.getOrNull(); var n = nombre ?: u.lastPathSegment?.substringAfterLast('/') ?: "Documento"; var ext = n.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..5 && it.all { c -> c.isLetterOrDigit() } } ?: ""
        if (ext !in CONOCIDAS) { val e = MIMES[mime] ?: mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }; if (e != null && (e in CONOCIDAS || ext.isEmpty())) { ext = e; n = "$n.$e" } }
        val permiso = ctx.checkCallingOrSelfUriPermission(u, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
        return Info(n, ext, tam, permiso && (!DocumentsContract.isDocumentUri(ctx, u) || marcas and DocumentsContract.Document.FLAG_SUPPORTS_WRITE != 0))
    }

    /** Copia el archivo a un lugar propio para leerlo sin tocar el original. */
    fun traer(u: Uri, avance: ((String, Long, Long) -> Unit)? = null): JSONObject {
        val i = info(u); if (i.tam > 0 && !cabe(i.tam)) throw Falla(sinLugar(i.nombre, i.tam), "espacio"); val (id, f) = nuevo()
        try { abrir(u).use { e -> f.outputStream().use { s -> val b = ByteArray(1 shl 18); var t = 0L; var dicho = 0L; while (true) { val n = e.read(b); if (n < 0) break; t += n; s.write(b, 0, n); if (avance != null && t - dicho > 20_000_000) { dicho = t; avance(i.nombre, t, i.tam) } } } } }
        catch (e: Falla) { f.delete(); throw e } catch (e: SecurityException) { f.delete(); throw Falla("Android ya no me deja leer «${i.nombre}». Ábrelo otra vez desde donde está.", "permiso") } catch (e: Exception) { val lleno = !cabe(0); f.delete(); throw if (lleno) Falla(sinLugar(i.nombre, i.tam), "espacio") else Falla(if (e is java.io.FileNotFoundException) "«${i.nombre}» ya no está ahí. Pudo moverse o borrarse." else "No pude leer «${i.nombre}».") }
        return JSONObject().put("id", id).put("nombre", i.nombre).put("ext", i.ext).put("tam", f.length()).put("uri", u.toString()).put("escribible", i.escribible)
    }
    private fun sinLugar(n: String, tam: Long) = "Para abrir «$n»${if (tam > 0) ", de ${tam / 1_000_000} MB," else ""} hace falta espacio y a tu teléfono le quedan ${trabajo.usableSpace / 1_000_000} MB. Con «Limpiar» de Bark puedes liberar."
    private fun abrir(u: Uri): InputStream = if (u.scheme == "file") File(u.path!!).inputStream() else r.openInputStream(u) ?: throw IOException("vacío")

    // ------------------------------------------------------------ guardar
    private fun huella(e: InputStream): String { val d = MessageDigest.getInstance("SHA-256"); e.use { val b = ByteArray(1 shl 16); while (true) { val n = it.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) } }
    private fun escribir(u: Uri, f: File) {
        val s = if (u.scheme == "file") File(u.path!!).outputStream() else runCatching { r.openOutputStream(u, "wt") }.getOrNull() ?: r.openOutputStream(u, "rwt") ?: throw IOException("sin salida")
        s.use { f.inputStream().use { e -> e.copyTo(it, 1 shl 16) } }; if (huella(abrir(u)) != huella(f.inputStream())) throw IOException("no quedó igual")
    }
    /** Guarda en Documentos › Bark. [antes]: la copia que ya se había hecho, para actualizarla en vez de llenar la carpeta. */
    fun copia(f: File, nombre: String, mime: String, antes: String): JSONObject {
        if (antes.isNotEmpty()) { val u = Uri.parse(antes); try { runCatching { respaldar(u) }; escribir(u, f); return listo(u, info(u).nombre) } catch (_: Exception) { /* la borraron o la movieron: se hace otra */ } }
        val n = limpio(nombre)
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, n); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, "$CARPETA/"); put(MediaStore.MediaColumns.IS_PENDING, 1) }
            val u = r.insert(MediaStore.Files.getContentUri("external"), v) ?: throw Falla("Android no me dejó guardar en Documentos. Prueba con «Elegir carpeta y nombre».")
            try { escribir(u, f); r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) } catch (e: Exception) { runCatching { r.delete(u, null, null) }; throw Falla(sinEspacio(f)) }
            return listo(u, runCatching { info(u).nombre }.getOrDefault(n))
        }
        if (ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) throw Falla("", "sinpermiso")
        @Suppress("DEPRECATION") val d = File(Environment.getExternalStorageDirectory(), CARPETA).apply { mkdirs() }; var g = File(d, n); var k = 1; while (g.exists()) g = File(d, "${n.substringBeforeLast('.')} (${k++}).${n.substringAfterLast('.')}")
        try { escribir(Uri.fromFile(g), f) } catch (e: Exception) { g.delete(); throw Falla(sinEspacio(f)) }
        android.media.MediaScannerConnection.scanFile(ctx, arrayOf(g.path), arrayOf(mime), null); return listo(Uri.fromFile(g), g.name)
    }
    fun en(u: Uri, f: File): JSONObject { try { escribir(u, f) } catch (e: Exception) { throw Falla("No pude guardar ahí. Prueba con otra carpeta.") }; return listo(u, info(u).nombre, "la carpeta que elegiste") }
    /** Cambia el original. Antes guarda un respaldo y, si algo falla, lo regresa. */
    fun original(u: Uri, f: File): JSONObject {
        val i = info(u); val b = try { respaldar(u) } catch (e: Exception) { throw Falla(if (e is Falla) e.message!! else "No pude hacer el respaldo, así que no toqué el original. Guarda una copia.") }
        try { escribir(u, f) } catch (e: Exception) { val volvio = runCatching { escribir(u, b) }.isSuccess; throw Falla(if (volvio) "Ese lugar no me deja cambiar el archivo. Quedó como estaba; guarda una copia." else "No pude cambiarlo bien. Tengo el respaldo a salvo en Bark; guarda una copia ahora.") }
        return listo(u, i.nombre, "el mismo lugar")
    }
    private fun listo(u: Uri, nombre: String, lugar: String = "Documentos › Bark"): JSONObject { recordar(u, nombre); return JSONObject().put("uri", u.toString()).put("nombre", nombre).put("lugar", lugar) }
    private fun sinEspacio(f: File) = if (ctx.filesDir.usableSpace < f.length() * 2 + 5_000_000) "Tu teléfono no tiene espacio para guardarlo. Libera un poco y vuelve a intentar." else "No pude guardar la copia. Prueba con «Elegir carpeta y nombre»."
// ------------------------------------------------------------ versiones: cómo estaba el archivo antes de cada guardado
    private fun de(u: Uri) = File(respaldos, java.lang.Long.toHexString(u.toString().hashCode() * 31L + u.toString().length).trimStart('-'))
    private fun respaldar(u: Uri): File {
        val i = info(u); if (i.tam > 0 && !cabe(i.tam)) throw Falla("Antes de cambiar el original guardo cómo estaba, y no hay espacio para esos ${i.tam / 1_000_000} MB. No lo toqué: libera espacio o guarda una copia.", "espacio"); val d = de(u).apply { mkdirs() }; File(d, "nombre").writeText(i.nombre); val b = File(d, "${System.currentTimeMillis()}.${i.ext.ifEmpty { "x" }}")
        try { abrir(u).use { e -> b.outputStream().use { e.copyTo(it, 1 shl 16) } } } catch (e: Exception) { b.delete(); throw e }
        // Si no cambió desde el último respaldo, no se guarda dos veces.
        lista(d).drop(1).firstOrNull()?.let { if (it.length() == b.length() && huella(it.inputStream()) == huella(b.inputStream())) it.delete() }; limpiarRespaldos(d); return b
    }
    internal fun respaldarParaPruebas(u: Uri) = respaldar(u)
    private fun lista(d: File) = d.listFiles { f -> f.name != "nombre" }.orEmpty().sortedByDescending { it.name }
    /** Hasta 30 por documento, 30 días y 300 MB en total. El que se acaba de hacer se queda siempre, pese lo que pese. */
    private fun limpiarRespaldos(d: File) { val viejo = System.currentTimeMillis() - 30L * 86_400_000; lista(d).drop(30).forEach { it.delete() }; var t = 0L; val ultimo = lista(d).firstOrNull(); respaldos.walk().filter { it.isFile && it.name != "nombre" }.sortedByDescending { it.name }.forEach { t += it.length(); if (it != ultimo && (it.lastModified() < viejo || t > 300_000_000)) it.delete() }; respaldos.listFiles()?.forEach { x -> if (x.isDirectory && x != d && lista(x).isEmpty()) x.deleteRecursively() } }
    fun versiones(u: Uri) = JSONArray(lista(de(u)).map { JSONObject().put("n", it.name).put("cuando", it.nameWithoutExtension.toLongOrNull() ?: it.lastModified()).put("tam", it.length()) })
    fun version(u: Uri, n: String): JSONObject { if (!n.matches(Regex("\\d{10,16}\\.[a-z0-9]{1,6}"))) throw Falla("Ya no tengo esa versión."); val x = File(de(u), n); if (!x.exists()) throw Falla("Ya no tengo esa versión."); val (id, f) = nuevo(); x.copyTo(f, true); return JSONObject().put("id", id).put("ext", x.extension).put("tam", f.length()) }
    fun limpio(n: String): String { val e = n.substringAfterLast('.', ""); return n.substringBeforeLast('.').replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().trimStart('.').take(100).ifBlank { "Documento" } + if (e.isEmpty()) "" else ".$e" }

    // ------------------------------------------------------------ borrador, por si Android cierra a Bark
    fun borrador(f: File, nombre: String, ext: String) { val t = File(borradores, "nuevo"); if (!f.renameTo(t)) { f.copyTo(t, true); f.delete() }; t.renameTo(File(borradores, "actual")); File(borradores, "datos.json").writeText(JSONObject().put("nombre", nombre).put("ext", ext).put("cuando", System.currentTimeMillis()).toString()) }
    fun hayBorrador(): JSONObject? = runCatching { if (File(borradores, "actual").length() > 0) JSONObject(File(borradores, "datos.json").readText()) else null }.getOrNull()
    fun recuperar(): JSONObject { val d = hayBorrador() ?: throw Falla("Ya no está ese borrador."); val (id, f) = nuevo(); File(borradores, "actual").copyTo(f, true); return d.put("id", id).put("tam", f.length()) }
    fun tirarBorrador() { borradores.listFiles()?.forEach { it.delete() } }

    // ------------------------------------------------------------ recientes
    fun recordar(u: Uri, nombre: String) {
        if (u.scheme == "content") runCatching { r.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }.onFailure { runCatching { r.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        val l = leerRecientes().filter { it.optString("uri") != u.toString() }; datos.edit().putString("recientes", JSONArray((listOf(JSONObject().put("uri", u.toString()).put("nombre", nombre).put("cuando", System.currentTimeMillis())) + l).take(20)).toString()).apply()
    }
    /** Si quien lo abrió nos deja conservarlo, queda en recientes. */
    fun recordarSi(u: Uri) { if (runCatching { r.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); true }.getOrDefault(false)) recordar(u, info(u).nombre) }
    private fun leerRecientes(): List<JSONObject> = runCatching { val a = JSONArray(datos.getString("recientes", "[]")); (0 until a.length()).map { a.getJSONObject(it) } }.getOrDefault(emptyList())
    private fun sePuedeLeer(u: Uri) = when { u.scheme == "file" -> File(u.path!!).canRead(); ctx.checkCallingOrSelfUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED -> true; u.authority == MediaStore.AUTHORITY -> runCatching { r.openFileDescriptor(u, "r")?.close(); true }.getOrDefault(false); else -> false }
    fun recientes(): JSONArray { val h = System.currentTimeMillis(); return JSONArray(leerRecientes().filter { sePuedeLeer(Uri.parse(it.optString("uri"))) }.map { val d = (h - it.optLong("cuando")) / 86_400_000; JSONObject().put("uri", it.optString("uri")).put("nombre", it.optString("nombre")).put("ext", it.optString("nombre").substringAfterLast('.', "").lowercase()).put("cuando", when (d) { 0L -> "Hoy"; 1L -> "Ayer"; else -> "Hace $d días" }) }) }

    // ------------------------------------------------------------ por nombre o por ruta
    private fun llano(n: String) = Numeros.aCifras(Texto.plano(n.replace('_', ' ')))
    private val veTodo get() = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    /** «descargas/tarea final.pdf», «/sdcard/Download/x.pdf» o solo «contrato». Dicho o escrito, sin importar acentos ni mayúsculas. */
    fun buscar(dicho: String): List<Uri> {
        val q = llano(dicho); if (q.length < 2) return emptyList(); val partes = q.split('/').map { it.trim() }.filter { it.isNotEmpty() }; val solo = partes.lastOrNull() ?: return emptyList()
        if (veTodo && '/' in q) ruta(partes)?.let { return listOf(Uri.fromFile(it)) }
        val sale = leerRecientes().filter { sePuedeLeer(Uri.parse(it.optString("uri"))) }.map { it.optString("nombre") to Uri.parse(it.optString("uri")) }.toMutableList()
        val base = MediaStore.Files.getContentUri("external"); runCatching { r.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME), null, null, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c -> while (c.moveToNext()) { val n = c.getString(1) ?: continue; if (n.substringAfterLast('.', "").lowercase() in CONOCIDAS) sale += n to ContentUris.withAppendedId(base, c.getLong(0)) } } }
        val l = sale.map { Triple(llano(it.first), llano(it.first.substringBeforeLast('.')), it.second) }
        val con = l.filter { it.first == solo || it.second == solo }.ifEmpty { val p = solo.split(' ').filter { it.length > 1 }; l.filter { s -> p.isNotEmpty() && p.all { it in s.first } } }; return con.map { it.third }.distinct().take(12)
    }
    private fun ruta(p: List<String>): File? {
        @Suppress("DEPRECATION") val raiz = Environment.getExternalStorageDirectory(); var l = p; for (x in listOf(listOf("storage", "emulated", "0"), listOf("sdcard"), listOf("almacenamiento interno"), listOf("memoria interna"))) if (l.take(x.size) == x) { l = l.drop(x.size); break }
        var f = raiz; for (s in l) { val s2 = mapOf("descargas" to "download", "documentos" to "documents", "imagenes" to "pictures", "fotos" to "dcim", "peliculas" to "movies", "musica" to "music")[s]; val h = f.listFiles() ?: return null; f = h.firstOrNull { llano(it.name) == s } ?: h.firstOrNull { it.name.lowercase() == s2 } ?: h.firstOrNull { it.isFile && llano(it.nameWithoutExtension) == s } ?: return null }
        return f.takeIf { it.isFile }
    }

    companion object {
        private var cuenta = 0; private const val HOLGURA = 60_000_000L; const val CARPETA = "Documents/Bark"
        val MIMES = mapOf("application/pdf" to "pdf", "application/msword" to "doc", "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx", "application/vnd.ms-word.document.macroenabled.12" to "docm", "application/vnd.openxmlformats-officedocument.wordprocessingml.template" to "dotx", "application/vnd.ms-excel" to "xls", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx", "application/vnd.ms-excel.sheet.macroenabled.12" to "xlsm",
            "application/vnd.ms-powerpoint" to "ppt", "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx", "application/vnd.openxmlformats-officedocument.presentationml.slideshow" to "ppsx", "application/rtf" to "rtf", "text/rtf" to "rtf", "application/vnd.oasis.opendocument.text" to "odt", "application/vnd.oasis.opendocument.spreadsheet" to "ods", "application/vnd.oasis.opendocument.presentation" to "odp",
            "text/plain" to "txt", "text/csv" to "csv", "text/comma-separated-values" to "csv", "text/tab-separated-values" to "tsv", "text/markdown" to "md", "text/html" to "html", "application/json" to "json", "application/xml" to "xml", "text/xml" to "xml")
        val CONOCIDAS = MIMES.values.toSet() + setOf("dot", "xltx", "xlt", "pptm", "pot", "potx", "pps", "ott", "ots", "otp", "markdown", "htm", "log", "ini", "yml", "yaml", "java", "kt", "py", "js", "css", "sql", "c", "cpp", "php")
        /** Lo que se enseña en el selector de archivos. */
        val ELEGIBLES = (MIMES.keys + listOf("text/*", "image/jpeg", "image/png", "image/webp", "application/octet-stream")).toTypedArray()
    }
}
