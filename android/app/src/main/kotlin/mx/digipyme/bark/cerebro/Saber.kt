package mx.digipyme.bark.cerebro

import mx.digipyme.bark.texto.Texto
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Preguntas que se contestan aquí mismo, sin modelo ni internet: capitales, inglés, unidades, fechas, husos horarios y azar. */
class Saber(lineas: Sequence<String>) {
    val capitales = LinkedHashMap<String, String>()
    val estados = LinkedHashMap<String, String>()
    val ingles = LinkedHashMap<String, String>()
    private val lugares = HashMap<String, Pair<String, String>>()
    private val palabras = HashMap<String, Pair<String, String>>()
    private val alReves = HashMap<String, String>()

    init {
        var donde = capitales
        for (l in lineas) when {
            l.isBlank() || l.startsWith("#") -> Unit
            l.startsWith("[") -> donde = when (l.trim()) { "[estados]" -> estados; "[ingles]" -> ingles; else -> capitales }
            else -> donde[l.substringBefore('=').trim()] = l.substringAfter('=').trim()
        }
        for (m in listOf(estados, capitales)) for ((k, v) in m) lugares[Texto.plano(k)] = k to v // el país gana si se repite el nombre
        for ((k, v) in ingles) { palabras[Texto.plano(k)] = k to v; alReves.putIfAbsent(Texto.plano(v), k) }
    }

    fun responder(dicho: String, hoy: LocalDate = LocalDate.now(), azar: (Int) -> Int = { (Math.random() * it).toInt() }): String? {
        val t = mx.digipyme.bark.texto.Numeros.aCifras(Texto.plano(dicho)).trim()
        fun r(p: String) = Regex(p)

        r("^(?:(?:y )?(?:cual es|dime|cual) )?(?:la )?capital (?:de|del) (?:la |el |los )?(.+)$").matchEntire(t)?.let { m ->
            val q = m.groupValues[1].removePrefix("estado de ").removePrefix("pais de ").let { if (it == "mexico" && "estado de mexico" in t) "estado de mexico" else it }
            val l = lugares[q] ?: lugares.entries.map { it to Texto.parecido(it.key, q) }.filter { it.second > 0.8 }.maxByOrNull { it.second }?.first?.value
            return l?.let { capital(it.first, it.second) }
        }
        r("^(?:y )?(?:como se dice|como digo|como se escribe|que es|traduce|traduceme|traducir)?\\s*(.+?) (?:en|al|a) ingles$").matchEntire(t)?.let { m ->
            val q = m.groupValues[1].removePrefix("la palabra "); val p = palabras[q] ?: palabras[q.replace(r("^(?:el|la|los|las|un|una) "), "")]
            return p?.let { enIngles(it.first, it.second) }
        }
        r("^(?:que significa|que quiere decir|como se dice|traduce) ([a-z ]+?)(?: en español| al español)?$").matchEntire(t)?.let { m -> alReves[m.groupValues[1]]?.let { return "Significa $it." } }

        unidades(t)?.let { return it }
        fechas(t, hoy)?.let { return it }
        horaEn(t)?.let { return it }

        if (t.matches(r("(?:lanza|tira|echa|avienta|gira)(?:me)? (?:una |la )?moneda|cara o cruz|aguila o sol|(?:echa|tira) un volado|un volado"))) return if ("aguila" in t) (if (azar(2) == 0) "Águila." else "Sol.") else if (azar(2) == 0) "Salió cara." else "Salió cruz."
        if (t.matches(r("(?:lanza|tira|echa|avienta)(?:me)? (?:un |el |los |2 )?dados?|un dado"))) return if ("dados" in t) "Salió el ${azar(6) + 1} y el ${azar(6) + 1}." else "Salió el ${azar(6) + 1}."
        r("^(?:dime|dame|piensa|elige|escoge) (?:un )?numero(?: al azar| cualquiera)?(?: (?:del|de|entre) (?:el )?(\\d+) (?:al|a|y) (?:el )?(\\d+))?$").matchEntire(t)?.let { m ->
            val a = m.groupValues[1].toIntOrNull() ?: 1; val b = m.groupValues[2].toIntOrNull() ?: 100
            return "${minOf(a, b) + azar(abs(b - a) + 1)}."
        }
        r("^(?:elige|escoge|que prefieres|que elijo|que escojo)(?: entre)? (.+?) (?:o|y) (.+)$").matchEntire(t)?.let { m -> return "Yo digo que ${m.groupValues[1 + azar(2)]}." }
        if (t.matches(r("(?:dime )?si o no|(?:tu que dices )?si o no"))) return if (azar(2) == 0) "Yo digo que sí." else "Yo digo que no."
        r("^(?:cuenta|cuentame) (?:hasta|del 1 al) (?:el )?(\\d{1,2})$").matchEntire(t)?.let { m -> val n = m.groupValues[1].toInt(); if (n in 1..30) return (1..n).joinToString(", ") + "." }
        r("^(?:dime |cual es )?(?:la )?tabla del (\\d{1,2})$").matchEntire(t)?.let { m -> val n = m.groupValues[1].toInt(); if (n in 1..20) return (1..10).joinToString(". ") { "$n por $it, ${n * it}" } + "." }
        r("^(?:repite|di|repite despues de mi|repite conmigo) (.{2,120})$").matchEntire(dicho.trim().lowercase())?.let { return it.groupValues[1].replaceFirstChar { c -> c.uppercase() } + "." }
        return null
    }

    // ------------------------------------------------------------ unidades
    private class Unidad(val tipo: Char, val factor: Double, val nombre: String, vararg val dichos: String)
    private fun unidad(t: String) = UNIDADES.firstOrNull { t in it.dichos }

    private fun unidades(t: String): String? {
        val m = Regex("^(?:cuanto es|cuanto son|cuantos son|convierte|convierteme|pasa|a cuanto equivalen?|cuanto equivalen?|cambia)?\\s*(-?[\\d.,]+|un|una|medio|media) ([a-z ]+?) (?:a|en) ([a-z ]+)$").matchEntire(t)
        val n = Regex("^cuant[oa]s ([a-z ]+?) (?:son|hay en|tiene|tienen|equivalen a|es) (-?[\\d.,]+|un|una|medio|media) ([a-z ]+)$").matchEntire(t)
        val (cuanto, de, a) = when { m != null -> Triple(m.groupValues[1], m.groupValues[2], m.groupValues[3]); n != null -> Triple(n.groupValues[2], n.groupValues[3], n.groupValues[1]); else -> return null }
        val x = when (cuanto) { "un", "una" -> 1.0; "medio", "media" -> 0.5; else -> cuanto.replace(",", "").toDoubleOrNull() ?: return null }
        val o = unidad(de) ?: return null; val d = unidad(a) ?: return null
        if (o.tipo != d.tipo) return null
        val v = if (o.tipo == 'T') { val c = when (o.nombre) { "grados Fahrenheit" -> (x - 32) / 1.8; else -> x }; if (d.nombre == "grados Fahrenheit") c * 1.8 + 32 else c } else x * o.factor / d.factor
        return "Son ${numero(v)} ${d.nombre}."
    }

    // ------------------------------------------------------------ fechas
    private fun fechas(t: String, hoy: LocalDate): String? {
        if (!t.contains(Regex("\\b(?:falta|faltan|cae|dia es|dia sera|dia fue|cuando es|puente|feriado|festivo)\\b"))) return null
        val nombre = FIESTAS.entries.firstOrNull { (k, _) -> Regex("\\b(?:$k)\\b").containsMatchIn(t) }
        val f: LocalDate; val que: String
        if (nombre != null) { f = proxima(hoy, nombre.value.second); que = nombre.value.first }
        else {
            val m = Regex("\\b(\\d{1,2}|primero) de (${MESES.joinToString("|")})\\b").find(t) ?: return null
            val dia = m.groupValues[1].toIntOrNull() ?: 1; val mes = MESES.indexOf(m.groupValues[2]) + 1
            f = runCatching { LocalDate.of(hoy.year, mes, dia).let { if (it.isBefore(hoy)) it.plusYears(1) else it } }.getOrNull() ?: return null
            que = "el $dia de ${MESES[mes - 1]}"
        }
        val dias = ChronoUnit.DAYS.between(hoy, f)
        if (t.contains("falta")) return when (dias) { 0L -> "¡Hoy es!"; 1L -> "Falta un día para $que."; else -> "Faltan $dias días para $que." }
        val s = f.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("es", "MX"))
        return if (nombre != null) "Es el $s ${f.dayOfMonth} de ${MESES[f.monthValue - 1]}." else "Cae en $s."
    }

    // ------------------------------------------------------------ hora en otros lugares
    private fun horaEn(t: String): String? {
        val m = Regex("^(?:que hora es|que horas son|dime la hora|la hora|hora)(?: ahorita| ahora)? (?:en|de) (?:el |la |los )?(.+)$").matchEntire(t) ?: return null
        val q = m.groupValues[1]; val z = ZONAS.entries.firstOrNull { (k, _) -> q in k.split('|') } ?: return null
        val h = ZonedDateTime.now(ZoneId.of(z.value))
        val c = mx.digipyme.bark.texto.Numeros.hora(h.hour, h.minute)
        val nombre = capitales.keys.firstOrNull { Texto.plano(it) == q } ?: q.split(' ').joinToString(" ") { it.replaceFirstChar { x -> x.uppercase() } }
        val otroDia = h.toLocalDate() != LocalDate.now()
        return (if (h.hour % 12 == 1) "Es " else "Son ") + c + " en $nombre" + if (otroDia) ", ya es otro día." else "."
    }

    companion object {
        fun capital(p: String, c: String) = "La capital de $p es $c."
        fun enIngles(es: String, en: String) = es.replaceFirstChar { it.uppercase() } + " se dice" + (if (en.isEmpty()) "" else " $en") + "."

        fun numero(v: Double): String {
            val r = if (abs(v) >= 100) v.roundToInt().toString() else java.math.BigDecimal(v).setScale(if (abs(v) >= 10) 1 else 2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            return r
        }

        private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
        private fun proxima(hoy: LocalDate, f: (Int) -> LocalDate) = f(hoy.year).let { if (it.isBefore(hoy)) f(hoy.year + 1) else it }
        private fun fija(m: Int, d: Int): (Int) -> LocalDate = { LocalDate.of(it, m, d) }
        private fun lunes(m: Int, n: Int): (Int) -> LocalDate = { LocalDate.of(it, m, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, DayOfWeek.MONDAY)) }
        private fun pascua(a: Int): LocalDate { val g = a % 19; val c = a / 100; val h = (c - c / 4 - (8 * c + 13) / 25 + 19 * g + 15) % 30; val i = h - h / 28 * (1 - 29 / (h + 1) * ((21 - g) / 11)); val j = (a + a / 4 + i + 2 - c + c / 4) % 7; val l = i - j; val m = 3 + (l + 40) / 44; return LocalDate.of(a, m, l + 28 - 31 * (m / 4)) }
        private val FIESTAS: Map<String, Pair<String, (Int) -> LocalDate>> = linkedMapOf(
            "nochebuena" to ("Nochebuena" to fija(12, 24)), "navidad" to ("Navidad" to fija(12, 25)), "año nuevo|fin de año" to ("Año Nuevo" to fija(1, 1)), "(?:dia de )?reyes" to ("Día de Reyes" to fija(1, 6)),
            "san valentin|dia del amor|14 de febrero" to ("San Valentín" to fija(2, 14)), "(?:dia de las )?madres|dia de la madre" to ("el Día de las Madres" to fija(5, 10)),
            "(?:dia del )?padre" to ("el Día del Padre" to { a: Int -> LocalDate.of(a, 6, 1).with(TemporalAdjusters.dayOfWeekInMonth(3, DayOfWeek.SUNDAY)) }), "dia del niño" to ("el Día del Niño" to fija(4, 30)),
            "independencia|grito" to ("la Independencia" to fija(9, 16)), "dia de muertos|muertos" to ("el Día de Muertos" to fija(11, 2)), "halloween" to ("Halloween" to fija(10, 31)),
            "revolucion" to ("el puente de la Revolución" to lunes(11, 3)), "constitucion" to ("el puente de la Constitución" to lunes(2, 1)), "natalicio|juarez" to ("el puente de Juárez" to lunes(3, 3)),
            "semana santa" to ("Semana Santa" to { a: Int -> pascua(a).minusDays(7) }), "pascua" to ("Pascua" to { a: Int -> pascua(a) }), "virgen|guadalupe" to ("el Día de la Virgen" to fija(12, 12)), "dia del trabajo" to ("el Día del Trabajo" to fija(5, 1)),
        )
        val NOMBRES_FIESTAS get() = FIESTAS.values.map { it.first }
        private val ZONAS = mapOf(
            "mexico|ciudad de mexico|cdmx|monterrey|guadalajara" to "America/Mexico_City", "tijuana" to "America/Tijuana", "cancun" to "America/Cancun", "hermosillo|sonora" to "America/Hermosillo",
            "nueva york|new york|miami|washington" to "America/New_York", "los angeles|california|san francisco|las vegas" to "America/Los_Angeles", "chicago|houston|dallas|texas" to "America/Chicago", "denver" to "America/Denver",
            "canada|toronto" to "America/Toronto", "colombia|bogota" to "America/Bogota", "peru|lima" to "America/Lima", "ecuador|quito" to "America/Guayaquil", "venezuela|caracas" to "America/Caracas", "chile|santiago" to "America/Santiago",
            "argentina|buenos aires" to "America/Argentina/Buenos_Aires", "uruguay|montevideo" to "America/Montevideo", "brasil|sao paulo|rio de janeiro|brasilia" to "America/Sao_Paulo", "bolivia" to "America/La_Paz", "paraguay" to "America/Asuncion",
            "cuba|la habana|habana" to "America/Havana", "guatemala" to "America/Guatemala", "costa rica" to "America/Costa_Rica", "panama" to "America/Panama", "el salvador|salvador" to "America/El_Salvador", "honduras" to "America/Tegucigalpa",
            "españa|madrid|barcelona" to "Europe/Madrid", "francia|paris" to "Europe/Paris", "alemania|berlin" to "Europe/Berlin", "italia|roma" to "Europe/Rome", "inglaterra|londres|reino unido" to "Europe/London", "portugal|lisboa" to "Europe/Lisbon",
            "rusia|moscu" to "Europe/Moscow", "ucrania|kiev" to "Europe/Kyiv", "turquia|estambul" to "Europe/Istanbul", "grecia|atenas" to "Europe/Athens", "egipto|el cairo|cairo" to "Africa/Cairo", "israel|jerusalen" to "Asia/Jerusalem",
            "dubai|emiratos" to "Asia/Dubai", "india|nueva delhi" to "Asia/Kolkata", "china|pekin|shanghai|hong kong" to "Asia/Shanghai", "japon|tokio" to "Asia/Tokyo", "corea|corea del sur|seul" to "Asia/Seoul", "australia|sidney|sydney" to "Australia/Sydney", "nueva zelanda" to "Pacific/Auckland", "hawai" to "Pacific/Honolulu",
        )
        private val UNIDADES = listOf(
            Unidad('L', 1.0, "metros", "metro", "metros", "m"), Unidad('L', 1000.0, "kilómetros", "kilometro", "kilometros", "km"), Unidad('L', 0.01, "centímetros", "centimetro", "centimetros", "cm"), Unidad('L', 0.001, "milímetros", "milimetro", "milimetros"),
            Unidad('L', 1609.344, "millas", "milla", "millas"), Unidad('L', 0.3048, "pies", "pie", "pies"), Unidad('L', 0.0254, "pulgadas", "pulgada", "pulgadas"), Unidad('L', 0.9144, "yardas", "yarda", "yardas"),
            Unidad('M', 1.0, "kilos", "kilo", "kilos", "kilogramo", "kilogramos", "kg"), Unidad('M', 0.001, "gramos", "gramo", "gramos", "g"), Unidad('M', 0.45359237, "libras", "libra", "libras"), Unidad('M', 0.028349523, "onzas", "onza", "onzas"), Unidad('M', 1000.0, "toneladas", "tonelada", "toneladas"),
            Unidad('V', 1.0, "litros", "litro", "litros", "l"), Unidad('V', 0.001, "mililitros", "mililitro", "mililitros", "ml"), Unidad('V', 3.785411784, "galones", "galon", "galones"), Unidad('V', 0.24, "tazas", "taza", "tazas"), Unidad('V', 0.015, "cucharadas", "cucharada", "cucharadas"), Unidad('V', 0.005, "cucharaditas", "cucharadita", "cucharaditas"),
            Unidad('H', 1.0, "segundos", "segundo", "segundos"), Unidad('H', 60.0, "minutos", "minuto", "minutos"), Unidad('H', 3600.0, "horas", "hora", "horas"), Unidad('H', 86400.0, "días", "dia", "dias"), Unidad('H', 604800.0, "semanas", "semana", "semanas"), Unidad('H', 31557600.0, "años", "año", "años"),
            Unidad('D', 1.0, "megas", "mega", "megas", "megabytes", "mb"), Unidad('D', 1024.0, "gigas", "giga", "gigas", "gigabytes", "gb"), Unidad('D', 1048576.0, "teras", "tera", "teras", "terabytes"),
            Unidad('T', 1.0, "grados centígrados", "grados", "grados centigrados", "grados celsius", "centigrados", "celsius"), Unidad('T', 1.0, "grados Fahrenheit", "fahrenheit", "grados fahrenheit", "farenheit", "grados farenheit"),
        )
    }
}
