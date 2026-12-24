package mx.digipyme.bark.texto

import java.text.Normalizer

/** Limpieza de texto: lo que oye Bark (dictado) y lo que va a decir en voz alta. */
object Texto {
    private val ACENTOS = Regex("\\p{Mn}+")

    fun sinAcentos(t: String): String {
        // La eñe se conserva: «año» y «ano» no son lo mismo.
        val marcado = t.replace("ñ", "\u0001").replace("Ñ", "\u0002")
        return ACENTOS.replace(Normalizer.normalize(marcado, Normalizer.Form.NFD), "").replace("\u0001", "ñ").replace("\u0002", "Ñ")
    }

    /** Minúsculas, sin acentos ni signos y con espacios sencillos. */
    fun plano(t: String): String =
        sinAcentos(t.lowercase()).replace(Regex("[^a-z0-9ñ:.,%+*/()\\-]"), " ")
            .replace(Regex("(?<!\\d)[.,:]|[.,:](?!\\d)"), " ")
            .replace(Regex("\\s+"), " ").trim()

    /** Regresa acentos y mayúsculas a un pedazo de lo dicho: «mama» vuelve a ser «mamá» y «pepe», «Pepe». Lo que se guarda o se manda debe quedar como lo dijiste. */
    fun comoSeDijo(pedazo: String, dicho: String): String {
        if (pedazo.isBlank()) return pedazo
        val como = HashMap<String, String?>()
        for ((i, w) in dicho.trim().split(Regex("\\s+")).withIndex()) { val x = w.trim { !it.isLetterOrDigit() }; if (x.isEmpty()) continue
            val o = if (i == 0 || x.length > 1 && x.all { it.isUpperCase() }) x.lowercase() else x; val k = plano(o); if (k !in como) como[k] = o else if (como[k] != o) como[k] = null }
        return pedazo.split(' ').joinToString(" ") { p -> val k = plano(p); if (k.isEmpty()) p else como[k]?.let { o -> if (p.first().isUpperCase()) o.replaceFirstChar { it.uppercase() } else o } ?: p }
    }

    // El dictado escribe «Bark» de muchas formas: bark, barc, bart, park, barque, back, mark…
    private const val NOMBRE = "(?:[bvpmw]+a+r*(?:c|k|ck|ks|que|qu|q|g|t|th|rk|x|ch)s?|bar|barr|[bv]ar{1,4}|par|ba)"
    private val LLAMADO = Regex("^(?:(?:oye|oie|ey|hey|hola|ok|okey|a ver)\\s+)?$NOMBRE\\b[\\s,.:]*", RegexOption.IGNORE_CASE)
    private val LLAMADO_CLARO = Regex("^(?:(?:oye|oie|ey|hey|hola|ok|okey|a ver)\\s+)?(?:[bvpm]a+r+(?:c|k|ck|ks|que|q|g|t|th|x)|back|bak|bac)\\b", RegexOption.IGNORE_CASE)
    private val PEGADO = Regex("^(?:oye|hola)?[bvp]ar[ck]+(?=(?:abre|pon|prende|apaga|sube|baja|que|cuant|anota|recuerd|llama|busca|manda|lee|dime|cuent)[a-z ]*)", RegexOption.IGNORE_CASE)
    private val OYE_MAL = Regex("^(?:o|ohy|oh|voy|oya)\\s+(?:lle)?[bv]ar?[ck]?\\b\\s*", RegexOption.IGNORE_CASE)

    /** Quita «Bark» (o como lo haya escrito el dictado) del principio de la frase. */
    fun quitarLlamado(t: String): String {
        val base = sinAcentos(t.trim().trimStart('¿', '¡', ' '))
        for (r in listOf(LLAMADO, OYE_MAL, PEGADO)) {
            val m = r.find(base) ?: continue
            return t.trim().trimStart('¿', '¡', ' ').drop(m.value.length).trimStart(' ', ',', '.', ':', ';')
        }
        return t.trim()
    }

    fun empiezaConLlamado(t: String): Boolean {
        val base = sinAcentos(t.trim().trimStart('¿', '¡', ' '))
        return LLAMADO_CLARO.containsMatchIn(base) || PEGADO.containsMatchIn(base)
    }

    /** Empieza con algo parecido a «Bark» («Var, ¿cuánta…»): no es claro, pero apoya lo que oyó el detector. */
    fun quizaLlamado(t: String): Boolean {
        val base = sinAcentos(t.trim().trimStart('¿', '¡', ' '))
        return LLAMADO.containsMatchIn(base) || OYE_MAL.containsMatchIn(base)
    }

    private val EN_MEDIO = Regex("\\b(?:bark|barc|barck|barque|bart|barg|bak|back|park|mark)\\b[\\s,.:]*", RegexOption.IGNORE_CASE)

    /** Lo que se dijo después de «Bark», aunque antes haya quedado grabada otra plática. null = no se oyó «Bark». */
    fun despuesDelLlamado(t: String): String? {
        if (empiezaConLlamado(t)) return quitarLlamado(t)
        val m = EN_MEDIO.findAll(sinAcentos(t)).lastOrNull() ?: return null
        return t.substring(m.range.last + 1).trim()
    }

    private val EMOJIS = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{FE0F}\\x{200D}]")
    private val UNIDADES = listOf(
        "\\bGB\\b" to " gigas", "\\bMB\\b" to " megas", "\\bKB\\b" to " kilobytes", "\\bkm/h\\b" to " kilómetros por hora",
        "\\bkm\\b" to " kilómetros", "\\bkg\\b" to " kilos", "\\bcm\\b" to " centímetros", "°C" to " grados", "°" to " grados",
        "%" to " por ciento", "&" to " y ", "→|->|=>" to " a ", "\\bvs\\.?\\b" to " contra ",
    ).map { Regex(it.first) to it.second }

    /** Convierte una respuesta en algo cómodo de escuchar: sin markdown, emojis ni enlaces, y con cifras en palabras. */
    fun paraVoz(texto: String, maximo: Int = 700): String {
        var t = texto.replace(Regex("(?s)```.*?```"), " Te dejé el código en pantalla. ")
        val lineas = t.lines().filter { it.isNotBlank() }
        val puntos = lineas.count { Regex("^\\s*(?:[-*•]|\\d+[.)])\\s+").containsMatchIn(it) }
        if (puntos >= 7) t = lineas.first() + ". Te dejé la lista en pantalla."
        t = t.replace(Regex("https?://\\S+|www\\.\\S+"), " el enlace ")
        t = t.replace(Regex("(?m)^\\s*(?:[-*•]|\\d+[.)])\\s+"), "")
        t = t.replace(Regex("[*_`#>|~]+"), " ")
        t = EMOJIS.replace(t, "")
        for ((r, por) in UNIDADES) t = r.replace(t, por)
        t = Numeros.enPalabras(t)
        t = t.replace(Regex("\\s*\\n+\\s*"), ". ")
        t = t.replace(Regex("([.!?…:;,])\\s*\\.(?=\\s|$)"), "$1")
        t = t.replace(Regex("\\s+"), " ").replace(Regex("\\s+([.,;:!?])"), "$1").trim()
        if (t.length > maximo) {
            val corte = maxOf(t.lastIndexOf(". ", maximo), t.lastIndexOf("? ", maximo), t.lastIndexOf("! ", maximo))
            t = (if (corte > 60) t.substring(0, corte + 1) else t.substring(0, maximo).substringBeforeLast(' ')) + " El resto está en pantalla."
        }
        return t
    }

    /** Frases de tamaño cómodo, para empezar a hablar mientras se prepara lo demás. */
    fun frases(texto: String, maximo: Int = 180): List<String> {
        val salida = mutableListOf<String>()
        for (cruda in texto.split(Regex("(?<=[.!?…;:])\\s+"))) {
            var f = cruda.trim()
            while (f.length > maximo) {
                var corte = f.lastIndexOf(", ", maximo)
                if (corte < 40) corte = f.lastIndexOf(' ', maximo)
                if (corte <= 0) break
                salida += f.substring(0, corte + 1).trim(); f = f.substring(corte + 1).trim()
            }
            if (f.isNotEmpty()) salida += f
        }
        val unidas = mutableListOf<String>()
        for (f in salida) {
            if (unidas.isNotEmpty() && unidas.last().length < 18 && unidas.last().length + f.length < maximo) unidas[unidas.size - 1] = unidas.last() + " " + f
            else unidas += f
        }
        return unidas
    }

    /** Parecido entre dos nombres, de 0 a 1 (sirve para «spotifai», «wasap», «yutub»…). */
    fun parecido(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var previo = d[0]; d[0] = i
            for (j in 1..b.length) {
                val t = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, previo + if (a[i - 1] == b[j - 1]) 0 else 1)
                previo = t
            }
        }
        return 1.0 - d[b.length].toDouble() / maxOf(a.length, b.length)
    }
}
