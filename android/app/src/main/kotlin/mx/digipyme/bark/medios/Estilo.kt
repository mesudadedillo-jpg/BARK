package mx.digipyme.bark.medios

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** Cómo se ven los subtítulos. [modelo] es uno de [MODELOS]; altura y tamaño se mueven aparte. */
data class Estilo(val modelo: String = "clasico", /** 0 = arriba, 100 = abajo */ val altura: Int = 84, /** porcentaje del tamaño normal */ val tamano: Int = 100) {
    /** En un video parado caben menos letras por renglón. */
    fun medida(parado: Boolean) = if (modelo == "resaltado" || modelo == "grande") Subtitulos.CORTOS else if (parado) Subtitulos.ANGOSTOS else Subtitulos.NORMAL
    fun json(): JSONObject = JSONObject().put("modelo", modelo).put("altura", altura).put("tamano", tamano)

    companion object {
        val MODELOS = listOf("clasico" to "Clásico", "caja" to "Con fondo", "amarillo" to "Amarillo", "grande" to "Grande", "resaltado" to "Palabra por palabra", "terminal" to "Terminal")
        fun de(j: JSONObject?) = if (j == null) Estilo() else Estilo(j.optString("modelo", "clasico"), j.optInt("altura", 84), j.optInt("tamano", 100))
    }
}

/** Dibuja los subtítulos. Lo usan igual la vista previa y el video final, para que quede como lo viste. */
class Pintor(private val estilo: Estilo, private val letreros: List<Bloque>) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.LEFT; strokeJoin = Paint.Join.ROUND }
    private val palabras = arrayOfNulls<List<Palabra>>(letreros.size)

    /** Qué se ve en ese momento: cambia solo cuando hay que volver a dibujar. -1 = nada. */
    fun cuadro(ms: Long): Long {
        val i = cual(ms); if (i < 0) return -1
        return if (estilo.modelo != "resaltado") i * 1000L else i * 1000L + 1 + de(i).indexOfLast { it.desde <= ms }.coerceAtLeast(0)
    }
    private fun cual(ms: Long): Int { var a = 0; var z = letreros.size - 1; while (a <= z) { val m = (a + z) / 2; val b = letreros[m]; if (ms < b.desde) z = m - 1 else if (ms >= b.hasta) a = m + 1 else return m }; return -1 }
    private fun de(i: Int) = palabras[i] ?: letreros[i].palabras().also { palabras[i] = it }

    fun pintar(c: Canvas, w: Int, h: Int, ms: Long) {
        val i = cual(ms); if (i < 0) return
        val m = estilo.modelo; val corto = m == "grande" || m == "resaltado"
        // En vertical el texto se mide por el ancho; en horizontal, por el alto.
        p.typeface = when (m) { "terminal" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); "grande", "resaltado" -> Typeface.create("sans-serif-black", Typeface.NORMAL); else -> Typeface.create("sans-serif-medium", Typeface.BOLD) }
        p.textSize = min(w * 0.058f, h * 0.062f) * (if (corto) 1.5f else if (m == "terminal") 0.85f else 1f) * estilo.tamano / 100f
        val actual = if (m == "resaltado") de(i).indexOfLast { it.desde <= ms }.coerceAtLeast(0) else -1
        val texto = letreros[i].texto.let { if (corto) it.uppercase() else it }; val ancho = w * 0.88f; val espacio = p.measureText(" ")
        // Renglones: se respeta el salto escrito a mano; si no, los más parejos que quepan.
        val filas = ArrayList<List<String>>(); val tope = texto.split('\n')
        for (linea in tope) {
            val t = linea.split(' ').filter { it.isNotEmpty() }; if (t.isEmpty()) continue
            val total = p.measureText(t.joinToString(" ")); val n = kotlin.math.ceil(total / ancho).toInt().coerceAtLeast(1); val meta = if (n == 1) ancho else min(ancho, total / n * 1.12f)
            var a = ArrayList<String>(); for (x in t) { if (a.isNotEmpty() && p.measureText((a + x).joinToString(" ")) > meta) { filas += a; a = ArrayList() }; a.add(x) }; filas += a
        }
        val alto = p.textSize * 1.24f; val bloque = alto * filas.size; val margen = h * 0.03f
        var y = (margen + (h - 2 * margen - bloque) * estilo.altura / 100f).coerceIn(margen, max(margen, h - margen - bloque)); var k = 0
        for (f in filas) {
            // Una palabra más ancha que el video se encoge, no se corta.
            val natural = f.sumOf { p.measureText(it).toDouble() }.toFloat() + espacio * (f.size - 1); val e = min(1f, w * 0.96f / natural)
            c.save(); c.translate(w / 2f, y + alto * 0.78f); c.scale(e, e)
            var x = -natural / 2
            if (m == "caja" || m == "terminal") { p.style = Paint.Style.FILL; p.color = if (m == "caja") 0xC8000000.toInt() else 0xE0031018.toInt(); val q = p.textSize * 0.28f; c.drawRoundRect(RectF(x - q, -alto * 0.80f, x + natural + q, alto * 0.22f), q * 0.6f, q * 0.6f, p) }
            for (z in f) {
                if (m != "caja" && m != "terminal") { p.style = Paint.Style.STROKE; p.strokeWidth = p.textSize * if (corto) 0.20f else 0.15f; p.color = 0xF0000000.toInt(); c.drawText(z, x, 0f, p) }
                p.style = Paint.Style.FILL; p.color = when (m) { "amarillo" -> 0xFFFFE14D.toInt(); "terminal" -> 0xFF7FD8FF.toInt(); "resaltado" -> if (k == actual) 0xFF2FF3FF.toInt() else Color.WHITE; else -> Color.WHITE }
                c.drawText(z, x, 0f, p); x += p.measureText(z) + espacio; k++
            }
            c.restore(); y += alto
        }
    }
}
