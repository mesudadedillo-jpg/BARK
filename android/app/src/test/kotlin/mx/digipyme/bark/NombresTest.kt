package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.encima.Nombres
import mx.digipyme.bark.encima.Paginas
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lo que le enseñas: nombres, navegadores y direcciones, escritos o dictados. */
class NombresTest {
    private val nav = listOf(Nombres.Navegador("com.android.chrome", "Chrome"), Nombres.Navegador("com.brave.browser", "Brave"), Nombres.Navegador("com.raro.nav", "Vía Rápida"))
    private fun propia(t: String) = Enrutador.interpretar(t) as? Orden.Propia ?: throw AssertionError("«$t» → ${Enrutador.interpretar(t)}")

    @Test fun direcciones() {
        for ((t, u) in listOf("https://www.melaleuca.com/mx" to "https://www.melaleuca.com/mx", "Melaleuca.com" to "https://melaleuca.com", "es www.Melaleuca.com/ProductStore?x=1" to "https://www.melaleuca.com/ProductStore?x=1", "melaleuca punto com" to "https://melaleuca.com", "es la de www punto melaleuca punto com punto mx" to null,
            "www punto melaleuca punto com punto mx" to "https://www.melaleuca.com.mx", "«upt.edu.mx».".trimEnd('.') to "https://upt.edu.mx", "HTTP://192.168.1.5.nip.io:8080/a" to "http://192.168.1.5.nip.io:8080/a", "no sé" to null, "búscala tú" to null, "javascript:alert(1)" to null, "file:///sdcard/x" to null)) assertEquals(t, u, Nombres.direccion(t))
    }

    @Test fun navegadores() {
        for (t in listOf("Brave", "en brave", "ábrelo en Brave", "con el brave", "abre brave", "breiv", "pues en brave")) assertEquals(t, "com.brave.browser", Nombres.navegador(t, nav))
        for (t in listOf("chrome", "abre crome", "Google Chrome", "en el chrome", "cromo")) assertEquals(t, "com.android.chrome", Nombres.navegador(t, nav))
        for (t in listOf("en el navegador", "el de siempre", "cualquiera", "el que sea", "mi navegador predeterminado", "internet")) assertEquals(t, "", Nombres.navegador(t, nav))
        assertEquals("com.raro.nav", Nombres.navegador("vía rápida", nav)); assertEquals(Nombres.NO_ESTA, Nombres.navegador("en firefox", nav))
        for (t in listOf("qué hora es", "pon música", "búscala tú", "sí")) assertNull(t, Nombres.navegador(t, nav))
    }

    @Test fun loAprendido() {
        val l = listOf(Memoria.Sitio("melaleuca", "Melaleuca", "https://melaleuca.com", ""), Memoria.Sitio("escuela", "La escuela", "https://upt.edu.mx", ""), Memoria.Sitio("tia", "Tía", "https://a.mx", ""))
        for (t in listOf("Melaleuca", "mela leuca", "melaleuka", "la melaleuca", "la página de melaleuca", "melaleucas")) assertEquals(t, "melaleuca", Nombres.elegir(l, t)?.clave)
        assertEquals("escuela", Nombres.elegir(l, "la escuela")?.clave); assertNull(Nombres.elegir(l, "tio")); assertNull(Nombres.elegir(l, "spotify")); assertNull(Nombres.elegir(l, "la"))
    }

    @Test fun ordenes() {
        for ((t, n, u) in listOf(Triple("Melaleuca es melaleuca.com", "Melaleuca", "https://melaleuca.com"), Triple("la página de la escuela es https://upt.edu.mx/Inicio", "la escuela", "https://upt.edu.mx/Inicio"), Triple("aprende que mi tienda es tienda.mx en brave", "mi tienda", "https://tienda.mx"),
            Triple("guarda upt.edu.mx como la uni", "la uni", "https://upt.edu.mx"), Triple("melaleuca es melaleuca punto com", "melaleuca", "https://melaleuca.com"))) { val o = propia(t); assertEquals(t, "guardar", o.accion); assertEquals(t, n, o["titulo"].removePrefix("de ")); assertEquals(t, u, o["url"]) }
        assertEquals("brave", propia("aprende que mi tienda es tienda.mx en brave")["con"])
        for (t in listOf("apréndete esta página como melaleuca", "guarda esta página como melaleuca", "recuerda esta dirección con el nombre de melaleuca")) { val o = propia(t); assertEquals(t, "esta", o.accion); assertEquals(t, "melaleuca", o["titulo"]) }
        assertTrue(Enrutador.interpretar("apréndete esta página") is Orden.Preguntar); assertEquals("lista", propia("qué páginas te he enseñado").accion)
        propia("olvida la página de melaleuca").let { assertEquals("olvidar", it.accion); assertTrue("pregunta antes", it.pide) }
        propia("abre siempre melaleuca en brave").let { assertEquals("cambiar", it.accion); assertEquals("melaleuca", it["titulo"]) }
        assertEquals(Orden.AbrirApp("melaleuca"), Enrutador.interpretar("abre melaleuca")); assertEquals(Orden.AbrirApp("melaleuca"), Enrutador.interpretar("hey bark abre Melaleuca".removePrefix("hey bark ")))
        propia("abre youtube en brave").let { assertEquals("paginas", it.modulo); assertEquals("brave", it["con"]) }; propia("abre melaleuca en chrome").let { assertEquals("buscar", it.accion); assertEquals("melaleuca", it["que"]); assertEquals("chrome", it["con"]) }
        // Lo de siempre sigue igual.
        for (t in listOf("mi correo es ana@correo.com", "qué es google.com", "cuánto es 2.5 por 3")) assertTrue(t, (Enrutador.interpretar(t) as? Orden.Propia)?.modulo != "nombres")
        assertEquals("ir", propia("abre facebook punto com").accion); assertEquals("ir", propia("melaleuca.com").accion)
    }

    /** Nada se acepta a ciegas: la página tiene que llamarse así, y no ser una dirección en venta. */
    @Test fun loEncontrado() {
        val h = Nombres.revisar("Melaleuca", "https://www.melaleuca.com/mx?x=1#a", "<html><head><title>\n Melaleuca M&eacute;xico | The Wellness&amp;Co </title></head></html>"); assertNotNull(h); assertEquals("Melaleuca México | The Wellness&Co", h!!.titulo); assertEquals("https://www.melaleuca.com/mx", h.url)
        assertNull(Nombres.revisar("Melaleuca", "https://melaleuca.mx", "<title>melaleuca.mx is for sale</title><p>Buy this domain</p>")); assertNull(Nombres.revisar("Melaleuca", "https://melaleuca.mx", "<title>Index of /</title>")); assertNull(Nombres.revisar("Melaleuca", "https://x.mx", ""))
        assertEquals(2, Nombres.juntar(listOf(Nombres.Hallada("a", "https://www.x.com/mx"), Nombres.Hallada("b", "https://x.com/"), Nombres.Hallada("c", "https://x.mx/"))).size)
        val j = JSONObject("""{"entities":{"Q1":{"labels":{"es":{"value":"Melaleuca"}},"descriptions":{"es":{"value":"género de plantas"}},"claims":{}},"Q2":{"labels":{"en":{"value":"Melaleuca"}},"descriptions":{"en":{"value":"American company"}},"claims":{"P856":[{"rank":"deprecated","mainsnak":{"datavalue":{"value":"http://vieja.com"}}},{"rank":"normal","mainsnak":{"datavalue":{"value":"https://www.melaleuca.com/"}}}]}}}}""")
        Nombres.deWikidata("Melaleuca", listOf("Q1", "Q2"), j)!!.let { assertEquals("https://www.melaleuca.com/", it.url); assertEquals("Melaleuca, American company", it.titulo) }; assertNull(Nombres.deWikidata("Otra cosa", listOf("Q1", "Q2"), j))
        assertNull(Paginas.dicha("hola"))
    }
}
