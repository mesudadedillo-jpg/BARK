package mx.digipyme.bark.conectores

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * «Conectar» sin darle a Bark tu contraseña: entras en la página del servicio, en tu navegador, y ella le manda a Bark un permiso que puedes quitar.
 * OAuth 2.1 con PKCE, como lo pide MCP: averigua quién da los permisos, se registra ahí y espera la respuesta en este mismo teléfono.
 */
class Permiso(private val servidor: String, private val nombre: String) {
    /** Lo que se guarda cifrado. [emisor] = quién lo dio: si el servicio cambia de emisor, este permiso ya no se usa. */
    class Datos(val emisor: String, val canje: String, val cliente: String, val secreto: String, val acceso: String, val renovar: String, val vence: Long, val alcance: String) {
        fun json(): String = JSONObject().put("emisor", emisor).put("canje", canje).put("cliente", cliente).put("secreto", secreto).put("acceso", acceso).put("renovar", renovar).put("vence", vence).put("alcance", alcance).toString()
        val vencido get() = vence > 0 && System.currentTimeMillis() > vence - 120_000
        companion object { fun de(t: String) = JSONObject(t).run { Datos(getString("emisor"), getString("canje"), getString("cliente"), optString("secreto"), getString("acceso"), optString("renovar"), optLong("vence"), optString("alcance")) } }
    }
    private fun mal(m: String) = ErrorMcp(ErrorMcp.Tipo.PERMISO, m)

    /** [abrir] enseña la página en el navegador. Espera hasta que la persona termine, cancele o pasen cinco minutos. */
    fun pedir(reto: String, abrir: (String) -> Unit, sigue: () -> Boolean): Datos {
        val rec = recurso(reto); val emisor = rec.optJSONArray("authorization_servers")?.optString(0)?.takeIf { it.isNotBlank() } ?: throw mal("$nombre no dice cómo dar permiso. Prueba con una clave.")
        val m = emisor(emisor); fun dir(k: String) = m.optString(k).also { if (!Mcp.segura(it)) throw mal("$nombre no permite conectarse así. Prueba con una clave.") }
        if (m.optJSONArray("code_challenge_methods_supported")?.toString()?.contains("S256") != true) throw mal("$nombre no usa la protección que necesito para conectarme.")
        val alcance = parametro(reto, "scope") ?: rec.optJSONArray("scopes_supported")?.let { a -> (0 until a.length()).joinToString(" ") { a.getString(it) } }.orEmpty()
        val quien = rec.optString("resource").takeIf { mismoSitio(it, servidor) } ?: servidor
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { s ->
            val vuelta = "http://127.0.0.1:${s.localPort}/listo"
            if (m.optString("registration_endpoint").isBlank()) throw mal("$nombre no deja que una app se registre sola. Prueba con una clave.")
            val reg = json(dir("registration_endpoint"), JSONObject().put("client_name", "Bark").put("application_type", "native").put("redirect_uris", JSONArray().put(vuelta)).put("grant_types", JSONArray().put("authorization_code").put("refresh_token")).put("response_types", JSONArray().put("code")).put("token_endpoint_auth_method", "none").apply { if (alcance.isNotEmpty()) put("scope", alcance) }.toString(), "application/json")
            val cliente = reg.optString("client_id").ifBlank { throw mal("$nombre no me dejó registrarme.") }; val secreto = reg.optString("client_secret")
            val azar = SecureRandom(); fun clave(n: Int) = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(n).also { azar.nextBytes(it) })
            val verificador = clave(48); val estado = clave(24); val huella = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verificador.toByteArray()))
            val a = dir("authorization_endpoint"); abrir(a + (if ('?' in a) "&" else "?") + forma("response_type" to "code", "client_id" to cliente, "redirect_uri" to vuelta, "code_challenge" to huella, "code_challenge_method" to "S256", "state" to estado, "resource" to quien, "scope" to alcance))
            val r = esperar(s, estado, sigue)
            val iss = r["iss"]; if (iss != null && iss != m.optString("issuer") || iss == null && m.optBoolean("authorization_response_iss_parameter_supported")) throw mal("La respuesta no venía de $nombre, así que no la usé.")
            if (r["error"] != null) throw mal(if (r["error"] == "access_denied") "No diste el permiso, así que $nombre no quedó conectado." else "$nombre no me dio el permiso.")
            val codigo = r["code"] ?: throw mal("$nombre no me dio el permiso.")
            return canjear(dir("token_endpoint"), m.optString("issuer"), cliente, secreto, "", alcance, "grant_type" to "authorization_code", "code" to codigo, "redirect_uri" to vuelta, "code_verifier" to verificador, "resource" to quien)
        }
    }

    /** Un permiso nuevo sin molestar a nadie. El anterior deja de servir. */
    fun renovar(d: Datos): Datos {
        if (d.renovar.isEmpty()) throw mal("El permiso de $nombre venció. Conéctalo otra vez.")
        return canjear(d.canje, d.emisor, d.cliente, d.secreto, d.renovar, d.alcance, "grant_type" to "refresh_token", "refresh_token" to d.renovar, "resource" to servidor)
    }

    private fun canjear(a: String, emisor: String, cliente: String, secreto: String, anterior: String, alcance: String, vararg p: Pair<String, String>): Datos {
        val r = json(a, forma(*p, "client_id" to cliente, "client_secret" to secreto), "application/x-www-form-urlencoded")
        val t = r.optString("access_token").ifBlank { throw mal("$nombre no me dio el permiso.") }
        return Datos(emisor, a, cliente, secreto, t, r.optString("refresh_token").ifEmpty { anterior }, r.optLong("expires_in").let { if (it > 0) System.currentTimeMillis() + it * 1000 else 0 }, r.optString("scope").ifEmpty { alcance })
    }

    // ------------------------------------------------------------ averiguar
    private fun recurso(reto: String): JSONObject {
        val u = URI(servidor); val raiz = "${u.scheme}://${u.authority}"; val camino = u.path.orEmpty().trimEnd('/')
        val dicho = parametro(reto, "resource_metadata")?.takeIf { Mcp.segura(it) }
        for (x in listOfNotNull(dicho, if (camino.isNotEmpty()) "$raiz/.well-known/oauth-protected-resource$camino" else null, "$raiz/.well-known/oauth-protected-resource").distinct()) leer(x)?.let { if (it.has("authorization_servers")) return it }
        // Servidores de antes: ellos mismos dan los permisos.
        return JSONObject().put("authorization_servers", JSONArray().put(raiz))
    }
    private fun emisor(e: String): JSONObject {
        if (!Mcp.segura(e)) throw mal("$nombre no permite conectarse de forma segura.")
        val u = URI(e); val raiz = "${u.scheme}://${u.authority}"; val c = u.path.orEmpty().trimEnd('/')
        for (x in if (c.isEmpty()) listOf("$raiz/.well-known/oauth-authorization-server", "$raiz/.well-known/openid-configuration") else listOf("$raiz/.well-known/oauth-authorization-server$c", "$raiz/.well-known/openid-configuration$c", "$raiz$c/.well-known/openid-configuration"))
            leer(x)?.let { if (it.optString("issuer").trimEnd('/') == e.trimEnd('/')) return it }
        throw mal("$nombre no dice cómo dar permiso. Prueba con una clave.")
    }
    private fun mismoSitio(a: String, b: String) = a.isNotBlank() && runCatching { URI(a).authority.equals(URI(b).authority, true) }.getOrDefault(false)
    private fun leer(u: String): JSONObject? = runCatching { val h = conexion(u); try { if (h.responseCode == 200) JSONObject(h.inputStream.use { it.readBytes().decodeToString() }) else null } finally { h.disconnect() } }.getOrNull()
    private fun conexion(u: String) = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 20_000; instanceFollowRedirects = false; setRequestProperty("Accept", "application/json"); setRequestProperty("MCP-Protocol-Version", Mcp.NUEVA) }
    private fun json(u: String, cuerpo: String, tipo: String): JSONObject {
        val h = conexion(u)
        try {
            val b = cuerpo.toByteArray(); h.requestMethod = "POST"; h.doOutput = true; h.setFixedLengthStreamingMode(b.size); h.setRequestProperty("Content-Type", tipo); h.outputStream.use { it.write(b) }
            if (h.responseCode !in 200..299) { val e = runCatching { JSONObject(h.errorStream.use { it.readBytes().decodeToString() }).optString("error") }.getOrDefault(""); throw mal(if (e == "invalid_grant") "El permiso de $nombre ya no sirve. Conéctalo otra vez." else "$nombre no aceptó la conexión.") }
            return JSONObject(h.inputStream.use { it.readBytes().decodeToString() })
        } catch (e: IOException) { throw ErrorMcp(ErrorMcp.Tipo.SIN_RED, "No pude conectarme con $nombre. Revisa tu internet.") } catch (e: org.json.JSONException) { throw mal("$nombre no aceptó la conexión.") } finally { h.disconnect() }
    }
    private fun forma(vararg p: Pair<String, String>) = p.filter { it.second.isNotEmpty() }.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }

    /** Solo cuenta la visita que trae el «state» que se inventó aquí; cualquier otra se ignora. */
    private fun esperar(s: ServerSocket, estado: String, sigue: () -> Boolean): Map<String, String> {
        s.soTimeout = 1000; val fin = System.currentTimeMillis() + 300_000
        while (System.currentTimeMillis() < fin) {
            if (!sigue()) throw mal("Cancelado.")
            val c = try { s.accept() } catch (e: SocketTimeoutException) { continue }
            val r = c.use { x -> runCatching { x.soTimeout = 5000; val l = x.getInputStream().bufferedReader().readLine().orEmpty(); val ruta = l.split(' ').getOrElse(1) { "" }
                val q = ruta.substringAfter('?', "").split('&').filter { '=' in it }.associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
                val bien = ruta.startsWith("/listo") && q["state"] == estado
                val h = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'><body style='background:#030a12;color:#e4fbff;font:20px sans-serif;padding:2em'>${if (bien) "Listo. Ya puedes regresar a Bark." else "Esta página es de Bark."}"
                x.getOutputStream().run { write("HTTP/1.1 ${if (bien) "200 OK" else "404 No"}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${h.toByteArray().size}\r\nConnection: close\r\n\r\n$h".toByteArray()); flush() }
                if (bien) q else null }.getOrNull() }
            if (r != null) return r
        }
        throw mal("Pasó mucho tiempo sin respuesta. Inténtalo otra vez.")
    }
    companion object { fun parametro(reto: String, k: String): String? = Regex("(?:^|[\\s,])$k=(?:\"([^\"]*)\"|([^\\s,]+))").find(reto)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }?.ifEmpty { null } }
}
