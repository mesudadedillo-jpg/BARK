package mx.digipyme.bark.servicio

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import mx.digipyme.bark.sistema
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Permiso opcional de accesibilidad: aprieta los botones del teléfono (inicio, atrás, recientes, bloquear, captura)
 * y el de «cerrar todo» de la vista de recientes. No recibe ningún evento (ver xml/botones.xml) y no recorre la pantalla:
 * solo pregunta por ese botón, y solo cuando se lo pides.
 */
open class BarkBotones : AccessibilityService() {
    override fun onServiceConnected() { actual = this }
    override fun onUnbind(i: Intent?): Boolean { if (actual === this) actual = null; return super.onUnbind(i) }
    override fun onDestroy() { if (actual === this) actual = null; super.onDestroy() }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /** Abre recientes y toca «cerrar todo». false = no encontró el botón en este teléfono. Bloquea unos segundos. */
    fun cerrarRecientes(): Boolean {
        if (!performGlobalAction(GLOBAL_ACTION_RECENTS)) return false
        val inicio = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet() + "com.android.systemui"
        val limite = System.currentTimeMillis() + 7000; var vueltas = 0
        while (System.currentTimeMillis() < limite) {
            Thread.sleep(250)
            val raiz = runCatching { rootInActiveWindow }.getOrNull() ?: continue
            val paquete = raiz.packageName?.toString() ?: continue
            if (paquete !in inicio) continue
            val boton = IDS.firstNotNullOfOrNull { raiz.findAccessibilityNodeInfosByViewId("$paquete:id/$it").firstOrNull { n -> n.isVisibleToUser } }
                ?: TEXTOS.firstNotNullOfOrNull { t -> raiz.findAccessibilityNodeInfosByText(t).firstOrNull { it.isVisibleToUser && (it.text ?: it.contentDescription)?.toString().equals(t, true) } }
            if (boton != null) {
                var n: AccessibilityNodeInfo? = boton
                while (n != null && !n.isClickable) n = n.parent
                val bien = (n ?: boton).performAction(AccessibilityNodeInfo.ACTION_CLICK)
                Thread.sleep(700)
                if (bien) { performGlobalAction(GLOBAL_ACTION_HOME); return true }
            }
            // Si no hay nada abierto, el teléfono lo dice o vuelve solo al inicio.
            if (VACIO.any { raiz.findAccessibilityNodeInfosByText(it).isNotEmpty() }) { performGlobalAction(GLOBAL_ACTION_HOME); return true }
            // En los Pixel y parecidos el botón queda al final de la fila de apps.
            if (++vueltas > 2) CARRUSEL.firstNotNullOfOrNull { raiz.findAccessibilityNodeInfosByViewId("$paquete:id/$it").firstOrNull() }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        }
        performGlobalAction(GLOBAL_ACTION_HOME)
        return false
    }

    companion object {
        @Volatile var actual: BarkBotones? = null; private set
        private val IDS = listOf("clearAnimView", "clear_all", "clear_all_button", "clear_all_recents_image_button", "clear_button", "recents_clear_all_button", "button_clear_all", "btn_clear_all", "clearButton", "recent_clear_all")
        private val TEXTOS = listOf("Cerrar todo", "Cerrar todas", "Borrar todo", "Borrar todas", "Limpiar todo", "Limpiar", "Clear all", "Close all")
        private val VACIO = listOf("No hay elementos recientes", "Sin elementos recientes", "No hay apps recientes", "No recent items")
        private val CARRUSEL = listOf("overview_panel", "recents_view")
    }
}

/**
 * Permiso opcional de notificaciones: sirve para una sola cosa, borrarlas todas cuando lo pides.
 * Android conecta estos servicios de forma permanente; este se desconecta en cuanto puede y solo vuelve
 * para la limpieza. Nunca pide la lista ni abre una notificación.
 */
class BarkLimpiador : NotificationListenerService() {
    override fun onListenerConnected() {
        val e = espera
        if (e != null) try { cancelAllNotifications(); bien = true } catch (x: Exception) { Log.w("Bark", "limpiar", x) } finally { espera = null; e.countDown(); Thread.sleep(300) }
        runCatching { requestUnbind() }
    }

    companion object {
        @Volatile private var espera: CountDownLatch? = null
        @Volatile private var bien = false
        private fun yo(ctx: Context) = ComponentName(ctx, BarkLimpiador::class.java)
        fun permitido(ctx: Context) = if (Build.VERSION.SDK_INT >= 27) ctx.sistema<NotificationManager>().isNotificationListenerAccessGranted(yo(ctx)) else false

        /** Bloquea hasta que termina (o se rinde a los 4 segundos). */
        @Synchronized
        fun limpiar(ctx: Context): Boolean {
            val e = CountDownLatch(1); bien = false; espera = e
            requestRebind(yo(ctx))
            e.await(4, TimeUnit.SECONDS); espera = null
            return bien
        }
    }
}
