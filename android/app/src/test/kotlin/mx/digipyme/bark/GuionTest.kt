package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Respuestas
import mx.digipyme.bark.cerebro.Saber
import mx.digipyme.bark.voz.Guion
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Escribe la lista de lo que hay que grabar (clave, texto, inglés) para herramientas/voces/grabar.py. */
class GuionTest {
    @Test fun escribeElGuion() {
        val a = File("src/main/assets")
        val l = Guion.lineas(Respuestas(File(a, "respuestas.txt").readLines().asSequence()), Saber(File(a, "saber.txt").readLines().asSequence()))
        assertTrue(l.size > 800)
        File("build").mkdirs(); File("build/guion.tsv").writeText(l.joinToString("\n") { "${it.clave}\t${it.texto}\t${it.ingles}" })
        println("${l.size} líneas para grabar")
    }
}
