package mx.digipyme.bark.cerebro

import mx.digipyme.bark.texto.Texto

/** Saludos, plática corta, chistes y datos ya escritos: contestan sin modelo. Se editan en assets/respuestas.txt. */
class Respuestas(lineas: Sequence<String>) {
    class Tema(val nombre: String) { val dichos = ArrayList<String>(); val patrones = ArrayList<Regex>(); val textos = ArrayList<String>(); var especial = ""; internal var turno = -1 }

    private val temas = ArrayList<Tema>()
    private val exactos = HashMap<String, Tema>()

    init {
        for (cruda in lineas) {
            val l = cruda.trim()
            if (l.isEmpty() || l.startsWith("#")) continue
            when (l[0]) {
                '@' -> temas += Tema(l.substring(1))
                '?' -> l.substring(1).split('|').map { Texto.plano(it) }.filter { it.isNotEmpty() }.forEach { temas.last().dichos += it; exactos.putIfAbsent(it, temas.last()); exactos.putIfAbsent(sencillo(it), temas.last()) }
                '~' -> temas.last().patrones += Regex(l.substring(1).trim().let { Texto.sinAcentos(it) })
                '>' -> temas.last().textos += l.substring(1).trim()
                '=' -> temas.last().especial = l.substring(1).trim()
            }
        }
    }

    fun todas(): List<String> = temas.flatMap { it.textos }

    /** Temas serios (una crisis, una emergencia): van antes que cualquier otra cosa. */
    fun urgente(dicho: String): Tema? = Texto.plano(dicho).let { t -> temas.firstOrNull { x -> x.patrones.any { it.matches(t) } } }

    fun buscar(dicho: String): Tema? {
        val t = RELLENO_FIN.replace(RELLENO.replace(Texto.plano(dicho), ""), "").ifEmpty { Texto.plano(dicho) }
        exactos[Texto.plano(dicho)]?.let { return it }
        (exactos[t] ?: exactos[sencillo(t)])?.let { return it }
        urgente(dicho)?.let { return it }
        if (t.length < 5 || t.length > 70) return null
        // El dictado se equivoca en una letra o dos: «como esta», «cuentame un chite».
        var mejor: Tema? = null; var p = if (t.length < 9) 0.86 else 0.83
        for (x in temas) for (d in x.dichos) {
            if (kotlin.math.abs(d.length - t.length) > 4 || d.length < 5) continue
            val q = Texto.parecido(t, d); if (q > p) { p = q; mejor = x }
        }
        return mejor
    }

    /** Dicho tal cual: no hace falta esperar a ver si sigue hablando. */
    fun exacta(dicho: String): Tema? = Texto.plano(dicho).let { t -> exactos[t] ?: exactos[sencillo(t)] ?: exactos[RELLENO_FIN.replace(RELLENO.replace(t, ""), "")] }

    /** La siguiente respuesta del tema, sin repetir la anterior. */
    fun decir(t: Tema): String { t.turno = if (t.turno < 0) (Math.random() * t.textos.size).toInt() else (t.turno + 1) % t.textos.size; return t.textos[t.turno] }

    private companion object {
        /** «holaaa» → «hola»: sin letras repetidas. */
        fun sencillo(t: String) = Regex("([a-zñ])\\1+").replace(t, "$1")
        val RELLENO = Regex("^(?:(?:oye|bueno|pues|a ver|mira|ey|este|eh|por favor|porfa|y|ah|ay|quiero que me|quiero que|puedes|me puedes|podrias) )+")
        val RELLENO_FIN = Regex("(?: (?:bark|por favor|porfa|amigo|wey|guey|we|carnal|bro|pues|eh|si|hoy|ahora|ahorita|tu))+$")
    }
}
