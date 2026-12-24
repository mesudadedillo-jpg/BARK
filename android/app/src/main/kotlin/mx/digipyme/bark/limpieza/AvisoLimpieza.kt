package mx.digipyme.bark.limpieza

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.R
import mx.digipyme.bark.limpieza.Almacen.Companion.peso
import mx.digipyme.bark.sistema
import java.time.LocalTime
import kotlin.concurrent.thread

/** De vez en cuando revisa y, solo si hay algo que valga la pena, deja una notificación. Todo se hace en el teléfono y sin IA. */
class AvisoLimpieza : JobService() {
    override fun onStartJob(p: JobParameters): Boolean { thread { runCatching { revisar(this) }; jobFinished(p, false) }; return true }
    override fun onStopJob(p: JobParameters) = false

    class Nota(val titulo: String, val texto: String)

    class Apagar : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) { Ajustes(ctx).avisoLimpieza = 0; ctx.sistema<NotificationManager>().cancel(ID); programar(ctx) }
    }

    companion object {
        private const val CANAL = "limpieza"; private const val ID = 4; private const val TRABAJO = 41
        private const val DIA = 86_400_000L
        val CADA = listOf("Cada semana" to 7, "Cada quince días" to 15, "Cada mes" to 30, "Nunca" to 0)

        fun programar(ctx: Context) {
            val j = ctx.sistema<JobScheduler>()
            if (Ajustes(ctx).avisoLimpieza == 0) return j.cancel(TRABAJO)
            if (j.getPendingJob(TRABAJO) == null) j.schedule(JobInfo.Builder(TRABAJO, ComponentName(ctx, AvisoLimpieza::class.java)).setPeriodic(6 * 3_600_000L).setPersisted(true).setRequiresBatteryNotLow(true).build())
        }

        /** Con el espacio casi lleno insiste cada tres días; lo demás, cada cuando la persona eligió. Nunca de noche. */
        fun toca(ahora: Long, ultimo: Long, cada: Int, hora: Int, lleno: Boolean) = cada > 0 && hora in 10..20 && ahora - ultimo >= (if (lleno) minOf(3, cada) else cada) * DIA

        /** null = no hay nada que valga interrumpir. */
        fun nota(l: List<Hallazgo>, m: Medidas, sobras: Long): Nota? {
            val f = Diagnostico.frenos(l).filter { it.que != Freno.CALOR && it.que != Freno.BARK && it.que != Freno.AHORRO } // eso cambia de un momento a otro
            return when {
                m.lleno -> Nota("Casi no queda espacio en tu teléfono", "Quedan ${peso(m.libre)}." + (if (sobras >= 100_000_000) " Hay ${peso(sobras)} fáciles de borrar." else "") + " Toca y te enseño qué se puede ir.")
                f.isNotEmpty() -> Nota(if (f.size == 1) "Una cosa hace lento tu teléfono" else "${f.size} cosas hacen lento tu teléfono", f.joinToString(" ") { it.que.frase } + " Toca para arreglarlo.")
                sobras >= 500_000_000 -> Nota("Puedes liberar ${peso(sobras)}", "Son capturas viejas, instaladores y descargas a medias. Tú eliges qué se borra.")
                else -> null
            }
        }

        fun revisar(ctx: Context, forzar: Boolean = false): Boolean {
            val a = Ajustes(ctx); val al = Almacen(ctx); val ahora = System.currentTimeMillis()
            if (!forzar && !toca(ahora, a.datos.getLong("aviso_espacio", 0), a.avisoLimpieza, LocalTime.now().hour, al.espacio().lleno)) return false
            val m = Diagnostico(ctx).medir(false)
            val sobras = if (al.veMedios) runCatching { val t = al.todo(); Criba.faciles(t, ahora).sumOf { it.tamano } }.getOrDefault(0) else 0
            val n = nota(Diagnostico.revisar(m), m, sobras) ?: return false
            a.datos.edit().putLong("aviso_espacio", ahora).apply(); mostrar(ctx, n); return true
        }

        internal fun mostrar(ctx: Context, n: Nota) {
            val nm = ctx.sistema<NotificationManager>()
            nm.createNotificationChannel(NotificationChannel(CANAL, "Consejos para limpiar el teléfono", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); setShowBadge(false) })
            val abrir = PendingIntent.getActivity(ctx, 10, Intent(ctx, LimpiarActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            val apagar = PendingIntent.getBroadcast(ctx, 11, Intent(ctx, Apagar::class.java), PendingIntent.FLAG_IMMUTABLE)
            nm.notify(ID, Notification.Builder(ctx, CANAL).setSmallIcon(R.drawable.ic_bark).setContentTitle(n.titulo).setContentText(n.texto).setStyle(Notification.BigTextStyle().bigText(n.texto)).setContentIntent(abrir).setAutoCancel(true).setColor(0xFF18C8DC.toInt())
                .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Revisar", abrir).build()).addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "No avisarme más", apagar).build()).build())
        }
    }
}
