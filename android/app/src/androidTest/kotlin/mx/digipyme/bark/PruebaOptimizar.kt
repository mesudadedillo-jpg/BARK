package mx.digipyme.bark

import android.app.NotificationManager
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import mx.digipyme.bark.limpieza.AvisoLimpieza
import mx.digipyme.bark.limpieza.Diagnostico
import mx.digipyme.bark.limpieza.LimpiarActivity
import mx.digipyme.bark.servicio.ServicioBark
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** El diagnóstico con números reales del emulador, el aviso, y Bark sin voz. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PruebaOptimizar : ConBark() {
    private val nm get() = ctx.sistema<NotificationManager>()
    @After fun limpiar() { Ajustes(ctx).apply { hablar = true; avisoLimpieza = 7 }; nm.cancel(4); nm.cancel(5); ServicioBark.apagar(ctx) }
    private fun ver(que: String, nombre: String) { ins.startActivitySync(Intent(ctx, LimpiarActivity::class.java).putExtra("ver", que).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); SystemClock.sleep(5000); foto(nombre) }

    @Test fun a_diagnostico() {
        val d = Diagnostico(ctx); val t = SystemClock.elapsedRealtime(); val m = d.medir(); Log.i("BarkPrueba", "diagnostico en ${SystemClock.elapsedRealtime() - t} ms: $m")
        assertTrue(m.total > 0 && m.libre in 1 until m.total && m.ramTotal > 500_000_000 && m.ramLibre in 1 until m.ramTotal && m.bark > 10_000_000)
        val l = Diagnostico.revisar(m); Log.i("BarkPrueba", "hallazgos: ${l.map { "${it.que}: ${it.detalle}" }}")
        prender(); assertEquals(Diagnostico.decir(Diagnostico.revisar(d.medir())).substringBefore('.'), pedir("por qué está lento mi teléfono").substringBefore('.'))
        assertEquals("¿Quieres que revise por qué va lento tu teléfono?", pedir("anda trabado")); assertTrue("Encontré" in pedir("sí", contesta = true) || "No encontré" in Centro.respuesta || "no encontré" in Centro.respuesta)
        assertEquals("Va, lo reviso y lo optimizo.", pedir("optimiza mi teléfono")); 
        // Un problema puesto a propósito: el ahorro de batería.
        try { shell("dumpsys battery unplug"); shell("settings put global low_power 1"); shell("cmd power set-mode 1"); shell("settings put global window_animation_scale 1"); shell("settings put global animator_duration_scale 1"); var ya = 0L; esperar(40_000, "que se active el ahorro") { d.medir().ahorro || run { if (SystemClock.uptimeMillis() - ya > 4000) { ya = SystemClock.uptimeMillis(); shell("settings put global low_power 1"); shell("cmd power set-mode 1") }; false } }
            val x = Diagnostico.revisar(d.medir()).map { it.que }; assertTrue("$x", mx.digipyme.bark.limpieza.Freno.AHORRO in x && mx.digipyme.bark.limpieza.Freno.ANIMACIONES in x); assertTrue("Tiene puesto el ahorro de batería." in pedir("revisa mi teléfono")); ver("inicio", "27_acelerar")
        } finally { shell("settings put global window_animation_scale 0"); shell("settings put global animator_duration_scale 0"); shell("cmd power set-mode 0"); shell("settings put global low_power 0"); shell("dumpsys battery reset") }
        shell("appops set ${ctx.packageName} GET_USAGE_STATS allow"); assertTrue(d.veUso); assertNotNull(d.sinUsar()); ver("sin_usar", "28_sin_usar"); shell("appops set ${ctx.packageName} GET_USAGE_STATS default")
    }

    @Test fun b_aviso() {
        val a = Ajustes(ctx); a.avisoLimpieza = 7; shell("settings put global low_power 0")
        val hay = AvisoLimpieza.revisar(ctx, forzar = true); SystemClock.sleep(800); val n = nm.activeNotifications.firstOrNull { it.id == 4 }
        Log.i("BarkPrueba", "aviso: $hay ${n?.notification?.extras?.getCharSequence("android.title")} / ${n?.notification?.extras?.getCharSequence("android.text")}"); assertEquals(hay, n != null)
        val inv = mx.digipyme.bark.limpieza.Medidas(dias = 9, lleno = true, libre = 2_100_000_000); AvisoLimpieza.mostrar(ctx, AvisoLimpieza.nota(Diagnostico.revisar(inv), inv, 700_000_000)!!); esperar(5000, "ver el aviso") { nm.activeNotifications.any { it.id == 4 } }
        val y = nm.activeNotifications.first { it.id == 4 }.notification; assertEquals(listOf("Revisar", "No avisarme más"), y.actions.map { it.title.toString() }); shell("cmd statusbar expand-notifications"); SystemClock.sleep(1500); foto("30_aviso"); shell("cmd statusbar collapse"); SystemClock.sleep(500)
        assertFalse("no repite", AvisoLimpieza.revisar(ctx) && hay)
        AvisoLimpieza.programar(ctx); assertTrue(ctx.sistema<android.app.job.JobScheduler>().allPendingJobs.any { it.id == 41 }); AvisoLimpieza.Apagar().onReceive(ctx, Intent()); assertEquals(0, a.avisoLimpieza); assertTrue(ctx.sistema<android.app.job.JobScheduler>().allPendingJobs.none { it.id == 41 })
    }

    /** Sin voz: contesta escrito, sigue escuchando y suelta memoria. */
    @Test fun c_sinVoz() {
        prender(); val s = ServicioBark.actual!!; val d = Diagnostico(ctx); s.voz.prepararPropia(); assertTrue(s.voz.cargada); System.gc(); SystemClock.sleep(1500); val con = d.mio()
        assertEquals("Listo, me quedo sin voz y te contesto por escrito. Te sigo escuchando.", pedir("desactiva el modo voz")); assertFalse(Ajustes(ctx).hablar); assertTrue("el micrófono es aparte", Ajustes(ctx).atento)
        esperar(15_000, "soltar la voz") { !s.voz.cargada }; System.gc(); SystemClock.sleep(2500); val sin = d.mio(); Log.i("BarkPrueba", "memoria con voz ${con / 1_000_000} MB, sin voz ${sin / 1_000_000} MB, ahorra ${(con - sin) / 1_000_000} MB"); assertTrue("$con -> $sin", sin < con)
        shell("input keyevent KEYCODE_HOME"); SystemClock.sleep(1500); pedir("qué hora es"); assertFalse(s.hablando); esperar(5000, "respuesta escrita") { nm.activeNotifications.any { it.id == 5 } }; assertFalse("no volvió a cargarla", s.voz.cargada); foto("29_sin_voz")
        assertEquals("Listo, ya te hablo otra vez.", pedir("activa la voz")); assertTrue(Ajustes(ctx).hablar); esperar(30_000, "volver a cargar la voz") { s.voz.cargada }
    }
}
