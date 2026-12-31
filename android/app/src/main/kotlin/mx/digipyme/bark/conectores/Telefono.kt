package mx.digipyme.bark.conectores

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.ContactsContract
import mx.digipyme.bark.texto.Texto
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** El calendario y los contactos que ya tienes en el teléfono (los de tu cuenta de Google también salen ahí). Los dos son opcionales y no salen de aquí. */
class Telefono(private val ctx: Context) {
    private fun tiene(vararg p: String) = p.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    val veCalendario get() = tiene(*CALENDARIO); val veContactos get() = tiene(*CONTACTOS)

    class Evento(val id: Long, val titulo: String, val inicio: LocalDateTime, val fin: LocalDateTime, val todoElDia: Boolean, val lugar: String)

    fun eventos(desde: LocalDate, hasta: LocalDate): List<Evento> {
        if (!veCalendario) return emptyList()
        val z = ZoneId.systemDefault(); val a = desde.atStartOfDay(z).toInstant().toEpochMilli(); val b = hasta.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli() - 1
        // Los de todo el día vienen en hora universal: se pide un día de más y se acomodan aquí.
        val u = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, a - DIA); ContentUris.appendId(it, b + DIA) }.build()
        val c = CalendarContract.Instances.EVENT_ID; val i = CalendarContract.Instances.BEGIN
        return ctx.contentResolver.query(u, arrayOf(c, CalendarContract.Instances.TITLE, i, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION), "${CalendarContract.Instances.VISIBLE} = 1 AND (${CalendarContract.Instances.SELF_ATTENDEE_STATUS} IS NULL OR ${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED})", null, "$i ASC")?.use { q -> buildList { while (q.moveToNext()) {
            val todo = q.getInt(4) == 1; val zona = if (todo) ZoneOffset.UTC else z
            fun f(n: Int) = LocalDateTime.ofInstant(Instant.ofEpochMilli(q.getLong(n)), zona)
            val e = Evento(q.getLong(0), q.getString(1).orEmpty().ifBlank { "algo sin título" }, f(2), f(3), todo, q.getString(5).orEmpty())
            val ultimo = if (e.fin > e.inicio) e.fin.minusNanos(1).toLocalDate() else e.inicio.toLocalDate()
            if (e.inicio.toLocalDate() <= hasta && ultimo >= desde) add(e)
        } } }?.distinctBy { Triple(it.titulo, it.inicio, it.todoElDia) }?.sortedWith(compareBy({ it.inicio.toLocalDate() }, { !it.todoElDia }, { it.inicio })) ?: emptyList()
    }

    private fun calendario(): Long? = ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY), "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${CalendarContract.Calendars.VISIBLE} = 1", null, "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC")?.use { if (it.moveToFirst()) it.getLong(0) else null }

    enum class Quedo { AGENDADO, YA_ESTABA, NO_PUDE }
    fun agendar(c: Agenda.Cita): Quedo {
        if (!veCalendario) return Quedo.NO_PUDE
        val dia = c.inicio.toLocalDate(); if (eventos(dia, dia).any { it.todoElDia == c.todoElDia && it.inicio == c.inicio && Texto.plano(it.titulo) == Texto.plano(c.titulo) }) return Quedo.YA_ESTABA
        val cal = calendario() ?: return Quedo.NO_PUDE; val z = if (c.todoElDia) ZoneOffset.UTC else ZoneId.systemDefault(); val a = c.inicio.atZone(z).toInstant().toEpochMilli()
        val u = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, cal); put(CalendarContract.Events.TITLE, c.titulo); put(CalendarContract.Events.DTSTART, a); put(CalendarContract.Events.DTEND, a + if (c.todoElDia) DIA else HORA)
            put(CalendarContract.Events.ALL_DAY, if (c.todoElDia) 1 else 0); put(CalendarContract.Events.EVENT_TIMEZONE, if (c.todoElDia) "UTC" else ZoneId.systemDefault().id) }) ?: return Quedo.NO_PUDE
        if (!c.todoElDia) runCatching { ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply { put(CalendarContract.Reminders.EVENT_ID, ContentUris.parseId(u)); put(CalendarContract.Reminders.MINUTES, 30); put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT) }) }
        return Quedo.AGENDADO
    }

    /** Sin permiso: tu app de calendario con todo escrito, y tú tocas guardar. */
    fun pantallaDe(c: Agenda.Cita): Intent = c.inicio.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().let { a -> Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, c.titulo).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, a).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, a + if (c.todoElDia) DIA else HORA).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, c.todoElDia) }
    fun abrirEn(d: LocalDate): Intent = Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").also { ContentUris.appendId(it, d.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) }.build())

    private class Numero(val nombre: String, val numero: String, val peso: Int, val parecido: Double)
    /** El contacto más parecido y su número: el que marcaste como principal, o si no un celular. */
    fun numero(quien: String): Pair<String, String>? {
        if (!veContactos) return null
        val P = ContactsContract.CommonDataKinds.Phone.CONTENT_URI; val x = Texto.plano(quien).removePrefix("mi "); if (x.length < 2) return null
        val l = ctx.contentResolver.query(P, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY, ContactsContract.CommonDataKinds.Phone.TYPE), null, null, null)?.use { c -> buildList<Numero> { while (c.moveToNext()) {
            val n = c.getString(0) ?: continue; val p = parecido(x, Texto.plano(n)); if (p >= 0.8) add(Numero(n, c.getString(1) ?: continue, c.getInt(2) * 4 + (if (c.getInt(3) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE) 1 else 0), p)) } } } ?: return null
        return l.maxWithOrNull(compareBy<Numero>({ it.parecido }, { it.peso }, { -it.nombre.length }))?.let { it.nombre to it.numero.filter { c -> c.isDigit() || c == '+' } }
    }

    companion object {
        val CALENDARIO = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR); val CONTACTOS = arrayOf(Manifest.permission.READ_CONTACTS)
        private const val HORA = 3600_000L; private const val DIA = 24 * HORA
        /** «juan perez» y «juan» encuentran a «Juan Pérez Trabajo»; «juana» no encuentra a «Juan». */
        fun parecido(x: String, n: String): Double {
            if (x == n) return 1.0
            val a = x.split(' ').filter { it.isNotEmpty() }; val b = n.split(' ').filter { it.isNotEmpty() }; if (a.isEmpty() || b.isEmpty()) return 0.0
            val s = a.sumOf { p -> b.maxOf { q -> if (p == q) 1.0 else if (minOf(p.length, q.length) < 4) 0.0 else Texto.parecido(p, q).let { if (it < 0.8 || p.first() != q.first() && it < 0.85) 0.0 else it - 0.12 } } } / a.size
            return maxOf(s * (0.92 + 0.07 * minOf(1.0, a.size.toDouble() / b.size)), if (n.length > 4) Texto.parecido(x, n) - 0.05 else 0.0)
        }
    }
}
