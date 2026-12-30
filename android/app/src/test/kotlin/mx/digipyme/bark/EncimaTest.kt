package mx.digipyme.bark

import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.encima.Codigo
import mx.digipyme.bark.encima.Codigos
import mx.digipyme.bark.encima.Hallazgos
import mx.digipyme.bark.encima.Paginas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lo que Bark hace con la pantalla: leer códigos, encontrar enlaces y teléfonos, y abrir páginas. */
class EncimaTest {
    private val ancho = 1080; private val alto = 2340
    /** Una pantalla de mentira con ruido de letras y los códigos donde se pidan. */
    private fun pantalla(vararg c: Triple<String, BarcodeFormat, IntArray>, fondo: Int = -1, tinta: Int = 0xFF000000.toInt()): IntArray {
        val p = IntArray(ancho * alto) { fondo }; val r = java.util.Random(7)
        for (y in 100 until alto - 60 step 46) for (x in 60 until 900 step 9) if (r.nextInt(3) > 0) for (k in 0 until 18) p[(y + k) * ancho + x + (k and 3)] = 0xFF666666.toInt()
        for ((t, f, b) in c) { val m = MultiFormatWriter().encode(t, f, b[2], b[3]); for (y in 0 until m.height) for (x in 0 until m.width) p[(b[1] + y) * ancho + b[0] + x] = if (m.get(x, y)) tinta else fondo }
        return p
    }
    private fun lee(p: IntArray) = Codigos.leer(p, ancho, alto)

    @Test fun leeCodigosDeUnaPantalla() {
        val u = "https://www.upt.edu.mx/inscripciones?ciclo=2027"
        lee(pantalla(Triple(u, BarcodeFormat.QR_CODE, intArrayOf(240, 800, 600, 600)))).let { l -> assertEquals(listOf(u), l.map { it.crudo }); assertEquals("upt.edu.mx", l[0].titulo); val b = l[0].caja!!; assertTrue("caja ${b.toList()}", b[0] in 200..330 && b[1] in 760..900 && b[2] in 750..900 && b[3] in 1300..1460) }
        assertEquals("chico", listOf("Hola"), lee(pantalla(Triple("Hola", BarcodeFormat.QR_CODE, intArrayOf(700, 1500, 150, 150)))).map { it.crudo })
        assertEquals("oscuro", listOf(u), lee(pantalla(Triple(u, BarcodeFormat.QR_CODE, intArrayOf(300, 500, 420, 420)), fondo = 0xFF101418.toInt(), tinta = -1)).map { it.crudo })
        assertEquals("dos", setOf(u, "tel:7751234567"), lee(pantalla(Triple(u, BarcodeFormat.QR_CODE, intArrayOf(200, 300, 500, 500)), Triple("tel:7751234567", BarcodeFormat.QR_CODE, intArrayOf(300, 1400, 500, 500)))).map { it.crudo }.toSet())
        lee(pantalla(Triple("7501055300075", BarcodeFormat.EAN_13, intArrayOf(200, 900, 600, 220)))).let { l -> assertEquals(listOf(Codigo.Tipo.PRODUCTO), l.map { it.tipo }) }
        assertEquals("sin código", emptyList<String>(), lee(pantalla()).map { it.crudo })
    }

    @Test fun explicaCadaCodigo() {
        fun t(s: String) = Codigos.entender(s)
        t("WIFI:S:Casa\\;Lemus;T:WPA;P:clave\\:123;;").let { assertEquals(Codigo.Tipo.WIFI, it.tipo); assertEquals("Casa;Lemus", it.titulo); assertEquals("clave:123", it.datos["clave"]) }
        assertEquals("Es una red abierta.", t("WIFI:T:nopass;S:Plaza;;").ojo)
        t("BEGIN:VCARD\nVERSION:3.0\nN:Pérez;Ana\nFN:Ana Pérez\nTEL;TYPE=CELL:7751112233\nEMAIL:ana@ejemplo.com\nEND:VCARD").let { assertEquals(Codigo.Tipo.CONTACTO, it.tipo); assertEquals("Ana Pérez", it.titulo); assertEquals("7751112233", it.datos["tel"]) }
        assertEquals("Luis Mora", t("MECARD:N:Mora,Luis;TEL:5511223344;;").titulo)
        assertEquals(Codigo.Tipo.TELEFONO, t("tel:+527751234567").tipo); assertEquals(Codigo.Tipo.MENSAJE, t("SMSTO:7751234567:Hola").tipo); assertEquals("ana@ejemplo.com", t("mailto:ana@ejemplo.com?subject=Hola").titulo)
        assertEquals(Codigo.Tipo.EVENTO, t("BEGIN:VEVENT\nSUMMARY:Junta\nDTSTART:20270105T150000Z\nEND:VEVENT").tipo); assertEquals(Codigo.Tipo.TEXTO, t("Mesa 14").tipo); assertEquals("menu.ejemplo.mx", t("menu.ejemplo.mx/carta").titulo)
        assertEquals(Codigo.Tipo.PAGO, t("00020101021226580014BR.GOV").tipo)
        // Lo raro se dice antes de abrirlo.
        assertEquals("banco.com.mx", Codigos.sitio("https://usuario:x@banco.com.mx:8080/a?b=1"))
        for ((u, dice) in listOf("https://paypal.com@malo.ru/x" to "esconde", "http://192.168.1.4/entrar" to "números", "https://xn--pypal-4ve.com" to "letras", "https://bit.ly/3abc" to "corto", "http://ejemplo.com" to "segura")) assertTrue("$u: ${t(u).ojo}", t(u).ojo.contains(dice))
        assertEquals("", t("https://www.gob.mx/curp").ojo)
    }

    @Test fun encuentraLoUtil() {
        val t = "Tu paquete llega hoy. Rastréalo en estafeta.com/rastreo o en https://www.ejemplo.mx/a?b=1. Dudas: 775 123 4567 o ventas@tienda.com.mx. Pedido 20261230, total $1,250.00\nMercado Libre: 482913 es tu código de seguridad. (55) 1234-5678"
        assertEquals(listOf("https://estafeta.com/rastreo", "https://www.ejemplo.mx/a?b=1"), Hallazgos.enlaces(t)); assertEquals(listOf("ventas@tienda.com.mx"), Hallazgos.correos(t))
        assertEquals(listOf("775 123 4567", "(55) 1234-5678"), Hallazgos.telefonos(t)); assertEquals("482913", Hallazgos.codigo(t))
        for ((s, c) in listOf("Tu código es 1234" to "1234", "WhatsApp code 123-456" to "123456", "G-845123 es tu código de verificación de Google" to "845123", "Nos vemos a las 8" to null, "Entrega 20 de enero" to null, "Pagaste 1500 pesos" to null)) assertEquals(s, c, Hallazgos.codigo(s))
        assertEquals("Enviar solicitud", Hallazgos.parecido("enviar solicitud", listOf("Cancelar", "Enviar solicitud", "Más tarde")) { it }); assertEquals(null, Hallazgos.parecido("comprar", listOf("Cancelar", "Más tarde")) { it })
    }

    private fun accion(t: String) = (Enrutador.interpretar(t) as? Orden.Propia)?.let { "${it.modulo}/${it.accion}" } ?: Enrutador.interpretar(t).toString()
    private val fallas = ArrayList<String>()
    private fun van(a: String, l: String) = l.split('|').map { it.trim() }.forEach { if (accion(it) != a) fallas += "«$it» → ${accion(it)}, no $a" }

    @Test fun entiendeLoDeLaPantalla() {
        van("encima/qr", "lee el código QR|escanea el código qr|Bark, lee el QR de la pantalla|qué dice ese qr|a dónde lleva ese código QR|escanea este código de barras|lee el QR que sale en la pantalla|me puedes leer el código qr que aparece|qr|revisa el código QR de mi pantalla|qué es ese QR|puedes escanear el código de la pantalla")
        van("encima/leer", "léeme la pantalla|qué dice aquí|léeme esto|qué hay en la pantalla|lee lo que dice la pantalla|léeme este artículo|lee en voz alta la pantalla|qué dice la pantalla|léeme esta noticia en voz alta")
        van("encima/copiar", "copia el texto de la pantalla|copia todo el texto|copia esto|copia lo que dice|cópiame todo")
        van("encima/codigo", "copia el código|copia el código de verificación|cópiame el código que sale ahí|copia el pin de la pantalla")
        van("encima/enlaces", "abre el enlace de la pantalla|abre ese link|abre el enlace|qué enlaces hay en la pantalla|abre la liga que sale")
        van("encima/telefono", "llama a ese número|marca el número que aparece|llama al número de la pantalla"); van("encima/anotar", "anota lo que dice la pantalla|guarda esta página|guárdame este artículo|anota esto")
        van("encima/resumir", "resume esta página|de qué trata esto|hazme un resumen de este artículo|resume lo que dice la pantalla"); van("encima/traducir", "traduce la pantalla|traduce esto|tradúceme este mensaje al español|qué dice en español")
        van("encima/explicar", "explícame esto|qué significa esto|ayúdame con este error"); van("encima/abajo", "desliza hacia abajo|baja la página|baja un poco la página"); van("encima/arriba", "desliza para arriba|sube la página")
        van("encima/tocar", "presiona enviar|dale clic a continuar|toca el botón de aceptar|pícale en siguiente"); van("encima/salir", "aparece|modo flotante|abre el asistente en pantalla|ponte encima"); van("encima/compartir", "comparte esta página|comparte el enlace de esta página")
        van("paginas/ir", "abre YouTube en el navegador|abre youtube en chrome|entra a la página del SAT|abre la página de Facebook|abre facebook punto com|abre facebook.com|abre www.upt.edu.mx|entra a sep punto gob punto mx|abre https://es.wikipedia.org/wiki/Hidalgo|busca la página del IMSS|ve al sitio de mercado libre|abre triple w punto gob punto mx|abre la página de la CURP|abre Instagram en mi navegador predeterminado|quiero entrar a la página de computrabajo")
        van("paginas/buscar", "abre la página de la secundaria 12 de Tulancingo|busca la página de tacos el güero|abre el sitio oficial de la feria de Pachuca"); van("paginas/preferir", "abre siempre en el navegador|las páginas siempre en la app")
        // Se parecen, pero son otra cosa.
        for ((t, n) in listOf("toca La Chona" to "PonerMusica", "toca la puerta" to "null", "abre YouTube" to "AbrirApp", "abre YouTube en la app" to "AbrirApp", "busca zapatos en internet" to "Buscar", "anota comprar leche" to "Anotar", "llama a mi mamá" to "Llamar", "toma captura de pantalla" to "Pantalla", "sube el volumen" to "Volumen", "lee mis notas" to "LeerNotas", "abre mis notas" to "pantallas", "guarda silencio" to "Callar")) if (!accion(t).contains(n)) fallas += "«$t» → ${accion(t)}, no $n"
        assertEquals("https://www.youtube.com", Paginas.de("yutub")?.second); assertTrue(Paginas.doble("face")); assertTrue(!Paginas.doble("spotify"))
        assertEquals("elegir web", "web", (Enrutador.interpretar("elijo donde abrir YouTube: en el navegador") as Orden.Propia)["donde"]); assertEquals("app", (Enrutador.interpretar("elijo donde abrir YouTube: pues en la app") as Orden.Propia)["donde"])
        assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty())
    }
}
