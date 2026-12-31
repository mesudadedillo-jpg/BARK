package mx.digipyme.bark.limpieza

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.WallpaperManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.limpieza.Almacen.Companion.peso
import mx.digipyme.bark.servicio.BarkBotones
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.sistema
import java.io.File

/** Lo que puede frenar a un teléfono y Android sí deja ver. [frase] es como lo dice Bark; [boton], lo que se puede hacer. */
enum class Freno(val titulo: String, val frase: String, val boton: String?, /** Lo arregla Bark; si no, abre la pantalla donde se cambia. */ val solo: Boolean = false, /** No lo frena: es para que se sienta más rápido. */ val consejo: Boolean = false) {
    ESPACIO("Casi no queda espacio", "Casi no le queda espacio.", "Ver qué borrar"),
    CALOR("Está caliente", "Está caliente, y así Android lo frena.", null),
    MEMORIA("Queda poca memoria libre", "Le queda poca memoria libre.", "Cerrar mis apps abiertas", solo = true),
    AHORRO("El ahorro de batería está puesto", "Tiene puesto el ahorro de batería.", "Abrir el ahorro de batería"),
    BARK("Yo ocupo mucha memoria", "Yo mismo estoy ocupando mucha memoria.", "Soltar mi memoria", solo = true),
    REINICIO("Lleva días sin reiniciarse", "Lleva varios días sin reiniciarse.", "Abrir el menú de apagado"),
    LECTORES("Varias apps vigilan la pantalla", "Varias apps están al pendiente de tu pantalla.", "Ver cuáles son"),
    ANIMACIONES("Quita las animaciones", "", "Abrir ese ajuste", consejo = true),
    ARRANQUE("Apps que arrancan solas", "", "Elegir cuáles arrancan", consejo = true),
    SIN_USAR("Apps que ya no usas", "", "Verlas", consejo = true),
    CACHE("Caché de las apps", "", "Borrar la caché", consejo = true),
    FONDO("Fondo de pantalla animado", "", "Cambiar el fondo", consejo = true),
}
class Hallazgo(val que: Freno, val detalle: String)

/** Una foto de cómo está el teléfono. Solo números leídos o medidos; nada calculado a ojo. */
data class Medidas(
    val total: Long = 128_000_000_000, val libre: Long = 60_000_000_000, val lleno: Boolean = false,
    val ramTotal: Long = 8_000_000_000, val ramLibre: Long = 4_000_000_000, val ramApretada: Boolean = false, val swapTotal: Long = 0, val swapUsado: Long = 0,
    val grados: Float = 30f, val termico: Int = 0, val cargando: Boolean = false, val ahorro: Boolean = false, val dias: Int = 0,
    val bark: Long = 0, val platica: Boolean = false, val lectores: List<String> = emptyList(),
    val animacion: Float = 1f, val fondo: String = "", val arrancan: Int = 0, val sinUsar: Int = 0, val pesoSinUsar: Long = 0, val cache: Long = 0,
    /** Cuánto más tarda el procesador ahora que en su mejor prueba aquí mismo, en %. */ val masLento: Int = 0,
)

class Diagnostico(private val ctx: Context) {
    class AppSinUso(val paquete: String, val nombre: String, val dias: Int, val peso: Long)

    val veUso get() = @Suppress("DEPRECATION") ctx.sistema<AppOpsManager>().checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED

    /** [aFondo] agrega la prueba del procesador y el peso de cada app: tarda alrededor de un segundo. */
    fun medir(aFondo: Boolean = true): Medidas {
        val e = Almacen(ctx).espacio(); val am = ctx.sistema<ActivityManager>(); val ram = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val mem = runCatching { File("/proc/meminfo").readLines().associate { l -> l.substringBefore(':') to (Regex("\\d+").find(l.substringAfter(':'))?.value?.toLong() ?: 0) * 1024 } }.getOrDefault(emptyMap())
        val swap = mem["SwapTotal"] ?: 0; val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)); val pw = ctx.sistema<PowerManager>()
        val s = ctx.contentResolver
        val lectores = runCatching { ctx.sistema<AccessibilityManager>().getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).filter { it.resolveInfo.serviceInfo.packageName != ctx.packageName }.map { it.resolveInfo.loadLabel(ctx.packageManager).toString() }.distinct() }.getOrDefault(emptyList())
        val uso = if (aFondo && veUso) sinUsar() else emptyList()
        return Medidas(e.total, e.libre, e.lleno, ram.totalMem, ram.availMem, ram.lowMemory || ram.availMem < ram.totalMem * 0.15, swap, swap - (mem["SwapFree"] ?: swap),
            (bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f, if (Build.VERSION.SDK_INT >= 29) pw.currentThermalStatus else 0, (bat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            pw.isPowerSaveMode, (SystemClock.elapsedRealtime() / 86_400_000).toInt(), mio(), ServicioBark.actual?.platicaCargada == true, lectores,
            Settings.Global.getFloat(s, Settings.Global.WINDOW_ANIMATION_SCALE, 1f).coerceAtMost(Settings.Global.getFloat(s, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)),
            runCatching { WallpaperManager.getInstance(ctx).wallpaperInfo?.loadLabel(ctx.packageManager)?.toString() }.getOrNull().orEmpty(), arrancan(),
            uso.size, uso.sumOf { it.peso }, if (aFondo && veUso) cache() else 0, if (aFondo) masLento() else 0)
    }

    /** Memoria que ocupa Bark de verdad, con su modelo de plática (que corre en otro proceso). */
    fun mio(): Long = (File("/proc").listFiles { f -> f.name.all { it.isDigit() } }.orEmpty().sumOf { d -> runCatching { File(d, "smaps_rollup").useLines { l -> l.first { it.startsWith("Pss:") }.filter { it.isDigit() }.toLong() } }.getOrDefault(0L) } * 1024).takeIf { it > 0 } ?: (Debug.getPss() * 1024)

    /** Hace siempre la misma cuenta y la compara con la mejor vez en este teléfono. */
    private fun masLento(): Int {
        val a = Ajustes(ctx).datos
        val ms = (1..4).minOf { val t = System.nanoTime(); var x = 1L; for (i in 0 until 12_000_000) x = x * 6364136223846793005L + i; if (x == 0L) 0L else (System.nanoTime() - t) / 1000 }.coerceAtLeast(1)
        val mejor = a.getLong("prueba_mejor", 0)
        if (mejor == 0L || ms < mejor) { a.edit().putLong("prueba_mejor", ms).apply(); return 0 }
        return ((ms - mejor) * 100 / mejor).toInt()
    }

    private fun mias() = ctx.packageManager.getInstalledApplications(0).filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != ctx.packageName }
    private fun arrancan(): Int = runCatching { val m = mias().map { it.packageName }.toSet(); ctx.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_BOOT_COMPLETED), 0).map { it.activityInfo.packageName }.distinct().count { it in m } }.getOrDefault(0)

    /** Con icono, instaladas hace más de un mes y sin abrir en un mes. Necesita «Acceso al uso». */
    fun sinUsar(): List<AppSinUso> = runCatching {
        val ahora = System.currentTimeMillis(); val mes = 30 * 86_400_000L; val pm = ctx.packageManager
        val uso = ctx.sistema<UsageStatsManager>().queryAndAggregateUsageStats(ahora - 300 * 86_400_000L, ahora)
        mias().filter { pm.getLaunchIntentForPackage(it.packageName) != null }.mapNotNull { a ->
            val puesta = pm.getPackageInfo(a.packageName, 0).firstInstallTime; val ultima = maxOf(uso[a.packageName]?.lastTimeUsed ?: 0, puesta)
            if (ahora - ultima < mes) null else AppSinUso(a.packageName, pm.getApplicationLabel(a).toString(), ((ahora - ultima) / 86_400_000).toInt(), pesa(a.packageName))
        }.sortedByDescending { it.peso }
    }.getOrDefault(emptyList())
    private fun pesa(p: String) = runCatching { ctx.sistema<StorageStatsManager>().queryStatsForPackage(StorageManager.UUID_DEFAULT, p, Process.myUserHandle()).let { it.appBytes + it.dataBytes } }.getOrDefault(0L)
    private fun cache() = runCatching { val s = ctx.sistema<StorageStatsManager>(); ctx.packageManager.getInstalledApplications(0).sumOf { a -> runCatching { s.queryStatsForPackage(StorageManager.UUID_DEFAULT, a.packageName, Process.myUserHandle()).cacheBytes }.getOrDefault(0L) } }.getOrDefault(0L)

    class Optimizado(val texto: String, val cambio: Boolean)
    /** Lo que Bark puede arreglar sin borrar nada: soltar su propia memoria y, si queda poca, cerrar las apps recientes. Mide antes y después. */
    fun optimizar(cerrarApps: Boolean = true): Optimizado {
        val antes = medir(false); val hecho = ArrayList<String>()
        if (ServicioBark.actual?.soltarPlatica() == true) hecho += "solté mi modelo de plática"
        if (cerrarApps && antes.ramApretada && BarkBotones.actual?.cerrarRecientes() == true) hecho += "cerré tus apps abiertas"
        if (hecho.isEmpty()) return Optimizado(if (antes.ramApretada && BarkBotones.actual == null) "Para cerrar tus apps me falta el permiso de accesibilidad." else "No había nada que yo pudiera arreglar solo.", false)
        SystemClock.sleep(2500); val ya = medir(false)
        return Optimizado(resultado(hecho, antes.ramLibre, ya.ramLibre), true)
    }

    companion object {
        const val DIAS_SIN_REINICIAR = 7

        /** Lo que hay que atender, lo más pesado primero, y luego los consejos. */
        fun revisar(m: Medidas): List<Hallazgo> = buildList {
            if (m.lleno) add(Hallazgo(Freno.ESPACIO, "Quedan ${peso(m.libre)} de ${peso(m.total)}. Con tan poco, Android tarda en guardar, no actualiza y todo se siente trabado. Libera por lo menos 5 GB."))
            if (m.termico >= 2 || m.grados >= 42f) add(Hallazgo(Freno.CALOR, "La batería está a ${"%.0f".format(m.grados)} grados." + (if (m.masLento >= 25) " El procesador va ${m.masLento} % más lento que en su mejor momento." else "") + (if (m.cargando) " Desconéctalo del cargador," else " Quítale la funda,") + " no lo dejes al sol y cierra el juego o la cámara. Se le pasa al enfriarse."))
            if (m.ramApretada) add(Hallazgo(Freno.MEMORIA, "Hay ${peso(m.ramLibre)} libres de ${peso(m.ramTotal)}." + (if (m.swapTotal > 0 && m.swapUsado > m.swapTotal * 0.6) " Además ya usa ${peso(m.swapUsado)} de memoria extendida, que es más lenta que la RAM." else "") + " Cerrar tus apps ayuda ahora; no lo hagas a cada rato, porque abrirlas de cero tarda más."))
            if (m.ahorro) add(Hallazgo(Freno.AHORRO, "Android baja la velocidad a propósito para que la batería dure." + if (m.masLento >= 25) " Ahora el procesador va ${m.masLento} % más lento que en su mejor momento." else ""))
            if (m.platica && m.bark > m.ramTotal / 10) add(Hallazgo(Freno.BARK, "Ocupo ${peso(m.bark)}, casi todo por el modelo con el que platico. Lo suelto y lo vuelvo a cargar cuando haga falta."))
            if (m.dias >= DIAS_SIN_REINICIAR) add(Hallazgo(Freno.REINICIO, "${m.dias} días encendido. Reiniciar cierra lo que se quedó pegado. Yo no puedo reiniciarlo: te abro el menú y tú lo tocas."))
            if (m.lectores.size >= 2) add(Hallazgo(Freno.LECTORES, "${m.lectores.joinToString(", ")} tienen accesibilidad y reciben lo que pasa en tu pantalla. Quita las que no reconozcas o no uses."))

            if (m.animacion > 0.5f) add(Hallazgo(Freno.ANIMACIONES, "Es lo que más se nota al abrir y cerrar apps. No hace más veloz al teléfono, pero deja de hacerte esperar el movimiento. Busca «Quitar animaciones»."))
            if (m.sinUsar > 0) add(Hallazgo(Freno.SIN_USAR, "${m.sinUsar} ${if (m.sinUsar == 1) "app que no abres" else "apps que no abres"} hace más de un mes" + (if (m.pesoSinUsar > 0) ": ocupan ${peso(m.pesoSinUsar)}." else ".") + " Tú eliges cuáles se van."))
            if (m.cache >= 500_000_000) add(Hallazgo(Freno.CACHE, "${peso(m.cache)} de archivos temporales. Bórrala si te falta espacio; si no, déjala, porque sirve para que las apps abran rápido."))
            if (m.arrancan >= 8) add(Hallazgo(Freno.ARRANQUE, "${m.arrancan} de tus apps piden arrancar cuando prendes el teléfono. Deja las de mensajes y quita las demás."))
            if (m.fondo.isNotBlank()) add(Hallazgo(Freno.FONDO, "«${m.fondo}» se dibuja todo el tiempo. Una imagen fija gasta menos."))
        }

        fun frenos(l: List<Hallazgo>) = l.filter { !it.que.consejo }
        const val UNA = "Encontré una cosa que lo frena."; const val VARIAS = "Encontré varias cosas que lo frenan."; const val NADA = "Ahora no encontré nada que lo frene."; const val ENSENO = "Te enseño cómo arreglarlo."; const val CONSEJO = "Te enseño cómo hacer que se sienta más rápido."
        /** Hecho con pedazos ya grabados, para que suene al instante. */
        fun decir(l: List<Hallazgo>): String = frenos(l).let { f -> if (f.isEmpty()) NADA + (if (l.isNotEmpty()) " $CONSEJO" else "") else (listOf(if (f.size == 1) UNA else VARIAS) + f.take(3).map { it.que.frase } + ENSENO).joinToString(" ") }

        /** Solo presume lo que se midió. */
        fun resultado(hecho: List<String>, antes: Long, ahora: Long): String {
            val q = hecho.joinToString(" y ").replaceFirstChar { it.uppercase() }
            return if (ahora - antes >= 100_000_000) "$q. La memoria libre pasó de ${peso(antes)} a ${peso(ahora)}." else "$q, pero la memoria libre casi no cambió: hay ${peso(ahora)}."
        }
    }
}
