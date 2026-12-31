package mx.digipyme.bark

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import mx.digipyme.bark.ServidorDePrueba.Contestacion
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.ia.Claves
import mx.digipyme.bark.ia.IA
import mx.digipyme.bark.ia.Pedido
import mx.digipyme.bark.ia.Proveedor
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.AjustesActivity
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** La IA externa con un servidor de mentiras dentro del mismo teléfono: no hay claves ni servicios reales. */
@RunWith(AndroidJUnit4::class)
class PruebaIA : ConBark() {
    private val falsa = "clave-de-mentiras-987"
    private fun sse(vararg l: String) = Contestacion(tipo = "text/event-stream", cuerpo = l.joinToString("") { "data: $it\n\n" })
    private fun dice(t: String) = sse(JSONObject().put("choices", org.json.JSONArray().put(JSONObject().put("delta", JSONObject().put("content", t)))).toString(), "[DONE]")
    private fun pide(vararg o: String) = sse("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"t1","function":{"name":"hacer_en_el_telefono","arguments":${JSONObject.quote(JSONObject().put("ordenes", org.json.JSONArray(o.toList())).toString())}}}]}}]}""", "[DONE]")
    private fun conectar(s: ServidorDePrueba) = Ajustes(ctx).apply { iaProveedor = "compatible"; iaUrl = s.url; iaModelo(Proveedor.COMPATIBLE, "prueba"); Claves(ctx).guardar("compatible", falsa); iaActiva = true; iaPlatica = true }

    @After fun limpiar() { Claves(ctx).borrar("compatible"); Ajustes(ctx).apply { iaActiva = false; iaProveedor = "gemini"; iaUrl = "" }; Memoria(ctx).use { m -> m.ensenadas().forEach { m.olvidarEnsenada(it.id) }; m.borrarNotas(); m.borrarHistorial() } }

    @Test fun a_laClaveSeGuardaCifrada() {
        val c = Claves(ctx); c.guardar("compatible", falsa); assertEquals(falsa, c.leer("compatible"))
        val d = File(ctx.dataDir, "shared_prefs").listFiles()!!.joinToString { it.readText() }; assertFalse("la clave quedó a la vista", falsa in d); assertFalse(android.util.Base64.encodeToString(falsa.toByteArray(), android.util.Base64.NO_WRAP) in d)
        ctx.getSharedPreferences("bark_claves", Context.MODE_PRIVATE).edit().putString("compatible", android.util.Base64.encodeToString(ByteArray(60) { 7 }, 0)).commit()
        assertNull("un archivo alterado no debe servir", c.leer("compatible")); c.borrar("compatible"); assertFalse(c.tiene("compatible"))
    }

    @Test fun b_contestaYUsaElTelefono() {
        val cola = ArrayDeque<Contestacion>()
        ServidorDePrueba { cola.removeFirstOrNull() ?: Contestacion(500) }.use { s ->
            prender(); conectar(s); Memoria(ctx).use { it.anotar("cosa muy privada") }
            assertEquals("hola", run { cola += dice("hola"); IA(ctx).pedir(Pedido("di hola")) })
            // Lo que no sabe se lo pregunta; lo que sabe, no.
            pedir("hola"); assertEquals(1, s.peticiones.size)
            cola += dice("Porque así se calman."); assertEquals("Porque así se calman.", pedir("por qué los gatos ronronean cuando duermen")); foto("12_ia")
            // Dos cosas en un mensaje, elegidas por la IA
            cola += pide("pon el volumen de la alarma al 100", "anota comprar pan"); cola += dice("Ya quedaron las dos cosas.")
            pedir("échame la mano con lo de mañana que no se me pase el pan ni la despertada"); esperar(20_000, "terminar") { "Ya quedaron" in Centro.respuesta }
            Memoria(ctx).use { m -> assertTrue(m.notas().any { it.texto == "Comprar pan" }) }
            // Lo privado lo dice Bark aquí; a la IA no le llega.
            cola += pide("lee mis notas"); cola += dice("Listo."); pedir("qué onda con lo que apunté el otro día en general"); esperar(20_000, "leer") { "cosa muy privada" in Centro.respuesta }; esperar(20_000, "avisarle a la IA") { cola.isEmpty() && "Listo" in Centro.respuesta }
            assertFalse(s.peticiones.any { "muy privada" in it.cuerpo })
            // Lo delicado se pregunta aunque lo pida la IA
            cola += pide("borra todas mis notas"); cola += dice("Hecho."); pedir("ya no ocupo nada de aquellos apuntes viejos que tenía"); esperar(20_000, "pedir permiso") { Centro.pregunta != null }
            Memoria(ctx).use { assertEquals(2, it.notas().size) }
            ServicioBark.actual!!.atender("sí", null); esperar(20_000, "borrar") { Memoria(ctx).use { it.notas().isEmpty() } }
            esperar(20_000, "terminar") { "Hecho" in Centro.respuesta }
            // Si falla, lo dice y ofrece otra cosa
            cola += Contestacion(401); val r = pedir("cuál sería el mejor color para un cuarto con poca ventana"); assertTrue(r, "no aceptó tu clave" in r); assertFalse(falsa in r)
            assertTrue(s.peticiones.all { it.cabeceras["authorization"] == "Bearer $falsa" })
        }
        ins.startActivitySync(Intent(ctx, AjustesActivity::class.java).putExtra("ir", "ia").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); foto("13_ajustes_ia")
        ServicioBark.apagar(ctx)
    }

    @Test fun c_seLeEnsena() {
        prender()
        assertEquals("Cuando digas «modo tarea» voy a hacer esto: pon el volumen de la alarma al 100, y anota estudiar. ¿Lo guardo?", pedir("cuando te diga modo tarea, pon el volumen de la alarma al 100 y anota estudiar"))
        assertTrue(pedir("sí", contesta = true).startsWith("Listo, ya me lo sé"))
        assertEquals("Volumen de la alarma al 100 por ciento. Anotado: estudiar.", pedir("modo tarea"))
        assertTrue("modo tarea" in pedir("qué te he enseñado"))
        // Una frase que Bark ya usa: lo avisa antes de guardarla, y manda lo que tú le enseñaste.
        assertEquals("Cuando digas «modo estudio» voy a hacer esto: anota repasar. Esa frase ya hacía otra cosa; ahora hará esto. ¿Lo guardo?", pedir("cuando te diga modo estudio, anota repasar"))
        assertTrue(pedir("sí", contesta = true).startsWith("Listo, ya me lo sé")); assertEquals("Anotado: repasar.", pedir("modo estudio"))
        assertEquals("No te entendí bien. ¿Quisiste decir «borra las notificaciones»?", pedir("borda las notificasiones ya")); pedir("no", contesta = true)
        assertTrue(pedir("cómo uso las alarmas").startsWith("Di la hora")); foto("14_guia")
        ServicioBark.apagar(ctx)
    }
}
