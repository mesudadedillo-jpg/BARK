package mx.digipyme.bark.texto

/** Números en español: de cifras a palabras (para hablar) y de palabras a cifras (para entender). */
object Numeros {
    private val BASICOS = listOf("cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve", "diez", "once",
        "doce", "trece", "catorce", "quince", "dieciséis", "diecisiete", "dieciocho", "diecinueve", "veinte", "veintiuno", "veintidós",
        "veintitrés", "veinticuatro", "veinticinco", "veintiséis", "veintisiete", "veintiocho", "veintinueve")
    private val DECENAS = listOf("", "", "veinte", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa")
    private val CENTENAS = listOf("", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos", "seiscientos", "setecientos",
        "ochocientos", "novecientos")

    fun palabra(n: Long): String = when {
        n < 0 -> "menos " + palabra(-n)
        n < 30 -> BASICOS[n.toInt()]
        n < 100 -> DECENAS[(n / 10).toInt()] + if (n % 10 != 0L) " y " + palabra(n % 10) else ""
        n == 100L -> "cien"
        n < 1000 -> CENTENAS[(n / 100).toInt()] + if (n % 100 != 0L) " " + palabra(n % 100) else ""
        n < 1_000_000 -> (if (n / 1000 == 1L) "mil" else apocope(palabra(n / 1000)) + " mil") + if (n % 1000 != 0L) " " + palabra(n % 1000) else ""
        n < 1_000_000_000_000 -> (if (n / 1_000_000 == 1L) "un millón" else apocope(palabra(n / 1_000_000)) + " millones") +
            if (n % 1_000_000 != 0L) " " + palabra(n % 1_000_000) else ""
        else -> n.toString()
    }

    /** «veintiuno mil» → «veintiún mil». */
    private fun apocope(t: String) = when {
        t.endsWith("veintiuno") -> t.dropLast(3) + "ún"
        t.endsWith("uno") -> t.dropLast(1)
        else -> t
    }

    fun hora(h: Int, m: Int, periodo: Boolean = true): String {
        val doce = if (h % 12 == 0) 12 else h % 12
        val articulo = if (doce == 1) "la una" else "las " + palabra(doce.toLong())
        val minutos = when (m) { 0 -> ""; 15 -> " y cuarto"; 30 -> " y media"; else -> " y " + apocopeMinuto(m) }
        val parte = when { !periodo -> ""; h < 5 -> " de la madrugada"; h < 12 -> " de la mañana"; h < 19 -> " de la tarde"; else -> " de la noche" }
        return articulo + minutos + parte
    }

    private fun apocopeMinuto(m: Int) = palabra(m.toLong())

    private val HORA = Regex("\\b(?:(las?)\\s+)?([01]?\\d|2[0-3]):([0-5]\\d)(?:\\s*(a\\.?\\s?m\\.?|p\\.?\\s?m\\.?|AM|PM))?(?![\\d:])", RegexOption.IGNORE_CASE)
    private val PESOS = Regex("\\$\\s?(\\d[\\d,]*)(?:\\.(\\d{2}))?")
    private val CIFRA = Regex("(?<![\\w.])(-?)(\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.(\\d+))?(?![\\w])")

    fun enPalabras(texto: String): String {
        var t = HORA.replace(texto) { m ->
            var h = m.groupValues[2].toInt(); val min = m.groupValues[3].toInt()
            val sufijo = m.groupValues[4].lowercase().filter { it.isLetter() }
            if (sufijo == "pm" && h < 12) h += 12
            if (sufijo == "am" && h == 12) h = 0
            hora(h, min, sufijo.isNotEmpty() || h >= 13)
        }
        t = PESOS.replace(t) { m ->
            val n = m.groupValues[1].replace(",", "").toLongOrNull() ?: return@replace m.value
            val c = m.groupValues[2].toIntOrNull() ?: 0
            apocope(palabra(n)) + (if (n == 1L) " peso" else " pesos") + if (c > 0) " con " + palabra(c.toLong()) + " centavos" else ""
        }
        return CIFRA.replace(t) { m ->
            val entero = m.groupValues[2].replace(",", "")
            val decimales = m.groupValues[3]
            // Teléfonos y códigos largos: de dos en dos, como se dictan.
            val dicho = if (entero.length >= 10 || (entero.length > 1 && entero.startsWith("0"))) entero.chunked(2).joinToString(" ") { p ->
                if (p.length == 2 && p[0] == '0') "cero " + palabra(p.substring(1).toLong()) else palabra(p.toLong()) }
            else palabra(entero.toLongOrNull() ?: return@replace m.value)
            (if (m.groupValues[1] == "-") "menos " else "") + dicho + if (decimales.isEmpty()) "" else " punto " +
                if (decimales.length <= 2 && !decimales.startsWith("0")) palabra(decimales.toLong()) else decimales.map { palabra(it.digitToInt().toLong()) }.joinToString(" ")
        }
    }

    // ---------------------------------------------------------------- palabras → cifras

    private val VALOR: Map<String, Long> = buildMap {
        BASICOS.forEachIndexed { i, p -> put(Texto.sinAcentos(p), i.toLong()) }
        DECENAS.forEachIndexed { i, p -> if (p.isNotEmpty()) put(p, i * 10L) }
        CENTENAS.forEachIndexed { i, p -> if (p.isNotEmpty()) put(p, i * 100L) }
        put("un", 1); put("una", 1); put("cien", 100); put("veintiun", 21); put("veintiuna", 21)
        for (i in 2..9) put(CENTENAS[i].dropLast(2) + "as", i * 100L)
    }

    /** Cambia los números dichos por cifras: «veinticinco por cuatro» → «25 por 4». Espera texto plano. */
    fun aCifras(plano: String): String {
        val palabras = plano.split(' ').filter { it.isNotEmpty() }
        val salida = mutableListOf<String>()
        var i = 0
        while (i < palabras.size) {
            val p = palabras[i]
            val esArticulo = p == "un" || p == "una" || p == "uno"
            val porCiento = p == "ciento" && i > 0 && palabras[i - 1] == "por"
            if ((p !in VALOR && p != "mil") || porCiento) { salida += p; i++; continue }
            var total = 0L; var grupo = 0L; var j = i; var ultimo = Long.MAX_VALUE; var usados = 0
            while (j < palabras.size) {
                val q = palabras[j]
                val v = VALOR[q]
                if (q == "y" && j > i && grupo % 100 in 30..90 && grupo % 10 == 0L && j + 1 < palabras.size && (VALOR[palabras[j + 1]] ?: 99) in 1..9) { j++; continue }
                if (q == "mil") { total += (if (grupo == 0L) 1 else grupo) * 1000; grupo = 0; ultimo = 1000; j++; usados++; continue }
                if (q == "millon" || q == "millones") { if (usados == 0) break; total = (total + grupo) * 1_000_000; grupo = 0; ultimo = Long.MAX_VALUE; j++; continue }
                if (v == null) break
                // Cada parte debe ser menor que la anterior: «cinco treinta» son dos números.
                val cabe = usados == 0 || ultimo == 1000L || ultimo == Long.MAX_VALUE || (ultimo >= 100 && v < 100) || (ultimo in 20..90 && ultimo % 10 == 0L && v in 1..9 && palabras[j - 1] == "y")
                if (!cabe) break
                grupo += v; ultimo = v; j++; usados++
            }
            if (esArticulo && j == i + 1) { salida += p; i++; continue } // «una alarma» no es «1 alarma»
            salida += (total + grupo).toString()
            i = j
        }
        return salida.joinToString(" ")
    }
}
