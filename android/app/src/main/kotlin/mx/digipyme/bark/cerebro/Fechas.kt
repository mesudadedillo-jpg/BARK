package mx.digipyme.bark.cerebro

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Entiende momentos dichos en español: «a las 5 y media de la tarde», «en 20 minutos», «mañana a las 7». */
object Fechas {
    data class Momento(val cuando: LocalDateTime, val resto: String, val diaDicho: Boolean = false)

    private const val U = "(segundos?|minutos?|min|horas?|dias?)"
    private val DURACION = Regex("(?:(\\d+)|(un|una)|(medi[ao])) $U(?: y (?:(medi[ao])|(\\d+) $U))?")
    private val HORA = Regex("(?:a |para |de )?las? (\\d{1,2}|una)(?::(\\d{2})| y (\\d{1,2}|media|cuarto)| (\\d{2})\\b| menos (cuarto|\\d{1,2}))?(?: en punto)?(?: (?:de|en|por) la (madrugada|mañana|tarde|noche)| del? (medio ?dia)| (am|pm|a m|p m))?")
    private val DIAS = mapOf("lunes" to DayOfWeek.MONDAY, "martes" to DayOfWeek.TUESDAY, "miercoles" to DayOfWeek.WEDNESDAY, "jueves" to DayOfWeek.THURSDAY,
        "viernes" to DayOfWeek.FRIDAY, "sabado" to DayOfWeek.SATURDAY, "domingo" to DayOfWeek.SUNDAY)

    /** Duración en segundos y el texto sin ella. Espera texto plano con cifras. */
    fun duracion(t: String): Pair<Long, String>? {
        val m = DURACION.find(t) ?: return null
        val g = m.groupValues
        val unidad = segundos(g[4])
        var total = when { g[1].isNotEmpty() -> g[1].toLong() * unidad; g[2].isNotEmpty() -> unidad; else -> unidad / 2 }
        if (g[5].isNotEmpty()) total += unidad / 2
        if (g[6].isNotEmpty()) total += g[6].toLong() * segundos(g[7])
        if (total <= 0) return null
        return total to t.removeRange(m.range).replace(Regex("\\s+"), " ").trim()
    }

    private fun segundos(u: String) = when { u.startsWith("seg") -> 1L; u.startsWith("min") -> 60L; u.startsWith("hor") -> 3600L; else -> 86400L }

    /** [alarma]: «mañana a las 6» para despertar es en la mañana; para una cita, en la tarde. */
    fun momento(t: String, ahora: LocalDateTime = LocalDateTime.now(), alarma: Boolean = false): Momento? {
        Regex("\\b(?:en|dentro de) (?=(?:\\d+|una?|medi[ao]) $U)").find(t)?.let { m ->
            duracion(t.substring(m.range.last + 1))?.let { (s, _) ->
                val d = DURACION.find(t, m.range.last + 1)!!
                return Momento(ahora.plusSeconds(s), limpiar(t.removeRange(m.range.first, d.range.last + 1)))
            }
        }
        var resto = t
        var dia = ahora.toLocalDate(); var diaDicho = false
        val pasado = Regex("\\bpasado mañana\\b").find(resto)
        val manana = Regex("(?<!la )\\bmañana\\b(?! a la mañana)").find(resto)
        when {
            pasado != null -> { dia = dia.plusDays(2); resto = resto.removeRange(pasado.range); diaDicho = true }
            manana != null -> { dia = dia.plusDays(1); resto = resto.removeRange(manana.range); diaDicho = true }
            Regex("\\bhoy\\b").containsMatchIn(resto) -> { resto = resto.replaceFirst(Regex("\\bhoy\\b"), ""); diaDicho = true }
            else -> Regex("\\b(?:el |este |para el )?(${DIAS.keys.joinToString("|")})\\b").find(resto)?.let {
                dia = dia.with(TemporalAdjusters.next(DIAS[it.groupValues[1]])); resto = resto.removeRange(it.range); diaDicho = true
            }
        }
        resto = resto.replace(Regex("\\s+"), " ").trim()
        val medio = Regex("\\b(?:a|al) (medio ?dia|la medianoche|media ?noche)\\b").find(resto)
        val h = HORA.find(resto)
        if (h == null && medio == null) {
            if (!diaDicho) return null
            return Momento(dia.atTime(9, 0), limpiar(resto), true)
        }
        var hora: Int; var min = 0; var claro = true
        if (h == null) { hora = if (medio!!.groupValues[1].contains("noche")) 0 else 12; resto = resto.removeRange(medio.range) }
        else {
            val g = h.groupValues
            hora = if (g[1] == "una") 1 else g[1].toInt()
            min = when { g[2].isNotEmpty() -> g[2].toInt(); g[3] == "media" -> 30; g[3] == "cuarto" -> 15; g[3].isNotEmpty() -> g[3].toInt(); g[4].isNotEmpty() -> g[4].toInt(); else -> 0 }
            if (g[5].isNotEmpty()) { min = 60 - (if (g[5] == "cuarto") 15 else g[5].toInt()); hora = if (hora == 1) 12 else hora - 1 }
            if (hora > 23 || min > 59) return null
            val parte = g[6] + g[7] + g[8].replace(" ", "")
            when {
                parte in setOf("tarde", "noche", "pm") || parte.startsWith("medio") -> if (hora < 12) hora += 12 else if (hora == 12 && parte == "noche") hora = 0
                parte in setOf("madrugada", "mañana", "am") -> if (hora == 12) hora = 0
                hora in 1..12 -> claro = false
            }
            resto = resto.removeRange(h.range)
        }
        var cuando = dia.atTime(LocalTime.of(hora, min))
        if (!claro) {
            // Sin «de la mañana/tarde»: la próxima vez que el reloj marque esa hora; para otro día, de 1 a 6 es la tarde.
            if (dia == ahora.toLocalDate()) {
                val opciones = listOf(dia.atTime(hora % 12, min), dia.atTime(hora % 12 + 12, min), dia.plusDays(1).atTime(hora % 12, min))
                cuando = opciones.first { it.isAfter(ahora) }
            } else if (hora in 1..(if (alarma) 3 else 6)) cuando = dia.atTime(hora + 12, min)
        } else if (!diaDicho && !cuando.isAfter(ahora)) cuando = cuando.plusDays(1)
        return Momento(cuando, limpiar(resto), diaDicho)
    }

    private fun limpiar(t: String) = t.replace(Regex("\\s+"), " ").trim().replace(Regex("^(?:que|de|para|a|el)\\s+(?=\\S)"), "").replace(Regex("\\s+(?:a|para|de|el|en|que)$"), "").trim()
}
