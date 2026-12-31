package mx.digipyme.bark

import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import mx.digipyme.bark.encima.BarkPantalla
import mx.digipyme.bark.encima.Capa
import mx.digipyme.bark.encima.Encima
import mx.digipyme.bark.servicio.BarkInteraccion
import mx.digipyme.bark.servicio.ServicioBark
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** Bark encima de otra app, por sus dos puertas: asistente digital y accesibilidad. La otra app es Revista, del APK de pruebas. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PruebaEncima : ConBark() {
    private val p = "mx.digipyme.bark"
    private var desde = 0
    private fun diario() = shell("logcat -d -s Revista:I").lines()
    private fun revista() { desde = diario().size; ctx.startActivity(Intent().setComponent(ComponentName("$p.test", "$p.falso.Revista")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); SystemClock.sleep(2500) }
    private fun revistaDice(t: String) = diario().drop(maxOf(0, desde - 1)).any { t in it }
    private fun copiado(): String { var s = ""; ins.runOnMainSync { s = (ctx.getSystemService(ClipboardManager::class.java)).primaryClip?.getItemAt(0)?.text?.toString().orEmpty() }; return s }
    private fun vistas(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { vistas(g.getChildAt(it)) } } ?: emptyList())
    private fun capa(): Capa { val c = Encima.casa!!; val f = c.javaClass.getDeclaredField("capa").apply { isAccessible = true }; return f.get(c) as Capa }
    private fun seVe(t: String) = vistas(capa().panel).any { it.isShown && (it as? TextView)?.text?.toString().orEmpty().contains(t) }
    private fun preparar(ver: Boolean = true) { Ajustes(ctx).apply { bienvenida = true; hablar = false; atento = true; asomarse = true; saludar = true; verPantalla = ver; sitios = "" }; prender() }
    private fun asistente(si: Boolean) {
        if (si) shell("cmd role add-role-holder android.app.role.ASSISTANT $p 0") else { shell("cmd role clear-role-holders android.app.role.ASSISTANT 0"); shell("settings delete secure voice_interaction_service") }
        SystemClock.sleep(1500); Log.i("BarkPrueba", "asistente: " + shell("cmd role get-role-holders android.app.role.ASSISTANT").trim() + " · " + shell("settings get secure voice_interaction_service").trim() + " · lista ${BarkInteraccion.lista}")
    }
    private fun accesibilidad(si: Boolean) { if (si) { shell("settings put secure enabled_accessibility_services $p/$p.encima.BarkPantalla"); shell("settings put secure accessibility_enabled 1"); esperar(15_000, "conectar accesibilidad") { BarkPantalla.actual != null } } else { shell("settings delete secure enabled_accessibility_services"); SystemClock.sleep(1500) } }
    private fun cerrar() { ins.runOnMainSync { Encima.casa?.cerrar() }; esperar(5000, "cerrarse") { Encima.casa == null }; SystemClock.sleep(500) }

    @After fun limpiar() { runCatching { cerrar() }; accesibilidad(false) }

    /** Lo mismo por las dos puertas. */
    private fun recorrer(n: String) {
        esperar(12_000, "salir encima") { Encima.casa?.completo == true }; esperar(8000, "preguntar") { seVe(Capa.SALUDO) || seVe("Te escucho") }; val t = SystemClock.uptimeMillis(); foto("${n}_sale")
        esperar(20_000, "ofrecer leer el código") { seVe("Leer el código") }; Log.i("BarkPrueba", "vio la pantalla en ${SystemClock.uptimeMillis() - t} ms"); esperar(5000, "ofrecer copiar el código") { seVe("Copiar 482913") }; foto("${n}a_encima")
        assertEquals("Es un enlace a ejemplo.mx. ¿Lo abro?", pedir("lee el código QR de la pantalla")); assertEquals(1, Centro.tarjetas.size); assertEquals(listOf("Abrir", "Copiar", "Compartir"), Centro.tarjetas[0].acciones.map { it.first }); SystemClock.sleep(500); foto("${n}b_qr")
        assertTrue("se abrió solo", Encima.casa != null); pedir("no", contesta = true)
        val leido = pedir("léeme la pantalla"); assertTrue(leido, "mole de olla" in leido); assertFalse("leyó una contraseña", "secretisimo" in leido)
        pedir("copia el texto de la pantalla"); copiado().let { assertTrue(it, "chiles rellenos" in it && "secretisimo" !in it) }; SystemClock.sleep(500); foto("${n}c_texto")
        assertEquals("Listo, copié el código.", pedir("copia el código de verificación")); assertEquals("482913", copiado())
        if (n == "80") { fotosEn(Estado.PENSANDO, "80e_pensando"); fotosEn(Estado.HABLANDO, "80f_hablando", 2); fotoAlEmpezarAHablar("80g_empieza_a_hablar") }
        assertTrue(pedir("abre el enlace de la pantalla").startsWith("Es un enlace a ejemplo.mx")); pedir("no", contesta = true)
        val campo = vistas(capa().panel).filterIsInstance<EditText>().first(); ins.runOnMainSync { campo.requestFocus(); ctx.getSystemService(InputMethodManager::class.java).showSoftInput(campo, 0); campo.setText("busca recetas de mole") }; SystemClock.sleep(2500); foto("${n}d_teclado")
        val m = IntArray(2); ins.runOnMainSync { campo.getLocationOnScreen(m) }; Log.i("BarkPrueba", "campo en ${m.toList()} de ${ctx.resources.displayMetrics.heightPixels}, teclado ${shell("dumpsys input_method").lines().firstOrNull { "mInputShown" in it }?.trim()}")
    }

    @Test fun a_comoAsistente() {
        accesibilidad(false); asistente(true); preparar(); esperar(15_000, "conectar asistente") { BarkInteraccion.lista }; revista()
        Log.i("BarkPrueba", "abrir desde Android: " + shell("cmd voiceinteraction show").trim()); SystemClock.sleep(3000)
        if (Encima.casa == null) { Log.i("BarkPrueba", "con la tecla: " + shell("input keyevent 219").trim()); SystemClock.sleep(3000) }
        if (Encima.casa == null) { Log.i("BarkPrueba", shell("dumpsys voiceinteraction").take(3000)); ins.runOnMainSync { Encima.abrir(ctx) } }
        recorrer("80"); cerrar()
        // Al abrir otra cosa se quita solo.
        ins.runOnMainSync { Encima.abrir(ctx) }; esperar(10_000, "salir otra vez") { Encima.casa != null }; SystemClock.sleep(1500); /* al abrirla se quita y borra lo que dijiste, así que solo se espera la respuesta */ ServicioBark.actual!!.atender("abre la página del SAT", null); esperar(20_000, "abrir la página") { "navegador" in Centro.respuesta }; Log.i("BarkPrueba", "página: ${Centro.respuesta}"); esperar(6000, "quitarse al abrir") { Encima.casa == null }; SystemClock.sleep(1500); foto("81_navegador")
    }

    @Test fun b_chico() {
        asistente(true); preparar(); esperar(15_000, "conectar asistente") { BarkInteraccion.lista }; revista()
        val s = ServicioBark.actual!!; s.atender("cuánto es 25 por 4", null); esperar(8000, "asomarse") { Encima.casa != null }; esperar(8000, "contestar") { Centro.respuesta.isNotBlank() }; assertFalse(Encima.casa!!.completo); esperar(3000, "decirlo") { seVe("Son 100.") }; val duro = SystemClock.uptimeMillis(); foto("82_chico"); Log.i("BarkPrueba", "sigue tras la foto: ${Encima.casa != null} (${SystemClock.uptimeMillis() - duro} ms)")
        s.atender("cuánto es 12 por 12", null); esperar(8000, "asomarse otra vez") { Encima.casa != null }
        // Lo de abajo se sigue usando.
        shell("input tap 540 545"); SystemClock.sleep(900); foto("83_chico_toque"); assertTrue("el toque no llegó a la otra app", revistaDice("toque|Pedir mesa"))
        esperar(15_000, "irse solo") { Encima.casa == null }
    }

    @Test fun c_conAccesibilidad() {
        asistente(false); accesibilidad(true); preparar(); assertFalse(BarkInteraccion.lista); revista()
        ins.runOnMainSync { assertTrue(Encima.abrir(ctx)) }; recorrer("84"); cerrar()
        ins.runOnMainSync { Encima.abrir(ctx) }; esperar(10_000, "salir otra vez") { Encima.casa != null }; SystemClock.sleep(1500)
        assertEquals("Va.", pedir("desliza hacia abajo")); SystemClock.sleep(900); assertTrue("no se deslizó", revistaDice("deslizó|")); assertEquals("Va.", pedir("desliza hacia arriba")); SystemClock.sleep(900)
        esperar(8000, "que la otra app acabe de moverse") { BarkPantalla.actual?.encontrar("pedir mesa") != null }
        assertEquals("¿Toco «Pedir mesa»?", pedir("presiona pedir mesa")); assertFalse("lo tocó sin permiso", revistaDice("toque|")); s("sí"); esperar(6000, "tocar el botón") { revistaDice("toque|Pedir mesa") }
        cerrar(); ServicioBark.actual!!.atender("qué hora es", null); esperar(8000, "asomarse") { Encima.casa != null }; SystemClock.sleep(900); foto("85_chico_accesibilidad"); esperar(15_000, "irse solo") { Encima.casa == null }
    }
    private fun s(t: String) { ServicioBark.actual!!.atender(t, null) }

    /** Con «ver la pantalla» apagado no lee nada, y lo dice. */
    @Test fun d_sinVer() {
        accesibilidad(true); preparar(ver = false); revista(); ins.runOnMainSync { Encima.abrir(ctx) }; esperar(10_000, "salir") { Encima.casa != null }; SystemClock.sleep(1500)
        assertTrue(pedir("léeme la pantalla").startsWith("Tienes apagado")); assertEquals(null, BarkPantalla.actual?.mirada()); Ajustes(ctx).verPantalla = true; ServicioBark.apagar(ctx)
    }
}
