package mx.digipyme.bark.musica

import mx.digipyme.bark.texto.Texto

/** Encuentra la canción más parecida por su nombre. El artista ayuda a escoger entre parecidas, pero manda el nombre. */
object Buscador {
    private val SOBRA = Regex("\\s*[\\[(](?:official|video|audio|lyrics?|letra|en vivo|live|hd|4k|remaster(?:ed|izado)?|visualizer|oficial|explicit|prod|ft|feat|con letra)[^\\])]*[\\])]", RegexOption.IGNORE_CASE)

    /** Muchos archivos traen «Artista - Título» en el nombre y ninguna etiqueta. */
    fun deArchivo(titulo: String, artista: String): Pair<String, String> {
        val t = titulo.replace('_', ' ').replace(SOBRA, "").replace(Regex("^\\d{1,3}[ .\\-]+(?=\\D)"), "").replace(Regex("\\s+"), " ").trim().ifEmpty { titulo }
        if (artista.isNotBlank()) return (if (t.startsWith("$artista - ", true)) t.drop(artista.length + 3).trim() else t) to artista
        val p = t.split(Regex(" [-–—] "), 2)
        return if (p.size == 2 && p.all { it.isNotBlank() }) p[1].trim() to p[0].trim() else t to ""
    }

    private fun llano(t: String) = Texto.plano(t.replace(SOBRA, "")).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ").trim()
    private fun sonido(t: String) = t.replace("h", "").replace('v', 'b').replace('z', 's').replace(Regex("c(?=[ei])"), "s").replace("qu", "k").replace('c', 'k').replace("ll", "y").replace(Regex("(.)\\1"), "$1")

    /** 0 a 1. Igual = 1; el dictado cambia letras y palabras, así que también cuenta parecerse o contenerlo. */
    fun parecido(buscado: String, real: String): Double {
        val b = llano(buscado); val r = llano(real); if (b.isEmpty() || r.isEmpty()) return 0.0
        if (b == r) return 1.0
        val letras = maxOf(Texto.parecido(b, r), Texto.parecido(sonido(b), sonido(r)) * 0.98)
        val pb = b.split(' ').filter { it.length > 1 || b.length < 4 }; val pr = r.split(' ')
        val juntas = if (pb.isEmpty()) 0.0 else pb.sumOf { x -> pr.maxOf { y -> Texto.parecido(sonido(x), sonido(y)).let { if (it < 0.7) 0.0 else it } } } / pb.size
        // «bikina» dentro de «la bikina»: cuenta mucho si casi no sobra nada, poco si el título es larguísimo.
        val dentro = juntas * (0.62 + 0.36 * minOf(1.0, b.length.toDouble() / r.length))
        return maxOf(letras, dentro).coerceAtMost(0.99)
    }

    class Hallazgo(val cancion: Cancion, val puntos: Double)

    /** La mejor, o null si ninguna se parece de verdad. */
    fun mejor(que: String, l: List<Cancion>): Hallazgo? = ordenar(que, l).firstOrNull()

    fun ordenar(que: String, l: List<Cancion>, minimo: Double = 0.68): List<Hallazgo> {
        // «la bikina de luis miguel»: puede ser «La bikina» con artista, o una canción que lleva «de» en el nombre. Se prueban todas.
        val cortes = Regex(" (?:que cantan?|(?:del?|por) (?:la |el )?(?:artista|cantante|grupo|banda)|del?|por|con) ").findAll(que).map { que.substring(0, it.range.first) to que.substring(it.range.last + 1) }.toList()
        return l.map { c ->
            val entero = parecido(que, c.titulo)
            val partido = cortes.maxOfOrNull { (t, a) -> val n = parecido(t, c.titulo); val q = parecido(a, c.artista); if (n < 0.6) 0.0 else if (c.artista.isBlank()) n * 0.86 else n * (0.72 + 0.28 * q) + (if (q > 0.8) 0.02 else 0.0) } ?: 0.0
            Hallazgo(c, maxOf(entero, partido))
        }.filter { it.puntos >= minimo }.sortedWith(compareByDescending<Hallazgo> { it.puntos }.thenBy { it.cancion.titulo.length })
    }

    /** Todo lo de un artista, si lo que pidió es un artista y no una canción. */
    fun deArtista(que: String, l: List<Cancion>): List<Cancion> = l.filter { it.artista.isNotBlank() }.groupBy { it.artista }.map { (a, x) -> parecido(que, a) to x }.filter { it.first >= 0.82 }.maxByOrNull { it.first }?.second.orEmpty()
}
