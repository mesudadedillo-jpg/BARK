package mx.digipyme.bark.dia

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.R
import mx.digipyme.bark.conectores.Telefono
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.sistema
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Todo lo de un día junto: tu calendario, tu plan, tus recordatorios y tus alarmas. */
class Dia(private val ctx: Context, private val m: Memoria) {
    enum class De { CALENDARIO, PLAN, AVISO, ALARMA }
    /** [desde] -1 = todo el día o sin hora. */
    class Cosa(val de: De, val id: Long, val texto: String, val desde: Int, val hasta: Int, val nota: String = "", val hecho: Boolean = false)

    fun de(d: LocalDate): List<Cosa> = varios(d, d)[d].orEmpty()
    /** De un jalón para un mes: una sola consulta al calendario. */
    fun varios(a: LocalDate, b: LocalDate): Map<LocalDate, List<Cosa>> {
        val r = sortedMapOf<LocalDate, MutableList<Cosa>>(); fun pon(d: LocalDate, c: Cosa) { if (d in a..b) r.getOrPut(d) { ArrayList() } += c }
        fun min(t: LocalDateTime) = t.hour * 60 + t.minute
        fun aqui(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
        for (e in runCatching { Telefono(ctx).eventos(a, b) }.getOrDefault(emptyList())) {
            var d = e.inicio.toLocalDate(); val fin = if (e.fin > e.inicio) e.fin.minusNanos(1).toLocalDate() else d
            while (d <= fin && d <= b) { val primero = d == e.inicio.toLocalDate(); pon(d, Cosa(De.CALENDARIO, e.id, e.titulo, if (e.todoElDia || !primero) -1 else min(e.inicio), if (e.todoElDia || fin != d) 1440 else min(e.fin), e.lugar.lineSequence().firstOrNull().orEmpty())); d = d.plusDays(1) }
        }
        for (p in m.pasos(a.toString(), b.toString())) pon(LocalDate.parse(p.dia), Cosa(De.PLAN, p.id, p.texto, p.desde, if (p.desde < 0) -1 else p.hasta, hecho = p.hecho))
        for (x in m.avisos()) if (x.tipo != "temporizador") aqui(x.cuando).let { pon(it.toLocalDate(), Cosa(De.AVISO, x.id, x.texto, min(it), min(it))) }
        val ahora = LocalDateTime.now()
        for (x in m.alarmas()) if (x.activa) { val p = x.proxima(ahora) ?: continue; if (x.dias == 0) pon(p.toLocalDate(), alarma(x)) else { var d = maxOf(a, ahora.toLocalDate()); while (d <= b) { if (x.dias shr (d.dayOfWeek.value - 1) and 1 == 1 && d >= p.toLocalDate()) pon(d, alarma(x)); d = d.plusDays(1) } } }
        for (l in r.values) l.sortWith(compareBy({ it.desde }, { it.de }))
        return r
    }
    private fun alarma(x: Alarma) = Cosa(De.ALARMA, x.id, x.nombre.ifBlank { "Alarma" }, x.minuto, x.minuto, x.dicho)

    /** Los ratos que ya están ocupados, para no encimar nada. */
    fun ocupado(d: LocalDate): List<IntRange> = de(d).filter { it.desde >= 0 && !it.hecho && it.de != De.ALARMA }.map { it.desde until maxOf(it.hasta, it.desde + 10) }
    /** Desde cuándo se puede planear: hoy, en quince minutos; otro día, a las ocho. */
    fun desde(d: LocalDate): Int = if (d == LocalDate.now()) maxOf(Plan.TEMPRANO, LocalDateTime.now().let { it.hour * 60 + it.minute } + 15) else Plan.TEMPRANO

    fun guardar(d: LocalDate, l: List<Plan.Encargo>): List<Paso> = l.map { e -> Paso(0, e.texto, d.toString(), e.desde, e.dura, false).let { it.copy(id = m.guardarPaso(it)) }.also { Avisar.poner(ctx, it) } }
    fun quitar(id: Long) { Avisar.quitar(ctx, id); m.borrarPaso(id) }
    fun cambiar(p: Paso) { m.guardarPaso(p); Avisar.poner(ctx, p) }

    fun leer(d: LocalDate, cuando: String): String {
        val ahora = if (d == LocalDate.now()) LocalDateTime.now().let { it.hour * 60 + it.minute } else -1
        val l = de(d).filter { !it.hecho && it.de != De.ALARMA && (it.desde < 0 || maxOf(it.hasta, it.desde) >= ahora) }; if (l.isEmpty()) return "No tienes nada para $cuando."
        return "${if (l.size == 1) "Tienes una cosa" else "Tienes ${l.size} cosas"} para $cuando: " + l.take(8).joinToString("; ") { if (it.desde < 0) it.texto else "a ${Plan.hora(it.desde)}, ${it.texto}" } + if (l.size > 8) "; y ${l.size - 8} más." else "."
    }
    fun saludo(): String { val n = Ajustes(ctx).nombre; return "Buenos días${if (n.isBlank()) "" else ", $n"}. " + leer(LocalDate.now(), "hoy") }
}

/** Una notificación tranquila cuando toca algo del plan. */
object Avisar {
    private const val CANAL = "plan"; private const val BASE = 500_000
    private fun pi(ctx: Context, id: Long) = PendingIntent.getBroadcast(ctx, BASE + id.toInt(), Intent(ctx, ReceptorPlan::class.java).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun quitar(ctx: Context, id: Long) = ctx.sistema<AlarmManager>().cancel(pi(ctx, id))
    fun poner(ctx: Context, p: Paso) {
        val am = ctx.sistema<AlarmManager>(); am.cancel(pi(ctx, p.id)); if (p.hecho || p.desde < 0 || !Ajustes(ctx).avisarPlan) return
        val ms = LocalDate.parse(p.dia).atTime(p.desde / 60 % 24, p.desde % 60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); if (ms <= System.currentTimeMillis()) return
        if (android.os.Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi(ctx, p.id)) else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi(ctx, p.id))
    }
    fun restaurar(ctx: Context, m: Memoria) { for (p in m.pasos(LocalDate.now().toString(), LocalDate.now().plusDays(60).toString())) poner(ctx, p) }
    fun mostrar(ctx: Context, p: Paso) {
        val nm = ctx.sistema<NotificationManager>(); nm.createNotificationChannel(NotificationChannel(CANAL, "Tu plan del día", NotificationManager.IMPORTANCE_DEFAULT))
        val ver = PendingIntent.getActivity(ctx, 79, Intent(ctx, DiaActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val ya = PendingIntent.getBroadcast(ctx, BASE * 2 + p.id.toInt(), Intent(ctx, ReceptorPlan::class.java).putExtra("id", p.id).putExtra("hecho", true), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(BASE + p.id.toInt(), Notification.Builder(ctx, CANAL).setSmallIcon(R.drawable.ic_bark).setContentTitle(p.texto).setContentText("Toca ahora, hasta ${Plan.hora(p.hasta)}").setContentIntent(ver).setAutoCancel(true).setColor(0xFF00CFFF.toInt()).addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Ya lo hice", ya).build()).build())
    }
    fun borrarAviso(ctx: Context, id: Long) = ctx.sistema<NotificationManager>().cancel(BASE + id.toInt())
}
class ReceptorPlan : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) { val id = i.getLongExtra("id", -1); Memoria(ctx).use { m -> val p = m.paso(id) ?: return; if (i.getBooleanExtra("hecho", false)) { m.guardarPaso(p.copy(hecho = true)); Avisar.borrarAviso(ctx, id) } else if (!p.hecho) Avisar.mostrar(ctx, p) } }
}
