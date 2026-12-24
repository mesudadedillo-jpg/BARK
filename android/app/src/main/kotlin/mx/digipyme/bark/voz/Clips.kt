package mx.digipyme.bark.voz

import java.nio.ByteBuffer

/**
 * Frases y pedazos de frase ya grabados con la voz de Bark. Con ellos contesta al instante, sin cargar
 * ningún modelo: «Son las ocho» + «y cuarto» + «de la noche». El archivo lo hace herramientas/voces/grabar.py.
 */
class Clips(private val datos: ByteBuffer) {
    private class Clip(val desde: Int, val muestras: Int)
    private val indice = HashMap<String, Clip>()
    private var largoMaximo = 1

    init {
        require(datos.getInt(0) == MAGIA) { "clips.bin no es válido" }
        val n = datos.getInt(4); val inicio = datos.getInt(8); var p = 12
        val clave = ByteArray(4096)
        repeat(n) {
            val l = datos.getShort(p).toInt(); p += 2
            for (i in 0 until l) clave[i] = datos.get(p + i)
            p += l
            val k = String(clave, 0, l, Charsets.UTF_8)
            indice[k] = Clip(inicio + datos.getInt(p), datos.getInt(p + 4)); p += 8
            largoMaximo = maxOf(largoMaximo, k.count { it == ' ' } + 1)
        }
    }

    val cuantos get() = indice.size
    fun tiene(clave: String) = clave in indice

    sealed class Parte {
        class Grabada(val clave: String) : Parte()
        class Pausa(val ms: Int) : Parte()
        class Libre(val texto: String) : Parte()
    }

    fun sonido(clave: String): FloatArray = indice.getValue(clave).let { Adpcm.abrir(datos, it.desde, it.muestras) }

    /** Parte el texto en lo que ya está grabado y lo que hay que sintetizar (siempre lo último, para que lo grabado gane tiempo). */
    fun partir(texto: String): List<Parte> {
        val t = tokens(texto); val r = ArrayList<Parte>(); var i = 0
        while (i < t.size) {
            var j = minOf(t.size, i + largoMaximo); var hallada: String? = null
            while (j > i) { val k = (i until j).joinToString(" ") { t[it].texto }; if (k in indice) { hallada = k; break }; j-- }
            if (hallada != null) { r += Parte.Grabada(hallada); i = j; continue }
            when (t[i].texto) {
                "," -> { r += Parte.Pausa(140); i++ }
                ".", "?" -> { r += Parte.Pausa(260); i++ }
                else -> { // lo demás de la frase va completo a la síntesis, para que suene natural
                    // Una palabra suelta grabada antes de un hueco suena cortada: se la damos también a la síntesis, salvo que abra la frase.
                    var fin = i; while (fin < t.size && t[fin].texto !in setOf(".", "?")) fin++
                    r += Parte.Libre(texto.substring(t[i].desde, if (fin < t.size) t[fin].hasta else texto.length).trim()); i = fin + 1
                }
            }
        }
        return r
    }

    fun completa(texto: String) = partir(texto).none { it is Parte.Libre }

    class Token(val texto: String, val desde: Int, val hasta: Int)

    companion object {
        const val MAGIA = 0x42434C50 // «BCLP»
        const val HZ = 22050

        /** Palabras en minúsculas y signos aparte. Los acentos cuentan: «esta» y «está» no suenan igual. */
        fun tokens(t: String): List<Token> {
            val r = ArrayList<Token>(); var i = 0
            while (i < t.length) {
                val c = t[i]
                if (c.isLetterOrDigit()) {
                    var j = i; while (j < t.length && (t[j].isLetterOrDigit() || (t[j] == '\'' && j + 1 < t.length && t[j + 1].isLetter()))) j++
                    r += Token(t.substring(i, j).lowercase(), i, j); i = j; continue
                }
                val s = when (c) { '.', '!' -> "."; '?' -> "?"; ',', ';', ':', '…' -> ","; else -> null }
                // «…», «?!» y «..» cuentan como un solo signo.
                if (s != null && (r.isEmpty() || r.last().texto !in setOf(".", "?", ","))) r += Token(s, i, i + 1)
                i++
            }
            return r
        }
        fun clave(t: String) = tokens(t).joinToString(" ") { it.texto }
    }
}
