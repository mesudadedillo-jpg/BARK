package mx.digipyme.bark

import mx.digipyme.bark.ServidorDePrueba.Contestacion
import mx.digipyme.bark.ServidorDePrueba.Peticion
import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.conectores.Agenda
import mx.digipyme.bark.conectores.Conectores
import mx.digipyme.bark.conectores.ErrorMcp
import mx.digipyme.bark.conectores.Mcp
import mx.digipyme.bark.conectores.Permiso
import mx.digipyme.bark.conectores.Telefono
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Base64
import kotlin.concurrent.thread

class ConectoresTest {
    private val fallas = ArrayList<String>(); private var n = 0
    private fun van(accion: String, l: String) = l.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { n++; val o = Enrutador.interpretar(it); if ((o as? Orden.Propia)?.let { it.modulo to it.accion } != "conectores" to accion) fallas += "«$it» → $o, esperaba $accion" }
    private fun noVan(l: String) = l.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { n++; val o = Enrutador.interpretar(it); if (o is Orden.Propia && o.modulo == "conectores") fallas += "«$it» no es mío: $o" }

    @Test fun ordenes() {
        van("agenda", "qué tengo hoy | qué tengo mañana | qué tengo para mañana | qué hay hoy en mi agenda | qué citas tengo | qué juntas tengo mañana | tengo algo el viernes | tengo junta hoy | mi agenda | mi agenda de mañana | léeme mi agenda | abre mi calendario | cómo viene mi semana | qué tengo esta semana | qué tengo en mi calendario | qué eventos hay este fin de semana | qué tengo agendado para mañana | qué tengo el 15 de enero | cómo está mi día | qué tengo la próxima semana | hay algo mañana | qué clases tengo mañana")
        van("proximo", "cuál es mi próxima cita | mi siguiente junta | cuál es mi próximo evento | qué sigue en mi agenda | a qué hora es mi junta | a qué hora es mi cita con el dentista | cuándo es mi próxima reunión")
        van("agendar", "agenda dentista el viernes a las 5 de la tarde | agéndame una junta con Pepe mañana a las 10 | pon una cita con el doctor el lunes a las 9 | agrega una reunión mañana a las 4 | crea un evento para el sábado a las 8 de la noche | pon en mi calendario cumpleaños de mamá el 15 de enero | agrega dentista a mi calendario mañana a las 5 | agenda examen el jueves | programa una videollamada mañana a las 3 | anota en mi agenda entrega de proyecto el viernes")
        van("numero", "cuál es el número de Juan | dame el teléfono de mamá | búscame el celular de Pedro Pérez"); van("mover", "cancela la cita del dentista | mueve la junta de mañana | borra el evento del viernes"); van("abrir", "abre mis conectores | conectores | conecta Notion | conéctate a GitHub | qué conectores tienes | conecta mis contactos | quiero conectar mi calendario")
        noVan("qué tengo pendiente | qué pendientes tengo | qué hora es | qué notas tengo | agenda a Juan | pon una alarma mañana a las 5 | recuérdame mañana a las 5 ir al dentista | qué hay de nuevo | qué tengo en la mano | cuánto tengo en el banco | programa una alarma a las 7 | cancela la alarma | cancela los recordatorios | número de emergencias | cuál es el número de emergencias | qué clima hay mañana | tengo hambre | tengo sueño | tengo mucha tarea | hay sismos hoy | hay noticias hoy | pon música | el número de Juan es 7751234567 | llama a mamá | va a llover mañana")
        assertEquals("Junta con Pepe Núñez", (Enrutador.interpretar("Agéndame una junta con Pepe Núñez mañana a las 10") as Orden.Propia)["titulo"]); assertEquals(Orden.Anotar("comprar piñata y café para José"), Enrutador.interpretar("Anota comprar piñata y café para José")); assertEquals(Orden.Mensaje("José", "ya llegué a la reunión"), Enrutador.interpretar("Mándale un mensaje a José que diga ya llegué a la reunión"))
        assertTrue(Enrutador.interpretar("agenda dentista") is Orden.Preguntar); assertTrue((Enrutador.interpretar("qué tengo hoy") as Orden.Propia).let { it.privada && it.mira && it.ajena })
        println("conectores: $n frases, ${fallas.size} fallas"); assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty())
    }

    @Test fun citasYDias() {
        val a = LocalDateTime.of(2026, 12, 24, 10, 0); val hoy = a.toLocalDate() // jueves
        fun c(t: String, tipo: String = "") = Agenda.cita(t, tipo, a)?.let { "${it.titulo}|${it.inicio}|${it.todoElDia}" }
        assertEquals("Dentista|2026-12-25T17:00|false", c("dentista el viernes a las 5 de la tarde")); assertEquals("Junta con pepe|2026-12-25T10:00|false", c("con pepe mañana a las 10", "junta")); assertEquals("Cumpleaños de mama|2027-01-15T00:00|true", c("cumpleaños de mama el 15 de enero"))
        assertEquals("Entrega|2026-12-30T16:30|false", c("entrega el 30 de diciembre a las 4 y media de la tarde")); assertEquals("Examen|2026-12-31T00:00|true", c("examen el jueves")); assertNull(c("dentista")); assertEquals("Cita|2026-12-25T09:00|false", c("mañana a las 9 de la mañana", "cita"))
        fun r(t: String) = Agenda.rango(t, hoy).let { "${it.desde}..${it.hasta} ${it.dicho}" }
        assertEquals("2026-12-24..2026-12-24 hoy", r("que tengo hoy")); assertEquals("2026-12-25..2026-12-25 mañana", r("mi agenda de mañana")); assertEquals("2026-12-26..2026-12-26 pasado mañana", r("que tengo pasado mañana")); assertEquals("2026-12-24..2026-12-27 esta semana", r("que tengo esta semana"))
        assertEquals("2026-12-28..2027-01-03 la próxima semana", r("que tengo la proxima semana")); assertEquals("2026-12-26..2026-12-27 este fin de semana", r("tengo algo este fin de semana")); assertEquals("2026-12-28..2026-12-28 el lunes", r("que tengo el lunes")); assertEquals("2027-01-15..2027-01-15 ese día", r("que tengo el 15 de enero"))
    }

    @Test fun contactoParecido() {
        val l = listOf("juan perez", "juana lopez", "mama", "dr juan ramirez", "tia mary", "jose luis tacos", "joselin")
        fun q(x: String) = l.map { it to Telefono.parecido(x, it) }.filter { it.second >= 0.8 }.maxByOrNull { it.second }?.first
        assertEquals("juan perez", q("juan")); assertEquals("juana lopez", q("juana")); assertEquals("mama", q("mama")); assertEquals("tia mary", q("tia mary")); assertEquals("dr juan ramirez", q("juan ramires")); assertEquals("jose luis tacos", q("jose luis")); assertNull(q("roberto")); assertNull(q("ana"))
    }

    // ------------------------------------------------------------ MCP
    private val utiles = """[{"name":"buscar","title":"Buscar páginas","description":"Busca","inputSchema":{"type":"object","properties":{"q":{"type":"string"}}},"annotations":{"readOnlyHint":true}},{"name":"crear.pagina","description":"Crea","inputSchema":{"type":"object","properties":{"titulo":{"type":"string","x-mcp-header":"Titulo"}}}},{"name":"mala","inputSchema":{"type":"object","properties":{"o":{"type":"object","x-mcp-header":"O"}}}}]"""
    private fun rpc(p: Peticion, r: String) = JSONObject().put("jsonrpc", "2.0").put("id", JSONObject(p.cuerpo).opt("id")).put("result", JSONObject(r)).toString()

    @Test fun versionNueva() = ServidorDePrueba { p ->
        val m = JSONObject(p.cuerpo); assertEquals("2026-07-28", p.cabeceras["mcp-protocol-version"]); assertEquals(m.getString("method"), p.cabeceras["mcp-method"]); assertEquals("2026-07-28", m.getJSONObject("params").getJSONObject("_meta").getString("io.modelcontextprotocol/protocolVersion"))
        when (m.getString("method")) { "tools/list" -> if (m.getJSONObject("params").has("cursor")) Contestacion(cuerpo = rpc(p, """{"tools":[{"name":"otra","inputSchema":{"type":"object"}}]}""")) else Contestacion(cuerpo = rpc(p, """{"tools":$utiles,"nextCursor":"x"}"""))
            else -> Contestacion(tipo = "text/event-stream", cuerpo = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\"}\n\ndata: ${rpc(p, """{"content":[{"type":"text","text":"Creada"}]}""")}\n\n") }
    }.use { s ->
        val c = Mcp(s.url + "/mcp", "Prueba") { "permiso-1" }; val u = c.herramientas(); assertEquals(listOf("buscar", "crear.pagina", "otra"), u.map { it.nombre }); assertEquals(listOf(true, false, false), u.map { it.soloLee }); assertEquals("Buscar páginas", u[0].titulo)
        assertEquals("Creada", c.usar(u[1], JSONObject().put("titulo", "Año nuevo")).texto); val p = s.peticiones.last(); assertEquals("crear.pagina", p.cabeceras["mcp-name"]); assertEquals("=?base64?${Base64.getEncoder().encodeToString("Año nuevo".toByteArray())}?=", p.cabeceras["mcp-param-titulo"]); assertEquals("Bearer permiso-1", p.cabeceras["authorization"])
        val x = Mcp.Util.de(JSONObject(u[1].json().toString())); assertEquals(u[1].cabeceras, x.cabeceras); assertEquals(u[1].nombre, x.nombre)
        val con = Conectores.Conector("notion", "Notion", s.url, utiles = u); assertEquals("c_notion_crear_pagina", Conectores.clave(con, u[1])); assertTrue(Conectores.clave(con, Mcp.Util("x".repeat(200), "", "", JSONObject(), true)).length <= 60)
    }

    @Test fun versionDeAntes() {
        var sesion = "s1"; var saludos = 0
        ServidorDePrueba { p -> val m = JSONObject(p.cuerpo)
            when { m.getString("method") == "initialize" -> { saludos++; assertFalse(p.cabeceras.containsKey("mcp-protocol-version")); Contestacion(cuerpo = rpc(p, """{"protocolVersion":"2025-06-18","capabilities":{}}"""), cabeceras = mapOf("Mcp-Session-Id" to sesion)) }
                m.getString("method") == "notifications/initialized" -> { assertEquals(sesion, p.cabeceras["mcp-session-id"]); Contestacion(202, "") }
                p.cabeceras["mcp-session-id"] == null -> Contestacion(400, """{"jsonrpc":"2.0","error":{"code":-32000,"message":"Bad Request: Server not initialized"},"id":null}""")
                p.cabeceras["mcp-session-id"] != sesion -> Contestacion(404, "no")
                else -> { assertEquals("2025-06-18", p.cabeceras["mcp-protocol-version"]); assertFalse(m.optJSONObject("params")!!.has("_meta")); Contestacion(cuerpo = rpc(p, if (m.getString("method") == "tools/list") """{"tools":$utiles}""" else """{"content":[{"type":"text","text":"hola"}],"isError":true}""")) } }
        }.use { s ->
            val c = Mcp(s.url, "Prueba") { null }; val u = c.herramientas(); assertEquals(2, u.size); assertTrue(c.usar(u[0], JSONObject()).let { it.fallo && it.texto == "hola" }); assertEquals(1, saludos); assertNull(s.peticiones.first().cabeceras["authorization"])
            sesion = "s2"; assertEquals("hola", c.usar(u[0], JSONObject()).texto); assertEquals(2, saludos)
        }
    }

    @Test fun erroresDeConector() {
        fun con(r: (Peticion) -> Contestacion, f: (Mcp, ServidorDePrueba) -> Unit) = ServidorDePrueba(r).use { f(Mcp(it.url, "Prueba") { "secreto-9" }, it) }
        fun falla(t: ErrorMcp.Tipo, f: () -> Unit): ErrorMcp { try { f() } catch (e: ErrorMcp) { assertEquals(e.message, t, e.tipo); assertFalse("secreto-9" in e.message!!); return e }; throw AssertionError("debió fallar") }
        con({ Contestacion(401, "", cabeceras = mapOf("WWW-Authenticate" to "Bearer resource_metadata=\"https://x/y\", scope=\"a b\"")) }) { c, _ -> val r = falla(ErrorMcp.Tipo.PERMISO) { c.herramientas() }.reto; assertEquals("https://x/y", Permiso.parametro(r, "resource_metadata")); assertEquals("a b", Permiso.parametro(r, "scope")) }
        con({ Contestacion(500, "x") }) { c, _ -> falla(ErrorMcp.Tipo.SERVICIO) { c.herramientas() } }; con({ Contestacion(200, "<html>", "text/html") }) { c, _ -> falla(ErrorMcp.Tipo.SERVICIO) { c.herramientas() } }
        ServidorDePrueba { Contestacion() }.use { otro -> con({ Contestacion(302, "", cabeceras = mapOf("Location" to otro.url)) }) { c, _ -> falla(ErrorMcp.Tipo.SERVICIO) { c.herramientas() } }; assertTrue(otro.peticiones.isEmpty()) }
        falla(ErrorMcp.Tipo.SERVICIO) { Mcp("http://ejemplo.mx/mcp", "Prueba") { "secreto-9" }.herramientas() }
    }

    // ------------------------------------------------------------ dar permiso en el navegador
    private fun q(t: String) = t.split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
    private fun visitar(u: String): Int = (URL(u).openConnection() as HttpURLConnection).run { instanceFollowRedirects = false; responseCode.also { disconnect() } }

    /** El servicio completo de mentiras: [respuesta] arma lo que la página de permiso le devuelve a Bark. */
    private fun servicio(emisor: (String) -> String = { it }, respuesta: (Map<String, String>, String) -> String, f: (ServidorDePrueba, Permiso, (String) -> Unit) -> Unit) {
        lateinit var s: ServidorDePrueba; var reto = ""
        s = ServidorDePrueba { p -> val u = s.url; when {
            p.ruta == "/.well-known/oauth-protected-resource/mcp" -> Contestacion(cuerpo = """{"resource":"$u/mcp","authorization_servers":["$u/cuentas"],"scopes_supported":["leer","escribir"]}""")
            p.ruta == "/.well-known/oauth-authorization-server/cuentas" -> Contestacion(cuerpo = """{"issuer":"${emisor("$u/cuentas")}","authorization_endpoint":"$u/permiso","token_endpoint":"$u/canje","registration_endpoint":"$u/registro","code_challenge_methods_supported":["S256"],"authorization_response_iss_parameter_supported":true}""")
            p.ruta == "/registro" -> { val r = JSONObject(p.cuerpo); assertEquals("native", r.getString("application_type")); assertTrue(r.getJSONArray("redirect_uris").getString(0).startsWith("http://127.0.0.1:")); Contestacion(201, """{"client_id":"bark-1"}""") }
            p.ruta == "/canje" -> { val d = q(p.cuerpo); assertEquals("bark-1", d["client_id"]); assertEquals("$u/mcp", d["resource"])
                if (d["grant_type"] == "refresh_token") (if (d["refresh_token"] == "r1") Contestacion(cuerpo = """{"access_token":"a2","refresh_token":"r2","expires_in":3600}""") else Contestacion(400, """{"error":"invalid_grant"}"""))
                else { assertEquals("c1", d["code"]); assertEquals(reto, Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(d["code_verifier"]!!.toByteArray()))); Contestacion(cuerpo = """{"access_token":"a1","refresh_token":"r1","expires_in":1}""") } }
            else -> Contestacion(404) } }
        s.use { f(s, Permiso(s.url + "/mcp", "Prueba")) { url -> val d = q(url.substringAfter('?')); reto = d["code_challenge"]!!; assertEquals("S256", d["code_challenge_method"]); assertEquals("leer escribir", d["scope"]); assertEquals("${s.url}/mcp", d["resource"])
            thread { assertEquals(404, visitar(d["redirect_uri"]!! + "?code=robado&state=otro")); visitar(d["redirect_uri"]!! + "?" + respuesta(d, s.url + "/cuentas")) } } }
    }

    @Test fun conectarConTuCuenta() = servicio(respuesta = { d, e -> "code=c1&state=${d["state"]}&iss=$e" }) { _, p, abrir ->
        val x = p.pedir("", abrir) { true }; assertEquals("a1", x.acceso); assertTrue(x.vencido); val y = p.renovar(Permiso.Datos.de(x.json())); assertEquals("a2" to "r2", y.acceso to y.renovar); assertFalse(y.vencido)
        try { p.renovar(y); throw AssertionError() } catch (e: ErrorMcp) { assertTrue(e.message!!, "Conéctalo otra vez" in e.message!!) }
    }
    @Test fun permisosQueNoSeAceptan() {
        fun no(m: String, emisor: (String) -> String = { it }, r: (Map<String, String>, String) -> String) = servicio(emisor, r) { _, p, abrir -> try { p.pedir("", abrir) { true }; throw AssertionError("debió fallar: $m") } catch (e: ErrorMcp) { assertTrue(e.message!!, m in e.message!!) } }
        no("No diste el permiso") { d, e -> "error=access_denied&state=${d["state"]}&iss=$e" }; no("no venía de") { d, _ -> "code=c1&state=${d["state"]}&iss=https://otro" }; no("no venía de") { d, _ -> "code=c1&state=${d["state"]}" }
        no("no dice cómo", { "https://otro.example" }) { _, _ -> "" }
        servicio(respuesta = { _, _ -> "" }) { _, p, _ -> var i = 0; try { p.pedir("", {}) { i++ < 1 }; throw AssertionError() } catch (e: ErrorMcp) { assertEquals("Cancelado.", e.message) } }
    }
}
