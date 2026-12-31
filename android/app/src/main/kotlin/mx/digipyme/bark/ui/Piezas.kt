package mx.digipyme.bark.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.SystemClock
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Switch
import mx.digipyme.bark.ui.Hud.dp

/** Las piezas de Android que traían su propio estilo (interruptor, deslizador, avance, casilla y campo), con el de Bark. */
private abstract class Pieza(private val ancho: Int, private val alto: Int) : Drawable() {
    protected val p = Paint(Paint.ANTI_ALIAS_FLAG); private var opaco = 255
    override fun getIntrinsicWidth() = ancho
    override fun getIntrinsicHeight() = alto
    override fun isStateful() = true
    override fun onStateChange(s: IntArray): Boolean { invalidateSelf(); return true }
    protected fun tiene(e: Int) = state.any { it == e }
    protected val puesto get() = tiene(android.R.attr.state_checked)
    protected val sirve get() = tiene(android.R.attr.state_enabled)
    protected fun pinta(color: Int, linea: Float = 0f) { p.style = if (linea > 0) Paint.Style.STROKE else Paint.Style.FILL; p.strokeWidth = linea; p.color = color; p.alpha = (color ushr 24) * opaco * (if (sirve || !isStateful) 255 else 110) / 65025 }
    override fun setAlpha(a: Int) { opaco = a; invalidateSelf() }
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    /** La placa: cortadas la esquina de arriba a la izquierda y la de abajo a la derecha. */
    protected fun placa(f: Path, x: Float, y: Float, w: Float, h: Float, c: Float) { f.reset(); f.moveTo(x, y + c); f.lineTo(x + c, y); f.lineTo(w, y); f.lineTo(w, h - c); f.lineTo(w - c, h); f.lineTo(x, h); f.close() }
}

private class Riel(private val d: Float) : Pieza((46 * d).toInt(), (26 * d).toInt()) {
    private val f = Path()
    override fun draw(c: Canvas) {
        val b = bounds; val y = b.exactCenterY(); placa(f, b.left + d / 2, y - 12.5f * d, b.right - d / 2, y + 12.5f * d, Estilo.CORTE_CHICO * d)
        pinta(if (puesto) Estilo.REPOSO else Estilo.CONTROL); c.drawPath(f, p); pinta(if (puesto) Estilo.REPOSO else Estilo.BORDE_FUERTE, d); c.drawPath(f, p)
    }
}
private class Perilla(private val d: Float) : Pieza((23 * d).toInt(), (26 * d).toInt()) {
    private val f = Path()
    override fun draw(c: Canvas) { val b = bounds; val x = b.exactCenterX(); val y = b.exactCenterY(); val r = 8f * d; placa(f, x - r, y - r, x + r, y + r, 4.5f * d); pinta(if (puesto) Estilo.TINTA else Estilo.SUAVE); c.drawPath(f, p) }
}
private class Casilla(private val d: Float, private val fija: Boolean? = null) : Pieza((28 * d).toInt(), (28 * d).toInt()) {
    private val f = Path()
    override fun draw(c: Canvas) {
        val b = bounds; val x = b.exactCenterX(); val y = b.exactCenterY(); val r = 10f * d; val puesto = fija ?: puesto; placa(f, x - r, y - r, x + r, y + r, 5f * d); pinta(if (puesto) Estilo.REPOSO else Estilo.HUECO); c.drawPath(f, p); pinta(if (puesto) Estilo.REPOSO else Estilo.BORDE_FUERTE, 1.3f * d); c.drawPath(f, p)
        if (puesto) { f.reset(); f.moveTo(x - 4.6f * d, y + .2f * d); f.lineTo(x - 1.4f * d, y + 3.4f * d); f.lineTo(x + 5f * d, y - 3.6f * d); pinta(Estilo.TINTA, 2.1f * d); c.drawPath(f, p) }
    }
}
/** El dedo del deslizador. */
private class Dedo(private val d: Float) : Pieza((22 * d).toInt(), (28 * d).toInt()) {
    private val f = Path()
    override fun draw(c: Canvas) { val b = bounds; val x = b.exactCenterX(); val y = b.exactCenterY(); val g = if (tiene(android.R.attr.state_pressed)) 1.2f else 1f; placa(f, x - 7 * d * g, y - 9 * d * g, x + 7 * d * g, y + 9 * d * g, 4.5f * d); pinta(Estilo.REPOSO_CLARO); c.drawPath(f, p) }
}
private class Via(private val d: Float, private val color: Int, private val llena: Boolean) : Pieza(-1, (4 * d).toInt()) {
    override fun onLevelChange(n: Int): Boolean { invalidateSelf(); return true }
    override fun draw(c: Canvas) { val b = bounds; val y = b.exactCenterY(); pinta(color); c.drawRect(b.left.toFloat(), y - 1.75f * d, if (llena) b.left + b.width() * level / 10000f else b.right.toFloat(), y + 1.75f * d, p) }
}
/** El avance: tramos inclinados que se van llenando. [lleno] null = no se sabe cuánto falta, y pasa una luz de lado a lado. */
private class Tramos(private val d: Float, private val color: Int, private val como: Int) : Pieza(-1, (9 * d).toInt()), Animatable {
    private var corre = false; private val otra = Runnable { invalidateSelf() }
    override fun start() { corre = true; invalidateSelf() }
    override fun stop() { corre = false; unscheduleSelf(otra) }
    override fun isRunning() = corre
    private val f = Path(); private val nacio = SystemClock.uptimeMillis()
    override fun onLevelChange(n: Int): Boolean { invalidateSelf(); return true }
    override fun draw(c: Canvas) {
        val b = bounds; val y = b.exactCenterY(); val n = ((b.width() - 3 * d) / (13 * d)).toInt().coerceAtLeast(1); val paso = (b.width() - 3 * d) / n; val luz = if (como == PASA) ((SystemClock.uptimeMillis() - nacio) % 1400) / 1400f * (n + 5) - 5 else 0f
        for (k in 0 until n) {
            val si = when (como) { FONDO -> true; LLENO -> (k + 1) * 10000 <= level * n + 5000; else -> k > luz && k < luz + 5 }; if (!si) { if (como != PASA) continue }
            val x = b.left + k * paso; f.reset(); f.moveTo(x + 3.5f * d, y - 3.5f * d); f.lineTo(x + paso - 2 * d + 3.5f * d - 2 * d, y - 3.5f * d); f.lineTo(x + paso - 4 * d, y + 3.5f * d); f.lineTo(x, y + 3.5f * d); f.close(); pinta(if (si) color else Estilo.CONTROL); c.drawPath(f, p)
        }
        if (corre && isVisible) { unscheduleSelf(otra); scheduleSelf(otra, SystemClock.uptimeMillis() + 50) } // 20 cuadros por segundo bastan
    }
    companion object { const val FONDO = 0; const val LLENO = 1; const val PASA = 2 }
}
private class Nada : Pieza(-1, -1) { override fun draw(c: Canvas) = Unit }

fun Switch.deBark() = apply {
    val d = context.dp(1f); trackTintList = null; thumbTintList = null; trackDrawable = Riel(d); thumbDrawable = Perilla(d); switchMinWidth = context.dp(46); thumbTextPadding = 0; showText = false; splitTrack = false; background = null; setPadding(context.dp(8), 0, context.dp(4), 0)
}
fun casilla(ctx: android.content.Context, puesta: Boolean): Drawable = Casilla(ctx.dp(1f), puesta).apply { state = intArrayOf(android.R.attr.state_enabled) }
fun CheckBox.deBark() = apply { buttonTintList = null; buttonDrawable = Casilla(context.dp(1f)) }
private fun capas(fondo: Drawable, lleno: Drawable) = LayerDrawable(arrayOf(fondo, Nada(), lleno)).apply { setId(0, android.R.id.background); setId(1, android.R.id.secondaryProgress); setId(2, android.R.id.progress) }
fun SeekBar.deBark(color: Int = Estilo.REPOSO) = apply {
    val d = context.dp(1f); val n = progress; progressTintList = null; progressBackgroundTintList = null; thumbTintList = null; progressDrawable = capas(Via(d, Estilo.CONTROL, false), Via(d, color, true)); thumb = Dedo(d); splitTrack = false; background = null; progress = 0; progress = n
}
/** Morado solo si es la IA la que está trabajando. */
fun ProgressBar.deBark(color: Int = Estilo.REPOSO) = apply {
    val d = context.dp(1f); val n = progress; progressTintList = null; progressBackgroundTintList = null; indeterminateTintList = null; progressDrawable = capas(Tramos(d, Estilo.CONTROL, Tramos.FONDO), Tramos(d, color, Tramos.LLENO)); indeterminateDrawable = Tramos(d, color, Tramos.PASA)
    if (Build.VERSION.SDK_INT >= 29) { minHeight = context.dp(12); maxHeight = context.dp(12) }; minimumHeight = context.dp(12); progress = 0; progress = n
}
fun EditText.deBark() = apply {
    val d = context.dp(1f); background = StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_focused), Hud.Bisel(Estilo.HUECO, Estilo.REPOSO, d, Estilo.REPOSO)); addState(intArrayOf(), Hud.Bisel(Estilo.HUECO, Estilo.BORDE_FUERTE, d, Estilo.BORDE_FUERTE)) }
    setHintTextColor(Estilo.TENUE); setTextColor(Estilo.TEXTO); textSize = Estilo.T_BASE; highlightColor = 0x5500CFFF; setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(12)); minimumHeight = context.dp(48)
}

/** Un cuadro de imagen (portada, foto, tipo de archivo) con los dos cortes de Bark. */
fun android.widget.ImageView.cortada() { clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: android.view.View, o: android.graphics.Outline) {
    val w = v.width.toFloat(); val h = v.height.toFloat(); val c = context.dp(6f); if (w <= 0) return; val f = android.graphics.Path().apply { moveTo(0f, c); lineTo(c, 0f); lineTo(w, 0f); lineTo(w, h - c); lineTo(w - c, h); lineTo(0f, h); close() }
    @Suppress("DEPRECATION") if (android.os.Build.VERSION.SDK_INT >= 30) o.setPath(f) else o.setConvexPath(f) } } }
