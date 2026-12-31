package mx.digipyme.bark.musica

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import mx.digipyme.bark.limpieza.Almacen
import mx.digipyme.bark.limpieza.Cosa
import mx.digipyme.bark.limpieza.Tipo

data class Cancion(val id: Long, val titulo: String, val artista: String, val album: String, val duracion: Long, val ruta: String, val tamano: Long, val fecha: Long, val mime: String) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val nombre get() = if (artista.isBlank()) titulo else "$titulo, de $artista"
    fun comoCosa() = Cosa(id, ruta.substringAfterLast('/'), ruta, tamano, fecha, Tipo.AUDIO, mime)
}

/** La música que ya está en el teléfono, más las listas y los nombres que le pongas. Las listas viven solo en Bark. */
class Biblioteca(private val ctx: Context) {
    val conPermiso get() = Almacen(ctx).veTodo || ctx.checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED
    val permiso get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun canciones(): List<Cancion> {
        if (!conPermiso) return emptyList()
        val a = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI; val m = MediaStore.Audio.Media.TITLE; val alias = Listas(ctx).use { it.nombres() }
        // Fuera tonos, avisos, notas de voz y cualquier cosa de menos de 30 segundos.
        val donde = "${MediaStore.Audio.Media.DURATION} >= 30000 AND ${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND ${MediaStore.Audio.Media.IS_ALARM} = 0"
        return ctx.contentResolver.query(a, arrayOf(MediaStore.Audio.Media._ID, m, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.MIME_TYPE), donde, null, null)?.use { c ->
            buildList { while (c.moveToNext()) {
                val ruta = c.getString(5) ?: continue; if (VOZ.containsMatchIn(ruta)) continue
                val artista = c.getString(2).orEmpty().takeIf { it != "<unknown>" }.orEmpty()
                val (t, ar) = alias[c.getLong(0)]?.let { it to artista } ?: Buscador.deArchivo(c.getString(1) ?: ruta.substringAfterLast('/').substringBeforeLast('.'), artista)
                add(Cancion(c.getLong(0), t, ar, c.getString(3).orEmpty().takeIf { it != "<unknown>" }.orEmpty(), c.getLong(4), ruta, c.getLong(6), c.getLong(7) * 1000, c.getString(8).orEmpty()))
            } }
        }?.sortedBy { it.titulo.lowercase() } ?: emptyList()
    }

    /**
     * Cambia el nombre del archivo y el que muestra Bark. Lo que traiga escrito por dentro (la etiqueta) no se toca,
     * así que otra app de música puede seguir enseñando el anterior. No nulo: Android quiere confirmarlo y hay que repetirlo después.
     */
    fun renombrar(c: Cancion, nuevo: String): IntentSender? {
        val limpio = nuevo.trim().replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), " ").take(120).ifBlank { return null }
        try { ctx.contentResolver.update(c.uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, limpio + "." + c.ruta.substringAfterLast('.')) }, null, null) }
        catch (e: SecurityException) { return if (Build.VERSION.SDK_INT >= 30) MediaStore.createWriteRequest(ctx.contentResolver, listOf(c.uri)).intentSender else throw e }
        Listas(ctx).use { it.nombrar(c.id, limpio) }
        return null
    }

    private companion object { val VOZ = Regex("whatsapp (?:voice|audio)|voice ?notes?|/recordings?/|/call_rec|sound_?recorder|/notifications/|/ringtones/", RegexOption.IGNORE_CASE) }
}

class Listas(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "musica.db", null, 1) {
    data class Lista(val id: Long, val nombre: String, val cuantas: Int)
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE listas(id INTEGER PRIMARY KEY AUTOINCREMENT, nombre TEXT NOT NULL UNIQUE COLLATE NOCASE)")
        db.execSQL("CREATE TABLE piezas(id INTEGER PRIMARY KEY AUTOINCREMENT, lista INTEGER NOT NULL, cancion INTEGER NOT NULL, UNIQUE(lista, cancion))")
        db.execSQL("CREATE TABLE nombres(cancion INTEGER PRIMARY KEY, titulo TEXT NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, de: Int, a: Int) = Unit

    fun todas(): List<Lista> = readableDatabase.rawQuery("SELECT l.id, l.nombre, (SELECT COUNT(*) FROM piezas p WHERE p.lista = l.id) FROM listas l ORDER BY l.nombre", null).use { c -> buildList { while (c.moveToNext()) add(Lista(c.getLong(0), c.getString(1), c.getInt(2))) } }
    fun crear(nombre: String): Long { val n = nombre.trim().take(60); todas().firstOrNull { it.nombre.equals(n, true) }?.let { return it.id }; return writableDatabase.insertOrThrow("listas", null, ContentValues().apply { put("nombre", n) }) }
    fun renombrar(id: Long, nombre: String) { writableDatabase.updateWithOnConflict("listas", ContentValues().apply { put("nombre", nombre.trim().take(60)) }, "id=?", arrayOf("$id"), SQLiteDatabase.CONFLICT_IGNORE) }
    fun borrar(id: Long) { writableDatabase.delete("piezas", "lista=?", arrayOf("$id")); writableDatabase.delete("listas", "id=?", arrayOf("$id")) }
    fun agregar(id: Long, canciones: List<Long>) { for (c in canciones) writableDatabase.insertWithOnConflict("piezas", null, ContentValues().apply { put("lista", id); put("cancion", c) }, SQLiteDatabase.CONFLICT_IGNORE) }
    fun quitar(id: Long, canciones: List<Long>) { for (c in canciones) writableDatabase.delete("piezas", "lista=? AND cancion=?", arrayOf("$id", "$c")) }
    fun de(id: Long): List<Long> = readableDatabase.rawQuery("SELECT cancion FROM piezas WHERE lista=? ORDER BY id", arrayOf("$id")).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
    /** «Favoritas» es una lista como las demás: el corazón mete y saca la canción. */
    fun gusta(cancion: Long): Boolean = readableDatabase.rawQuery("SELECT 1 FROM piezas p JOIN listas l ON l.id = p.lista WHERE l.nombre = ? AND p.cancion = ?", arrayOf(FAVORITAS, "$cancion")).use { it.moveToFirst() }
    fun gustar(cancion: Long) { val id = crear(FAVORITAS); if (gusta(cancion)) quitar(id, listOf(cancion)) else agregar(id, listOf(cancion)) }
    fun nombres(): Map<Long, String> = readableDatabase.rawQuery("SELECT cancion, titulo FROM nombres", null).use { c -> buildMap { while (c.moveToNext()) put(c.getLong(0), c.getString(1)) } }
    fun nombrar(cancion: Long, titulo: String) { writableDatabase.insertWithOnConflict("nombres", null, ContentValues().apply { put("cancion", cancion); put("titulo", titulo) }, SQLiteDatabase.CONFLICT_REPLACE) }
    companion object { const val FAVORITAS = "Favoritas" }
}
