package mx.digipyme.bark.limpieza

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import mx.digipyme.bark.sistema

/**
 * Señala apps que conviene mirar, con el motivo concreto. No es un antivirus y no llama virus a nada:
 * una app con todos estos permisos puede ser perfectamente buena (Bark mismo saldría aquí).
 */
object RevisionApps {
    class App(val paquete: String, val nombre: String, val motivos: List<String>, val puntos: Int)

    private val TIENDAS = setOf("com.android.vending", "com.google.android.feedback", "com.xiaomi.mipicks", "com.xiaomi.market", "com.xiaomi.discover", "com.sec.android.app.samsungapps", "com.amazon.venezia", "org.fdroid.fdroid", "com.huawei.appmarket", "com.heytap.market", "com.oppo.market", "com.vivo.appstore", "com.facebook.system")

    @Suppress("DEPRECATION") private fun dibujaEncima(ops: AppOpsManager, uid: Int, q: String) = runCatching {
        (if (android.os.Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, q) else ops.checkOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, q)) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun revisar(ctx: Context): List<App> {
        val pm = ctx.packageManager
        val accesibles = runCatching { ctx.sistema<AccessibilityManager>().getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).map { it.resolveInfo.serviceInfo.packageName }.toSet() }.getOrDefault(emptySet())
        val admins = runCatching { ctx.sistema<DevicePolicyManager>().activeAdmins.orEmpty().map { it.packageName }.toSet() }.getOrDefault(emptySet())
        val lectores = runCatching { Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners").orEmpty().split(':').map { it.substringBefore('/') }.toSet() }.getOrDefault(emptySet())
        val ops = ctx.sistema<AppOpsManager>()
        return pm.getInstalledApplications(0).filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != ctx.packageName }.mapNotNull { a ->
            val m = ArrayList<String>(); var p = 0; val q = a.packageName
            val quien = instalador(pm, q)
            if (quien !in TIENDAS) { m += if (quien == null || "packageinstaller" in quien || "documentsui" in quien || quien == q) "Se instaló desde un archivo, no desde una tienda." else "La instaló «${nombre(pm, quien)}», que no es una tienda que yo conozca."; p += 2 }
            if (q in accesibles) { m += "Tiene accesibilidad: puede leer tu pantalla y tocar por ti."; p += 3 }
            if (q in admins) { m += "Es administrador del dispositivo: puede bloquearlo y cuesta más desinstalarla."; p += 3 }
            if (q in lectores) { m += "Puede leer tus notificaciones, con todo y mensajes."; p += 2 }
            if (dibujaEncima(ops, a.uid, q)) { m += "Puede mostrar ventanas encima de otras apps."; p += 1 }
            if (pm.getLaunchIntentForPackage(q) == null) { m += "No tiene icono, así que no la ves en tu lista de apps."; p += 2 }
            if (a.targetSdkVersion < 23) { m += "Está hecha para un Android tan viejo que recibió sus permisos sin preguntarte."; p += 2 }
            // Una sola señal débil es lo normal: solo sale si viene de fuera o si junta algo con peso.
            if (p >= 2) App(q, pm.getApplicationLabel(a).toString(), m, p) else null
        }.sortedWith(compareByDescending<App> { it.puntos }.thenBy { it.nombre })
    }

    private fun nombre(pm: PackageManager, q: String) = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(q, 0)).toString() }.getOrDefault(q)
    private fun instalador(pm: PackageManager, paquete: String): String? =
        runCatching { if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(paquete).installingPackageName else @Suppress("DEPRECATION") pm.getInstallerPackageName(paquete) }.getOrNull()

    fun playProtect() = Intent("com.google.android.gms.settings.VERIFY_APPS_SETTINGS").setPackage("com.google.android.gms")
}
