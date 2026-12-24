package mx.digipyme.bark

import mx.digipyme.bark.ServidorDePrueba.Contestacion
import mx.digipyme.bark.ia.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.concurrent.thread

class IATest {
    private val clave = "clave-secreta-123"
    private fun sse(vararg l: String) = Contestacion(tipo = "text/event-stream", cuerpo = l.joinToString("") { "data: $it\r\n\r\n" })
    private fun con(p: Proveedor, url: String, modelo: String = p.modelo.ifEmpty { "modelo-x" }) = Conexion(p, clave, modelo, url)
    private val luz = Herramienta("luz", "Prende la luz", JSONObject("""{"type":"object","properties":{"cuarto":{"type":"string"}}}"""))
    private val pdf = Archivo("a.pdf", "application/pdf", "PDF".toByteArray()); private val txt = Archivo("n.txt", "text/plain", "hola ñ".toByteArray())
    private fun falla(t: ErrorIA.Tipo, f: () -> Unit): String { try { f() } catch (e: ErrorIA) { assertEquals(e.message, t, e.tipo); assertFalse("la clave no debe verse", e.message!!.contains(clave)); return e.message!! }; throw AssertionError("debió fallar: $t") }

    @Test fun geminiEscribePorPartes() = ServidorDePrueba { sse("""{"candidates":[{"content":{"parts":[{"text":"Hola, "}]}}]}""", """{"candidates":[{"content":{"parts":[{"text":"pienso","thought":true},{"text":"Joshua."}]},"finishReason":"STOP"}]}""") }.use { s ->
        val partes = ArrayList<String>()
        val r = Charla(con(Proveedor.GEMINI, s.url), Pedido("di hola", "eres Bark", listOf(pdf, txt), listOf(true to "antes", false to "sí")), Cancelacion()).seguir { partes += it }
        assertEquals("Hola, Joshua.", r.texto); assertEquals(listOf("Hola, ", "Joshua."), partes)
        val p = s.peticiones.single(); val j = JSONObject(p.cuerpo)
        assertEquals("/models/gemini-3.8-flash:streamGenerateContent?alt=sse", p.ruta); assertEquals(clave, p.cabeceras["x-goog-api-key"]); assertFalse(p.ruta.contains(clave))
        val c = j.getJSONArray("contents"); assertEquals(3, c.length()); assertEquals("model", c.getJSONObject(1).getString("role"))
        val u = c.getJSONObject(2).getJSONArray("parts"); assertEquals("UERG", u.getJSONObject(0).getJSONObject("inlineData").getString("data")); assertTrue(u.getJSONObject(1).getString("text").contains("hola ñ")); assertEquals("di hola", u.getJSONObject(2).getString("text"))
        assertEquals("low", j.getJSONObject("generationConfig").getJSONObject("thinkingConfig").getString("thinkingLevel"))
    }

    @Test fun geminiUsaHerramientasYDevuelveLaFirma() {
        var n = 0
        ServidorDePrueba { if (n++ == 0) sse("""{"candidates":[{"content":{"parts":[{"functionCall":{"id":"f1","name":"luz","args":{"cuarto":"sala"}},"thoughtSignature":"FIRMA"}]}}]}""") else sse("""{"candidates":[{"content":{"parts":[{"text":"Listo."}]}}]}""") }.use { s ->
            val c = Charla(con(Proveedor.GEMINI, s.url), Pedido("prende", herramientas = listOf(luz)), Cancelacion())
            val r = c.seguir(null); assertEquals("sala", r.llamadas.single().datos.getString("cuarto")); c.resultado(r.llamadas[0], "prendida")
            assertEquals("Listo.", c.seguir(null).texto)
            val t = JSONObject(s.peticiones[1].cuerpo).getJSONArray("contents")
            assertEquals("FIRMA", t.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getString("thoughtSignature"))
            val f = t.getJSONObject(2).getJSONArray("parts").getJSONObject(0).getJSONObject("functionResponse"); assertEquals("f1", f.getString("id")); assertEquals("prendida", f.getJSONObject("response").getString("result"))
        }
    }

    @Test fun openaiConHerramientasYArchivos() {
        var n = 0
        ServidorDePrueba { if (n++ == 0) sse("""{"type":"response.output_item.done","item":{"type":"reasoning","id":"r1","encrypted_content":"zzz"}}""", """{"type":"response.output_item.done","item":{"type":"function_call","call_id":"c1","name":"luz","arguments":"{\"cuarto\":\"sala\"}"}}""", """{"type":"response.completed","response":{"error":null}}""")
            else sse("""{"type":"response.output_text.delta","delta":"Ya "}""", """{"type":"response.output_text.delta","delta":"quedó."}""") }.use { s ->
            val c = Charla(con(Proveedor.OPENAI, s.url), Pedido("prende", "sé breve", listOf(pdf, Archivo("f.png", "image/png", byteArrayOf(1))), herramientas = listOf(luz)), Cancelacion())
            val r = c.seguir(null); c.resultado(r.llamadas.single(), "ok"); assertEquals("Ya quedó.", c.seguir(null).texto)
            val a = JSONObject(s.peticiones[0].cuerpo); assertEquals("Bearer $clave", s.peticiones[0].cabeceras["authorization"]); assertFalse(a.getBoolean("store")); assertEquals("sé breve", a.getString("instructions"))
            val u = a.getJSONArray("input").getJSONObject(0).getJSONArray("content"); assertEquals("data:application/pdf;base64,UERG", u.getJSONObject(0).getString("file_data")); assertEquals("input_image", u.getJSONObject(1).getString("type"))
            val b = JSONObject(s.peticiones[1].cuerpo).getJSONArray("input"); assertEquals("reasoning", b.getJSONObject(1).getString("type")); assertEquals("c1", b.getJSONObject(3).getString("call_id"))
        }
    }

    @Test fun compatibleJuntaLlamadasPartidas() {
        var n = 0
        ServidorDePrueba { if (n++ == 0) sse("""{"choices":[{"delta":{"content":null,"tool_calls":[{"index":0,"id":"t1","function":{"name":"luz","arguments":""}}]}}]}""", """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\"cuarto\":"}}]}}]}""", """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"sala\"}"}}]},"finish_reason":"tool_calls"}]}""", "[DONE]")
            else sse("""{"choices":[{"delta":{"content":"Va."}}]}""", "[DONE]") }.use { s ->
            val c = Charla(con(Proveedor.COMPATIBLE, s.url + "/v1/"), Pedido("prende", herramientas = listOf(luz)), Cancelacion())
            val r = c.seguir(null); assertEquals("sala", r.llamadas.single().datos.getString("cuarto")); c.resultado(r.llamadas[0], "ok"); assertEquals("Va.", c.seguir(null).texto)
            assertEquals("/v1/chat/completions", s.peticiones[0].ruta)
            val m = JSONObject(s.peticiones[1].cuerpo).getJSONArray("messages"); assertEquals("prende", m.getJSONObject(0).getString("content")); assertEquals("t1", m.getJSONObject(2).getString("tool_call_id"))
        }
        falla(ErrorIA.Tipo.ARCHIVO) { Charla(con(Proveedor.COMPATIBLE, "https://x.mx/v1"), Pedido("lee", archivos = listOf(pdf)), Cancelacion()) }
    }

    @Test fun erroresClarosYSinClave() {
        fun con(codigo: Int, cuerpo: String, cab: Map<String, String> = emptyMap(), f: (Conexion, ServidorDePrueba) -> Unit) = ServidorDePrueba { Contestacion(codigo, cuerpo, cabeceras = cab) }.use { f(con(Proveedor.GEMINI, it.url), it) }
        fun pide(c: Conexion) { Charla(c, Pedido("hola"), Cancelacion()).seguir(null) }
        con(400, """{"error":{"message":"API key not valid.","details":[{"reason":"API_KEY_INVALID"}]}}""") { c, _ -> falla(ErrorIA.Tipo.CLAVE) { pide(c) } }
        con(400, """{"error":{"message":"mal: $clave"}}""") { c, _ -> assertTrue(falla(ErrorIA.Tipo.SERVICIO) { pide(c) }.contains("mal")) }
        con(429, "{}") { c, _ -> falla(ErrorIA.Tipo.LIMITE) { pide(c) } }
        con(404, "{}") { c, _ -> falla(ErrorIA.Tipo.MODELO) { pide(c) } }
        con(503, "x") { c, _ -> falla(ErrorIA.Tipo.SERVICIO) { pide(c) } }
        // Un sitio que manda a otro no recibe la clave en el segundo.
        ServidorDePrueba { Contestacion() }.use { otro -> con(302, "", mapOf("Location" to otro.url + "/robo")) { c, _ -> falla(ErrorIA.Tipo.SERVICIO) { pide(c) } }; assertTrue(otro.peticiones.isEmpty()) }
        ServidorDePrueba { sse("""{"promptFeedback":{"blockReason":"SAFETY"}}""") }.use { falla(ErrorIA.Tipo.RECHAZADA) { pide(con(Proveedor.GEMINI, it.url)) } }
        ServidorDePrueba { Contestacion(cuerpo = "data: esto no es json\n\n") }.use { falla(ErrorIA.Tipo.SERVICIO) { pide(con(Proveedor.GEMINI, it.url)) } }
        // Un puerto que nadie atiende (uno recién cerrado con alguien esperando en él puede contestar un instante más).
        val libre = java.net.ServerSocket(0).use { it.localPort }; falla(ErrorIA.Tipo.SIN_RED) { pide(con(Proveedor.GEMINI, "http://127.0.0.1:$libre")) }
        falla(ErrorIA.Tipo.SERVICIO) { pide(con(Proveedor.COMPATIBLE, "http://ejemplo.mx/v1")) }
        assertFalse(con(Proveedor.GEMINI, "https://x").toString().contains(clave))
    }

    @Test fun seCancelaAMediaRespuesta() = ServidorDePrueba { Contestacion(tipo = "text/event-stream", demora = 8000) }.use { s ->
        val x = Cancelacion(); thread { Thread.sleep(400); x.cancelar() }
        val t = System.nanoTime(); falla(ErrorIA.Tipo.CANCELADA) { Charla(con(Proveedor.GEMINI, s.url), Pedido("hola"), x).seguir(null) }
        assertTrue("cancelar debe ser inmediato", (System.nanoTime() - t) / 1e6 < 3000)
        falla(ErrorIA.Tipo.CANCELADA) { Charla(con(Proveedor.GEMINI, s.url), Pedido("hola"), x).seguir(null) }; Unit
    }

    @Test fun listaDeModelos() {
        ServidorDePrueba { Contestacion(cuerpo = """{"models":[{"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-3.8-flash-tts","supportedGenerationMethods":["generateContent"]},{"name":"models/text-embedding-1","supportedGenerationMethods":["embedContent"]}]}""") }.use { assertEquals(listOf("gemini-3.8-flash"), Charla.modelos(con(Proveedor.GEMINI, it.url))) }
        ServidorDePrueba { Contestacion(cuerpo = """{"data":[{"id":"gpt-6.1-terra"},{"id":"gpt-image-2"},{"id":"whisper-1"}]}""") }.use { assertEquals(listOf("gpt-6.1-terra"), Charla.modelos(con(Proveedor.OPENAI, it.url))) }
    }
}
