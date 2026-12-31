package mx.digipyme.bark

import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import mx.digipyme.bark.audio.Escucha
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.MainActivity
import java.io.File

/** Lo que usan todas las pruebas en el teléfono: prender a Bark, pedirle algo y tomar una foto de la pantalla. */
abstract class ConBark {
    protected val ins = InstrumentationRegistry.getInstrumentation()
    protected val ctx: Context = ins.targetContext
    protected fun wav(n: String): ShortArray { val b = ins.context.assets.open(n).readBytes(); return ShortArray((b.size - 44) / 2) { ((b[45 + it * 2].toInt() shl 8) or (b[44 + it * 2].toInt() and 255)).toShort() } }

    // Sin esta bandera, la prueba apagaría los servicios de accesibilidad, y uno de ellos es el de Bark.
    protected val ua get() = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private fun corre(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ua.executeShellCommand(c)).use { it.readBytes().decodeToString() }
    protected fun shell(c: String): String { if (!c.startsWith("input ")) return corre(c); sinAvisosAjenos(); val r = corre(c); if ("HOME" in c) { SystemClock.sleep(600); if (sinAvisosAjenos()) corre(c) }; return r }
    /** En el emulador a veces se atora otra app (su pantalla de inicio) y su aviso tapa la nuestra: se cierra. Si la atorada fuera Bark, se queda y la prueba falla. */
    private fun sinAvisosAjenos(): Boolean { val f = corre("dumpsys window").lineSequence().firstOrNull { "mCurrentFocus" in it }.orEmpty(); if ("Not Responding" !in f || "mx.digipyme.bark" in f) return false
        Log.w("BarkPrueba", "se atoró otra app: $f"); corre("am force-stop " + Regex("Not Responding: ([\\w.]+)").find(f)?.groupValues?.get(1).orEmpty()); SystemClock.sleep(1200); return true }

    /** El inicio del emulador a veces se atora y su aviso tapa la pantalla: se le da «Wait». Si el atorado fuera Bark, se queda y la prueba lo enseña. */
    private fun quitarAvisoAjeno() = runCatching {
        val r = ua.rootInActiveWindow ?: return@runCatching; val a = r.findAccessibilityNodeInfosByText("responding").firstOrNull() ?: return@runCatching
        if ("Bark" !in a.text.toString()) { r.findAccessibilityNodeInfosByText("Wait").firstOrNull { it.isClickable }?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK); Log.i("BarkPrueba", "aviso ajeno: ${a.text}"); SystemClock.sleep(900) }
    }
    protected fun foto(nombre: String) {
        SystemClock.sleep(700); quitarAvisoAjeno()
        val d = File(ctx.getExternalFilesDir(null), "fotos").apply { mkdirs() }
        ua.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false)?.let { b ->
            File(d, "$nombre.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
            File(d, "$nombre.jpg").outputStream().use { Bitmap.createScaledBitmap(b, b.width / 3, b.height / 3, true).compress(Bitmap.CompressFormat.JPEG, 60, it) }
        }
    }

    protected fun esperar(ms: Long, que: String, c: () -> Boolean) { val t = SystemClock.uptimeMillis(); while (!c()) { if (SystemClock.uptimeMillis() - t > ms) throw AssertionError("No pasó: $que. Estado ${Centro.estado} (${Centro.detalle}), dijiste «${Centro.dijiste}», respuesta «${Centro.respuesta}»"); SystemClock.sleep(50) } }

    protected fun pedir(t: String, ms: Long = 20_000, contesta: Boolean = false): String {
        val s = ServicioBark.actual!!; if (!contesta) { s.atender("cállate", null); SystemClock.sleep(150) }; s.atender(t, null)
        esperar(ms, "contestar «$t»") { Centro.dijiste == t && Centro.respuesta.isNotBlank() }
        Log.i("BarkPrueba", "«$t» → «${Centro.respuesta.replace("\n", " / ")}» ${Centro.fuente}"); return Centro.respuesta
    }
    protected fun prender() { Ajustes(ctx).apply { bienvenida = true; pausaBateriaBaja = false }
        Escucha.prueba = { b -> SystemClock.sleep(b.size / 16L); b.fill(0); b.size }
        ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("encender", true)); esperar(90_000, "encender") { Centro.estado == Estado.ESPERA } }
}
