package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.documentos.Mesa
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentosTest {
    private val fallas = ArrayList<String>(); private var n = 0
    private fun String.frases() = split('|').map { it.trim() }.filter { it.isNotEmpty() }
    private fun van(accion: String, l: String) = l.frases().forEach { n++; val o = Enrutador.interpretar(it); if ((o as? Orden.Propia)?.let { p -> p.modulo + "/" + p.accion } != "documentos/$accion") fallas += "«$it» → $o, esperaba $accion" }
    private fun noVan(l: String) = l.frases().forEach { n++; val o = Enrutador.interpretar(it); if ((o as? Orden.Propia)?.modulo == "documentos") fallas += "«$it» no es de documentos: $o" }
    private fun datos(t: String, vararg d: Pair<String, String>) { n++; val o = Enrutador.interpretar(t) as? Orden.Propia; if (o?.datos != mapOf(*d)) fallas += "«$t» → $o" }
    @After fun fin() { Mesa.visible = false; Mesa.conDocumento = false; println("documentos: $n frases, ${fallas.size} fallas"); assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty()) }

    @Test fun sinAbrirNada() {
        van("orden", """cambia la página 6 a la posición 5 | mueve la página seis a la posición cinco | elimina la página 3 | borra de la página 4 a la 7 | borra las páginas 2 y 5 | gira la página 2 | pon la última página al principio | intercambia la página 2 con la 4 | duplica la página 1 | extrae las páginas 2 a 4 | deja solo las páginas 1 a 3 | borra la diapositiva 2 | mueve la diapositiva 3 a la 1 | agrega una diapositiva
            | divide un pdf | divide el pdf en 2 | comprime el pdf | ponle contraseña a un pdf | quítale la contraseña al pdf | numera las páginas | invierte el orden de las páginas | firma el pdf | imprime el documento | resume el pdf | cómo se ve impreso el documento | elimina la página 3 del pdf | Bark, por favor quita la hoja 2 | cambia la primera página a la última posición | elimina x página | convierte el pdf a word | bájale el peso al pdf | pasa la página 6 a la 5 | revisa la ortografía | corrige las faltas de ortografía | busca errores en el documento | busca errores con la ia | abre el corrector""")
        van("abrir", "abre un documento | abre un pdf | abre el pdf contrato | edita el word de la tarea | abre una presentación | abre el archivo tarea final | quiero editar un documento | abre /sdcard/Download/tarea.pdf | abre el archivo descargas/tarea.pdf | abre la presentación de ventas")
        van("portadas", "abre mis portadas | crea una portada | muéstrame las portadas | hazme una portada para un trabajo | portadas"); van("orden", "léeme el pdf contrato | lee el documento en voz alta | modo estudio | ayúdame a estudiar con un pdf | ponle una portada al documento | versiones anteriores del documento | hazme preguntas de este pdf"); datos("léeme el pdf apuntes de cálculo", "texto" to "lee en voz alta", "buscar" to "apuntes de calculo")
        van("escanear", "escanea un documento | escanear | escanea mi tarea | quiero escanear unas hojas | abre el escáner | digitaliza este recibo"); van("fotos", "convierte mis fotos a pdf | haz un pdf con mis fotos"); van("imagenpdf", "imagen a pdf | imágenes a pdf | abre imagen a pdf | mejora la foto de mi libreta | recorta la foto de una hoja | aplana la hoja | blanquea mis apuntes | pasa mis apuntes a pdf | aclara la foto del pizarrón"); van("unir", "une varios pdf | junta dos pdf | combina pdfs en uno solo"); van("inicio", "abre mis documentos | abre el editor de documentos | editor de pdf"); van("plantillas", "abre plantillas de documentos | muéstrame las plantillas")
        van("crear", "hazme un documento sobre el agua | hazme una presentación sobre volcanes | crea un excel de gastos | genera un reporte de ventas de diciembre | necesito un ensayo sobre la ética | hazme una cotización para doña Lupe | crea un documento moderno sobre inteligencia artificial | hazme unas diapositivas del sistema solar | redacta una carta para mi jefe | haz un word sobre México")
        datos("cambia la página 6 a la posición 5 del pdf contrato", "texto" to "cambia la página 6 a la posición 5", "buscar" to "contrato"); datos("elimina la página 3 de descargas/tarea final.pdf", "texto" to "elimina la página 3", "buscar" to "descargas/tarea final pdf"); datos("en el pdf contrato borra la página 2", "texto" to "borra la página 2", "buscar" to "contrato")
        datos("elimina la página 3 del pdf", "texto" to "elimina la página 3 del pdf"); datos("hazme una presentación moderna sobre los volcanes", "tema" to "los volcanes", "formato" to "pptx"); datos("abre un documento"); datos("hazme un documento en pdf sobre reciclaje", "tema" to "reciclaje", "formato" to "pdf")
        for (t in listOf("hazme una presentación", "crea un documento")) { n++; val o = Enrutador.interpretar(t); if (o !is Orden.Preguntar) fallas += "«$t» → $o" else { val r = Enrutador.interpretar(o.completar + "los volcanes") as? Orden.Propia; if (r?.get("tema") != "los volcanes") fallas += "«${o.completar}los volcanes» → $r" } }
        noVan("""abre word | abre excel | abre documentos | abre archivos | abre la galería | sube el volumen | pon música | borra las notificaciones | borra fotos | borra documentos | borra archivos | elimina archivos repetidos | pasa la canción | pon la canción 3 | cambia de canción | pon el volumen al 5 | baja el brillo | cierra todas las apps | busca recetas | anota comprar hojas | recuérdame llevar las hojas a las 5 | pon una alarma a las 6 | crea una alarma | haz una nota | hazme un café | quién inventó el papel | qué es un pdf | abre la página de la escuela
            | ve a la página de youtube | abre google | cuántas hojas tiene un libro | guarda | deshaz | más grande | cambia Juan por Pedro | mándale un mensaje a Ana que diga ya imprimí la página 3 | crea un recordatorio para entregar el documento | manda un whatsapp a Luis | noticias de la presentación del iphone | necesito una tarea | quita la alarma de las 6 | toma una foto | abre la cámara""")
    }
    @Test fun conElDocumentoALaVista() {
        Mesa.visible = true; Mesa.conDocumento = true
        van("orden", """la página 6 a la 5 | cambia la 6 a la 5 | borra la 3 | deshaz | guarda | guárdalo | guarda una copia | pon la letra a 12 | cambia la letra a arial | justifica el texto | cambia Juan por Pedro | reemplaza hola por adiós | busca presupuesto | pásalo a pdf | conviértelo a word | suma la columna B | pon 250 en B3 | qué hay en B3 | borra la fila 4 | presentar | comprímelo | ponle contraseña | hazlo más ligero | céntralo | imprime | marca de agua que diga borrador | llena el formulario | une otro pdf | agrega una imagen | pega la imagen | pon una tabla de 3 por 4 | revisa la ortografía""".replace("la página 6 a la 5 | ", ""))
        van("orden", "léelo | lee en voz alta | modo estudio | hazme un examen | dame tarjetas de estudio | ponle una portada | ponle la portada de cálculo | ver versiones anteriores | historial de versiones | cómo estaba ayer | crea una portada | para de leer")
        noVan("sube el volumen | pon música de Luis Miguel | prende la linterna | pon una alarma a las 7 | baja el brillo | qué hora es | busca recetas en google | pon el volumen de la alarma al 5 | abre whatsapp | siguiente canción | busca videos en youtube | va a llover mañana")
    }

    /** El editor pide todas sus piezas a la vez. Si se agrega una y no se anota en index.html, abriría más lento. */
    @Test fun piezasDelEditor() {
        val d = java.io.File("src/main/assets/documentos"); val usa = Regex("""^(?:import|export)\b(?:[^;'"]*?from)? *'\./([\w.]+)'""", RegexOption.MULTILINE); val v = LinkedHashSet<String>(); val q = ArrayDeque(listOf("app.js"))
        while (q.isNotEmpty()) { val f = q.removeFirst(); if (v.add(f)) q += usa.findAll(d.resolve("js/$f").readText()).map { it.groupValues[1] } }
        val anotadas = Regex("""modulepreload" href="js/([\w.]+)"""").findAll(d.resolve("index.html").readText()).map { it.groupValues[1] }.toSet(); n++; if (v != anotadas) fallas += "faltan ${v - anotadas}, sobran ${anotadas - v}"
    }
}
