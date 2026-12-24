package mx.digipyme.bark

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import mx.digipyme.bark.acciones.Acciones
import mx.digipyme.bark.audio.Escucha
import mx.digipyme.bark.audio.Modelos
import mx.digipyme.bark.audio.Oido
import mx.digipyme.bark.cerebro.Catalogo
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.AjustesActivity
import mx.digipyme.bark.ui.MainActivity
import mx.digipyme.bark.voz.Voz
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Recorre Bark de punta a punta en un Android real o emulado, con grabaciones en lugar del micrófono. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PruebaCompleta {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = ins.targetContext
    private fun wav(n: String): ShortArray { val b = ins.context.assets.open(n).readBytes(); return ShortArray((b.size - 44) / 2) { ((b[45 + it * 2].toInt() shl 8) or (b[44 + it * 2].toInt() and 255)).toShort() } }

    private fun foto(nombre: String) {
        SystemClock.sleep(700)
        val d = File(ctx.getExternalFilesDir(null), "fotos").apply { mkdirs() }
        ins.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false)?.let { b ->
            File(d, "$nombre.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
            File(d, "$nombre.jpg").outputStream().use { Bitmap.createScaledBitmap(b, b.width / 3, b.height / 3, true).compress(Bitmap.CompressFormat.JPEG, 60, it) }
        }
    }

    private fun esperar(ms: Long, que: String, c: () -> Boolean) { val t = SystemClock.uptimeMillis(); while (!c()) { if (SystemClock.uptimeMillis() - t > ms) throw AssertionError("No pasó: $que. Estado ${Centro.estado} (${Centro.detalle}), dijiste «${Centro.dijiste}», respuesta «${Centro.respuesta}»"); SystemClock.sleep(50) } }

    @Test fun a_modelosYOido() {
        Modelos.preparar(ctx); assertTrue(Modelos.listos(ctx))
        val o = Oido(ctx); val a = wav("bark_bateria.wav"); val f = FloatArray(a.size) { a[it] / 32768f }
        val t = SystemClock.elapsedRealtime(); val dicho = o.transcribir(f)
        Log.i("BarkPrueba", "oído «$dicho» en ${SystemClock.elapsedRealtime() - t} ms para ${f.size / 16} ms"); o.cerrar()
        assertTrue(dicho, "bater" in dicho.lowercase())
    }

    @Test fun b_vozPropia() {
        val aj = Ajustes(ctx); val pasos = aj.pasosMedidos; val v = Voz(ctx, aj); v.cargar(); val t = SystemClock.elapsedRealtime(); val fin = CountDownLatch(1); var bien = false
        v.decir("Hola, soy Bark. Esta es mi voz.") { bien = it; fin.countDown() }
        assertTrue(fin.await(90, TimeUnit.SECONDS)); assertTrue(bien)
        // Al cambiar de calidad la medida empieza de nuevo, por eso también vale que hayan cambiado los pasos.
        assertTrue("no midió la voz", aj.velocidadVoz > 0 || aj.pasosMedidos != pasos)
        Log.i("BarkPrueba", "voz: ${SystemClock.elapsedRealtime() - t} ms en total, ${aj.velocidadVoz} s por segundo, de $pasos a ${aj.pasosMedidos} pasos"); v.cerrar()
    }

    @Test fun c_memoriaYAvisos() {
        Memoria(ctx).use { m -> m.borrarNotas(); m.anotar("Comprar leche"); assertEquals("Comprar leche", m.notas().single().texto)
            val copia = m.exportar(); m.borrarNotas(); assertTrue(m.importar(copia) >= 1); assertEquals(1, m.notas().size); m.borrarNotas() }
        assertTrue(Acciones(ctx).apps().isNotEmpty())
        assertTrue(Acciones(ctx).volumen("fijar", 50).startsWith("Volumen al"))
    }

    /** «Bark, ¿cuánta batería tengo?» → despierta, entiende, contesta y vuelve a esperar. La plática no lo despierta. */
    @Test fun d_dePuntaAPunta() {
        Ajustes(ctx).apply { bienvenida = true; pausaBateriaBaja = false; atento = false }
        val cola = ArrayDeque<Short>(); val azar = java.util.Random(1)
        Escucha.prueba = { b -> SystemClock.sleep(b.size / 16L); synchronized(cola) { for (i in b.indices) b[i] = ((cola.removeFirstOrNull()?.toInt() ?: 0) + azar.nextGaussian() * 25).toInt().toShort() }; b.size }
        fun decir(n: String) = synchronized(cola) { wav(n).forEach { cola.addLast(it) }; repeat(24000) { cola.addLast(0) } }
        ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("encender", true))
        esperar(90_000, "encender la escucha") { Centro.estado == Estado.ESPERA }
        foto("1_en_espera")
        SystemClock.sleep(1500); decir("sin_bark.wav"); SystemClock.sleep(6000)
        assertEquals("la plática no debe despertarlo", "", Centro.dijiste)
        decir("bark_bateria.wav")
        esperar(8000, "despertar") { Centro.estado == Estado.ESCUCHANDO }; foto("2_escuchando")
        esperar(30_000, "contestar") { "por ciento de batería" in Centro.respuesta }
        esperar(30_000, "hablar") { Centro.estado == Estado.HABLANDO }; foto("3_hablando")
        esperar(60_000, "volver a esperar") { Centro.estado == Estado.ESPERA }
        // Permiso antes de lo delicado, contestado en pantalla
        Memoria(ctx).use { it.anotar("Nota de prueba") }
        ServicioBark.actual!!.atender("borra todas mis notas", null)
        esperar(20_000, "pedir permiso") { Centro.pregunta != null }; foto("4_permiso")
        ServicioBark.actual!!.atender("sí", null)
        esperar(20_000, "borrar") { Memoria(ctx).use { it.notas().isEmpty() } }
        ServicioBark.actual!!.atender("pon un temporizador de 3 segundos", null)
        esperar(40_000, "avisar del temporizador") { "Terminó tu temporizador" in Centro.respuesta }
        ServicioBark.actual!!.atender("abre los ajustes", null); SystemClock.sleep(4000); foto("5_abrio_ajustes")
        ins.startActivitySync(Intent(ctx, AjustesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); foto("6_ajustes")
        ServicioBark.apagar(ctx); esperar(10_000, "apagarse") { ServicioBark.actual == null }
        assertEquals(Estado.APAGADO, Centro.estado)
        Escucha.prueba = null
        assertNotNull(ins)
    }

    /** Baja de verdad el modelo más chico y comprueba su huella. Solo si se pide: am instrument -e bajar si */
    @Test fun e_bajarModelo() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("bajar") == "si")
        val m = Catalogo.porClave("qwen3.5-0.8b")!!; val id = Catalogo.descargar(ctx, m, soloWifi = false)
        val t = SystemClock.uptimeMillis(); var a = Catalogo.avance(ctx, id)!!
        while (a.estado != DownloadManager.STATUS_SUCCESSFUL) {
            assertTrue("falló: ${a.motivo}", a.estado != DownloadManager.STATUS_FAILED); assertTrue("tardó: $a", SystemClock.uptimeMillis() - t < 400_000)
            SystemClock.sleep(1000); a = Catalogo.avance(ctx, id)!!
        }
        assertTrue(Catalogo.verificar(ctx, m)); assertTrue(Catalogo.descargado(ctx, m))
        Log.i("BarkPrueba", "modelo bajado y comprobado en ${(SystemClock.uptimeMillis() - t) / 1000} s")
        Catalogo.borrar(ctx, m); assertTrue(!Catalogo.descargado(ctx, m))
    }
}
