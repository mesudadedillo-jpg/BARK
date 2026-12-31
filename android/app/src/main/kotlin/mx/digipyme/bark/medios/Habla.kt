package mx.digipyme.bark.medios

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Una palabra y cuándo se dijo, en milisegundos desde el principio. */
data class Palabra(val texto: String, val desde: Long, val hasta: Long)

/** De un audio de cualquier largo a palabras con su tiempo. Sin Android, para poder probarlo. */
object Habla {
    const val HZ = 16000

    /** Baja (o sube) la frecuencia conforme llega el audio, con un filtro para que los agudos no ensucien. */
    class Remuestreo(private val de: Int, private val a: Int = HZ) {
        private val corte = min(1.0, a.toDouble() / de) * 0.94
        private val medio = (12 / corte).toInt()
        private var guardado = FloatArray(medio); private var base = -medio.toLong(); private var pos = 0.0
        // El filtro se tabula: calcular senos por cada muestra sería lento en una clase de una hora.
        private val tabla = FloatArray((medio + 1) * FINO + 1) { i -> val x = i.toDouble() / FINO; val v = x / (medio + 1)
            ((if (x == 0.0) corte else sin(PI * x * corte) / (PI * x)) * (0.5 + 0.5 * kotlin.math.cos(PI * v))).toFloat() }

        fun pasar(x: FloatArray, n: Int = x.size): FloatArray {
            if (de == a) return x.copyOf(n)
            val b = guardado.copyOf(guardado.size + n); System.arraycopy(x, 0, b, guardado.size, n)
            val fin = base + b.size - medio - 1; val paso = de.toDouble() / a; val r = FloatArray(max(0, ((fin - pos) / paso).toInt() + 1)); var k = 0
            while (pos < fin && k < r.size) {
                val c = pos.toLong(); var s = 0f
                for (j in max(base, c - medio + 1)..c + medio) s += b[(j - base).toInt()] * tabla[(abs(j - pos) * FINO).toInt()]
                r[k++] = s; pos += paso
            }
            val tirar = (pos.toLong() - medio - base).coerceIn(0, b.size.toLong()).toInt(); base += tirar; guardado = b.copyOfRange(tirar, b.size)
            return if (k == r.size) r else r.copyOf(k)
        }
        fun fin() = pasar(FloatArray(medio + 2))
        private companion object { const val FINO = 64 }
    }

    /**
     * Junta el audio y lo parte en pedazos de unos diez segundos, siempre en lo más callado, para no cortar palabras.
     * Pedazos cortos: usan poca memoria, dejan ver el avance y Bark puede atender una orden entre uno y otro.
     */
    class Cortador(private var desde: Long = 0, private val listo: (inicioMs: Long, audio: FloatArray) -> Unit) {
        private var b = FloatArray(HZ * 24); private var n = 0
        fun agregar(x: FloatArray) {
            var i = 0
            while (i < x.size) { val k = min(x.size - i, b.size - n); System.arraycopy(x, i, b, n, k); n += k; i += k; while (n >= MAXIMO) cortar() }
        }
        fun fin() { while (n >= MAXIMO) cortar(); if (n > HZ / 10) soltar(n); n = 0 }

        private fun cortar() {
            val v = HZ / 5; var mejor = MAXIMO; var menos = Float.MAX_VALUE; var i = MINIMO
            while (i + v <= MAXIMO) { var e = 0f; for (j in i until i + v step 4) e += b[j] * b[j]
                e *= 1.15f - 0.15f * (i - MINIMO) / (MAXIMO - MINIMO) // entre dos silencios parecidos, el de más adelante
                if (e < menos) { menos = e; mejor = i + v / 2 }; i += v / 4 }
            soltar(mejor)
        }
        private fun soltar(k: Int) { listo(desde * 1000 / HZ, b.copyOf(k)); System.arraycopy(b, k, b, 0, n - k); n -= k; desde += k }
        private companion object { const val MINIMO = HZ * 5; const val MAXIMO = HZ * 11 }
    }

    /** Deja el volumen parejo y agrega un ruido mínimo: con silencio perfecto el dictado inventa palabras. null = no hay nada que oír. */
    fun preparar(audio: FloatArray): FloatArray? {
        var pico = 0f; for (v in audio) if (abs(v) > pico) pico = abs(v)
        if (pico < 0.003f) return null
        val g = min(0.5f / pico, 12f); val azar = java.util.Random(7)
        return FloatArray(audio.size + ANTES + DESPUES) { i -> (if (i in ANTES until ANTES + audio.size) audio[i - ANTES] * g else 0f) + azar.nextGaussian().toFloat() * 0.002f }
    }
    private const val ANTES = HZ * 4 / 10; private const val DESPUES = HZ * 4 / 10
    private const val ANTES_MS = 400L

    /** Une los pedacitos que entrega el dictado en palabras, y quita las que «oyó» donde no había voz. */
    fun palabras(pedazos: Array<String>, tiempos: FloatArray, inicioMs: Long, audio: FloatArray): List<Palabra> {
        class P(val t: StringBuilder, val ini: Long, var segundo: Long, var fin: Long)
        val l = ArrayList<P>()
        for ((i, z) in pedazos.withIndex()) {
            val ms = ((tiempos.getOrElse(i) { 0f }) * 1000).toLong() - ANTES_MS
            val nueva = z.startsWith("▁") || z.startsWith(" "); val x = z.trimStart('▁', ' ')
            if (x.isEmpty()) { if (nueva) l += P(StringBuilder(), ms, -1, ms); continue }
            val signo = x.none { it.isLetterOrDigit() } && x[0] !in "¿¡"
            if (signo && l.isNotEmpty()) { if ((l.last().t.lastOrNull() ?: ' ') !in SIGNOS) l.last().t.append(x); continue } // el punto llega tarde: no alarga la palabra
            if (nueva || l.isEmpty()) l += P(StringBuilder(x), ms, -1, ms + 80)
            else l.last().let { p -> if (p.t.isEmpty()) { l[l.size - 1] = P(StringBuilder(x), ms, -1, ms + 80) } else { p.t.append(x); if (p.segundo < 0) p.segundo = ms; p.fin = ms + 80 } }
        }
        val largo = audio.size * 1000L / HZ
        // Volumen por cada 20 ms y qué tan fuerte es la voz en este pedazo.
        val paso = HZ / 50; val e = FloatArray(audio.size / paso) { k -> var s = 0f; for (j in k * paso until (k + 1) * paso) s += audio[j] * audio[j]; sqrt(s / paso) }
        val fuerte = if (e.isEmpty()) 0f else e.sortedArray()[e.size * 95 / 100]
        var previo = -80L
        return l.mapIndexedNotNull { i, p ->
            val t = limpia(p.t.toString()); if (t.none { it.isLetterOrDigit() }) return@mapIndexedNotNull null
            // El dictado adelanta hasta un segundo la primera palabra después de una pausa: cuenta si se oye voz antes de la siguiente.
            val sigue = l.getOrNull(i + 1)?.ini ?: Long.MAX_VALUE; val tope = max(p.fin + 160, if (sigue - p.ini < 2500) sigue + 400 else 0)
            fun suena(k: Int) = k in e.indices && e[k] >= max(0.0015f, fuerte * 0.09f)
            val desde = ((p.ini - 120) / 20).toInt().coerceAtLeast(0); val voz = (desde..(tope / 20).toInt()).firstOrNull(::suena) ?: return@mapIndexedNotNull null
            val a = max(max(if (p.segundo - p.ini > 280) p.segundo - 160 else p.ini, voz * 20L), previo + 80).coerceIn(0, max(0, largo - 40)); previo = a; val z = max(a + 60, p.fin).coerceAtMost(largo)
            Palabra(t, inicioMs + a, inicioMs + z)
        }
    }

    private const val SIGNOS = ".,;:?!…"

    /** «JjóvenE» → «Jóvene», «DIíaS» → «Días»: letras repetidas y mayúsculas sueltas que deja el dictado. */
    fun limpia(w: String): String {
        val b = StringBuilder()
        for (c in w) { val u = b.lastOrNull(); if (u != null && u != c && u.isLetter() && c.isLetter() && u.isUpperCase() != c.isUpperCase() && base(u) == base(c)) { if (c.isLowerCase() && c != base(c) && b.length > 1) b[b.length - 1] = c } else b.append(c) }
        val x = b.toString(); val letras = x.filter { it.isLetter() }
        if (letras.length < 2 || letras.all { it.isUpperCase() } || letras.drop(1).none { it.isUpperCase() } || x.matches(MARCA)) return x
        val i = x.indexOfFirst { it.isLetter() }; return x.substring(0, i + 1) + x.substring(i + 1).lowercase()
    }
    private val MARCA = Regex("\\p{Lu}\\p{Ll}{2,}\\p{Lu}\\p{Ll}{2,}\\P{L}*") // «YouTube», «TikTok»
    private fun base(c: Char) = when (c.lowercaseChar()) { 'á' -> 'a'; 'é' -> 'e'; 'í' -> 'i'; 'ó' -> 'o'; 'ú', 'ü' -> 'u'; else -> c.lowercaseChar() }

    /** El dictado empieza cada pedazo con mayúscula y a veces sin punto antes: aquí se arregla la costura. */
    fun coser(antes: List<Palabra>, nuevas: List<Palabra>): List<Palabra> {
        val u = antes.lastOrNull() ?: return nuevas; val p = nuevas.firstOrNull() ?: return antes
        if (u.texto.last() in ".?!…") return antes + nuevas
        val pausa = p.desde - u.hasta
        return if (pausa >= 700 && p.texto.first { it.isLetterOrDigit() }.isUpperCase()) antes.dropLast(1) + u.copy(texto = u.texto.trimEnd(',', ';', ':') + ".") + nuevas
        else antes + (if (p.texto.lowercase().trimEnd(',', '.') in COMUNES) listOf(p.copy(texto = p.texto.lowercase())) else listOf(p)) + nuevas.drop(1)
    }
    private val COMUNES = ("el la los las lo un una unos unas y e o u pero que porque de del a al en con por para sin sobre entre como cuando donde si no se me te le les nos mi tu su mis tus sus es son era está están fue hay ha han he " +
        "muy más ya también entonces aunque todo toda todos todas este esta esto ese esa eso cada hasta desde ni yo tú él ella ellos usted ustedes qué quién cómo cuál").split(' ').toSet()

    /** Párrafos para leer: cambia de párrafo en una pausa larga después de un punto, o cuando ya va largo. */
    fun parrafos(p: List<Palabra>): List<Bloque> {
        val r = ArrayList<Bloque>(); var i = 0; var letras = 0
        for (k in p.indices) {
            letras += p[k].texto.length + 1
            val pausa = if (k + 1 < p.size) p[k + 1].desde - p[k].hasta else Long.MAX_VALUE; val punto = p[k].texto.last() in ".?!…"
            if (pausa == Long.MAX_VALUE || pausa > 2500 || punto && (pausa > 1200 && letras > 60 || letras > 420) || letras > 900) { r += Bloque.de(p.subList(i, k + 1)); i = k + 1; letras = 0 }
        }
        return r
    }
}

/** Un trozo de texto con su tiempo: un párrafo de la transcripción o un subtítulo. [inicios] es cuándo empieza cada palabra. */
data class Bloque(val desde: Long, val hasta: Long, val texto: String, val inicios: LongArray = LongArray(0)) {
    /** Si se corrigió el texto y ya no cuadran las palabras, el tiempo se reparte según lo largo de cada una. */
    fun palabras(): List<Palabra> {
        val w = texto.split(Regex("\\s+")).filter { it.isNotEmpty() }; if (w.isEmpty()) return emptyList()
        val ini = if (inicios.size == w.size) inicios else { val total = w.sumOf { it.length + 2 }; var a = 0; LongArray(w.size) { k -> (desde + (hasta - desde) * a / total).also { a += w[k].length + 2 } } }
        return w.mapIndexed { k, t -> Palabra(t, ini[k], if (k + 1 < w.size) max(ini[k], ini[k + 1]) else max(ini[k], hasta)) }
    }
    fun mover(ms: Long) = Bloque(max(0, desde + ms), max(1, hasta + ms), texto, LongArray(inicios.size) { max(0, inicios[it] + ms) })
    override fun equals(other: Any?) = other is Bloque && desde == other.desde && hasta == other.hasta && texto == other.texto && inicios.contentEquals(other.inicios)
    override fun hashCode() = texto.hashCode() * 31 + desde.hashCode()

    companion object { fun de(p: List<Palabra>) = Bloque(p.first().desde, p.last().hasta, p.joinToString(" ") { it.texto }, LongArray(p.size) { p[it].desde }) }
}

/** Subtítulos: partir lo dicho en letreros que dé tiempo de leer, y guardarlos en un archivo. */
object Subtitulos {
    /** [letras] por renglón y [renglones] por letrero. */
    data class Medida(val letras: Int, val renglones: Int, val maximoMs: Long)
    val NORMAL = Medida(34, 2, 5500); val ANGOSTOS = Medida(24, 2, 4000); val CORTOS = Medida(20, 1, 2200)

    fun partir(p: List<Palabra>, m: Medida): List<Bloque> {
        val r = ArrayList<List<Palabra>>(); var a = ArrayList<Palabra>()
        for ((i, x) in p.withIndex()) {
            if (a.isNotEmpty()) {
                val u = a.last(); val largo = a.sumOf { it.texto.length + 1 } + x.texto.length
                val lleno = largo > m.letras * m.renglones || x.hasta - a.first().desde > m.maximoMs
                val corta = lleno || x.desde - u.hasta > 700 || x.desde - u.hasta > 330 && m.renglones > 1 && a.size > 2 || u.texto.last() in ".?!…" && (m.renglones == 1 || largo > m.letras / 2 || r.lastOrNull()?.last()?.texto?.last().let { it != null && it !in ".?!…" }) ||
                    u.texto.last() in ",;:" && largo > m.letras * m.renglones * 0.62
                if (corta) { val b = ArrayList<Palabra>()
                    // Si se llenó, que no termine en «de», «el» o «que»: esas van con lo que sigue.
                    if (lleno && m.renglones > 1) while (a.size > 3 && b.size < 2 && a.last().texto.lowercase() in SUELTAS) b.add(0, a.removeAt(a.size - 1))
                    r += a; a = b }
            }
            a.add(x); if (i == p.size - 1) r += a
        }
        // Una palabra que quedó sola se va con el letrero de antes; si ya no cabe, ese le pasa unas cuantas.
        var i = 1; while (m.renglones > 1 && i < r.size) { val y = r[i]; val z = r[i - 1]
            if (y.size == 1 && y[0].desde - z.last().hasta < 500 && z.last().texto.last() !in ".?!…") {
                if (z.sumOf { it.texto.length + 1 } + y[0].texto.length <= m.letras * m.renglones + 6) { r[i - 1] = z + y; r.removeAt(i); continue }
                if (z.size > 4) { val k = z.size - z.size / 3; r[i - 1] = z.take(k); r[i] = z.drop(k) + y }
            }; i++ }
        return acomodar(r.map { Bloque.de(it) })
    }

    private val SUELTAS = "el la los las lo un una unos unas y e o u que de del a al en con por para sin su sus mi mis tu tus se me te nos le les no es muy más como si pero ni".split(' ').toSet()

    /** Que ninguno parpadee ni se encime con el siguiente. */
    fun acomodar(l: List<Bloque>): List<Bloque> = l.mapIndexed { i, b ->
        val sig = l.getOrNull(i + 1)?.desde ?: Long.MAX_VALUE
        val quiere = max(b.hasta + 250, b.desde + min(900L + b.texto.length * 25L, 3500))
        b.copy(hasta = max(b.desde + 100, min(quiere, if (sig == Long.MAX_VALUE) quiere else if (sig - quiere < 300) sig else quiere)))
    }

    /** Parte en dos renglones parejos. */
    fun renglones(t: String, letras: Int): String {
        if (t.length <= letras || '\n' in t) return t
        val c = t.indices.filter { t[it] == ' ' }.minByOrNull { abs(it - t.length / 2) + if (it > 0 && t[it - 1] in ",;.") -4 else 0 } ?: return t
        return t.substring(0, c) + "\n" + t.substring(c + 1)
    }

    private fun reloj(ms: Long, coma: Char) = "%02d:%02d:%02d%c%03d".format(java.util.Locale.ROOT, ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, coma, ms % 1000)
    fun srt(l: List<Bloque>) = l.withIndex().joinToString("\n") { (i, b) -> "${i + 1}\n${reloj(b.desde, ',')} --> ${reloj(b.hasta, ',')}\n${renglones(b.texto, 42)}\n" }
    fun vtt(l: List<Bloque>) = "WEBVTT\n\n" + l.joinToString("\n") { b -> "${reloj(b.desde, '.')} --> ${reloj(b.hasta, '.')}\n${renglones(b.texto, 42)}\n" }
    /** 1:02:03 o 2:03, para la pantalla. */
    fun minuto(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(java.util.Locale.ROOT, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(java.util.Locale.ROOT, s / 60, s % 60) }
}
