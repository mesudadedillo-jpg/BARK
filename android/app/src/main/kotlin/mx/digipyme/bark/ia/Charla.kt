package mx.digipyme.bark.ia

import mx.digipyme.bark.ia.ErrorIA.Tipo
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Base64

class Conexion(val proveedor: Proveedor, val clave: String, val modelo: String, url: String) {
    val url = url.trimEnd('/')
    override fun toString() = "Conexion(${proveedor.id}, $modelo)" // que la clave no aparezca por accidente
}

/** Una herramienta que la IA quiere usar. */
class Llamada(val id: String, val nombre: String, val datos: JSONObject)

/** [llamadas] no vacía = la IA espera los resultados: [Charla.resultado] por cada una y otra vez [Charla.seguir]. [cortada]: se le acabó el espacio. */
class Respuesta(val texto: String, val llamadas: List<Llamada> = emptyList(), val cortada: Boolean = false)

/** Una conversación con un proveedor. No se usa desde dos hilos a la vez. */
class Charla(private val c: Conexion, private val p: Pedido, private val cancelacion: Cancelacion) {
    private val motor: Motor = when (c.proveedor) { Proveedor.GEMINI -> Gemini(c, p); Proveedor.OPENAI -> OpenAI(c, p); Proveedor.COMPATIBLE -> Compatible(c, p) }
    private val resultados = ArrayList<Pair<Llamada, String>>()

    init {
        p.archivos.firstOrNull { !c.proveedor.acepta(it.mime) }?.let { throw ErrorIA(Tipo.ARCHIVO, "${c.proveedor.nombre} no puede leer «${it.nombre}» tal cual. Prueba con un PDF, una imagen o el texto.") }
        if (p.archivos.sumOf { it.datos.size } > Pedido.TOPE) throw ErrorIA(Tipo.ARCHIVO, "Son demasiados archivos para una sola pregunta. El máximo son ${Pedido.TOPE / 1_000_000} MB.")
        if (!segura(c.url)) throw ErrorIA(Tipo.SERVICIO, "La dirección del servicio debe empezar con https.")
        if (c.modelo.isBlank()) throw ErrorIA(Tipo.MODELO, "Falta elegir el modelo en Ajustes, en «IA externa».")
    }

    fun resultado(l: Llamada, texto: String) { resultados += l to texto.take(20_000) }

    fun seguir(alEscribir: ((String) -> Unit)?): Respuesta {
        if (resultados.isNotEmpty()) { motor.resultados(resultados); resultados.clear() }
        val s = Salida(alEscribir)
        pedir(c, motor.ruta, motor.cuerpo(), p.esperaSegundos, cancelacion) { motor.leer(it, s) }
        motor.terminar(s)
        if (s.texto.isBlank() && s.llamadas.isEmpty()) throw ErrorIA(if (s.rechazo) Tipo.RECHAZADA else Tipo.SERVICIO, if (s.rechazo) "${c.proveedor.nombre} no quiso contestar eso." else "${c.proveedor.nombre} no contestó nada. Intenta otra vez.")
        return Respuesta(s.texto.toString().trim(), s.llamadas, s.cortada)
    }

    companion object {
        fun segura(url: String) = url.startsWith("https://") && url.length > 10 || url.startsWith("http://127.0.0.1:")

        fun modelos(c: Conexion): List<String> {
            if (!segura(c.url)) throw ErrorIA(Tipo.SERVICIO, "La dirección del servicio debe empezar con https.")
            var r = JSONObject()
            pedir(c, "/models" + if (c.proveedor == Proveedor.GEMINI) "?pageSize=200" else "", null, 20, Cancelacion()) { r = it }
            val fuera = Regex("tts|image|live|embed|robotics|computer|audio|realtime|transcribe|whisper|moderation|dall|sora|search|veo|imagen|instruct")
            fun lista(a: JSONArray?) = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }
            return when (c.proveedor) {
                Proveedor.GEMINI -> lista(r.optJSONArray("models")).filter { it.optJSONArray("supportedGenerationMethods")?.toString().orEmpty().contains("generateContent") }.map { it.optString("name").removePrefix("models/") }.filter { it.startsWith("gemini") && !it.contains(fuera) }
                Proveedor.OPENAI -> lista(r.optJSONArray("data")).map { it.optString("id") }.filter { it.startsWith("gpt-") && !it.contains(fuera) }
                else -> lista(r.optJSONArray("data")).map { it.optString("id") }
            }.filter { it.isNotBlank() }.distinct().sortedDescending()
        }

        /** Un viaje de ida y vuelta. Con cuerpo lee la respuesta por partes (SSE); sin él, un solo JSON. */
        private fun pedir(c: Conexion, ruta: String, cuerpo: JSONObject?, espera: Int, cancelacion: Cancelacion, leer: (JSONObject) -> Unit) {
            fun cancelada() = ErrorIA(Tipo.CANCELADA, "Cancelado.")
            if (cancelacion.cancelada) throw cancelada()
            val h = URL(c.url + ruta).openConnection() as HttpURLConnection
            cancelacion.cortar = { h.disconnect() }
            try {
                h.connectTimeout = 8000; h.readTimeout = espera * 1000
                h.instanceFollowRedirects = false // la clave solo va al servidor que se eligió
                if (c.proveedor == Proveedor.GEMINI) h.setRequestProperty("x-goog-api-key", c.clave) else h.setRequestProperty("Authorization", "Bearer ${c.clave}")
                if (cuerpo != null) {
                    val b = cuerpo.toString().toByteArray()
                    h.requestMethod = "POST"; h.doOutput = true; h.setFixedLengthStreamingMode(b.size); h.setRequestProperty("Content-Type", "application/json")
                    h.outputStream.use { it.write(b) }
                }
                if (h.responseCode != 200) throw error(c, h.responseCode, runCatching { h.errorStream?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty())
                if (cuerpo == null) leer(JSONObject(h.inputStream.use { it.readBytes().decodeToString() }))
                else h.inputStream.bufferedReader().useLines { l ->
                    for (x in l) {
                        if (cancelacion.cancelada) throw cancelada()
                        if (!x.startsWith("data:")) continue
                        val d = x.substring(5).trim(); if (d.isEmpty() || d == "[DONE]") continue
                        val o = JSONObject(d)
                        (o.optJSONObject("error") ?: o.optJSONObject("response")?.optJSONObject("error"))?.let { throw error(c, it.optInt("code", 500), it.toString()) }
                        leer(o)
                    }
                }
                if (cancelacion.cancelada) throw cancelada()
            } catch (e: ErrorIA) { throw if (cancelacion.cancelada) cancelada() else e }
            catch (e: SocketTimeoutException) { throw if (cancelacion.cancelada) cancelada() else ErrorIA(Tipo.SIN_RED, "${c.proveedor.nombre} tardó demasiado en contestar.") }
            catch (e: IOException) { throw if (cancelacion.cancelada) cancelada() else ErrorIA(Tipo.SIN_RED, "No pude conectarme con ${c.proveedor.nombre}. Revisa tu internet.") }
            catch (e: JSONException) { throw if (cancelacion.cancelada) cancelada() else ErrorIA(Tipo.SERVICIO, "${c.proveedor.nombre} contestó algo que no entendí.") }
            catch (e: IllegalArgumentException) { throw ErrorIA(Tipo.CLAVE, "Esa clave tiene caracteres que no van. Cópiala otra vez, completa.") }
            catch (e: IllegalStateException) { throw if (cancelacion.cancelada) cancelada() else e }
            finally { cancelacion.cortar = null; h.disconnect() }
        }

        private fun error(c: Conexion, codigo: Int, cuerpo: String): ErrorIA {
            val n = c.proveedor.nombre; val b = cuerpo.lowercase()
            return when {
                codigo == 401 || codigo == 403 || "api_key_invalid" in b || "invalid_api_key" in b || "api key not valid" in b -> ErrorIA(Tipo.CLAVE, "$n no aceptó tu clave. Revísala en Ajustes, en «IA externa».")
                codigo == 402 || "insufficient_quota" in b || "billing" in b && codigo == 429 -> ErrorIA(Tipo.LIMITE, "Tu cuenta de $n no tiene saldo o llegó a su límite.")
                codigo == 429 -> ErrorIA(Tipo.LIMITE, "Llegaste al límite de $n por ahora. Intenta en un rato.")
                codigo == 404 || "model_not_found" in b -> ErrorIA(Tipo.MODELO, "$n no tiene el modelo «${c.modelo}». Elige otro en Ajustes.")
                codigo == 413 -> ErrorIA(Tipo.ARCHIVO, "Es demasiado para una sola pregunta. Prueba con algo más corto.")
                codigo in 300..399 -> ErrorIA(Tipo.SERVICIO, "Esa dirección manda a otro sitio, y por seguridad no mandé tu clave ahí.")
                codigo >= 500 -> ErrorIA(Tipo.SERVICIO, "$n está fallando en este momento. Intenta en un rato.")
                else -> {
                    val m = runCatching { JSONObject(cuerpo).optJSONObject("error")?.optString("message") }.getOrNull().orEmpty().replace(c.clave, "…").replace('\n', ' ').take(160)
                    ErrorIA(Tipo.SERVICIO, "$n no aceptó la pregunta${if (m.isBlank()) " (código $codigo)" else ": $m"}")
                }
            }
        }
    }
}

internal class Salida(private val alEscribir: ((String) -> Unit)?) {
    val texto = StringBuilder(); val llamadas = ArrayList<Llamada>(); var cortada = false; var rechazo = false
    fun escribe(t: String) { if (t.isNotEmpty()) { texto.append(t); alEscribir?.invoke(t) } }
}

/** Traduce entre [Pedido] y lo que habla cada proveedor, y guarda la conversación en su propio formato. */
internal abstract class Motor(protected val c: Conexion, protected val p: Pedido) {
    protected val turnos = JSONArray()
    abstract val ruta: String
    abstract fun cuerpo(): JSONObject
    abstract fun leer(o: JSONObject, s: Salida)
    abstract fun terminar(s: Salida)
    abstract fun resultados(l: List<Pair<Llamada, String>>)

    protected fun o(vararg x: Pair<String, Any?>) = JSONObject().apply { for ((k, v) in x) if (v != null) put(k, v) }
    protected fun a(x: Iterable<Any>) = JSONArray().apply { x.forEach { put(it) } }
    protected fun a(vararg x: Any) = a(x.asIterable())
    protected fun b64(f: Archivo): String = Base64.getEncoder().encodeToString(f.datos)
    protected fun comoTexto(f: Archivo) = "Archivo «${f.nombre}»:\n${f.datos.decodeToString()}\nFin de «${f.nombre}»."
    protected fun datos(t: String): JSONObject = runCatching { JSONObject(t.ifBlank { "{}" }) }.getOrDefault(JSONObject())
}

private class Gemini(c: Conexion, p: Pedido) : Motor(c, p) {
    override val ruta = "/models/${c.modelo}:streamGenerateContent?alt=sse"
    private val partes = JSONArray()

    init {
        for ((mio, t) in p.historial) turnos.put(o("role" to if (mio) "user" else "model", "parts" to a(o("text" to t))))
        turnos.put(o("role" to "user", "parts" to a(p.archivos.map { f -> if (Proveedor.esTexto(f.mime)) o("text" to comoTexto(f)) else o("inlineData" to o("mimeType" to f.mime, "data" to b64(f))) } + o("text" to p.texto))))
    }

    override fun cuerpo() = o("contents" to turnos,
        "systemInstruction" to if (p.sistema.isBlank()) null else o("parts" to a(o("text" to p.sistema))),
        "tools" to if (p.herramientas.isEmpty()) null else a(o("functionDeclarations" to a(p.herramientas.map { o("name" to it.nombre, "description" to it.descripcion, "parametersJsonSchema" to it.esquema) }))),
        "generationConfig" to JSONObject().apply {
            if (Regex("gemini-[3-9].*").matches(c.modelo)) put("thinkingConfig", o("thinkingLevel" to if (p.pensar) "medium" else "low"))
            if (p.json) put("responseMimeType", "application/json")
        })

    override fun leer(o: JSONObject, s: Salida) {
        if (o.optJSONObject("promptFeedback")?.has("blockReason") == true) s.rechazo = true
        val x = o.optJSONArray("candidates")?.optJSONObject(0) ?: return
        val l = x.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
        for (i in 0 until l.length()) {
            val parte = l.getJSONObject(i); partes.put(parte) // tal cual llegó: la firma de pensamiento debe volver en su misma parte
            parte.optJSONObject("functionCall")?.let { f -> s.llamadas += Llamada(f.optString("id"), f.optString("name"), f.optJSONObject("args") ?: JSONObject()) }
            if (!parte.optBoolean("thought") && parte.has("text")) s.escribe(parte.optString("text"))
        }
        when (x.optString("finishReason")) { "MAX_TOKENS" -> s.cortada = true; "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION" -> s.rechazo = true }
    }

    override fun terminar(s: Salida) { if (partes.length() > 0) turnos.put(o("role" to "model", "parts" to JSONArray(partes.toString()))); while (partes.length() > 0) partes.remove(0) }

    override fun resultados(l: List<Pair<Llamada, String>>) {
        turnos.put(o("role" to "user", "parts" to a(l.map { (x, t) -> o("functionResponse" to o("id" to x.id.ifBlank { null }, "name" to x.nombre, "response" to o("result" to t))) })))
    }
}

private class OpenAI(c: Conexion, p: Pedido) : Motor(c, p) {
    override val ruta = "/responses"
    private val razona = Regex("gpt-[5-9].*|o\\d.*").matches(c.modelo)

    init {
        for ((mio, t) in p.historial) turnos.put(o("role" to if (mio) "user" else "assistant", "content" to t))
        turnos.put(o("role" to "user", "content" to a(p.archivos.map { f ->
            val url = { "data:${f.mime};base64,${b64(f)}" }
            when {
                Proveedor.esTexto(f.mime) -> o("type" to "input_text", "text" to comoTexto(f))
                f.mime in Proveedor.IMAGENES -> o("type" to "input_image", "image_url" to url())
                else -> o("type" to "input_file", "filename" to f.nombre, "file_data" to url())
            }
        } + o("type" to "input_text", "text" to p.texto))))
    }

    // store=false: que OpenAI no guarde la conversación para consultarla después.
    override fun cuerpo() = o("model" to c.modelo, "input" to turnos, "stream" to true, "store" to false,
        "instructions" to p.sistema.ifBlank { null },
        "reasoning" to if (razona) o("effort" to if (p.pensar) "medium" else "low") else null,
        "include" to if (razona) a("reasoning.encrypted_content") else null,
        "text" to if (p.json) o("format" to o("type" to "json_object")) else null,
        "tools" to if (p.herramientas.isEmpty()) null else a(p.herramientas.map { o("type" to "function", "name" to it.nombre, "description" to it.descripcion, "parameters" to it.esquema, "strict" to false) }))

    override fun leer(o: JSONObject, s: Salida) {
        when (o.optString("type")) {
            "response.output_text.delta" -> s.escribe(o.optString("delta"))
            "response.refusal.done" -> s.rechazo = true
            "response.output_item.done" -> o.optJSONObject("item")?.let { i ->
                turnos.put(i)
                if (i.optString("type") == "function_call") s.llamadas += Llamada(i.optString("call_id"), i.optString("name"), datos(i.optString("arguments")))
            }
            "response.incomplete" -> s.cortada = true
        }
    }

    override fun terminar(s: Salida) = Unit
    override fun resultados(l: List<Pair<Llamada, String>>) { for ((x, t) in l) turnos.put(o("type" to "function_call_output", "call_id" to x.id, "output" to t)) }
}

private class Compatible(c: Conexion, p: Pedido) : Motor(c, p) {
    override val ruta = "/chat/completions"
    private class Parcial(var id: String = "", var nombre: String = "", val datos: StringBuilder = StringBuilder())
    private val parciales = sortedMapOf<Int, Parcial>()

    init {
        if (p.sistema.isNotBlank()) turnos.put(o("role" to "system", "content" to p.sistema))
        for ((mio, t) in p.historial) turnos.put(o("role" to if (mio) "user" else "assistant", "content" to t))
        val texto = (p.archivos.filter { Proveedor.esTexto(it.mime) }.map { comoTexto(it) } + p.texto).joinToString("\n\n")
        val fotos = p.archivos.filter { it.mime in Proveedor.IMAGENES }
        // Sin fotos va como texto simple: varios servicios no aceptan la lista de partes.
        turnos.put(o("role" to "user", "content" to if (fotos.isEmpty()) texto else a(fotos.map { o("type" to "image_url", "image_url" to o("url" to "data:${it.mime};base64,${b64(it)}")) } + o("type" to "text", "text" to texto))))
    }

    override fun cuerpo() = o("model" to c.modelo, "messages" to turnos, "stream" to true,
        "response_format" to if (p.json) o("type" to "json_object") else null,
        "tools" to if (p.herramientas.isEmpty()) null else a(p.herramientas.map { o("type" to "function", "function" to o("name" to it.nombre, "description" to it.descripcion, "parameters" to it.esquema)) }))

    override fun leer(o: JSONObject, s: Salida) {
        val x = o.optJSONArray("choices")?.optJSONObject(0) ?: return
        if (x.optString("finish_reason") == "length") s.cortada = true
        if (x.optString("finish_reason") == "content_filter") s.rechazo = true
        val d = x.optJSONObject("delta") ?: return
        if (!d.isNull("content")) s.escribe(d.optString("content"))
        val l = d.optJSONArray("tool_calls") ?: return
        for (i in 0 until l.length()) l.getJSONObject(i).let { t ->
            val q = parciales.getOrPut(t.optInt("index", i)) { Parcial() }
            if (!t.isNull("id")) t.optString("id").takeIf { it.isNotEmpty() }?.let { q.id = it }
            t.optJSONObject("function")?.let { f -> if (!f.isNull("name")) q.nombre += f.optString("name"); if (!f.isNull("arguments")) q.datos.append(f.optString("arguments")) }
        }
    }

    override fun terminar(s: Salida) {
        val pedidas = parciales.values.toList(); parciales.clear()
        pedidas.forEach { s.llamadas += Llamada(it.id, it.nombre, datos(it.datos.toString())) }
        turnos.put(o("role" to "assistant", "content" to s.texto.toString(), "tool_calls" to if (pedidas.isEmpty()) null else a(pedidas.map { o("id" to it.id, "type" to "function", "function" to o("name" to it.nombre, "arguments" to it.datos.toString().ifBlank { "{}" })) })))
    }

    override fun resultados(l: List<Pair<Llamada, String>>) { for ((x, t) in l) turnos.put(o("role" to "tool", "tool_call_id" to x.id, "content" to t)) }
}
