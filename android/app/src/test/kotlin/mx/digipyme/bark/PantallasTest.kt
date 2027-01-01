package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Guias
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.ui.Indice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** El buscador y «abre los ajustes de…»: con las palabras de siempre se llega a cada cosa. */
class PantallasTest {
    private val fallas = ArrayList<String>()
    private fun listo() = assertTrue(fallas.joinToString("\n"), fallas.isEmpty())

    @Test fun cadaOpcionSeEncuentraPorSuNombre() { for (o in Indice.TODO) if (Indice.buscar(o.titulo).take(4).none { it.titulo == o.titulo }) fallas += "«${o.titulo}» no sale: ${Indice.buscar(o.titulo).take(4).map { it.titulo }}"; listo() }

    @Test fun conOtrasPalabras() {
        for ((q, t) in listOf("quitar fondo a una foto" to "Fotos", "transcribir" to "Audio a texto", "grabar clase" to "Audio a texto", "sensibilidad" to "Qué tan fácil me despierto", "respaldo" to "Guardar copia", "cambiar voz" to "Elegir voz", "gemini" to "IA externa", "clima" to "Tu ciudad", "xiaomi" to "Que no me cierren", "duplicados" to "Archivos repetidos", "virus" to "Revisar mis apps",
            "escaner" to "Imagen a PDF", "crear word" to "Crear documento", "foto de libreta" to "Imagen a PDF", "powerpoint" to "Documentos", "spotify" to "Reproductor preferido", "tareas" to "Pendientes", "alarma" to "Recordatorios", "calendario" to "Conectores", "se apaga" to "Que no me cierren", "notion" to "Conectores", "acelerar" to "Limpiar", "mp3" to "Audio de un video", "pitido" to "Tono al escuchar", "brilo" to "Brillo", "musca" to "Música"))
            if (Indice.buscar(q).take(5).none { it.titulo == t }) fallas += "«$q» no lleva a $t: ${Indice.buscar(q).take(5).map { it.titulo }}"; listo()
    }

    /** Al escribirle algo a Bark no deben salir opciones que no vienen al caso. */
    @Test fun lasPeticionesNoSonBusquedas() { for (q in listOf("pon una alarma a las 7", "hola cómo estás", "cuánto es 25 por 4", "mándale un mensaje a Ana", "quién fue Benito Juárez", "abre whatsapp", "anota comprar leche", "qué hora es")) Indice.buscar(q, exacto = true, tope = 3).let { if (it.isNotEmpty()) fallas += "«$q» sugiere ${it.map { x -> x.titulo }}" }; listo() }

    @Test fun hablando() {
        fun va(t: String, accion: String, que: String = "") { val o = Enrutador.interpretar(t); if (o !is Orden.Propia || o.modulo != "pantallas" || o.accion != accion || que.isNotEmpty() && o["que"] != que) fallas += "«$t» → $o" }
        va("abre mis notas", "notas"); va("llévame a mis pendientes", "pendientes"); va("enséñame mis recordatorios", "avisos"); va("abre mis órdenes", "ensenado"); va("abre todas las opciones", "todo"); va("abre los ajustes de voz", "ajuste", "voz"); va("abre los ajustes del micrófono", "ajuste", "escucha"); va("cambia la configuración de la ia", "ajuste", "ia")
        va("dónde cambio la voz", "ir"); va("dónde quito el tono al escuchar", "ir", "Tono al escuchar"); va("en dónde pongo mi ciudad", "ir", "Tu ciudad"); va("dónde está la opción de borrar historial", "ir", "Borrar historial de plática")
        for (t in listOf("abre los ajustes de wifi", "abre los ajustes del teléfono", "lee mis notas", "dónde está Pachuca", "dónde queda el oxxo", "abre notas", "abre spotify", "abre los ajustes", "abre los ajustes de bark")) Enrutador.interpretar(t).let { if (it is Orden.Propia && it.modulo == "pantallas") fallas += "«$t» no debía ser una pantalla: $it" }; listo()
    }

    @Test fun lasGuiasEstanEnUnTema() { assertEquals(Guias.TODAS.size, Guias.POR_TEMA.sumOf { it.second.size }); for (g in Guias.TODAS) Indice.herramienta(g.titulo); assertEquals(Indice.HERRAMIENTAS.size, Indice.HERRAMIENTAS.map { it.titulo }.toSet().size) }

    /** Los atajos de la principal salen sin IA, a cualquier hora. */
    @Test fun losAtajosSeEntienden() { val r = mx.digipyme.bark.cerebro.Respuestas(java.io.File("src/main/assets/respuestas.txt").readLines().asSequence()); for (h in 0..23) for (t in Indice.atajos(h).second) if (Enrutador.interpretar(t) == null && r.buscar(t) == null) fallas += "«$t» no se entiende"; listo() }
    @Test fun laBarraTraeTodo() { val b = Indice.POR_TEMA.flatMap { it.second }.map { it.titulo }; assertEquals(emptySet<String>(), Indice.HERRAMIENTAS.map { it.titulo }.toSet() - b.toSet()); assertEquals(b.size, b.toSet().size) }

    /** Android no entiende los arcos con las banderas pegadas («0 0013 0»): la pantalla se cierra al dibujar el ícono. Se arregla con herramientas/arcos.py. */
    @Test fun losIconosSeDibujan() { val arco = Regex("[aA]([^a-zA-Z]*)"); val num = Regex("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)")
        val mal = java.io.File("src/main/res/drawable").listFiles()!!.filter { it.extension == "xml" }.filter { f -> Regex("pathData=\"([^\"]*)\"").findAll(f.readText()).any { p -> arco.findAll(p.groupValues[1]).any { a -> val n = num.findAll(a.groupValues[1]).map { it.value }.toList(); n.size % 7 != 0 || n.chunked(7).any { it[3] !in setOf("0", "1") || it[4] !in setOf("0", "1") } } } }.map { it.name }
        assertTrue(mal.toString(), mal.isEmpty()) }
}
