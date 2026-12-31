package mx.digipyme.bark

import mx.digipyme.bark.ui.Latido
import mx.digipyme.bark.ui.Trazo
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class NucleoTest {
    private class Apunta : Trazo.Pluma {
        var x = 0f; var y = 0f; var lejos = 0f; var salto = 0f; var arcos = 0; var barrido = 0f
        private fun a(u: Float, v: Float) { x = u; y = v; lejos = maxOf(lejos, hypot(u, v)) }
        override fun mover(x: Float, y: Float) = a(x, y); override fun linea(x: Float, y: Float) = a(x, y); override fun cerrar() = Unit; override fun curva(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) = a(x, y)
        override fun arco(cx: Float, cy: Float, r: Float, desde: Float, barre: Float) {
            fun u(g: Float) = cx + r * cos(g * PI.toFloat() / 180)
            fun v(g: Float) = cy + r * sin(g * PI.toFloat() / 180)
            salto = maxOf(salto, hypot(u(desde) - x, v(desde) - y)); a(u(desde + barre), v(desde + barre)); arcos++; barrido += abs(barre)
        }
    }
    private val formas = JSONObject(File("src/main/assets/nucleo.json").readText())

    /** Cada arco empieza justo donde iba el trazo y nada se sale del logo: si el lector se equivoca de centro o de sentido, aquí se nota. */
    @Test fun lasFormasSeLeenBien() {
        var arcos = 0
        for (k0 in formas.keys()) { val k = k0 as String
            val x = formas.get(k); val a = x as? JSONArray
            val l: List<String> = if (x is String) listOf(x) else if (k == "pistas") List(a!!.length()) { a.getJSONObject(it).getString("d") } else if (k in listOf("placas", "juntas", "rejillas")) List(a!!.length()) { a.getString(it) } else continue
            for (d in l) { val p = Apunta(); Trazo.dictar(d, p); assertTrue("$k se corta: ${p.salto}", p.salto < 0.002f); assertTrue("$k se sale: ${p.lejos}", p.lejos < 1.05f); arcos += p.arcos } }
        assertTrue(arcos > 20); val c = Apunta(); Trazo.dictar(formas.getString("borde"), c); assertEquals(360f, c.barrido, 0.1f)
        val a = Apunta(); Trazo.dictar(formas.getString("aro"), a); assertTrue("el aro es un quinto de vuelta: ${a.barrido}", a.barrido in 125f..135f) // el de afuera y el de adentro
        assertEquals(Latido.PISTAS, formas.getJSONArray("pistas").length())
    }

    private fun corre(l: Latido, seg: Float, voz: (Float) -> Float = { 0f }) { var t = 0f; while (t < seg) { l.avanzar(0.016f, voz(t)); t += 0.016f } }

    @Test fun moradoSoloAlPensar() {
        val l = Latido(Random(3)); corre(l, 1f); assertEquals(0f, l.morado, 0f)
        l.modo = Latido.Modo.PENSANDO; corre(l, 3f); assertEquals(1f, l.morado, 0f); assertTrue(l.pulsos.size > 5)
        l.modo = Latido.Modo.HABLANDO; corre(l, 3f) { 0.5f }; assertEquals("al hablar regresa a su azul", 0f, l.morado, 0f)
    }
    /** Una respuesta corta dura menos de un segundo: el azul tiene que llegar antes, aunque el teléfono dibuje pocos cuadros. */
    @Test fun alHablarElAzulLlegaEnseguida() { for (dt in listOf(0.016f, 0.1f, 0.25f)) {
        val l = Latido(Random(3)); l.modo = Latido.Modo.PENSANDO; corre(l, 3f); l.modo = Latido.Modo.HABLANDO; var t = 0f; while (t < 0.499f) { l.avanzar(dt, 0.5f); t += dt }
        assertTrue("a medio segundo sigue morado (${l.morado}) con cuadros de $dt", l.morado < 0.05f)
    } }
    @Test fun seMueveConLaVozYRegresa() {
        val l = Latido(Random(3)); l.modo = Latido.Modo.HABLANDO; corre(l, 1f); val callado = l.escala[Latido.NUCLEO]
        var ondas = 0; var max = 0f; var t = 0f; while (t < 3f) { l.avanzar(0.016f, if (t % 0.4f < 0.2f) 0.9f else 0.05f); max = maxOf(max, l.escala[Latido.NUCLEO]); ondas = maxOf(ondas, l.ondas.size); t += 0.016f }
        assertTrue("casi no se abre: $max", max > callado + 0.5f); assertTrue(max <= 1f); assertTrue(ondas > 0)
        l.modo = Latido.Modo.REPOSO; corre(l, 3f); assertTrue(l.quieto); assertTrue(l.escala[Latido.NUCLEO] < 0.1f); for (i in 1..4) assertEquals(1f, l.escala[i], 0.002f)
    }
    @Test fun escuchandoSigueAzulPeroSeMueve() { val l = Latido(Random(3)); l.escucha = 1f; corre(l, 1f) { 0.8f }; assertTrue(l.escala[Latido.NUCLEO] > 0.5f); assertEquals(0f, l.morado, 0f) }
    /** Se ve igual a 30 que a 120 cuadros por segundo. */
    @Test fun noDependeDeLosCuadros() { fun g(dt: Float): Float { val l = Latido(Random(3)); l.modo = Latido.Modo.PENSANDO; var t = 0f; while (t < 2f) { l.avanzar(dt, 0f); t += dt }; return l.giro[Latido.IRIS] }; assertEquals(g(1 / 30f), g(1 / 120f), 3f) }
}
