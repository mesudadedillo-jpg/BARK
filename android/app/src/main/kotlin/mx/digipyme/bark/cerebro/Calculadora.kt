package mx.digipyme.bark.cerebro

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** Cuentas habladas: «cuánto es 25 por 4», «el 15 por ciento de 300», «raíz de 144». */
object Calculadora {
    private val INICIO = Regex("^(?:cuanto (?:es|son|da|seria)|cuantos son|calcula|calculame|resuelve|dime cuanto es|suma|resta|multiplica|divide)\\b ?(?:el |la )?")

    fun extraer(t: String): String? {
        val m = INICIO.find(t)
        var e = if (m != null) t.substring(m.range.last + 1) else t
        val verbo = m?.value?.trim().orEmpty()
        if (m == null && !Regex("^[\\d.,]+ (?:por|mas|menos|entre|x|\\*|/|\\+) [\\d.,]+.*$").matches(t)) return null
        val union = when { verbo.startsWith("suma") -> "+"; verbo.startsWith("resta") -> "-"; verbo.startsWith("multiplica") -> "*"; verbo.startsWith("divide") -> "/"; else -> null }
        e = Regex("(\\d+(?:\\.\\d+)?) ?(?:%|por ?ciento) (?:de|a) (\\d+(?:\\.\\d+)?)").replace(e, "($1/100*$2)")
        e = e.replace(Regex("raiz(?: cuadrada)? de (\\d+(?:\\.\\d+)?)"), "r($1)")
            .replace(Regex("(\\d+(?:\\.\\d+)?) al cuadrado"), "($1*$1)").replace(Regex("(\\d+(?:\\.\\d+)?) al cubo"), "($1*$1*$1)")
            .replace(Regex("\\b(?:dividido (?:entre|por|en)|entre|sobre)\\b"), "/").replace(Regex("\\b(?:multiplicado por|por|x|veces)\\b"), "*")
            .replace(Regex("\\bmas\\b"), "+").replace(Regex("\\bmenos\\b"), "-")
        if (union != null) e = e.replace(Regex("\\b(?:y|a|con)\\b"), union)
        e = e.replace(",", "").replace(" ", "").trimEnd('.')
        return e.takeIf { it.isNotEmpty() && Regex("[\\d.+\\-*/()r]+").matches(it) && it.any { c -> c in "+-*/r" } && it.any(Char::isDigit) }
    }

    fun evaluar(expresion: String): String? = try {
        val p = Analizador(expresion)
        val v = p.suma()
        if (p.i != expresion.length) null else v.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    } catch (e: Exception) { null }

    private class Analizador(val t: String) {
        var i = 0
        fun suma(): BigDecimal { var v = producto(); while (i < t.length && t[i] in "+-") { v = if (t[i++] == '+') v + producto() else v - producto() }; return v }
        fun producto(): BigDecimal { var v = factor(); while (i < t.length && t[i] in "*/") { v = if (t[i++] == '*') v.multiply(factor()) else v.divide(factor(), MathContext.DECIMAL64) }; return v }
        fun factor(): BigDecimal {
            if (t[i] == '-') { i++; return factor().negate() }
            if (t[i] == 'r') { i++; val v = factor(); return BigDecimal(Math.sqrt(v.toDouble())) }
            if (t[i] == '(') { i++; val v = suma(); require(t[i++] == ')'); return v }
            val a = i
            while (i < t.length && (t[i].isDigit() || t[i] == '.')) i++
            return BigDecimal(t.substring(a, i))
        }
    }
}
