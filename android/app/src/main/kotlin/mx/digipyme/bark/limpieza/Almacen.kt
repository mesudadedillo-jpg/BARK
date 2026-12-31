package mx.digipyme.bark.limpieza

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import mx.digipyme.bark.sistema
import android.provider.MediaStore.Files.FileColumns as F

enum class Tipo(val nombre: String) { FOTO("Fotos"), VIDEO("Videos"), AUDIO("Audios"), DOCUMENTO("Documentos"), OTRO("Otros") }

data class Cosa(val id: Long, val nombre: String, val ruta: String, val tamano: Long, val fecha: Long, val tipo: Tipo, val mime: String, /** No está en el índice de Android: se lee y se borra por su ruta, y no pasa por la papelera. */ val suelto: Boolean = false) {
    val carpeta get() = ruta.substringBeforeLast('/').substringAfterLast('/')
    val uri: Uri get() = if (suelto) Uri.fromFile(java.io.File(ruta)) else ContentUris.withAppendedId(when (tipo) {
        Tipo.FOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI; Tipo.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI; Tipo.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else -> MediaStore.Files.getContentUri("external") }, id)
}

/** Lo que hay guardado en el teléfono, leído del índice de Android. Nada de aquí borra sin que antes se haya enseñado la lista y confirmado. */
class Almacen(private val ctx: Context) {
    private val r = ctx.contentResolver

    /** Permiso amplio y opcional: sin él solo se ven fotos, videos y audios. */
    val veTodo get() = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else tiene(Manifest.permission.READ_EXTERNAL_STORAGE)
    val veMedios get() = veTodo || permisosDeMedios().any { tiene(it) }
    fun permisosDeMedios(): Array<String> = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else if (Build.VERSION.SDK_INT >= 30) arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    private fun tiene(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    val hayPapelera get() = Build.VERSION.SDK_INT >= 30

    class Espacio(val total: Long, val libre: Long) { val usado get() = total - libre; val porciento get() = if (total == 0L) 0 else (usado * 100 / total).toInt()
        /** Con menos de 5 GB o del 8 % Android empieza a fallar: no deja actualizar, tomar video ni instalar. */
        val lleno get() = libre < 5_000_000_000L && porciento >= 85 || porciento >= 92 }
    fun espacio(): Espacio = StatFs(Environment.getDataDirectory().path).let { Espacio(it.totalBytes, it.availableBytes) }

    fun todo(): List<Cosa> = leer(false)

    /** El almacenamiento del teléfono y la tarjeta, si hay. Android no deja entrar a los datos internos de otras apps. */
    private fun raices(): List<java.io.File> = (if (Build.VERSION.SDK_INT >= 30) ctx.sistema<android.os.storage.StorageManager>().storageVolumes.filter { it.state == Environment.MEDIA_MOUNTED }.mapNotNull { it.directory } else emptyList()).ifEmpty { @Suppress("DEPRECATION") listOf(Environment.getExternalStorageDirectory()) }
    fun recorrer(avance: (Int, Long) -> Unit, seguir: () -> Boolean): Rastreo.Reporte = Rastreo.recorrer(raices(), { p -> runCatching { ctx.packageManager.getPackageInfo(p, 0) }.isSuccess }, avance = avance, seguir = seguir)

    /** Lo que se encontró por su carpeta, con su número del índice cuando lo tiene: así puede ir a la papelera. */
    fun comoCosas(l: List<Rastreo.Suelto>, indice: Map<String, Cosa>, desde: Long): List<Cosa> { var n = desde; return l.map { s -> indice[s.ruta] ?: Cosa(--n, s.ruta.substringAfterLast('/'), s.ruta, s.tamano, s.fecha, if (s.carpeta) Tipo.OTRO else tipoDe(s.ruta), if (s.carpeta) CARPETA else "", true) } }
    private fun tipoDe(ruta: String) = when (ruta.substringAfterLast('.', "").lowercase()) { "jpg", "jpeg", "png", "webp", "gif", "heic" -> Tipo.FOTO; "mp4", "3gp", "mkv", "webm", "mov" -> Tipo.VIDEO; "mp3", "m4a", "ogg", "opus", "wav", "aac", "flac" -> Tipo.AUDIO; else -> if (esDocumento("", ruta)) Tipo.DOCUMENTO else Tipo.OTRO }
    fun papelera(): List<Cosa> = if (hayPapelera) leer(true) else emptyList()

    private fun leer(tirados: Boolean): List<Cosa> {
        val col = arrayOf(F._ID, F.DISPLAY_NAME, F.DATA, F.SIZE, F.DATE_MODIFIED, F.MEDIA_TYPE, F.MIME_TYPE)
        val donde = "${F.SIZE} > 0 AND ${F.MIME_TYPE} IS NOT NULL"
        val c = if (Build.VERSION.SDK_INT >= 30) r.query(MediaStore.Files.getContentUri("external"), col, Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, donde); putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, if (tirados) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE)
        }, null) else r.query(MediaStore.Files.getContentUri("external"), col, donde, null, null)
        return c?.use { buildList { while (it.moveToNext()) {
            val ruta = it.getString(2) ?: continue; val mime = it.getString(6).orEmpty()
            add(Cosa(it.getLong(0), it.getString(1) ?: ruta.substringAfterLast('/'), ruta, it.getLong(3), it.getLong(4) * 1000, when (it.getInt(5)) {
                F.MEDIA_TYPE_IMAGE -> Tipo.FOTO; F.MEDIA_TYPE_VIDEO -> Tipo.VIDEO; F.MEDIA_TYPE_AUDIO -> Tipo.AUDIO
                else -> if (esDocumento(mime, ruta)) Tipo.DOCUMENTO else Tipo.OTRO }, mime))
        } } } ?: emptyList()
    }

    /** Lo que pasó al mover, restaurar o borrar. [permiso] no nulo: Android quiere confirmarlo en su propia ventana. */
    class Resultado(val hechas: Int, val permiso: IntentSender? = null)

    /** A la papelera de Android, de donde se puede sacar durante 30 días. Antes de Android 11 no existe: ahí es definitivo. */
    fun tirar(l: List<Cosa>): Resultado = when {
        !hayPapelera -> borrar(l)
        l.any { it.suelto } -> { val (sueltos, otros) = l.partition { it.suelto }; Resultado(borrar(sueltos).hechas + if (otros.isEmpty()) 0 else tirar(otros).hechas) }
        veTodo -> marcar(l, 1)
        else -> Resultado(0, MediaStore.createTrashRequest(r, l.map { it.uri }, true).intentSender)
    }
    fun restaurar(l: List<Cosa>): Resultado = if (Build.VERSION.SDK_INT < 30) Resultado(0) else if (veTodo) marcar(l, 0) else Resultado(0, MediaStore.createTrashRequest(r, l.map { it.uri }, false).intentSender)

    /** Definitivo. */
    fun borrar(l: List<Cosa>): Resultado = if (Build.VERSION.SDK_INT >= 30 && !veTodo) Resultado(0, MediaStore.createDeleteRequest(r, l.map { it.uri }).intentSender)
        else Resultado(l.count { runCatching { if (it.suelto) java.io.File(it.ruta).delete() else r.delete(it.uri, null, null) > 0 }.getOrDefault(false) })

    private fun marcar(l: List<Cosa>, v: Int): Resultado {
        if (Build.VERSION.SDK_INT < 30) return Resultado(0)
        return Resultado(l.count { runCatching { r.update(it.uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, v) }, Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }) > 0 }.getOrDefault(false) })
    }

    companion object {
        const val CARPETA = "carpeta"
        private val EXT = setOf("pdf", "doc", "docx", "odt", "rtf", "txt", "md", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp", "epub")
        fun esDocumento(mime: String, ruta: String) = mime == "application/pdf" || mime.startsWith("text/") || "officedocument" in mime || "msword" in mime || "ms-excel" in mime || "ms-powerpoint" in mime || "opendocument" in mime || ruta.substringAfterLast('.', "").lowercase() in EXT

        fun peso(b: Long): String = when { b >= 1_000_000_000 -> "%.1f GB".format(b / 1e9); b >= 1_000_000 -> "%.0f MB".format(b / 1e6); b >= 1000 -> "%.0f KB".format(b / 1e3); else -> "$b B" }
    }
}
