package mx.digipyme.bark

import mx.digipyme.bark.medios.Bloque
import mx.digipyme.bark.medios.Habla
import mx.digipyme.bark.medios.Palabra
import mx.digipyme.bark.medios.Subtitulos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class HablaTest {
    private fun tono(hz: Int, f: Double, s: Double) = FloatArray((hz * s).toInt()) { (0.5 * sin(2 * PI * f * it / hz)).toFloat() }
    private fun rms(x: FloatArray, a: Int = 500, b: Int = x.size - 500): Double { var s = 0.0; for (i in a until b) s += x[i] * x[i]; return sqrt(s / (b - a)) }

    @Test fun remuestrea() {
        for (hz in listOf(8000, 22050, 24000, 44100, 48000)) {
            val r = Habla.Remuestreo(hz); val x = tono(hz, 440.0, 2.0); val y = x.toList().chunked(1777).map { r.pasar(it.toFloatArray()) }.plus(r.fin()).reduce { a, b -> a + b }
            assertTrue("$hz → ${y.size}", abs(y.size - 32000) < 60); assertEquals(0.3535, rms(y), 0.01)
            // La fase no se mueve: es el mismo tono, muestra por muestra.
            for (i in 2000 until 30000 step 97) assertEquals(0.5 * sin(2 * PI * 440 * i / 16000), y[i].toDouble(), 0.03)
        }
        // Un silbido de 11 kHz no debe colarse como otro sonido.
        val r = Habla.Remuestreo(48000); assertTrue(rms(r.pasar(tono(48000, 11000.0, 1.0))) < 0.01)
    }

    @Test fun cortaEnLoCallado() {
        val x = tono(16000, 200.0, 35.0); for (s in listOf(7.0, 16.2, 24.0)) for (i in (s * 16000).toInt() until ((s + 0.4) * 16000).toInt()) x[i] = 0f
        val l = ArrayList<Pair<Long, Int>>(); val c = Habla.Cortador { t, a -> l += t to a.size }; x.toList().chunked(5000).forEach { c.agregar(it.toFloatArray()) }; c.fin()
        assertEquals(x.size, l.sumOf { it.second }); assertTrue("$l", l.size == 4); var t = 0L; for ((a, n) in l) { assertEquals(t * 1000 / 16000, a); t += n }
        for ((i, s) in listOf(7.0, 16.2, 24.0).withIndex()) assertTrue("$l", l[i + 1].first / 1000.0 in s..s + 0.4)
    }

    @Test fun retomaDondeSeQuedo() { val l = ArrayList<Long>(); val c = Habla.Cortador(16000L * 60) { t, _ -> l += t }; c.agregar(FloatArray(16000)); c.fin(); assertEquals(listOf(60000L), l) }

    @Test fun juntaPalabras() {
        val a = FloatArray(16000 * 4) { if (it in 1600..48000) 0.2f * sin(it * 0.1f) else 0f }
        val p = Habla.palabras(arrayOf("▁De", "s", "pe", "r", "tó", "▁con", "▁el", ".", "▁BERGA"), floatArrayOf(0.4f, 0.98f, 1.06f, 1.14f, 1.3f, 1.6f, 1.8f, 3.0f, 4.1f), 10_000, a)
        assertEquals(listOf("Despertó", "con", "el."), p.map { it.texto }) // lo último cayó en puro silencio: no se dijo
        assertTrue("$p", p[0].desde in 10_350..10_500 && p[0].hasta in 10_900..11_050); assertTrue(p[2].hasta < 11_700)
        assertEquals(emptyList<Palabra>(), Habla.palabras(emptyArray(), FloatArray(0), 0, a))
    }

    /** El dictado marca «No» medio segundo antes de que suene. Perderlo voltea lo que se dijo. */
    @Test fun noSeComeLaPrimeraPalabra() {
        val a = FloatArray(16000 * 8) { if (it / 16000.0 in 1.1..2.4 || it / 16000.0 in 4.7..6.0) 0.2f * sin(it * 0.1f) else 0f }
        val p = Habla.palabras(arrayOf(" La", " regla", " es", ".", " No", " quiero", " más", "?", ".", " CIPINZ"), floatArrayOf(0f, 1.5f, 2.2f, 4.6f, 4.7f, 5.1f, 5.9f, 6.3f, 6.4f, 8.0f), 0, a)
        assertEquals(listOf("La", "regla", "es.", "No", "quiero", "más?"), p.map { it.texto }); assertTrue("$p", p[0].desde in 1050..1200 && p[3].desde in 4650..4800); assertTrue(p.zipWithNext().all { (x, y) -> x.desde < y.desde })
    }

    @Test fun limpiaLetras() { for ((a, b) in listOf("JjóvenE" to "Jóvene", "DIíaS" to "Días", "UPT" to "UPT", "hola" to "hola", "Tulancingo." to "Tulancingo.", "perro" to "perro", "leer" to "leer", "A" to "A", "¿Qué" to "¿Qué", "YouTube." to "YouTube.", "casA" to "casa")) assertEquals(b, Habla.limpia(a)) }

    @Test fun coseLosPedazos() {
        val a = listOf(Palabra("datos", 0, 400)); fun n(t: String, d: Long) = listOf(Palabra(t, d, d + 200))
        assertEquals("datos. El", Habla.coser(a, n("El", 1500)).joinToString(" ") { it.texto }); assertEquals("datos el", Habla.coser(a, n("El", 600)).joinToString(" ") { it.texto })
        assertEquals("datos Juan", Habla.coser(a, n("Juan", 600)).joinToString(" ") { it.texto }); assertEquals("El", Habla.coser(emptyList(), n("El", 0)).single().texto)
    }

    private fun habla(t: String, paso: Long = 330, pausaPunto: Long = 500): List<Palabra> { var c = 0L; return t.split(' ').map { w -> Palabra(w, c, c + 280).also { c += paso + if (w.last() == '.') pausaPunto else 0 } } }

    @Test fun parteEnLetreros() {
        val p = habla("La ciudad estaba en silencio, sin coches, sin perros, sin la radio de la vecina. Se asomó por la ventana y vio humo detrás del estadio. No abras la puerta.")
        for (m in listOf(Subtitulos.NORMAL, Subtitulos.ANGOSTOS, Subtitulos.CORTOS)) {
            val l = Subtitulos.partir(p, m); assertEquals(p.joinToString(" ") { it.texto }, l.joinToString(" ") { it.texto })
            for ((i, b) in l.withIndex()) { assertTrue("$b", b.texto.length <= m.letras * m.renglones + 7); assertTrue(b.hasta - b.desde >= 300); if (i > 0) assertTrue("se encima $b", l[i - 1].hasta <= b.desde) }
            assertTrue(l.none { "vecina. Se" in it.texto })
        }
        assertTrue(Subtitulos.partir(emptyList(), Subtitulos.NORMAL).isEmpty())
    }

    @Test fun escribeSrt() {
        val s = Subtitulos.srt(listOf(Bloque(1500, 3_723_004, "Hola"), Bloque(3_723_004, 3_724_000, "Una frase bastante larga que necesita dos renglones")))
        assertEquals("1\n00:00:01,500 --> 01:02:03,004\nHola\n\n2\n01:02:03,004 --> 01:02:04,000\nUna frase bastante larga\nque necesita dos renglones\n", s)
        assertEquals("1:02:03", Subtitulos.minuto(3_723_004)); assertEquals("0:07", Subtitulos.minuto(7400))
    }

    @Test fun corregirElTextoReparteElTiempo() {
        val b = Bloque.de(habla("uno dos tres")); assertEquals(listOf(0L, 330L, 660L), b.palabras().map { it.desde })
        val c = b.copy(texto = "uno y dos tres cuatro").palabras(); assertEquals(5, c.size); assertEquals(0L, c[0].desde); assertEquals(b.hasta, c.last().hasta); assertTrue(c.zipWithNext().all { it.first.desde < it.second.desde })
        assertEquals(500L, b.mover(500).palabras()[0].desde)
    }

    @Test fun parrafosLegibles() { val p = Habla.parrafos(habla(List(60) { "Una oración de cinco palabras." }.joinToString(" "))); assertTrue("${p.size}", p.size in 3..6); assertTrue(p.all { it.texto.last() == '.' }) }
}
