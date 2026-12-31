package mx.digipyme.bark.documentos

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException

/** Presta un archivo a otra app (compartir, cámara) sin darle acceso a nada más. Solo abre lo que está en su carpeta. */
class Compartido : ContentProvider() {
    override fun onCreate() = true
    private fun archivo(u: Uri): File {
        val base = carpeta(context!!).canonicalFile; val f = File(base, u.pathSegments.joinToString("/")).canonicalFile
        if (u.pathSegments.size != 2 || !f.path.startsWith(base.path + File.separator)) throw FileNotFoundException("No existe")
        return f
    }
    override fun openFile(u: Uri, modo: String): ParcelFileDescriptor = ParcelFileDescriptor.open(archivo(u), if ('w' in modo) ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE else ParcelFileDescriptor.MODE_READ_ONLY)
    override fun getType(u: Uri): String = MimeTypeMap.getSingleton().getMimeTypeFromExtension(u.lastPathSegment!!.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        val f = archivo(u); val col = p ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(col).apply { addRow(col.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } }) }
    }
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0

    companion object {
        fun carpeta(c: Context) = File(c.cacheDir, "compartido").apply { mkdirs() }
        /** Un lugar nuevo con ese nombre. De paso borra lo de hace más de un día. */
        fun nuevo(c: Context, nombre: String): Pair<File, Uri> {
            val b = carpeta(c); val ayer = System.currentTimeMillis() - 86_400_000; b.listFiles()?.forEach { if (it.lastModified() < ayer) it.deleteRecursively() }
            val d = java.lang.Long.toString(System.nanoTime(), 36); val f = File(File(b, d).apply { mkdirs() }, nombre.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trimStart('.').ifBlank { "documento" }.takeLast(120))
            return f to Uri.Builder().scheme("content").authority(c.packageName + ".archivos").appendPath(d).appendPath(f.name).build()
        }
    }
}
