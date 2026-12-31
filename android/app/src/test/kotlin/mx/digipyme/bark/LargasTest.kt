package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Arreglos
import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Largas
import mx.digipyme.bark.cerebro.Modulos
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Respuestas
import mx.digipyme.bark.texto.Texto
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oraciones largas, como se platica: ¿es para una herramienta o para la IA? Las frases están en resources/largas_*.txt. */
class LargasTest {
    private val apps = setOf("whatsapp", "facebook", "uber", "bbva", "telegram", "roblox", "spotify", "youtube", "chrome", "gmail", "maps")
    private val respuestas by lazy { java.io.File("src/main/assets/respuestas.txt").useLines { Respuestas(it) } }
    private fun esApp(t: String) = Texto.plano(t) in apps

    /** El mismo camino que sigue Cerebro. Un «?» al final: antes de hacerlo pregunta. */
    private fun decide(dicho: String): String {
        val o = Enrutador.varias(dicho, ::esApp)?.first() ?: Enrutador.interpretar(dicho)
        if ((dicho.split(' ').size >= 7 || o == null) && !viejo) return Largas({ Enrutador.interpretar(it) }, ::esApp, Modulos::quiza).buscar(dicho, o)?.let { nombre(it.orden) + if (it.pregunta != null) "?" else "" } ?: "IA"
        if (o != null) return nombre(o)
        Modulos.quiza(Arreglos.limpiar(dicho))?.let { return nombre(it.orden) + if (it.pregunta != null) "?" else "" }
        return "IA"
    }
    /** Para comparar con lo que hacía antes de reconocer oraciones largas. */
    private var viejo = false
    private fun nombre(o: Orden) = if (o is Orden.Propia) "${o.modulo}/${o.accion}" else o.javaClass.simpleName
    private fun casa(espera: String, sale: String) = sale.trimEnd('?').let { it == espera || it.startsWith("$espera/") }

    private fun medir(archivo: String): Triple<Int, Int, Int> {
        val l = java.io.File("src/test/resources/$archivo").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.substringBefore(": ") to it.substringAfter(": ") }
        var bien = 0; var falsas = 0; var perdidas = 0
        for ((e, t) in l) { val s = decide(t); if (casa(e, s)) bien++ else { if (e == "IA") falsas++ else if (s == "IA") perdidas++; if (!viejo) println("  $archivo «$t» → $s, no $e") } }
        println("$archivo: ${l.size} frases, $bien bien, $falsas pláticas tomadas por orden, $perdidas órdenes mandadas a la IA, ${l.size - bien - falsas - perdidas} con otra orden")
        return Triple(l.size, bien, falsas)
    }

    @Test fun oracionesLargas() {
        viejo = true; println("antes:"); medir("largas_a.txt"); medir("largas_b.txt"); medir("largas_c.txt"); viejo = false; println("ahora:")
        val (n, bien, falsas) = medir("largas_a.txt"); medir("largas_b.txt"); val (m, bien2, falsas2) = medir("largas_c.txt")
        assertTrue("solo $bien de $n", bien >= n * 0.93); assertTrue("$falsas pláticas tomadas por orden", falsas <= 1); assertTrue("solo $bien2 de $m", bien2 >= m * 0.8); assertTrue("$falsas2 pláticas tomadas por orden", falsas2 <= 2)
    }

    /** Lo que una herramienta pone como ejemplo se hace igual aunque sea largo, sin preguntar de más. */
    @Test fun losEjemplosLargosSeRespetan() {
        val extra = listOf("comprime las últimas 2 fotos a menos de 40 kb", "convierte las últimas 3 fotos que tomé a png", "pasa a texto el último audio de whatsapp que me mandaron"); val l = Largas({ Enrutador.interpretar(it) }, ::esApp, Modulos::quiza); val fallas = ArrayList<String>()
        for (e in (Modulos.TODOS.flatMap { it.ejemplos + it.guias.flatMap { g -> g.di } } + extra).filter { it.split(' ').size >= 7 && Enrutador.varias(it, ::esApp) == null }) { val o = Enrutador.interpretar(e) as? Orden.Propia ?: continue; val r = l.buscar(e, o); val q = r?.orden as? Orden.Propia; if (r?.pregunta != null || q?.modulo != o.modulo || q.accion != o.accion || q.datos.keys != o.datos.keys) fallas += "«$e» → ${r?.orden} ${r?.pregunta.orEmpty()}, no $o" }
        assertTrue(fallas.joinToString("\n"), fallas.isEmpty())
    }
}
