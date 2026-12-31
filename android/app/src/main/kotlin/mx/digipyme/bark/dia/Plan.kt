package mx.digipyme.bark.dia

import mx.digipyme.bark.cerebro.Fechas
import mx.digipyme.bark.texto.Numeros
import mx.digipyme.bark.texto.Texto
import java.time.LocalDateTime

/** Una cosa del plan del día. [desde] en minutos desde la medianoche; -1 = sin hora. */
data class Paso(val id: Long, val texto: String, val dia: String, val desde: Int, val dura: Int, val hecho: Boolean) { val hasta get() = desde + dura }

/** Acomoda lo que hay que hacer en los huecos del día. Sin tocar el teléfono. */
object Plan {
    const val DURA = 45; private const val AIRE = 10; const val TEMPRANO = 8 * 60; const val TARDE = 21 * 60

    class Encargo(val texto: String, val dura: Int = DURA, /** A qué hora lo pediste, o -1. */ val desde: Int = -1)

    /** «Estudiar una hora, ir al súper a las 5 y lavar» → tres cosas, con lo que duran y su hora si la dijiste. */
    fun encargos(dicho: String, ahora: LocalDateTime = LocalDateTime.now()): List<Encargo> = dicho.replace(Regex("(?<=\\d)[.](?=\\d)"), ":").split(Regex("\\s*[,;\\n]\\s*(?:y |e )?|\\s+(?:y|e) (?:luego |despu[eé]s |tambi[eé]n )?(?!(?:media|cuarto|un cuarto|\\d+)\\b)|\\s+(?:luego|despu[eé]s) ")).map { it.trim().trimEnd('.') }.filter { it.length > 1 }.map { encargo(it, ahora) }

    fun encargo(t: String, ahora: LocalDateTime = LocalDateTime.now()): Encargo {
        var x = Numeros.aCifras(Texto.plano(t)).replace(Regex("(?<!\\d )\\bhora y (media|cuarto)\\b")) { if (it.groupValues[1] == "media") "1 hora y media" else "75 minutos" }; var dura = DURA; var desde = -1
        Regex("\\b(?:durante |por |de |unas? )?(?:\\d+|una?|medi[ao]) (?:horas?|minutos?|min)(?: y (?:media|\\d+ (?:minutos|min)))?\\b").find(x)?.takeIf { !x.substring(0, it.range.first).endsWith("en ") && !x.substring(0, it.range.first).endsWith("dentro de ") }?.let { m -> Fechas.duracion(m.value)?.let { (s, _) -> dura = (s / 60).toInt().coerceIn(5, 12 * 60); x = x.removeRange(m.range).replace(Regex("\\s+"), " ").trim() } }
        if (Regex("\\b(?:a|de|desde) las? \\d|\\bal? medio ?dia\\b|\\ba la una\\b").containsMatchIn(x)) Fechas.momento("hoy $x", ahora)?.let { desde = it.cuando.hour * 60 + it.cuando.minute; x = it.resto }
        x = x.replace(Regex("^(?:que |de |para |tengo que |quiero |necesito |hay que |hoy )+(?=\\S)| (?:de|por|a|en|hoy)$"), "")
        return Encargo(Texto.comoSeDijo(x, t).replaceFirstChar { it.uppercase() }, dura, desde)
    }

    /** Primero lo que ya tiene hora; lo demás, en orden, en el primer hueco donde quepa. Lo que no cupo sale con -1. */
    fun acomodar(l: List<Encargo>, ocupado: List<IntRange>, desde: Int, hasta: Int = TARDE): List<Encargo> {
        val lleno = (ocupado + l.filter { it.desde >= 0 }.map { it.desde until it.desde + it.dura }).toMutableList(); val r = ArrayList<Encargo>()
        for (e in l) {
            if (e.desde >= 0) { r += e; continue }
            var t = redondo(desde); var puse = -1
            while (t + e.dura <= hasta) { val choca = lleno.filter { t < it.last + 1 && t + e.dura > it.first }.maxByOrNull { it.last }; if (choca == null) { puse = t; break }; t = redondo(maxOf(t + 5, choca.last + 1 + AIRE)) }
            if (puse >= 0) lleno += puse until puse + e.dura + AIRE
            r += Encargo(e.texto, e.dura, puse)
        }
        return r.sortedBy { if (it.desde < 0) 9999 else it.desde }
    }
    /** A cuartos de hora: nadie planea algo a las 9 con 7. */
    fun redondo(m: Int) = (m + 14) / 15 * 15

    fun hora(m: Int): String = Numeros.hora(m / 60 % 24, m % 60)
    /** «A las cinco y media de la tarde, estudiar.» */
    fun decir(l: List<Encargo>): String = l.filter { it.desde >= 0 }.joinToString("; ") { "a ${hora(it.desde)}, ${it.texto.replaceFirstChar { c -> c.lowercase() }}" }
    fun parecido(l: List<Encargo>, que: String): Int { val q = Texto.plano(que).removePrefix("lo de ").removePrefix("el ").removePrefix("la "); return l.indices.map { it to parece(Texto.plano(l[it].texto), q) }.filter { it.second > 0.6 }.maxByOrNull { it.second }?.first ?: -1 }
    fun parece(t: String, q: String): Double = if (q.length > 2 && (" $t ").contains(" $q ")) 0.95 else maxOf(Texto.parecido(t, q), q.split(' ').filter { it.length > 3 }.let { p -> if (p.isEmpty()) 0.0 else p.count { w -> t.split(' ').any { Texto.parecido(it, w) > 0.8 } } * 0.9 / p.size })
}
