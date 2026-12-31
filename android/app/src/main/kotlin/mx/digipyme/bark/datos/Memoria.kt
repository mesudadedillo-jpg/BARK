package mx.digipyme.bark.datos

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import mx.digipyme.bark.dia.Alarma
import mx.digipyme.bark.dia.Paso
import org.json.JSONArray
import org.json.JSONObject

/** Notas, pendientes, recuerdos, contactos dictados, avisos e historial. SQLite local; no sale del teléfono. */
class Memoria(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "bark.db", null, 3) {
    data class Fila(val id: Long, val texto: String, val fecha: Long)
    data class Aviso(val id: Long, val tipo: String, val cuando: Long, val texto: String)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE notas(id INTEGER PRIMARY KEY AUTOINCREMENT, texto TEXT NOT NULL, fecha INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE pendientes(id INTEGER PRIMARY KEY AUTOINCREMENT, texto TEXT NOT NULL, fecha INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE recuerdos(id INTEGER PRIMARY KEY AUTOINCREMENT, texto TEXT NOT NULL, fecha INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE contactos(nombre TEXT PRIMARY KEY, numero TEXT NOT NULL)")
        db.execSQL("CREATE TABLE avisos(id INTEGER PRIMARY KEY AUTOINCREMENT, tipo TEXT NOT NULL, cuando INTEGER NOT NULL, texto TEXT NOT NULL)")
        db.execSQL("CREATE TABLE turnos(id INTEGER PRIMARY KEY AUTOINCREMENT, rol TEXT NOT NULL, texto TEXT NOT NULL, fecha INTEGER NOT NULL)")
        db.execSQL(ENSENADAS); db.execSQL(SITIOS); db.execSQL(PASOS); db.execSQL(ALARMAS)
    }

    override fun onUpgrade(db: SQLiteDatabase, de: Int, a: Int) { if (de < 2) db.execSQL(ENSENADAS); if (de < 3) { db.execSQL(SITIOS); db.execSQL(PASOS); db.execSQL(ALARMAS) } }

    /** Un nombre que le enseñaste y lo que abre: una página, o «app:» y el nombre de una app. [navegador]: su paquete, o vacío para el de siempre. */
    data class Sitio(val clave: String, val dicho: String, val url: String, val navegador: String)
    fun sitios(): List<Sitio> = readableDatabase.rawQuery("SELECT clave, dicho, url, navegador FROM sitios ORDER BY dicho COLLATE NOCASE", null).use { c -> buildList { while (c.moveToNext()) add(Sitio(c.getString(0), c.getString(1), c.getString(2), c.getString(3))) } }
    fun guardarSitio(s: Sitio) { writableDatabase.insertWithOnConflict("sitios", null, ContentValues().apply { put("clave", s.clave); put("dicho", s.dicho); put("url", s.url); put("navegador", s.navegador) }, SQLiteDatabase.CONFLICT_REPLACE) }
    fun olvidarSitio(clave: String) { writableDatabase.delete("sitios", "clave=?", arrayOf(clave)) }

    /** Lo que le enseñaste: una frase tuya y las órdenes que hace con ella, separadas por salto de línea. */
    data class Ensenada(val id: Long, val frase: String, val pasos: List<String>)
    fun ensenadas(): List<Ensenada> = readableDatabase.rawQuery("SELECT id, frase, pasos FROM ensenadas ORDER BY id", null).use { c -> buildList { while (c.moveToNext()) add(Ensenada(c.getLong(0), c.getString(1), c.getString(2).split('\n'))) } }
    fun ensenar(frase: String, pasos: List<String>) { writableDatabase.insertWithOnConflict("ensenadas", null, ContentValues().apply { put("frase", frase); put("pasos", pasos.joinToString("\n")) }, SQLiteDatabase.CONFLICT_REPLACE) }
    fun olvidarEnsenada(id: Long) = borrar("ensenadas", id)

    // El plan del día y las alarmas que suenan aquí
    private fun paso(c: android.database.Cursor) = Paso(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getInt(4), c.getInt(5) == 1)
    fun pasos(desde: String, hasta: String): List<Paso> = readableDatabase.rawQuery("SELECT id, texto, dia, desde, dura, hecho FROM pasos WHERE dia BETWEEN ? AND ? ORDER BY dia, CASE WHEN desde < 0 THEN 9999 ELSE desde END, id", arrayOf(desde, hasta)).use { c -> buildList { while (c.moveToNext()) add(paso(c)) } }
    fun paso(id: Long): Paso? = readableDatabase.rawQuery("SELECT id, texto, dia, desde, dura, hecho FROM pasos WHERE id=?", arrayOf("$id")).use { c -> if (c.moveToFirst()) paso(c) else null }
    fun guardarPaso(p: Paso): Long = writableDatabase.insertWithOnConflict("pasos", null, ContentValues().apply { if (p.id > 0) put("id", p.id); put("texto", p.texto); put("dia", p.dia); put("desde", p.desde); put("dura", p.dura); put("hecho", if (p.hecho) 1 else 0) }, SQLiteDatabase.CONFLICT_REPLACE)
    fun borrarPaso(id: Long) = borrar("pasos", id)
    fun alarmas(): List<Alarma> = readableDatabase.rawQuery("SELECT id, minuto, dias, nombre, sonido, dicho, activa, fecha FROM alarmas ORDER BY minuto, id", null).use { c -> buildList { while (c.moveToNext()) add(Alarma(c.getLong(0), c.getInt(1), c.getInt(2), c.getString(3), c.getString(4), c.getString(5), c.getInt(6) == 1, c.getLong(7))) } }
    fun guardarAlarma(a: Alarma): Long = writableDatabase.insertWithOnConflict("alarmas", null, ContentValues().apply { if (a.id > 0) put("id", a.id); put("minuto", a.minuto); put("dias", a.dias); put("nombre", a.nombre); put("sonido", a.sonido); put("dicho", a.dicho); put("activa", if (a.activa) 1 else 0); put("fecha", a.fecha) }, SQLiteDatabase.CONFLICT_REPLACE)
    fun borrarAlarma(id: Long) = borrar("alarmas", id)

    private fun insertar(tabla: String, vararg pares: Pair<String, Any>): Long = writableDatabase.insertOrThrow(tabla, null, ContentValues().apply {
        for ((k, v) in pares) if (v is Long) put(k, v) else put(k, v.toString())
    })

    /** [tabla] siempre es una constante de este archivo, nunca texto del usuario. */
    private fun filas(tabla: String): List<Fila> = readableDatabase.rawQuery("SELECT id, texto, fecha FROM $tabla ORDER BY id", null).use { c ->
        buildList { while (c.moveToNext()) add(Fila(c.getLong(0), c.getString(1), c.getLong(2))) }
    }
    private fun borrar(tabla: String, id: Long) { writableDatabase.delete(tabla, "id=?", arrayOf(id.toString())) }
    private fun vaciar(tabla: String) { writableDatabase.delete(tabla, null, null) }

    /** Corregir lo escrito sin que cambie de lugar ni de fecha. */
    private fun corregir(tabla: String, id: Long, t: String) { writableDatabase.update(tabla, ContentValues().apply { put("texto", t) }, "id=?", arrayOf(id.toString())) }
    fun corregirNota(id: Long, t: String) = corregir("notas", id, t)
    fun corregirPendiente(id: Long, t: String) = corregir("pendientes", id, t)
    fun corregirRecuerdo(id: Long, t: String) = corregir("recuerdos", id, t)

    fun anotar(t: String) = insertar("notas", "texto" to t, "fecha" to System.currentTimeMillis())
    fun notas() = filas("notas")
    fun borrarNota(id: Long) = borrar("notas", id)
    fun borrarNotas() = vaciar("notas")

    fun agregarPendiente(t: String) = insertar("pendientes", "texto" to t, "fecha" to System.currentTimeMillis())
    fun pendientes() = filas("pendientes")
    fun completarPendiente(id: Long) = borrar("pendientes", id)

    fun recordar(t: String): Boolean {
        if (recuerdos().any { it.texto.equals(t, true) }) return false
        insertar("recuerdos", "texto" to t, "fecha" to System.currentTimeMillis()); return true
    }
    fun recuerdos() = filas("recuerdos")
    fun olvidar(id: Long) = borrar("recuerdos", id)
    fun olvidarTodo() { vaciar("recuerdos"); vaciar("turnos") }

    fun guardarContacto(nombre: String, numero: String) {
        writableDatabase.insertWithOnConflict("contactos", null, ContentValues().apply { put("nombre", nombre); put("numero", numero) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun borrarContacto(nombre: String) { writableDatabase.delete("contactos", "nombre=?", arrayOf(nombre)) }
    fun contactos(): Map<String, String> = readableDatabase.rawQuery("SELECT nombre, numero FROM contactos", null).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
    }

    fun agregarAviso(tipo: String, cuando: Long, texto: String) = insertar("avisos", "tipo" to tipo, "cuando" to cuando, "texto" to texto)
    fun avisos(): List<Aviso> = readableDatabase.rawQuery("SELECT id, tipo, cuando, texto FROM avisos ORDER BY cuando", null).use { c ->
        buildList { while (c.moveToNext()) add(Aviso(c.getLong(0), c.getString(1), c.getLong(2), c.getString(3))) }
    }
    fun quitarAviso(id: Long) = borrar("avisos", id)

    fun guardarTurno(rol: String, texto: String) {
        insertar("turnos", "rol" to rol, "texto" to texto, "fecha" to System.currentTimeMillis())
        writableDatabase.execSQL("DELETE FROM turnos WHERE id <= (SELECT MAX(id) FROM turnos) - 200")
    }
    fun ultimosTurnos(n: Int): List<Pair<String, String>> = readableDatabase.rawQuery("SELECT rol, texto FROM turnos ORDER BY id DESC LIMIT ?", arrayOf(n.toString())).use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) }.reversed()
    }
    fun borrarHistorial() = vaciar("turnos")

    /** Copia de seguridad que el usuario guarda donde quiera (notas, pendientes, recuerdos y contactos). */
    fun exportar(): String = JSONObject().apply {
        put("version", 1)
        for (t in TABLAS) put(t, JSONArray(filas(t).map { JSONObject().put("texto", it.texto).put("fecha", it.fecha) }))
        put("contactos", JSONObject(contactos()))
        put("sitios", JSONArray(sitios().map { JSONObject().put("clave", it.clave).put("dicho", it.dicho).put("url", it.url).put("navegador", it.navegador) }))
        put("plan", JSONArray(pasos("0000", "9999").map { JSONObject().put("texto", it.texto).put("dia", it.dia).put("desde", it.desde).put("dura", it.dura).put("hecho", it.hecho) }))
        put("ensenadas", JSONObject(ensenadas().associate { it.frase to it.pasos.joinToString("\n") }))
    }.toString(2)

    fun importar(json: String): Int {
        val o = JSONObject(json); var n = 0
        for (t in TABLAS) {
            val ya = filas(t).map { it.texto }.toSet()
            val a = o.optJSONArray(t) ?: continue
            for (i in 0 until a.length()) {
                val f = a.getJSONObject(i); val texto = f.getString("texto")
                if (texto !in ya) { insertar(t, "texto" to texto, "fecha" to f.optLong("fecha", System.currentTimeMillis())); n++ }
            }
        }
        o.optJSONObject("contactos")?.let { c -> for (k in c.keys()) { guardarContacto(k, c.getString(k)); n++ } }
        o.optJSONObject("ensenadas")?.let { c -> for (k in c.keys()) { ensenar(k, c.getString(k).split('\n')); n++ } }
        o.optJSONArray("plan")?.let { a -> val ya = pasos("0000", "9999").map { it.dia + it.texto }.toSet(); for (i in 0 until a.length()) { val p = a.getJSONObject(i); if (p.getString("dia") + p.getString("texto") !in ya && Regex("\\d{4}-\\d\\d-\\d\\d").matches(p.getString("dia"))) { guardarPaso(Paso(0, p.getString("texto"), p.getString("dia"), p.optInt("desde", -1), p.optInt("dura", 45), p.optBoolean("hecho"))); n++ } } }
        o.optJSONArray("sitios")?.let { a -> for (i in 0 until a.length()) { val s = a.getJSONObject(i); val u = s.getString("url"); if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("app:")) { guardarSitio(Sitio(s.getString("clave"), s.getString("dicho"), u, s.optString("navegador"))); n++ } } }
        return n
    }

    private companion object { val TABLAS = listOf("notas", "pendientes", "recuerdos"); const val ENSENADAS = "CREATE TABLE ensenadas(id INTEGER PRIMARY KEY AUTOINCREMENT, frase TEXT NOT NULL UNIQUE, pasos TEXT NOT NULL)"
        const val PASOS = "CREATE TABLE pasos(id INTEGER PRIMARY KEY AUTOINCREMENT, texto TEXT NOT NULL, dia TEXT NOT NULL, desde INTEGER NOT NULL, dura INTEGER NOT NULL, hecho INTEGER NOT NULL)"
        const val ALARMAS = "CREATE TABLE alarmas(id INTEGER PRIMARY KEY AUTOINCREMENT, minuto INTEGER NOT NULL, dias INTEGER NOT NULL, nombre TEXT NOT NULL, sonido TEXT NOT NULL, dicho TEXT NOT NULL, activa INTEGER NOT NULL, fecha INTEGER NOT NULL)"
        const val SITIOS = "CREATE TABLE sitios(clave TEXT PRIMARY KEY, dicho TEXT NOT NULL, url TEXT NOT NULL, navegador TEXT NOT NULL)" }
}
