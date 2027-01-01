package mx.digipyme.bark.version

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.sistema
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Busca versiones nuevas de Bark, baja solo lo que cambió y se la pasa a Android para que la instale encima.
 * Nada tuyo sale del teléfono: solo se pide el archivo de la versión. Android rechaza cualquier APK que no traiga la misma firma que la app instalada.
 */
object Actualizador {
    const val SITIO = "https://github.com/mesudadedillo-jpg/BARK"
    class Falla(m: String) : Exception(m)
    enum class Fase { NADA, BUSCANDO, BAJANDO, ARMANDO, INSTALANDO }

    @Volatile var fase = Fase.NADA; private set
    @Volatile var avance = 0; private set
    /** Por qué no se pudo la última vez, o vacío. */
    @Volatile var falla = ""; internal set
    @Volatile var cancelado = false
    @Volatile var hay: Nueva? = null; private set
    /** Cuánto hay que bajar de verdad; -1 = todavía no se calcula. */
    @Volatile var baja = -1L; private set
    @Volatile private var plan: Pair<Long, Plan>? = null
    val ocupado get() = fase != Fase.NADA && fase != Fase.INSTALANDO

    private val oyentes = CopyOnWriteArraySet<() -> Unit>(); private val principal by lazy { Handler(Looper.getMainLooper()) }
    fun oir(o: () -> Unit) { oyentes += o }
    fun dejar(o: () -> Unit) { oyentes -= o }
    private fun cambio(f: Fase = fase, a: Int = avance) { fase = f; avance = a; principal.post { oyentes.forEach { it() } } }

    // ------------------------------------------------------------ qué tengo
    @Suppress("DEPRECATION") private fun yo(ctx: Context) = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
    fun version(ctx: Context) = yo(ctx).versionName.orEmpty()
    fun codigo(ctx: Context) = yo(ctx).longVersionCode
    /** Lo que trae la versión instalada. */
    fun novedades(ctx: Context) = runCatching { ctx.assets.open("novedades.txt").bufferedReader().readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") } }.getOrDefault(emptyList())
    private fun carpeta(ctx: Context) = File(ctx.cacheDir, "version").apply { mkdirs() }
    /** Solo en la versión de pruebas del emulador se puede cambiar de dónde baja. */
    private fun sitio(ctx: Context) = (if (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) Ajustes(ctx).datos.getString("version_sitio", null) else null) ?: SITIO

    // ------------------------------------------------------------ buscar
    /** null = ya tengo la más nueva. */
    fun buscar(ctx: Context): Nueva? {
        val antes = fase; if (!ocupado) cambio(Fase.BUSCANDO, 0)
        try {
            val c = abrir(sitio(ctx) + "/releases/latest/download/bark.json", 0, -1)
            val n = try { when (c.responseCode) { 404 -> null; 200 -> Nueva.leer(c.inputStream.use { leer(it, 8_000_000) }.decodeToString()); else -> throw Falla("El sitio de versiones no contestó bien. Intenta en un rato.") } } finally { c.disconnect() }
            Ajustes(ctx).datos.edit().putLong("version_revisada", System.currentTimeMillis()).apply(); falla = ""
            val x = n?.takeIf { it.codigo > codigo(ctx) && it.minimo <= Build.VERSION.SDK_INT }
            if (x?.codigo != hay?.codigo) { plan = null; baja = -1 }; hay = x; return x
        } catch (e: IOException) { throw Falla("Para eso necesito internet.") }
        catch (e: Falla) { throw e }
        catch (e: Exception) { Log.w("Bark", "versión", e); throw Falla("El aviso de la versión nueva llegó mal. Intenta en un rato.") }
        finally { if (fase == Fase.BUSCANDO) cambio(antes, 0) else cambio() }
    }

    /** Compara la nueva con la que tengo. Lee los 280 MB instalados una vez: tarda de uno a varios segundos. */
    fun calcular(ctx: Context, n: Nueva): Plan {
        plan?.let { if (it.first == n.codigo) return it.second }
        val p = Plan.hacer(n, FileInputStream(ctx.applicationInfo.sourceDir).use { Trozos.mapa(it) })
        plan = n.codigo to p; baja = p.baja; Log.i("Bark", "versión ${n.nombre}: pesa ${n.peso}, bajo ${p.baja} en ${p.pedidos.size} partes"); cambio(); return p
    }

    fun conDatos(ctx: Context) = runCatching { ctx.sistema<ConnectivityManager>().isActiveNetworkMetered }.getOrDefault(false)
    fun permitido(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()
    fun pedirPermiso(ctx: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))

    // ------------------------------------------------------------ bajar e instalar
    /** Corre en su propio hilo, dentro de [ServicioVersion]. */
    fun actualizar(ctx: Context, n: Nueva) {
        cancelado = false; falla = ""
        try {
            cambio(Fase.BAJANDO, 0); val p = calcular(ctx, n)
            val libre = ctx.cacheDir.usableSpace; if (libre < p.baja + n.peso * 5 / 4 + 50_000_000) throw Falla("Falta espacio: necesito unos ${(p.baja + n.peso * 5 / 4) / 1_000_000 + 50} MB libres.")
            val f = bajar(ctx, n, p); cambio(Fase.ARMANDO, 0); armar(ctx, n, p, f)
            cambio(Fase.INSTALANDO, 100)
        } catch (e: InterruptedException) { cambio(Fase.NADA, 0) }
        catch (e: Falla) { falla = e.message!!; cambio(Fase.NADA, 0) }
        catch (e: IOException) { Log.w("Bark", "versión", e); falla = "Se cortó la descarga. Toca «Actualizar» y sigo donde me quedé."; cambio(Fase.NADA, 0) }
        catch (e: Exception) { Log.e("Bark", "versión", e); falla = "Algo falló y no pude actualizarme. Sigues con la versión que tenías."; cambio(Fase.NADA, 0) }
    }
    internal fun acabo(f: String) { falla = f; cambio(Fase.NADA, 0) }

    /** Todo lo que falta va seguido en un solo archivo; si se corta, sigue desde ahí. */
    private fun bajar(ctx: Context, n: Nueva, p: Plan): File {
        val f = File(carpeta(ctx), "${n.sha.take(16)}-${p.baja}"); carpeta(ctx).listFiles()?.forEach { if (it != f) it.delete() }
        if (f.length() > p.baja) f.delete()
        val fija = sitio(ctx) + "/releases/download/v${n.nombre}/Bark-${n.nombre}.apk"; var url = fija; var hecho = 0L
        java.io.FileOutputStream(f, true).use { o ->
            val b = ByteArray(64 * 1024); var tengo = f.length()
            for (x in p.pedidos) {
                val salta = (tengo - hecho).coerceIn(0, x.largo); hecho += x.largo; if (salta == x.largo) continue
                var i = x.nuevo + salta; val fin = x.nuevo + x.largo; var intentos = 0; var negadas = 0
                while (i < fin) {
                    if (cancelado) throw InterruptedException()
                    try {
                        val c = abrir(url, i, fin - 1)
                        try {
                            val r = c.responseCode
                            if (r == 403 || r == 404 || r == 410 || r == 429) {
                                if (url != fija) { url = fija; continue } // la dirección prestada ya venció
                                // Recién publicada, GitHub puede tardar en tener el archivo, o todavía lo están subiendo: se insiste un poco antes de rendirse.
                                if (++negadas > 3) throw Falla(if (r == 404 || r == 410) "La ${n.nombre} todavía no está completa en GitHub. Espera unos minutos y toca «Actualizar»." else "GitHub no me dejó bajarla en este momento. Espera unos minutos y toca «Actualizar».")
                                Thread.sleep(2000L * negadas); continue
                            }
                            if (r != 206 && !(r == 200 && i == 0L && fin == n.peso)) throw IOException("respondió $r")
                            url = c.url.toString()
                            c.inputStream.use { e -> while (i < fin) { if (cancelado) throw InterruptedException(); val k = e.read(b, 0, minOf(b.size.toLong(), fin - i).toInt()); if (k < 0) break; o.write(b, 0, k); i += k; tengo += k; intentos = 0; val a = (tengo * 100 / p.baja).toInt(); if (a != avance) cambio(a = a) } }
                        } finally { c.disconnect() }
                        if (i < fin && ++intentos > 4) throw IOException("se cortó")
                    } catch (e: IOException) { if (++intentos > 4) throw e; Thread.sleep(1000L * intentos) }
                }
            }
        }
        return f
    }

    /** Junta lo mío con lo nuevo directo en el instalador de Android, y revisa la huella completa antes de entregarlo. */
    private fun armar(ctx: Context, n: Nueva, p: Plan, faltan: File) {
        val pi = ctx.packageManager.packageInstaller; pi.mySessions.forEach { runCatching { pi.abandonSession(it.sessionId) } }
        val s = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName); setSize(n.peso); setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
            // Desde Android 12, una app que se actualiza a sí misma puede hacerlo sin otra ventana; si el teléfono la pide, sale.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(s)
        try {
            pi.openSession(id).use { x ->
                val d = MessageDigest.getInstance("SHA-256"); val b = ByteArray(256 * 1024); var va = 0L
                x.openWrite("bark.apk", 0, n.peso).use { o ->
                    RandomAccessFile(ctx.applicationInfo.sourceDir, "r").use { mio -> FileInputStream(faltan).use { nuevo ->
                        for (q in p.pasos) {
                            if (cancelado) throw InterruptedException()
                            if (q.mio >= 0) mio.seek(q.mio); var r = q.largo
                            while (r > 0) { val t = minOf(b.size.toLong(), r).toInt(); val k = if (q.mio >= 0) mio.read(b, 0, t) else nuevo.read(b, 0, t); if (k < 0) throw IOException("faltó una parte"); o.write(b, 0, k); d.update(b, 0, k); r -= k; va += k; val a = (va * 100 / n.peso).toInt(); if (a != avance) cambio(a = a) }
                        }
                    } }
                    x.fsync(o)
                }
                if (d.digest().joinToString("") { "%02x".format(it) } != n.sha) { faltan.delete(); plan = null; throw Falla("Lo que bajé llegó dañado y lo borré. Intenta otra vez.") }
                if (cancelado) throw InterruptedException()
                val pend = PendingIntent.getBroadcast(ctx, id, Intent(ctx, ReceptorVersion::class.java).setAction(ReceptorVersion.INSTALAR), PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))
                x.commit(pend.intentSender)
            }
        } catch (e: Throwable) { runCatching { pi.abandonSession(id) }; throw e }
    }

    /** Ya quedó instalada: lo que se bajó no hace falta. */
    fun limpiar(ctx: Context) { runCatching { carpeta(ctx).deleteRecursively() } }

    private fun abrir(u: String, desde: Long, hasta: Long): HttpURLConnection = (URL(u).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000; readTimeout = 20_000; instanceFollowRedirects = true; setRequestProperty("User-Agent", "Bark"); setRequestProperty("Accept-Encoding", "identity"); useCaches = false
        if (hasta >= 0) setRequestProperty("Range", "bytes=$desde-$hasta")
    }
    private fun leer(e: java.io.InputStream, tope: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(16384); while (true) { val n = e.read(b); if (n < 0) return o.toByteArray(); o.write(b, 0, n); if (o.size() > tope) throw IOException("demasiado largo") } }
}
