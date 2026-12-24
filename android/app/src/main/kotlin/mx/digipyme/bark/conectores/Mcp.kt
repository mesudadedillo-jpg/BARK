package mx.digipyme.bark.conectores

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** El mensaje ya viene en español y sin el permiso adentro. */
class ErrorMcp(val tipo: Tipo, mensaje: String, /** La cabecera WWW-Authenticate, para saber dónde se pide permiso. */ val reto: String = "") : Exception(mensaje) { enum class Tipo { PERMISO, SIN_RED, SERVICIO } }

/**
 * Cliente de MCP por HTTP: el idioma con el que Notion, Linear, GitHub y muchos otros dejan que un asistente use sus herramientas.
 * Prueba primero la versión 2026-07-28 (sin saludo) y, si el servidor es anterior, la 2025-11-25 (con saludo y sesión).
 */
class Mcp(private val url: String, private val nombre: String, private val permiso: () -> String?) {
    /** [soloLee] lo dice el propio servicio; todo lo demás se pregunta. [cabeceras]: parámetro → nombre de la cabecera donde también va. */
    class Util(val nombre: String, val titulo: String, val descripcion: String, val esquema: JSONObject, val soloLee: Boolean, val cabeceras: Map<String, String> = emptyMap()) {
        fun json(): JSONObject = JSONObject().put("n", nombre).put("t", titulo).put("d", descripcion).put("e", esquema).put("l", soloLee).put("c", JSONObject(cabeceras))
        companion object { fun de(o: JSONObject) = Util(o.getString("n"), o.getString("t"), o.getString("d"), o.getJSONObject("e"), o.getBoolean("l"), o.optJSONObject("c")?.let { c -> c.keys().asSequence().associateWith { c.getString(it) } } ?: emptyMap()) }
    }
    class Resultado(val texto: String, val fallo: Boolean)

    private var viejo: Boolean? = null; private var sesion: String? = null; private var version = NUEVA; private var n = 0

    fun herramientas(): List<Util> {
        val l = ArrayList<Util>(); var sigue: String? = null; var vueltas = 0
        do {
            val r = llamar("tools/list", JSONObject().apply { sigue?.let { put("cursor", it) } }); val a = r.optJSONArray("tools") ?: JSONArray()
            for (i in 0 until a.length()) leer(a.optJSONObject(i) ?: continue)?.let { l += it }
            sigue = r.optString("nextCursor").ifEmpty { null }
        } while (sigue != null && ++vueltas < 20 && l.size < 300)
        return l
    }

    fun usar(u: Util, datos: JSONObject): Resultado {
        val c = u.cabeceras.mapNotNull { (p, h) -> datos.opt(p)?.takeIf { it != JSONObject.NULL }?.let { "Mcp-Param-$h" to cabecera(it.toString()) } }.toMap()
        val r = llamar("tools/call", JSONObject().put("name", u.nombre).put("arguments", datos), mapOf("Mcp-Name" to cabecera(u.nombre)) + c)
        if (r.optString("resultType") == "input_required") return Resultado("$nombre pide más datos para seguir, y eso todavía no lo sé hacer desde aquí.", true)
        val b = StringBuilder(); val a = r.optJSONArray("content") ?: JSONArray()
        for (i in 0 until a.length()) { val x = a.optJSONObject(i) ?: continue
            when (x.optString("type")) { "text" -> b.append(x.optString("text")).append('\n'); "resource" -> b.append(x.optJSONObject("resource")?.optString("text").orEmpty()).append('\n'); "resource_link" -> b.append(x.optString("title", x.optString("name"))).append(": ").append(x.optString("uri")).append('\n'); else -> b.append("(${x.optString("type")})\n") } }
        if (b.isBlank()) r.opt("structuredContent")?.let { b.append(it) }
        return Resultado(b.toString().trim().ifEmpty { "Listo." }, r.optBoolean("isError"))
    }

    // ------------------------------------------------------------ el viaje
    private fun llamar(metodo: String, p: JSONObject, extra: Map<String, String> = emptyMap()): JSONObject {
        if (viejo == null || viejo == false) {
            val meta = JSONObject().put("io.modelcontextprotocol/protocolVersion", NUEVA).put("io.modelcontextprotocol/clientInfo", QUIEN()).put("io.modelcontextprotocol/clientCapabilities", JSONObject())
            val r = mandar(metodo, JSONObject(p.toString()).put("_meta", meta), mapOf("MCP-Protocol-Version" to NUEVA, "Mcp-Method" to metodo) + extra)
            if (r.ok) { viejo = false; return r.resultado() }
            val e = r.error
            // Un servidor nuevo contesta con sus propios códigos; cualquier otra cosa quiere decir que habla la versión anterior.
            val moderno = e != null && (e.optInt("code") == -32020 || e.optInt("code") == -32022 && (e.optJSONObject("data")?.optJSONArray("supported")?.toString().orEmpty()).let { "2026" in it } || viejo == false)
            if (moderno || r.codigo !in setOf(200, 202, 400, 404, 405, 406)) throw r.falla()
            viejo = true
        }
        if (sesion == null && version == NUEVA) saludar()
        var r = mandar(metodo, p, extra.filterKeys { false })
        if (r.codigo == 404 && sesion != null) { sesion = null; saludar(); r = mandar(metodo, p, emptyMap()) } // la sesión caducó
        if (!r.ok) throw r.falla()
        return r.resultado()
    }

    private fun saludar() {
        version = NUEVA
        val r = mandar("initialize", JSONObject().put("protocolVersion", VIEJA).put("capabilities", JSONObject()).put("clientInfo", QUIEN()), mapOf("MCP-Protocol-Version" to ""))
        if (!r.ok) throw r.falla()
        version = r.resultado().optString("protocolVersion").ifEmpty { VIEJA }; sesion = r.sesion
        mandar("notifications/initialized", null, emptyMap(), aviso = true)
    }

    private inner class Vuelta(val codigo: Int, val cuerpo: JSONObject?, val sesion: String?) {
        val error get() = cuerpo?.optJSONObject("error"); val ok get() = codigo in 200..299 && cuerpo?.has("result") == true
        fun resultado(): JSONObject = cuerpo!!.optJSONObject("result") ?: JSONObject()
        fun falla() = ErrorMcp(ErrorMcp.Tipo.SERVICIO, error?.optString("message")?.takeIf { it.isNotBlank() }?.let { "$nombre contestó: ${it.replace('\n', ' ').take(160)}" } ?: if (codigo in 300..399) "Esa dirección manda a otro sitio, y por seguridad no lo seguí." else if (codigo >= 500) "$nombre está fallando en este momento." else "$nombre no contestó como conector (código $codigo). Revisa la dirección.")
    }

    private fun mandar(metodo: String, p: JSONObject?, cabeceras: Map<String, String>, aviso: Boolean = false): Vuelta {
        if (!segura(url)) throw ErrorMcp(ErrorMcp.Tipo.SERVICIO, "La dirección del conector debe empezar con https.")
        val id = ++n; val b = JSONObject().put("jsonrpc", "2.0").put("method", metodo).apply { if (!aviso) put("id", id); if (p != null) put("params", p) }.toString().toByteArray()
        val h = URL(url).openConnection() as HttpURLConnection
        try {
            h.connectTimeout = 10_000; h.readTimeout = 60_000; h.instanceFollowRedirects = false; h.requestMethod = "POST"; h.doOutput = true; h.setFixedLengthStreamingMode(b.size)
            h.setRequestProperty("Content-Type", "application/json"); h.setRequestProperty("Accept", "application/json, text/event-stream")
            permiso()?.let { h.setRequestProperty("Authorization", "Bearer $it") }
            if (viejo == true && version != NUEVA) h.setRequestProperty("MCP-Protocol-Version", version)
            sesion?.let { h.setRequestProperty("Mcp-Session-Id", it) }
            for ((k, v) in cabeceras) if (v.isNotEmpty()) h.setRequestProperty(k, v)
            h.outputStream.use { it.write(b) }
            val c = h.responseCode
            if (c == 401) throw ErrorMcp(ErrorMcp.Tipo.PERMISO, "$nombre pide que lo conectes otra vez.", h.getHeaderField("WWW-Authenticate").orEmpty())
            if (c == 403) throw ErrorMcp(ErrorMcp.Tipo.PERMISO, "$nombre no me deja hacer eso con el permiso que me diste.", h.getHeaderField("WWW-Authenticate").orEmpty())
            if (c == 429) throw ErrorMcp(ErrorMcp.Tipo.SERVICIO, "Llegaste al límite de $nombre por ahora.")
            if (aviso || c == 202) return Vuelta(c, null, null)
            val s = (if (c < 400) h.inputStream else h.errorStream) ?: return Vuelta(c, null, null)
            val r = s.use { e -> if (h.contentType.orEmpty().startsWith("text/event-stream")) porPartes(e.bufferedReader(), id) else JSONObject(e.readNBytesMax(8_000_000).decodeToString().ifBlank { "{}" }) }
            return Vuelta(c, r, h.getHeaderField("Mcp-Session-Id"))
        } catch (e: IOException) { throw ErrorMcp(ErrorMcp.Tipo.SIN_RED, "No pude conectarme con $nombre. Revisa tu internet.") }
        catch (e: JSONException) { return Vuelta(h.responseCode, null, null) }
        catch (e: IllegalArgumentException) { throw ErrorMcp(ErrorMcp.Tipo.PERMISO, "Ese permiso tiene caracteres que no van. Cópialo otra vez, completo.") }
        finally { h.disconnect() }
    }

    private fun java.io.InputStream.readNBytesMax(tope: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(32768); while (o.size() < tope) { val k = read(b); if (k < 0) break; o.write(b, 0, k) }; return o.toByteArray() }

    /** Entre la pregunta y la respuesta pueden llegar avisos: solo cuenta la que trae nuestro número. */
    private fun porPartes(r: java.io.BufferedReader, id: Int): JSONObject? {
        val d = StringBuilder(); var total = 0
        while (true) {
            val l = r.readLine(); if (l != null) total += l.length; if (total > 8_000_000) return null
            if (l.isNullOrEmpty()) { if (d.isNotEmpty()) { runCatching { JSONObject(d.toString()) }.getOrNull()?.let { if (it.optInt("id", -1) == id && (it.has("result") || it.has("error"))) return it }; d.clear() }; if (l == null) return null }
            else if (l.startsWith("data:")) d.append(l.substring(5).removePrefix(" ")).append('\n')
        }
    }

    companion object {
        const val NUEVA = "2026-07-28"; const val VIEJA = "2025-11-25"
        private val QUIEN = { JSONObject().put("name", "bark-android").put("version", "0.4.0") }
        fun segura(u: String) = u.startsWith("https://") && u.length > 11 || u.startsWith("http://127.0.0.1:")

        /** Las cabeceras solo llevan ASCII visible; lo demás va en base64 con la marca del protocolo. */
        fun cabecera(v: String) = if (v.all { it.code in 0x20..0x7e } && v == v.trim() && !v.startsWith("=?base64?")) v else "=?base64?${Base64.getEncoder().encodeToString(v.toByteArray())}?="

        /** null = mal declarada: el protocolo pide no usarla. */
        fun leer(o: JSONObject): Util? {
            val n = o.optString("name"); if (n.isBlank()) return null
            val e = o.optJSONObject("inputSchema") ?: JSONObject().put("type", "object"); val p = e.optJSONObject("properties"); val c = LinkedHashMap<String, String>()
            for (k in p?.keys()?.asSequence()?.toList().orEmpty()) { val x = p!!.optJSONObject(k) ?: continue
                if (x.has("x-mcp-header")) { val h = x.optString("x-mcp-header"); if (!h.matches(Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")) || x.optString("type") !in setOf("string", "number", "integer", "boolean") || c.values.any { it.equals(h, true) }) return null; c[k] = h }
                else if ("x-mcp-header" in x.toString()) return null }
            val a = o.optJSONObject("annotations")
            return Util(n, o.optString("title").ifBlank { a?.optString("title").orEmpty() }.ifBlank { n.replace(Regex("[_\\-./]+"), " ") }, o.optString("description").take(1000), e, a?.optBoolean("readOnlyHint") == true, c)
        }
    }
}
