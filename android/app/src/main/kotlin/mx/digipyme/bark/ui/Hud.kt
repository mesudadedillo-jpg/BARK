package mx.digipyme.bark.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** La misma paleta y los mismos paneles biselados de interfaz/hud.py de la PC. */
object Hud {
    const val FONDO = 0xFF030A12.toInt()
    const val REJILLA = 0xFF06141F.toInt()
    const val PANEL = 0xFF061723.toInt()
    const val PANEL2 = 0xFF0A2231.toInt()
    const val BORDE = 0xFF0F4656.toInt()
    const val LINEA = 0xFF18C8DC.toInt()
    const val LINEA_SUAVE = 0xFF0B5868.toInt()
    const val TEXTO = 0xFFE4FBFF.toInt()
    const val SUAVE = 0xFF78A9B8.toInt()
    const val TENUE = 0xFF5B8D9B.toInt()
    const val ACENTO = 0xFF2FF3FF.toInt()
    const val ACENTO2 = 0xFF8A7BFF.toInt()
    const val ROSA = 0xFFFF4F7B.toInt()
    const val AMBAR = 0xFFFFC857.toInt()
    const val VERDE = 0xFF45F0B0.toInt()
    val TECNICA: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    fun mezclar(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun c(d: Int): Int { val x = a shr d and 255; val y = b shr d and 255; return (x + (y - x) * k).toInt() shl d }
        return (255 shl 24) or c(16) or c(8) or c(0)
    }

    fun Context.dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
    fun Context.dp(v: Float) = v * resources.displayMetrics.density

    class Bisel(private val relleno: Int, private val borde: Int, private val d: Float, private val esquinas: Boolean = true) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) {
            val w = bounds.width().toFloat(); val h = bounds.height().toFloat(); val b = 10 * d
            val f = Path().apply { moveTo(0f, b); lineTo(b, 0f); lineTo(w, 0f); lineTo(w, h - b); lineTo(w - b, h); lineTo(0f, h); close() }
            p.style = Paint.Style.FILL; p.color = relleno; c.drawPath(f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = borde; c.drawPath(f, p)
            if (esquinas) { p.color = LINEA; p.strokeWidth = 2 * d; c.drawLine(0f, b, b, 0f, p); c.drawLine(w - 22 * d, d, w - d, d, p); c.drawLine(w - d, d, w - d, 16 * d, p); c.drawLine(d, h - 16 * d, d, h - d, p); c.drawLine(d, h - d, 22 * d, h - d, p) }
        }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    fun texto(ctx: Context, t: CharSequence, tam: Float = 15f, color: Int = TEXTO, tecnica: Boolean = false) = TextView(ctx).apply {
        text = t; textSize = tam; setTextColor(color); if (tecnica) { typeface = TECNICA; letterSpacing = 0.08f }; setLineSpacing(0f, 1.15f)
    }

    fun boton(ctx: Context, t: String, color: Int = LINEA, alTocar: () -> Unit) = Button(ctx, null, 0).apply {
        text = t; isAllCaps = false; setTextColor(TEXTO); textSize = 15f; typeface = TECNICA; gravity = Gravity.CENTER
        minHeight = ctx.dp(48); minWidth = ctx.dp(72); setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8)); isClickable = true; isFocusable = true
        background = RippleDrawable(ColorStateList.valueOf(mezclar(color, FONDO, 0.4f)), Bisel(mezclar(color, FONDO, 0.82f), mezclar(color, FONDO, 0.35f), ctx.dp(1f), false), null)
        setOnClickListener { alTocar() }
    }

    fun columna(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun fila(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun panel(ctx: Context, titulo: String) = columna(ctx).apply {
        background = Bisel(PANEL, BORDE, ctx.dp(1f)); setPadding(ctx.dp(16), ctx.dp(14), ctx.dp(16), ctx.dp(16))
        addView(texto(ctx, titulo.uppercase(), 13f, LINEA, true).apply { accessibilityHeading() })
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = ctx.dp(14) }
    }

    private fun View.accessibilityHeading() { isAccessibilityHeading = true }

    fun ViewGroup.agregar(v: View, arriba: Int = 8, ancho: Int = ViewGroup.LayoutParams.MATCH_PARENT): View {
        addView(v, LinearLayout.LayoutParams(ancho, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(arriba) }); return v
    }
}
