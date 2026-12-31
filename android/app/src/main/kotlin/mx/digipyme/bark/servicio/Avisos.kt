package mx.digipyme.bark.servicio

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import mx.digipyme.bark.sistema
import mx.digipyme.bark.R
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.ui.MainActivity

/** Temporizadores y recordatorios. Usan el reloj del sistema, así que suenan aunque la pantalla esté apagada. */
object Avisos {
    const val CANAL_ESCUCHA = "escucha"
    private const val CANAL_AVISOS = "avisos"
    private const val CANAL_TOQUES = "toques"
    const val ID_ESCUCHA = 1
    private const val ID_TOQUE = 2
    private const val ID_RESPUESTA = 5
    private const val CANAL_RESPUESTAS = "respuestas"

    fun canales(ctx: Context) {
        val nm = ctx.sistema<NotificationManager>()
        nm.createNotificationChannel(NotificationChannel(CANAL_ESCUCHA, "Bark está escuchando", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(CANAL_AVISOS, "Temporizadores y recordatorios", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 500, 300, 500, 300, 800)
        })
        nm.createNotificationChannel(NotificationChannel(CANAL_RESPUESTAS, "Respuestas escritas", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        nm.createNotificationChannel(NotificationChannel(CANAL_TOQUES, "Toca para abrir", NotificationManager.IMPORTANCE_HIGH))
    }

    fun programar(ctx: Context, m: Memoria, tipo: String, cuando: Long, texto: String) {
        poner(ctx, Memoria.Aviso(m.agregarAviso(tipo, cuando, texto), tipo, cuando, texto))
    }

    private fun poner(ctx: Context, a: Memoria.Aviso) {
        val am = ctx.sistema<AlarmManager>()
        val ver = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.cuando, pi(ctx, a.id))
        else am.setAlarmClock(AlarmManager.AlarmClockInfo(a.cuando, ver), pi(ctx, a.id))
    }

    fun cancelar(ctx: Context, m: Memoria, id: Long) { ctx.sistema<AlarmManager>().cancel(pi(ctx, id)); m.quitarAviso(id) }

    /** Android borra las alarmas de las apps al reiniciar: se vuelven a poner. */
    fun restaurar(ctx: Context, m: Memoria) {
        val ahora = System.currentTimeMillis()
        for (a in m.avisos()) if (a.cuando > ahora) poner(ctx, a) else mostrar(ctx, m, a, atrasado = true)
    }

    private fun pi(ctx: Context, id: Long) = PendingIntent.getBroadcast(ctx, id.toInt(), Intent(ctx, ReceptorAviso::class.java).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun mostrar(ctx: Context, m: Memoria, a: Memoria.Aviso, atrasado: Boolean = false) {
        canales(ctx)
        val titulo = when (a.tipo) { "temporizador" -> "Terminó el temporizador"; "alarma" -> "Alarma"; else -> "Recordatorio" } + if (atrasado) " (se me pasó)" else ""
        val ver = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        ctx.sistema<NotificationManager>().notify(1000 + a.id.toInt(), Notification.Builder(ctx, CANAL_AVISOS).setSmallIcon(R.drawable.ic_bark)
            .setContentTitle(titulo).setContentText(a.texto.ifBlank { "Listo." }).setCategory(Notification.CATEGORY_ALARM).setContentIntent(ver).setAutoCancel(true).setColor(0xFF18C8DC.toInt())
            .build().apply { if (!atrasado) flags = flags or Notification.FLAG_INSISTENT }) // insiste hasta que la quites
        m.quitarAviso(a.id)
        if (!atrasado) ServicioBark.actual?.anunciar(if (a.tipo == "temporizador") "Terminó tu temporizador${if (a.texto.isBlank()) "" else " de ${a.texto}"}." else "Te recuerdo: ${a.texto}.")
    }

    fun tocarParaAbrir(ctx: Context, que: String, abrir: PendingIntent) {
        canales(ctx)
        ctx.sistema<NotificationManager>().notify(ID_TOQUE, Notification.Builder(ctx, CANAL_TOQUES).setSmallIcon(R.drawable.ic_bark)
            .setContentTitle("Toca para abrir").setContentText(que).setContentIntent(abrir).setAutoCancel(true).setTimeoutAfter(120_000).setColor(0xFF18C8DC.toInt()).build())
    }

    /** Lo que contestó Bark cuando no habla y su pantalla no está a la vista. Con el teléfono bloqueado no enseña el texto. */
    fun respuesta(ctx: Context, t: String) {
        canales(ctx); val abrir = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        ctx.sistema<NotificationManager>().notify(ID_RESPUESTA, Notification.Builder(ctx, CANAL_RESPUESTAS).setSmallIcon(R.drawable.ic_bark).setContentTitle("Bark").setContentText(t).setStyle(Notification.BigTextStyle().bigText(t))
            .setContentIntent(abrir).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setTimeoutAfter(120_000).setColor(0xFF18C8DC.toInt()).build())
    }

    fun ofrecerVolver(ctx: Context) {
        canales(ctx)
        val abrir = PendingIntent.getActivity(ctx, 9, Intent(ctx, MainActivity::class.java).putExtra("encender", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        ctx.sistema<NotificationManager>().notify(3, Notification.Builder(ctx, CANAL_TOQUES).setSmallIcon(R.drawable.ic_bark)
            .setContentTitle("Bark dejó de escuchar").setContentText("Toca para que vuelva a estar atento.").setContentIntent(abrir).setAutoCancel(true).setColor(0xFF18C8DC.toInt()).build())
    }
}

class ReceptorAviso : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val m = Memoria(ctx)
        m.use { x -> x.avisos().firstOrNull { it.id == i.getLongExtra("id", -1) }?.let { Avisos.mostrar(ctx, x, it) } }
    }
}

/** Tras reiniciar el teléfono: repone los avisos. El micrófono solo puede volver con un toque o si Bark es el asistente. */
class ReceptorArranque : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Memoria(ctx).use { Avisos.restaurar(ctx, it); mx.digipyme.bark.dia.Alarmas.restaurar(ctx, it); mx.digipyme.bark.dia.Avisar.restaurar(ctx, it) }
        runCatching { mx.digipyme.bark.limpieza.AvisoLimpieza.programar(ctx); mx.digipyme.bark.version.AvisoVersion.programar(ctx); if (i.action == Intent.ACTION_MY_PACKAGE_REPLACED) mx.digipyme.bark.version.AvisoVersion.instalada(ctx) }
        if (mx.digipyme.bark.Ajustes(ctx).atento && !BarkInteraccion.esAsistente(ctx)) Avisos.ofrecerVolver(ctx)
    }
}
