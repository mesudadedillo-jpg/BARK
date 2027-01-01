package mx.digipyme.bark.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/** Lee un trazo como los de SVG («M…L…C…A…Z», solo mayúsculas y arcos de círculo) y se lo dicta a quien lo dibuja. */
object Trazo {
    interface Pluma {
        fun mover(x: Float, y: Float); fun linea(x: Float, y: Float); fun cerrar()
        fun curva(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float)
        /** Arco del círculo con centro en [cx], [cy]: ángulos en grados, desde las 3 y como el reloj. */
        fun arco(cx: Float, cy: Float, r: Float, desde: Float, barre: Float)
    }
    private val PARTE = Regex("[MLCAZ]|-?[0-9]*\\.?[0-9]+(?:e-?[0-9]+)?")
    fun dictar(d: String, p: Pluma) {
        val l = PARTE.findAll(d).map { it.value }.toList(); var i = 0; var x = 0f; var y = 0f; var x0 = 0f; var y0 = 0f; var orden = 'M'
        fun n() = l[i++].toFloat()
        while (i < l.size) {
            if (l[i][0].isLetter()) orden = l[i++][0]
            when (orden) {
                'M' -> { x = n(); y = n(); x0 = x; y0 = y; p.mover(x, y); orden = 'L' }
                'L' -> { x = n(); y = n(); p.linea(x, y) }
                'C' -> { val a = n(); val b = n(); val c = n(); val e = n(); x = n(); y = n(); p.curva(a, b, c, e, x, y) }
                'A' -> { val r = n(); n(); n(); val largo = n() != 0f; val sentido = n() != 0f; val u = n(); val v = n(); arco(p, x, y, u, v, r, largo, sentido); x = u; y = v }
                'Z' -> { p.cerrar(); x = x0; y = y0; orden = 'M' }
            }
        }
    }
    private fun arco(p: Pluma, x0: Float, y0: Float, x1: Float, y1: Float, r0: Float, largo: Boolean, sentido: Boolean) {
        val dx = (x0 - x1) / 2; val dy = (y0 - y1) / 2; val q = hypot(dx, dy); if (q < 1e-6f) return; val r = maxOf(r0, q)
        val k = sqrt(maxOf(0f, r * r - q * q)) / q * if (largo == sentido) -1 else 1; val a = k * dy; val b = -k * dx
        val g = 180 / PI.toFloat(); val desde = atan2(dy - b, dx - a) * g; var barre = atan2(-dy - b, -dx - a) * g - desde
        if (sentido && barre < 0) barre += 360 else if (!sentido && barre > 0) barre -= 360; if (abs(barre) < 1e-4f) barre = if (sentido) 180f else -180f
        p.arco(a + (x0 + x1) / 2, b + (y0 + y1) / 2, r, desde, barre)
    }
}
