package mx.digipyme.bark.cerebro

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.audio.Modelos
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.security.SecureRandom

/**
 * El modelo de lenguaje corre en un proceso aparte (llama.cpp) dentro del mismo teléfono.
 * Si Android lo mata por memoria, Bark sigue vivo y lo vuelve a abrir. Solo acepta conexiones
 * del propio teléfono con una clave al azar que cambia en cada arranque.
 */
class ModeloLocal(private val ctx: Context, private val ajustes: Ajustes) {
    private var proceso: Process? = null
    private var puerto = 0
    private var clave = ""
    private var cargado = ""
    @Volatile private var conexion: HttpURLConnection? = null
    @Volatile private var cancelado = false
    private val reloj = Handler(HandlerThread("bark-modelo").apply { start() }.looper)
    private val soltar = Runnable { cerrar() }

    fun modelo(): Catalogo.Modelo? = Catalogo.porClave(ajustes.modelo)?.takeIf { Catalogo.descargado(ctx, it) }
        ?: Catalogo.TODOS.firstOrNull { Catalogo.descargado(ctx, it) }
    val disponible get() = modelo() != null && File(ctx.applicationInfo.nativeLibraryDir, EJECUTABLE).isFile

    /** Ya está en memoria y contesta sin la espera de cargarlo. */
    val despierto get() = proceso?.isAlive == true && cargado.isNotEmpty()

    @Synchronized
    fun abrir() {
        val m = modelo() ?: throw IllegalStateException("No hay modelo descargado.")
        if (proceso?.isAlive == true && cargado == m.clave) return
        cerrar()
        puerto = ServerSocket(0).use { it.localPort }
        clave = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val libs = ctx.applicationInfo.nativeLibraryDir
        val hilos = Modelos.nucleosRapidos.toString()
        val p = ProcessBuilder("$libs/$EJECUTABLE", "-m", Catalogo.archivo(ctx, m).path, "--host", "127.0.0.1", "--port", "$puerto",
            "-c", "3072", "-np", "1", "-t", hilos, "-tb", hilos, "-b", "256", "-ub", "128", "--cache-ram", "0", "--reasoning", "off",
            "--no-ui", "--no-slots", "--slot-save-path", prefijos.path + "/", "--offline", "--no-warmup", "--threads-http", "2")
            .directory(ctx.cacheDir).redirectErrorStream(true)
        p.environment()["LD_LIBRARY_PATH"] = libs
        p.environment()["LLAMA_API_KEY"] = clave // por el entorno: los argumentos los puede ver cualquiera
        val nuevo = p.start(); proceso = nuevo
        Thread { runCatching { nuevo.inputStream.bufferedReader().forEachLine { if ("error" in it.lowercase()) Log.w("BarkModelo", it) } } }.apply { isDaemon = true }.start()
        val limite = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < limite) {
            if (!nuevo.isAlive) throw IllegalStateException("El modelo no pudo abrir (código ${nuevo.exitValue()}).")
            val listo = runCatching { (URL("http://127.0.0.1:$puerto/health").openConnection() as HttpURLConnection).run { connectTimeout = 500; readTimeout = 1500; responseCode == 200 } }.getOrDefault(false)
            if (listo) { cargado = m.clave; runCatching { prepararPrefijo(m) }.onFailure { Log.w("BarkModelo", "prefijo", it) }; programarCierre(); return }
            Thread.sleep(200)
        }
        cerrar(); throw IllegalStateException("El modelo tardó demasiado en abrir.")
    }

    private val prefijos get() = File(ctx.cacheDir, "prefijo").apply { mkdirs() }

    /**
     * Leer las instrucciones y los ejemplos tarda bastante en un teléfono, y siempre son iguales.
     * La primera vez se guarda el modelo «ya leído»; después se recupera en un momento.
     */
    private fun prepararPrefijo(m: Catalogo.Modelo) {
        val nombre = "${m.clave}-${Integer.toHexString(Cerebro.PREFIJO.hashCode())}.bin"
        val archivo = File(prefijos, nombre)
        if (archivo.isFile && pedir("/slots/0?action=restore", JSONObject().put("filename", nombre)) == 200) return
        prefijos.listFiles()?.forEach { it.delete() }
        pedir("/v1/chat/completions", JSONObject().put("max_tokens", 1).put("cache_prompt", true).put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            .put("messages", mensajes(Cerebro.PREFIJO + ("user" to "hola"))))
        if (pedir("/slots/0?action=save", JSONObject().put("filename", nombre)) != 200) archivo.delete()
    }

    private fun mensajes(l: List<Pair<String, String>>) = JSONArray(l.map { JSONObject().put("role", it.first).put("content", it.second) })

    private fun pedir(ruta: String, cuerpo: JSONObject): Int {
        val c = URL("http://127.0.0.1:$puerto$ruta").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 3000; c.readTimeout = 120_000
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer $clave")
            c.outputStream.use { it.write(cuerpo.toString().toByteArray()) }
            return c.responseCode.also { runCatching { c.inputStream.readBytes() } }
        } finally { c.disconnect() }
    }

    @Synchronized
    fun cerrar() { proceso?.destroy(); proceso = null; cargado = "" }

    fun cancelar() { cancelado = true; runCatching { conexion?.disconnect() } }

    /** Sin uso por un rato, se cierra: así no ocupa memoria ni batería mientras Bark solo escucha. */
    private fun programarCierre() { reloj.removeCallbacks(soltar); reloj.postDelayed(soltar, OCIO_MS) }

    /** Conversa y entrega el texto conforme se escribe. Devuelve la respuesta completa. */
    fun conversar(mensajes: List<Pair<String, String>>, alEscribir: (String) -> Unit): String {
        cancelado = false
        abrir()
        reloj.removeCallbacks(soltar)
        val cuerpo = JSONObject().put("stream", true).put("max_tokens", 220).put("temperature", 0.3).put("top_p", 0.9).put("repeat_penalty", 1.02)
            .put("cache_prompt", true).put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            .put("messages", mensajes(mensajes))
        val c = URL("http://127.0.0.1:$puerto/v1/chat/completions").openConnection() as HttpURLConnection
        conexion = c
        val todo = StringBuilder()
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 3000; c.readTimeout = 120_000
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer $clave")
            c.outputStream.use { it.write(cuerpo.toString().toByteArray()) }
            if (c.responseCode != 200) throw IllegalStateException("El modelo respondió ${c.responseCode}.")
            c.inputStream.bufferedReader().useLines { lineas ->
                for (l in lineas) {
                    if (cancelado) break
                    if (!l.startsWith("data: ") || l == "data: [DONE]") continue
                    val o = JSONObject(l.substring(6))
                    o.optJSONObject("timings")?.let { t -> if (t.optInt("predicted_n") > 8) ajustes.velocidadModelo = t.optDouble("predicted_per_second").toFloat() }
                    val parte = o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")?.let { if (it.isNull("content")) "" else it.optString("content") }.orEmpty()
                    if (parte.isNotEmpty()) { todo.append(parte); alEscribir(parte) }
                }
            }
        } catch (e: Exception) { if (!cancelado) throw e }
        finally { c.disconnect(); conexion = null; programarCierre() }
        return todo.toString().replace(Regex("(?s)<think>.*?(</think>|$)"), "").trim()
    }

    companion object {
        const val EJECUTABLE = "libllama-server.so"
        private const val OCIO_MS = 6 * 60_000L
    }
}
