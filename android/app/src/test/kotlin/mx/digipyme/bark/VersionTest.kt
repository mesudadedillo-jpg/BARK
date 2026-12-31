package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.version.Nueva
import mx.digipyme.bark.version.Plan
import mx.digipyme.bark.version.Trozos
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.Random

class VersionTest {
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)
    /** Lo mismo que hace publicar.py. */
    private fun aviso(b: ByteArray, cod: Long = 12): String {
        val l = ArrayList<Int>(); val h = java.io.ByteArrayOutputStream()
        Trozos.cortar(b.inputStream()) { _, x, i, n -> l += n; h.write(sha(x.copyOfRange(i, i + n)).copyOf(12)) }
        return """{"version":"0.12.0","codigo":$cod,"minimo":28,"peso":${b.size},"sha256":"${sha(b).joinToString("") { "%02x".format(it) }}","novedades":["Una cosa"],"largos":$l,"huellas":"${Base64.getEncoder().encodeToString(h.toByteArray())}"}"""
    }
    private fun armar(p: Plan, viejo: ByteArray, nuevo: ByteArray): ByteArray { val o = java.io.ByteArrayOutputStream(); for (x in p.pasos) if (x.mio >= 0) o.write(viejo, x.mio.toInt(), x.largo.toInt()) else o.write(nuevo, x.nuevo.toInt(), x.largo.toInt()); return o.toByteArray() }

    /** Con cosas metidas, quitadas y cambiadas, el resultado es idéntico y se baja poco. */
    @Test fun soloLoQueCambio() {
        val r = Random(7); val viejo = ByteArray(20_000_000).also { r.nextBytes(it) }; val pega = ByteArray(70_001).also { r.nextBytes(it) }
        val nuevo = viejo.copyOfRange(0, 3_000_000) + pega + viejo.copyOfRange(3_000_000, 9_000_000) + viejo.copyOfRange(9_100_000, 19_000_000) + ByteArray(900_000) + viejo.copyOfRange(19_000_000, 20_000_000).also { it[500] = 1 }
        val n = Nueva.leer(aviso(nuevo)); val p = Plan.hacer(n, Trozos.mapa(viejo.inputStream()))
        assertArrayEquals(nuevo, armar(p, viejo, nuevo)); assertTrue("baja ${p.baja}", p.baja < 2_500_000); assertEquals(nuevo.size.toLong(), p.pasos.sumOf { it.largo })
        assertEquals(0L, Plan.hacer(n, Trozos.mapa(nuevo.inputStream())).baja); assertEquals(1, Plan.hacer(n, emptyMap()).pasos.size)
    }
    /** Da igual de a cuánto entregue el disco. */
    @Test fun cortaIgualDeAPoquitos() {
        val b = ByteArray(3_000_000).also { Random(3).nextBytes(it) }; fun cortes(e: java.io.InputStream) = ArrayList<Pair<Long, Int>>().also { l -> Trozos.cortar(e) { p, _, _, n -> l += p to n } }
        val a = cortes(b.inputStream()); assertEquals(a, cortes(object : java.io.FilterInputStream(b.inputStream()) { override fun read(x: ByteArray, o: Int, n: Int) = super.read(x, o, minOf(n, 777)) }))
        assertTrue(a.dropLast(1).all { it.second in Trozos.MINIMO..Trozos.MAXIMO }); assertEquals(emptyList<Pair<Long, Int>>(), cortes(ByteArray(0).inputStream())); assertEquals(listOf(0L to 5), cortes(ByteArray(5).inputStream()))
    }
    /** La herramienta que prepara la versión corta exactamente como la app. */
    @Test fun publicarCortaIgual() {
        val py = listOf("python3", "python").firstOrNull { runCatching { ProcessBuilder(it, "--version").start().waitFor() == 0 }.getOrDefault(false) } ?: return
        val d = File.createTempFile("bark", "").apply { delete(); mkdirs() }
        try {
            val b = ByteArray(4_000_000).also { Random(11).nextBytes(it) } + ByteArray(1_200_000); val f = File(d, "x.apk").apply { writeBytes(b) }
            val s = ProcessBuilder(py, File("../herramientas/publicar.py").path, f.path, d.path, "12", "0.12.0").redirectErrorStream(true).start(); val dijo = s.inputStream.bufferedReader().readText(); assertEquals(dijo, 0, s.waitFor())
            val n = Nueva.leer(File(d, "bark.json").readText()); assertEquals(12L, n.codigo); assertTrue(n.novedades.isNotEmpty()); assertEquals(0L, Plan.hacer(n, Trozos.mapa(b.inputStream())).baja); assertTrue(File(d, "Bark-0.12.0.apk").exists())
        } finally { d.deleteRecursively() }
    }
    @Test fun loMalHechoNoPasa() {
        val b = aviso(ByteArray(100_000)); Nueva.leer(b)
        for (m in listOf(b.replace("\"0.12.0\"", "\"../../x\""), b.replace("\"peso\":100000", "\"peso\":99999"), b.replace(Regex("\"sha256\":\"..."), "\"sha256\":\"zzz"), b.replace(Regex("\"huellas\":\"...."), "\"huellas\":\""), "{}", "hola")) assertTrue(m.take(60), runCatching { Nueva.leer(m) }.isFailure)
    }
    @Test fun seEntiende() {
        fun va(a: String, l: String) = l.split(" | ").forEach { t -> val o = Enrutador.interpretar(t); assertTrue("«$t» → $o", o is Orden.Propia && o.modulo == "version" && o.accion == a) }
        va("poner", "actualízate | actualiza Bark | actualiza la app | instala la nueva versión | descarga la actualización | ponte la última versión")
        va("buscar", "busca actualizaciones | hay una versión nueva | busca una versión nueva | ¿hay alguna actualización? | ya salió una nueva versión | estás actualizado | revisa si hay actualizaciones")
        va("ver", "qué versión tienes | qué versión eres | qué hay de nuevo en Bark | qué novedades tiene la app | versión de Bark")
        for (t in listOf("actualiza mi nota de compras", "qué hay de nuevo", "hay una versión en inglés de esa canción", "actualiza WhatsApp", "qué versión de Android tengo", "la nueva versión de la canción está padre")) { val o = Enrutador.interpretar(t); assertTrue("«$t» → $o", (o as? Orden.Propia)?.modulo != "version") }
    }
}
