package mx.digipyme.bark.version

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.R
import mx.digipyme.bark.sistema
import mx.digipyme.bark.ui.AjustesActivity
import mx.digipyme.bark.ui.Seccion
import kotlin.concurrent.thread

private const val CANAL = "version"; private const val AVANCE = 15; private const val AVISO = 16; private const val TRABAJO = 42

/** La pantalla de «Actualizaciones». */
fun pantallaVersion(ctx: Context): Intent = Intent(ctx, AjustesActivity::class.java).putExtra("ir", Seccion.VERSION.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
private fun tocar(ctx: Context, i: Intent, n: Int) = PendingIntent.getActivity(ctx, n, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
private fun nota(ctx: Context, t: String, x: String, i: Intent = pantallaVersion(ctx)): Notification.Builder {
    ctx.sistema<NotificationManager>().createNotificationChannel(NotificationChannel(CANAL, "Versiones de Bark", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); setShowBadge(false) })
    return Notification.Builder(ctx, CANAL).setSmallIcon(R.drawable.ic_bark).setContentTitle(t).setContentText(x).setStyle(Notification.BigTextStyle().bigText(x)).setColor(0xFF18C8DC.toInt()).setContentIntent(tocar(ctx, i, i.hashCode())).setAutoCancel(true)
}

/** Mantiene viva la descarga aunque salgas de Bark. */
class ServicioVersion : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    private val pinta = { sistema<NotificationManager>().notify(AVANCE, deAvance()) }; private var visto = -1
    private val cambia = { if (Actualizador.avance != visto) { visto = Actualizador.avance; if (visto % 5 == 0) pinta() } }

    private fun deAvance() = nota(this, "Actualizando Bark", when (Actualizador.fase) { Actualizador.Fase.BAJANDO -> "Bajando lo nuevo"; else -> "Preparando la instalación" }).setAutoCancel(false).setOngoing(true).setOnlyAlertOnce(true).setProgress(100, Actualizador.avance, Actualizador.avance == 0).build()

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (Build.VERSION.SDK_INT >= 29) startForeground(AVANCE, deAvance(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(AVANCE, deAvance())
        val n = Actualizador.hay; if (n == null || Actualizador.ocupado) { if (!Actualizador.ocupado) parar(); return START_NOT_STICKY }
        Actualizador.oir(cambia)
        thread(name = "bark-version") { Actualizador.actualizar(applicationContext, n); Actualizador.dejar(cambia); if (Actualizador.falla.isNotEmpty() && !AjustesActivity.visible) sistema<NotificationManager>().notify(AVISO, nota(this, "No pude actualizarme", Actualizador.falla).build()); parar() }
        return START_NOT_STICKY
    }
    private fun parar() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onTimeout(startId: Int, tipo: Int) { Actualizador.cancelado = true; parar() }

    companion object {
        /** Falso si Android no deja empezar desde atrás. */
        fun empezar(ctx: Context) = try { ctx.startForegroundService(Intent(ctx, ServicioVersion::class.java)); true } catch (e: Exception) { Log.w("Bark", "versión", e); false }
    }
}

/** Lo que contesta el instalador de Android. */
class ReceptorVersion : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != INSTALAR) return
        val e = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE); Log.i("Bark", "instalar: $e ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        when (e) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val x = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return Actualizador.acabo("Android no abrió su ventana para instalar.")
                if (!AjustesActivity.visible || runCatching { ctx.startActivity(x) }.isFailure) ctx.sistema<NotificationManager>().notify(AVISO, nota(ctx, "Bark está listo para actualizarse", "Toca y confirma en la ventana de Android.", x).build())
            }
            PackageInstaller.STATUS_SUCCESS -> Actualizador.acabo("")
            else -> Actualizador.acabo(when (e) {
                PackageInstaller.STATUS_FAILURE_ABORTED -> "No se instaló. Cuando quieras, toca «Actualizar» otra vez."
                PackageInstaller.STATUS_FAILURE_STORAGE -> "Falta espacio en el teléfono para instalarla."
                PackageInstaller.STATUS_FAILURE_BLOCKED -> "Tu teléfono bloqueó la instalación."
                PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_INVALID -> "Android no aceptó esa versión. Sigues con la que tenías."
                else -> "Android no pudo instalarla. Sigues con la que tenías."
            })
        }
    }
    companion object { const val INSTALAR = "mx.digipyme.bark.INSTALAR_VERSION" }
}

/** Una vez al día pregunta si hay versión nueva. Solo avisa; instalar siempre lo decides tú. */
class AvisoVersion : JobService() {
    override fun onStartJob(p: JobParameters): Boolean { thread { runCatching { revisar(applicationContext) }; jobFinished(p, false) }; return true }
    override fun onStopJob(p: JobParameters) = false
    companion object {
        fun programar(ctx: Context) {
            val j = ctx.sistema<JobScheduler>(); if (!Ajustes(ctx).buscarVersion) return j.cancel(TRABAJO)
            if (j.getPendingJob(TRABAJO) == null) j.schedule(JobInfo.Builder(TRABAJO, ComponentName(ctx, AvisoVersion::class.java)).setPeriodic(24 * 3_600_000L).setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())
        }
        /** Cada versión se avisa una sola vez. */
        fun revisar(ctx: Context): Boolean {
            val a = Ajustes(ctx); val n = Actualizador.buscar(ctx) ?: return false
            if (a.datos.getLong("version_avisada", 0) >= n.codigo) return false
            a.datos.edit().putLong("version_avisada", n.codigo).apply()
            ctx.sistema<NotificationManager>().notify(AVISO, nota(ctx, "Hay una versión nueva de Bark: ${n.nombre}", (n.novedades.firstOrNull()?.let { "$it " } ?: "") + "Toca para actualizar.").build()); return true
        }
        /** Al quedar instalada otra versión. */
        fun instalada(ctx: Context) {
            Actualizador.limpiar(ctx); val v = Actualizador.version(ctx)
            ctx.sistema<NotificationManager>().notify(AVISO, nota(ctx, "Bark ya es la versión $v", "Tus notas y ajustes siguen aquí. Toca para ver qué trae.").build())
        }
    }
}
