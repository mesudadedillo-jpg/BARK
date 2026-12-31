package mx.digipyme.bark.dia

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.R
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.sistema
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Una alarma de Bark: suena con lo que tú elijas. [dias] es una suma de 1 (lunes), 2, 4… 64 (domingo); 0 = una sola vez.
 * [sonido]: vacío = el de alarma del teléfono; «bark:nombre» = uno de los míos; o la dirección de un tono, una canción o un archivo. [dicho] es cómo se llama.
 */
data class Alarma(val id: Long, val minuto: Int, val dias: Int, val nombre: String, val sonido: String, val dicho: String, val activa: Boolean, /** Solo para una sola vez en un día en particular; 0 = la próxima vez que den esa hora. */ val fecha: Long = 0) {
    /** La próxima vez que suena, o null si ya no. */
    fun proxima(ahora: LocalDateTime): LocalDateTime? {
        if (!activa) return null
        val h = ahora.toLocalDate().atTime(minuto / 60, minuto % 60)
        if (dias == 0) return if (fecha > 0) LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(fecha), ZoneId.systemDefault()).takeIf { it.isAfter(ahora) } else if (h.isAfter(ahora)) h else h.plusDays(1)
        return (0L..7L).map { h.plusDays(it) }.first { it.isAfter(ahora) && dias shr (it.dayOfWeek.value - 1) and 1 == 1 }
    }
    val cuando get() = decirDias(dias)
    companion object {
        private val N = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábados", "domingos"); const val DIARIO = 127; const val HABILES = 31; const val FINDE = 96
        fun decirDias(d: Int) = when (d) { 0 -> "Una vez"; DIARIO -> "Todos los días"; HABILES -> "De lunes a viernes"; FINDE -> "Sábados y domingos"; else -> N.filterIndexed { i, _ -> d shr i and 1 == 1 }.let { l -> if (l.size == 1) l[0] else l.dropLast(1).joinToString(", ") + " y " + l.last() }.replaceFirstChar { it.uppercase() } }
    }
}

object Alarmas {
    const val CANAL = "alarmas"; const val CINCO = 5 * 60_000L
    /** Los que hice para Bark; están en res/raw. */
    val MIOS = listOf(Triple("amanecer", "Amanecer", R.raw.b_amanecer), Triple("pulso", "Pulso", R.raw.b_pulso), Triple("campana", "Campana", R.raw.b_campana), Triple("urgente", "Urgente", R.raw.b_urgente))

    fun uri(ctx: Context, s: String): Uri = when {
        s.startsWith("bark:") -> MIOS.firstOrNull { it.first == s.removePrefix("bark:") }?.let { Uri.parse("android.resource://${ctx.packageName}/${it.third}") } ?: deFabrica(ctx)
        s.isEmpty() -> deFabrica(ctx)
        else -> Uri.parse(s)
    }
    fun deFabrica(ctx: Context): Uri = RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

    private fun pi(ctx: Context, id: Long, accion: String = SONAR) = PendingIntent.getBroadcast(ctx, id.toInt(), Intent(ctx, ReceptorAlarma::class.java).setAction(accion).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    const val SONAR = "mx.digipyme.bark.ALARMA"; const val OTRA_VEZ = "mx.digipyme.bark.ALARMA_OTRA_VEZ"

    /** La deja puesta en el reloj del sistema. Devuelve cuándo suena. */
    fun poner(ctx: Context, a: Alarma): LocalDateTime? {
        val am = ctx.sistema<AlarmManager>(); am.cancel(pi(ctx, a.id)); if (!a.activa) return null
        val c = a.proxima(LocalDateTime.now()) ?: return null
        reloj(ctx, am, c.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi(ctx, a.id)); return c
    }
    private fun reloj(ctx: Context, am: AlarmManager, ms: Long, p: PendingIntent) {
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, p)
        else am.setAlarmClock(AlarmManager.AlarmClockInfo(ms, PendingIntent.getActivity(ctx, 77, Intent(ctx, DiaActivity::class.java).putExtra("ver", "alarmas"), PendingIntent.FLAG_IMMUTABLE)), p)
    }
    fun masTarde(ctx: Context, id: Long, ms: Long = CINCO) = reloj(ctx, ctx.sistema(), System.currentTimeMillis() + ms, pi(ctx, id, OTRA_VEZ))
    fun guardar(ctx: Context, m: Memoria, a: Alarma): Alarma { val x = a.copy(id = m.guardarAlarma(a)); poner(ctx, x); return x }
    fun quitar(ctx: Context, m: Memoria, id: Long) { val am = ctx.sistema<AlarmManager>(); am.cancel(pi(ctx, id)); am.cancel(pi(ctx, id, OTRA_VEZ)); m.borrarAlarma(id) }
    /** Tras reiniciar, o si cambió la hora del teléfono. */
    fun restaurar(ctx: Context, m: Memoria) { for (a in m.alarmas()) if (a.activa && poner(ctx, a) == null) m.guardarAlarma(a.copy(activa = false)) }

    /** La que suena a esa hora, si es de Bark. [m]: minutos, o -1 para la próxima. */
    fun buscar(l: List<Alarma>, m: Int): List<Alarma> = if (m < 0) l else l.filter { it.minuto == m }.ifEmpty { l.filter { it.minuto % 720 == m % 720 } }
}

class ReceptorAlarma : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action == Alarmas.SONAR || i.action == Alarmas.OTRA_VEZ) { ctx.startForegroundService(Intent(ctx, ServicioAlarma::class.java).putExtra("id", i.getLongExtra("id", -1))); return }
        // Cambió la hora o la zona del teléfono: las alarmas siguen a la hora que marca el reloj.
        if (i.action == Intent.ACTION_TIME_CHANGED || i.action == Intent.ACTION_TIMEZONE_CHANGED) Memoria(ctx).use { Alarmas.restaurar(ctx, it) }
    }
}

/** Suena, vibra y no se calla sola en diez minutos. Si tu sonido no se puede tocar, usa el del teléfono: una alarma no puede fallar en silencio. */
class ServicioAlarma : Service() {
    private var mp: MediaPlayer? = null; private val reloj = Handler(Looper.getMainLooper()); private var cual: Alarma? = null; private var foco: AudioFocusRequest? = null; private var luz: PowerManager.WakeLock? = null
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val n = i?.getLongExtra("id", -1) ?: -1
        when (i?.action) { APAGAR -> { apagar(); return START_NOT_STICKY }; LUEGO -> { cual?.let { Alarmas.masTarde(this, it.id) }; terminar(); return START_NOT_STICKY }
            VISTA -> { cual?.let { avisar(it, false) }; return START_NOT_STICKY } }
        val a = Memoria(this).use { m -> m.alarmas().firstOrNull { it.id == n }?.also { x -> if (x.dias == 0) m.guardarAlarma(x.copy(activa = false, fecha = 0)) else Alarmas.poner(this, x) } } ?: Alarma(-1, LocalDateTime.now().let { it.hour * 60 + it.minute }, 0, "", "", "", true)
        cual = a; sonando = a; primerPlano(a); reloj.removeCallbacksAndMessages(null); sonar(a); vibrar()
        reloj.postDelayed({ Log.i("Bark", "alarma: nadie la apagó"); if (a.id >= 0 && !yaInsistio) { yaInsistio = true; Alarmas.masTarde(this, a.id) }; terminar() }, TOPE)
        return START_NOT_STICKY
    }

    private fun primerPlano(a: Alarma) {
        avisar(a, true)
        luz = sistema<PowerManager>().newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bark:alarma").apply { setReferenceCounted(false); acquire(TOPE + 10_000) }
        // Con el teléfono en uso, Android solo enseña el aviso de arriba; si Bark puede, abre la pantalla completa.
        runCatching { startActivity(Intent(this, SuenaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    /** El aviso. Cuando la pantalla de la alarma ya se ve, deja de asomarse encima: tapaba la hora. */
    private fun avisar(a: Alarma, asoma: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)!!
        if (!asoma) nm.createNotificationChannel(NotificationChannel(Alarmas.CANAL + "_vista", "Alarma en pantalla", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(Alarmas.CANAL, "Alarmas", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC; setBypassDnd(true) })
        val ver = PendingIntent.getActivity(this, 78, Intent(this, SuenaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun boton(t: String, acc: String) = Notification.Action.Builder(null as android.graphics.drawable.Icon?, t, PendingIntent.getService(this, acc.hashCode(), Intent(this, ServicioAlarma::class.java).setAction(acc), PendingIntent.FLAG_IMMUTABLE)).build()
        val n = Notification.Builder(this, if (asoma) Alarmas.CANAL else Alarmas.CANAL + "_vista").setSmallIcon(R.drawable.ic_bark).setContentTitle(a.nombre.ifBlank { "Alarma" }).setContentText("Son ${Plan.hora(LocalDateTime.now().let { it.hour * 60 + it.minute })}").setCategory(Notification.CATEGORY_ALARM).setOngoing(true).setColor(0xFF18C8DC.toInt())
            .setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(ver).addAction(boton("5 minutos más", LUEGO)).addAction(boton("Apagar", APAGAR)).apply { if (asoma) setFullScreenIntent(ver, true); if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }.build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(14, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(14, n)
    }

    private val voz = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private fun sonar(a: Alarma) {
        soltar(); mx.digipyme.bark.musica.Reproductor.actual?.let { if (it.sonando) it.pausar() }; ServicioBark.actual?.callar()
        foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(voz).build().also { sistema<AudioManager>().requestAudioFocus(it) }
        for (u in listOf(Alarmas.uri(this, a.sonido), Alarmas.deFabrica(this), Uri.parse("android.resource://$packageName/${R.raw.b_pulso}"))) {
            val p = MediaPlayer(); val bien = runCatching { p.setAudioAttributes(voz); p.setDataSource(this, u); p.isLooping = true; p.setVolume(0.15f, 0.15f); p.prepare(); p.start() }
            if (bien.isSuccess) { mp = p; suena = u.toString(); subir(p, 0.15f); return }
            Log.w("Bark", "alarma: no pude tocar $u", bien.exceptionOrNull()); p.release()
        }
    }
    /** Empieza quedito y sube en medio minuto. */
    private fun subir(p: MediaPlayer, v: Float) { if (mp !== p) return; val x = minOf(1f, v + 0.06f); runCatching { p.setVolume(x, x) }; if (x < 1f) reloj.postDelayed({ subir(p, x) }, 2000) }
    private fun vibrar() { runCatching { sistema<Vibrator>().vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 700), 1), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()) } }

    private fun soltar() { mp?.let { runCatching { it.stop() }; it.release() }; mp = null; suena = "" }
    /** La apagaste tú: si quieres, te digo cómo viene el día. */
    private fun apagar() { val a = cual; terminar(); yaInsistio = false; if (a != null && Ajustes(this).buenosDias && a.minuto in 4 * 60..12 * 60) ServicioBark.actual?.let { s -> val t = Memoria(this).use { m -> Dia(this, m).saludo() }; s.anunciar(t) } }
    private fun terminar() { reloj.removeCallbacksAndMessages(null); soltar(); runCatching { sistema<Vibrator>().cancel() }; foco?.let { sistema<AudioManager>().abandonAudioFocusRequest(it) }; foco = null; luz?.let { if (it.isHeld) it.release() }; sonando = null; SuenaActivity.actual?.finish(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { reloj.removeCallbacksAndMessages(null); soltar(); sonando = null; super.onDestroy() }

    companion object {
        const val APAGAR = "mx.digipyme.bark.ALARMA_APAGAR"; const val LUEGO = "mx.digipyme.bark.ALARMA_LUEGO"; const val VISTA = "mx.digipyme.bark.ALARMA_VISTA"; private const val TOPE = 10 * 60_000L
        @Volatile var sonando: Alarma? = null; private set
        /** La dirección de lo que de verdad está sonando. */
        @Volatile var suena = ""; private set
        private var yaInsistio = false
        fun pedir(ctx: Context, accion: String) { if (sonando != null) ctx.startService(Intent(ctx, ServicioAlarma::class.java).setAction(accion)) }
    }
}
