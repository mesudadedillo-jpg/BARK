package mx.digipyme.bark

import mx.digipyme.bark.audio.DetectorBark
import mx.digipyme.bark.audio.Escucha
import mx.digipyme.bark.audio.Grabacion
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random

class DetectorTest {
    private fun detector() = DetectorBark(File("src/main/assets/bark_detector.bin").inputStream())

    private fun wav(nombre: String): FloatArray {
        val b = javaClass.getResourceAsStream("/$nombre")!!.readBytes()
        return FloatArray((b.size - 44) / 2) { ((b[44 + it * 2 + 1].toInt() shl 8) or (b[44 + it * 2].toInt() and 255)) / 32768f }
    }

    /** Un segundo de cuarto en silencio y después la grabación, en bloques de 100 ms como el micrófono. */
    private fun maximo(audio: FloatArray): Float {
        val r = Random(1); val todo = FloatArray(16000) + audio + FloatArray(8000)
        for (i in todo.indices) todo[i] += (r.nextGaussian() * 8e-4).toFloat()
        val d = detector(); d.reiniciar(); var m = DetectorBark.SILENCIO; var i = 0
        while (i + DetectorBark.BLOQUE <= todo.size) { m = maxOf(m, d.procesar(todo, i, i + DetectorBark.BLOQUE)); i += DetectorBark.BLOQUE }
        return m
    }

    @Test fun oyeSuNombre() { val p = maximo(wav("bark_abre_whatsapp.wav")); assertTrue("puntaje $p", p > Escucha.umbralDe(50)) }
    @Test fun ignoraLaPlatica() { val p = maximo(wav("platica.wav")); assertTrue("puntaje $p", p < Escucha.umbralDe(50)) }
    @Test fun ignoraElSilencio() { val p = maximo(FloatArray(48000)); assertTrue("puntaje $p", p < Escucha.umbralDe(100)) }

    /** Tiene que sobrar tiempo: se ejecuta diez veces por segundo durante todo el día. */
    @Test fun esBarato() {
        val d = detector(); val b = FloatArray(1600); repeat(200) { d.procesar(b) }
        val t = System.nanoTime(); repeat(300) { d.procesar(b) }
        val ms = (System.nanoTime() - t) / 3e8
        println("detector: %.2f ms por cada 100 ms de audio".format(ms)); assertTrue("$ms ms", ms < 20)
    }

    @Test fun grabacionTermina() {
        val g = Grabacion(); val b = FloatArray(1600) { 0.1f }
        fun correr(voz: List<Boolean>): Pair<Grabacion.Paso, Int> { for ((i, v) in voz.withIndex()) { g.agregar(b, 1600); val p = g.paso(v, 0.1f); if (p == Grabacion.Paso.FIN) return p to i }; return Grabacion.Paso.SIGUE to voz.size }
        // «Bark, abre WhatsApp»: termina 0.9 s después de callarse.
        g.empezar(FloatArray(100), 5f, 6f)
        assertEquals(Grabacion.Paso.FIN to 18, correr(List(10) { true } + List(20) { false })); assertTrue(g.huboVoz); assertEquals(100 + 19 * 1600, g.audio().size)
        // Solo «Bark»: avisa de la pausa enseguida (para sonar el tono) y espera seis segundos.
        g.empezar(FloatArray(0), 5f, 6f); var tono = -1
        for (i in 0..80) { val p = g.paso(false, 0.1f); if (p == Grabacion.Paso.PAUSA) { assertEquals(-1, tono); tono = i }; if (p == Grabacion.Paso.FIN) { assertTrue(i in 58..60); break } }
        assertTrue("$tono", tono in 2..3); assertTrue(!g.huboVoz)
        assertArrayEquals(FloatArray(0), g.audio(), 0f)
        // «pon una alarma… a las siete»: cada pausa avisa una vez, y si sigue hablando no se corta.
        g.empezar(FloatArray(0), 5f, 6f); val pasos = (List(8) { true } + List(5) { false } + List(8) { true } + List(20) { false }).map { g.paso(it, 0.1f) }
        assertEquals(2, pasos.count { it == Grabacion.Paso.PAUSA }); assertTrue(Grabacion.Paso.FIN in pasos.drop(29).take(2)); assertTrue(Grabacion.Paso.FIN !in pasos.take(29))
    }
}
