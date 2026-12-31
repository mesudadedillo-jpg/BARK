package mx.digipyme.bark.conectores

import mx.digipyme.bark.cerebro.Fechas
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/** Entiende días y citas dichos como se dicen: «el viernes», «el 15 de enero a las 5», «esta semana». Sin tocar el teléfono. */
object Agenda {
    private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val DIAS = listOf("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo")
    val CUANDO = "(?:hoy|pasado mañana|mañana|(?:el |este |proximo |el proximo )?(?:${DIAS.joinToString("|")})|esta semana|(?:la )?(?:proxima semana|semana que (?:viene|entra))|(?:este |el )?fin de semana|este mes|(?:el )?(?:dia )?(?:\\d{1,2}|primero) de (?:${MESES.joinToString("|")}|setiembre)|en la tarde|en la noche|ahorita|ahora)"
    private val FECHA = Regex("\\b(?:el |para el )?(?:dia )?(\\d{1,2}|primero) de (${MESES.joinToString("|")}|setiembre)(?: del? (\\d{4}))?\\b")

    private fun fecha(t: String, hoy: LocalDate): Pair<LocalDate, IntRange>? {
        val m = FECHA.find(t) ?: return null; val d = m.groupValues[1].toIntOrNull() ?: 1; val mes = MESES.indexOf(m.groupValues[2].replace("setiembre", "septiembre")) + 1
        val a = m.groupValues[3].toIntOrNull()
        val f = runCatching { LocalDate.of(a ?: hoy.year, mes, d) }.getOrNull() ?: return null
        return (if (a == null && f < hoy) f.plusYears(1) else f) to m.range
    }

    class Rango(val desde: LocalDate, val hasta: LocalDate, val dicho: String) { val unDia get() = desde == hasta }
    fun rango(t: String, hoy: LocalDate = LocalDate.now()): Rango {
        fecha(t, hoy)?.let { return Rango(it.first, it.first, "ese día") }
        val domingo = hoy.with(TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY))
        return when {
            "pasado mañana" in t -> hoy.plusDays(2).let { Rango(it, it, "pasado mañana") }
            Regex("(?<!la )\\bmañana\\b").containsMatchIn(t) -> hoy.plusDays(1).let { Rango(it, it, "mañana") }
            t.contains("proxima semana") || t.contains("semana que") -> Rango(domingo.plusDays(1), domingo.plusDays(7), "la próxima semana")
            "fin de semana" in t -> Rango(maxOf(hoy, domingo.minusDays(1)), domingo, "este fin de semana")
            "semana" in t -> Rango(hoy, domingo, "esta semana")
            "mes" in t.split(' ') -> Rango(hoy, hoy.with(TemporalAdjusters.lastDayOfMonth()), "este mes")
            else -> DIAS.indexOfFirst { Regex("\\b$it\\b").containsMatchIn(t) }.let { i -> if (i < 0) Rango(hoy, hoy, "hoy") else hoy.with(TemporalAdjusters.nextOrSame(java.time.DayOfWeek.of(i + 1))).let { Rango(it, it, "el ${listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")[i]}") } }
        }
    }

    class Cita(val titulo: String, val inicio: LocalDateTime, val todoElDia: Boolean)
    private val HORA = Regex("\\b(?:a|para|de|desde) las? \\d|\\bal? (?:medio ?dia|media ?noche|la medianoche|la una|la 1)\\b|\\b\\d{1,2}(?::\\d\\d)? ?(?:am|pm|a m|p m|hrs|horas)\\b|\\b(?:en|dentro de) (?:\\d+|una?|medi[ao]) (?:hora|minuto)")

    /** null = no dijo cuándo. Sin hora es un evento de todo el día, como un cumpleaños. */
    fun cita(t: String, tipo: String, ahora: LocalDateTime = LocalDateTime.now()): Cita? {
        val f = fecha(t, ahora.toLocalDate()); val conHora = HORA.containsMatchIn(t)
        val m = if (f != null) { val r = t.removeRange(f.second).replace(Regex("\\s+"), " ").trim(); Fechas.momento("hoy $r", LocalDateTime.of(f.first, java.time.LocalTime.MIN)) } else Fechas.momento(t, ahora)
        if (m == null) return null
        val cuando = if (f != null) LocalDateTime.of(f.first, m.cuando.toLocalTime()) else m.cuando
        val titulo = m.resto.replace(Regex("^(?:una? |mi |la |el )?(?:evento|compromiso) (?:de |para |llamado )?|^(?:que |de |para |llamad[oa] )+| (?:para|en|de|con|el|a|al)$"), "").trim().ifBlank { tipo }.let { if (tipo.isNotEmpty() && Regex("^(?:con|de|del|para) ").containsMatchIn(it)) "$tipo $it" else it }.ifBlank { return null }
        return Cita(titulo.replaceFirstChar { it.uppercase() }, if (conHora) cuando else cuando.toLocalDate().atStartOfDay(), !conHora)
    }
}
