package mx.digipyme.bark.medios

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Una transcripción guardada en la carpeta privada de Bark: de qué archivo salió, hasta dónde va y lo que se dijo.
 * Se guarda después de cada pedazo, así que si el teléfono se apaga a la mitad, sigue donde se quedó.
 */
class Proyecto(val carpeta: File) {
    val id: String get() = carpeta.name
    var titulo = ""; var origen: Uri = Uri.EMPTY; var esVideo = false; var parado = false
    var fecha = 0L; var duracionMs = 0L
    /** Hasta qué milisegundo ya se escuchó. */
    var hechoMs = 0L; var listo = false
    /** Lo que oyó, palabra por palabra. */
    @Volatile var palabras: List<Palabra> = emptyList()
    /** Lo que ya corregiste. null = todavía es lo que oyó Bark. */
    var parrafos: List<Bloque>? = null
    var letreros: List<Bloque>? = null
    var estilo = Estilo()
    var falla = ""

    fun leer() = parrafos ?: Habla.parrafos(palabras)
    fun subtitulos() = letreros ?: Subtitulos.partir(leer().flatMap { it.palabras() }, estilo.medida(parado)).let { l -> if (duracionMs > 0 && l.isNotEmpty() && l.last().hasta > duracionMs && l.last().desde < duracionMs - 100) l.dropLast(1) + l.last().copy(hasta = duracionMs) else l }
    val texto get() = leer().joinToString("\n\n") { it.texto }
    val porcentaje get() = if (listo) 100 else if (duracionMs <= 0) 0 else (hechoMs * 100 / duracionMs).toInt().coerceIn(0, 99)

    @Synchronized fun guardar() {
        carpeta.mkdirs()
        val j = JSONObject().put("titulo", titulo).put("origen", origen.toString()).put("video", esVideo).put("parado", parado).put("fecha", fecha).put("duracion", duracionMs).put("hecho", hechoMs).put("listo", listo).put("falla", falla).put("estilo", estilo.json())
            .put("palabras", JSONArray().also { a -> palabras.forEach { a.put(it.texto).put(it.desde).put(it.hasta) } })
        parrafos?.let { j.put("parrafos", bloques(it)) }; letreros?.let { j.put("letreros", bloques(it)) }
        val t = File(carpeta, "datos.tmp"); t.writeText(j.toString()); t.renameTo(File(carpeta, DATOS))
    }
    fun borrar() { carpeta.deleteRecursively() }

    companion object {
        private const val DATOS = "datos.json"
        private fun raiz(ctx: Context) = File(ctx.noBackupFilesDir, "medios")
        private fun bloques(l: List<Bloque>) = JSONArray().also { a -> l.forEach { b -> a.put(JSONObject().put("a", b.desde).put("z", b.hasta).put("t", b.texto).put("p", JSONArray(b.inicios.toList()))) } }
        private fun bloques(a: JSONArray) = List(a.length()) { i -> a.getJSONObject(i).let { o -> val p = o.getJSONArray("p"); Bloque(o.getLong("a"), o.getLong("z"), o.getString("t"), LongArray(p.length()) { p.getLong(it) }) } }

        /** Lo que está abierto en pantalla y lo que se está transcribiendo es el mismo objeto. */
        private val vivos = java.util.concurrent.ConcurrentHashMap<String, Proyecto>()

        fun nuevo(ctx: Context, titulo: String, origen: Uri, esVideo: Boolean) = Proyecto(File(raiz(ctx), UUID.randomUUID().toString().take(12))).apply { this.titulo = titulo; this.origen = origen; this.esVideo = esVideo; fecha = System.currentTimeMillis(); guardar(); vivos[id] = this }
        fun abrir(ctx: Context, id: String): Proyecto? = vivos[id] ?: leer(File(raiz(ctx), File(id).name))?.also { vivos[id] = it }
        fun todos(ctx: Context): List<Proyecto> = (raiz(ctx).listFiles() ?: emptyArray()).mapNotNull { abrir(ctx, it.name) }.sortedByDescending { it.fecha }
        fun olvidar(p: Proyecto) { vivos.remove(p.id); p.borrar() }

        private fun leer(d: File): Proyecto? = runCatching {
            val j = JSONObject(File(d, DATOS).readText())
            Proyecto(d).apply {
                titulo = j.getString("titulo"); origen = Uri.parse(j.getString("origen")); esVideo = j.getBoolean("video"); parado = j.optBoolean("parado"); fecha = j.getLong("fecha"); duracionMs = j.getLong("duracion"); hechoMs = j.getLong("hecho"); listo = j.getBoolean("listo"); falla = j.optString("falla"); estilo = Estilo.de(j.optJSONObject("estilo"))
                palabras = j.getJSONArray("palabras").let { a -> List(a.length() / 3) { Palabra(a.getString(it * 3), a.getLong(it * 3 + 1), a.getLong(it * 3 + 2)) } }
                parrafos = j.optJSONArray("parrafos")?.let { bloques(it) }; letreros = j.optJSONArray("letreros")?.let { bloques(it) }
            }
        }.getOrNull()
    }
}
