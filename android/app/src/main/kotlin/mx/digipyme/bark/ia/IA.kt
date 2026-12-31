package mx.digipyme.bark.ia

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import mx.digipyme.bark.Ajustes
import org.json.JSONObject

/**
 * La IA externa es opcional: Bark funciona igual sin ella. Solo sale lo que va dentro del [Pedido]
 * (el texto y los archivos que la persona eligió), directo del teléfono al proveedor que ella configuró.
 *
 * Uso, siempre fuera del hilo de la pantalla:
 * ```
 * val ia = IA(ctx)
 * if (!ia.lista) … // ofrecer Ajustes
 * val cancelar = Cancelacion()
 * try { val texto = ia.pedir(Pedido("Resume esto", archivos = listOf(archivo)), cancelar) { parte -> … } }
 * catch (e: ErrorIA) { mostrar(e.message) } // ya viene en español y sin datos de la clave
 * ```
 */
class IA(private val ctx: Context) {
    private val ajustes = Ajustes(ctx)
    private val claves = Claves(ctx)

    val proveedor get() = Proveedor.de(ajustes.iaProveedor)
    val conClave get() = claves.tiene(proveedor.id)
    /** Hay clave y la persona la dejó encendida. */
    val lista get() = ajustes.iaActiva && conClave

    private fun conexion(p: Proveedor = proveedor): Conexion {
        val clave = claves.leer(p.id) ?: throw ErrorIA(ErrorIA.Tipo.SIN_CLAVE, "Falta tu clave de ${p.nombre}. Ponla en Ajustes, en «IA externa».")
        return Conexion(p, clave, ajustes.iaModelo(p).ifBlank { p.modelo }, if (p == Proveedor.COMPATIBLE) ajustes.iaUrl else p.url)
    }

    /** Lo que ese proveedor sabe leer tal cual. Lo demás hay que mandarlo como texto. */
    fun acepta(mime: String) = proveedor.acepta(mime)

    /** Pregunta y devuelve la respuesta completa. [alEscribir] recibe el texto conforme llega. */
    fun pedir(p: Pedido, cancelacion: Cancelacion = Cancelacion(), alEscribir: ((String) -> Unit)? = null): String = charla(p, cancelacion).seguir(alEscribir).texto

    /** Para cuando la IA puede pedir herramientas: ver [Charla]. */
    fun charla(p: Pedido, cancelacion: Cancelacion = Cancelacion()): Charla {
        if (!ajustes.iaActiva) throw ErrorIA(ErrorIA.Tipo.SIN_CLAVE, "La IA externa está apagada en Ajustes.")
        return Charla(conexion(), p, cancelacion)
    }

    fun modelos(): List<String> = Charla.modelos(conexion())

    /** Comprueba la clave con una pregunta mínima, aunque el interruptor esté apagado. */
    fun probar(): String = Charla(conexion(), Pedido("Contesta solo: listo", esperaSegundos = 40), Cancelacion()).seguir(null).texto

    companion object {
        /** Lee un archivo elegido por la persona, con tope para no llenar la memoria. */
        fun archivo(ctx: Context, uri: Uri, mime: String? = null): Archivo {
            var nombre = uri.lastPathSegment?.substringAfterLast('/') ?: "archivo"
            runCatching { ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0)?.let { n -> nombre = n } } }
            val datos = ctx.contentResolver.openInputStream(uri)?.use { e ->
                val s = java.io.ByteArrayOutputStream(); val b = ByteArray(64 * 1024)
                while (true) { val n = e.read(b); if (n < 0) break; s.write(b, 0, n); if (s.size() > Pedido.TOPE) throw ErrorIA(ErrorIA.Tipo.ARCHIVO, "«$nombre» es muy grande para mandarlo. El máximo son ${Pedido.TOPE / 1_000_000} MB.") }
                s.toByteArray()
            } ?: throw ErrorIA(ErrorIA.Tipo.ARCHIVO, "No pude abrir «$nombre».")
            return Archivo(nombre, mime ?: ctx.contentResolver.getType(uri) ?: "application/octet-stream", datos)
        }
    }
}

enum class Proveedor(val id: String, val nombre: String, val modelo: String, val url: String, val paginaClave: String) {
    GEMINI("gemini", "Gemini", "gemini-3.8-flash", "https://generativelanguage.googleapis.com/v1beta", "https://aistudio.google.com/apikey"),
    OPENAI("openai", "OpenAI", "gpt-6.1-terra", "https://api.openai.com/v1", "https://platform.openai.com/api-keys"),
    /** Cualquier servicio que hable como OpenAI: Groq, OpenRouter, Mistral, un servidor propio… */
    COMPATIBLE("compatible", "Otro servicio", "", "", "");

    fun acepta(mime: String): Boolean {
        val m = mime.lowercase()
        if (esTexto(m) || m in IMAGENES) return true
        return when (this) {
            GEMINI -> m == "application/pdf" || m.startsWith("audio/")
            OPENAI -> m == "application/pdf" || m in OFICINA
            COMPATIBLE -> false
        }
    }

    companion object {
        fun de(id: String) = entries.firstOrNull { it.id == id } ?: GEMINI
        val IMAGENES = setOf("image/png", "image/jpeg", "image/webp")
        private val OFICINA = setOf("application/msword", "application/rtf", "application/vnd.oasis.opendocument.text", "application/vnd.ms-excel", "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.openxmlformats-officedocument.presentationml.presentation")
        fun esTexto(m: String) = m.startsWith("text/") || m in setOf("application/json", "application/xml", "application/csv", "application/x-yaml", "application/javascript")
    }
}

class Archivo(val nombre: String, val mime: String, val datos: ByteArray)

/** Lo que la IA puede usar. [esquema]: JSON Schema de los parámetros. */
class Herramienta(val nombre: String, val descripcion: String, val esquema: JSONObject)

/**
 * Todo lo que va a salir del teléfono en una pregunta.
 * [historial]: turnos anteriores; true = lo dijo la persona. [json]: la respuesta debe ser JSON.
 * [pensar]: que se tome más tiempo, para documentos y tareas largas.
 */
class Pedido(
    val texto: String,
    val sistema: String = "",
    val archivos: List<Archivo> = emptyList(),
    val historial: List<Pair<Boolean, String>> = emptyList(),
    val herramientas: List<Herramienta> = emptyList(),
    val json: Boolean = false,
    val pensar: Boolean = false,
    val esperaSegundos: Int = 90,
) { companion object { const val TOPE = 15_000_000 } }

/** Se puede cancelar desde cualquier hilo; la pregunta en curso termina con [ErrorIA.Tipo.CANCELADA]. */
class Cancelacion {
    @Volatile var cancelada = false; private set
    @Volatile internal var cortar: (() -> Unit)? = null
    fun cancelar() { cancelada = true; val c = cortar ?: return; Thread { runCatching { c() } }.start() }
}

/** El mensaje se puede mostrar o decir tal cual: está en español y nunca lleva la clave. */
class ErrorIA(val tipo: Tipo, mensaje: String) : Exception(mensaje) {
    enum class Tipo { SIN_CLAVE, CLAVE, LIMITE, SIN_RED, MODELO, ARCHIVO, RECHAZADA, SERVICIO, CANCELADA }
}
