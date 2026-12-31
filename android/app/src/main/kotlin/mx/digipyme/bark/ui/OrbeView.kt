package mx.digipyme.bark.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import mx.digipyme.bark.Centro
import mx.digipyme.bark.Estado
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.Hud.mezclar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Cada cuánto se vuelve a dibujar algo que se mueve. Si el teléfono no alcanza a dibujar tan seguido, espera más para dejarle aire al resto de la app. */
class Ritmo {
    private var antes = 0L; private var pedido = 0L; private var extra = 0L
    fun sigue(v: View, cada: Long) {
        val ya = android.os.SystemClock.uptimeMillis(); if (pedido > 0) extra = if (ya - antes - pedido > 40) minOf(extra + 30, 250) else maxOf(0, extra - 2)
        antes = ya; pedido = cada + extra; if (v.isShown) v.postInvalidateDelayed(pedido) else pedido = 0
    }
}

/** El núcleo de Bark: el mismo orbe de la PC, que late con tu voz y con la suya. */
class OrbeView(ctx: Context, /** Para lugares pequeños: solo el núcleo y sus arcos. */ private val chico: Boolean = false) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ritmo = Ritmo()
    private val o = RectF(); private val aLaVista = android.graphics.Rect()
    private val desfase = FloatArray(BARRAS) { Random.nextFloat() * TAU }
    private val ondas = ArrayList<FloatArray>() // edad, radio inicial
    private var ultimaOnda = 0f
    private var nivel = 0f
    private var fase = 0f
    private var antes = SystemClock.uptimeMillis()
    private val t0 = antes
    private val guiones = DashPathEffect(floatArrayOf(ctx.dp(2f), ctx.dp(4f)), 0f)

    init { isClickable = true; isFocusable = true }

    private fun color() = when (Centro.estado) {
        Estado.ESCUCHANDO -> Hud.ACENTO; Estado.PENSANDO, Estado.CARGANDO -> Hud.ACENTO2; Estado.HABLANDO -> 0xFF9FFCFF.toInt()
        Estado.PAUSADO, Estado.OCUPADO -> Hud.AMBAR; Estado.APAGADO -> Hud.LINEA_SUAVE; Estado.ESPERA -> Hud.LINEA
    }

    /** La rejilla y los anillos que no se mueven: se dibujan una vez y luego solo se copian. */
    private var fijo: android.graphics.Bitmap? = null; private val rayas = FloatArray(BARRAS * 4)
    override fun onSizeChanged(an: Int, al: Int, a0: Int, l0: Int) {
        super.onSizeChanged(an, al, a0, l0); fijo = null; if (chico || an <= 0 || al <= 0) return
        val b = android.graphics.Bitmap.createBitmap(an, al, android.graphics.Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val w = an.toFloat(); val h = al.toFloat(); val cx = w / 2; val cy = h / 2; val r0 = min(w, h) / 3.56f; val u = context.dp(1f)
        p.reset(); p.isAntiAlias = true; p.strokeWidth = u; p.color = Hud.REJILLA
        val paso = 32 * u; var x = cx % paso; while (x < w) { c.drawLine(x, 0f, x, h, p); x += paso }
        var y = cy % paso; while (y < h) { c.drawLine(0f, y, w, y, p); y += paso }
        p.style = Paint.Style.STROKE; p.color = Hud.LINEA_SUAVE
        for (i in 0 until 72) radial(c, cx, cy, i * TAU / 72, r0 * 1.50f, r0 * if (i % 6 == 0) 1.56f else 1.53f)
        p.color = Hud.BORDE; c.drawCircle(cx, cy, r0 * 1.62f, p)
        p.color = Hud.LINEA_SUAVE; p.pathEffect = guiones; arco(c, cx, cy, r0 * 1.72f, 20f, 140f); p.pathEffect = null; fijo = b
    }

    override fun onDraw(c: Canvas) {
        val ahora = SystemClock.uptimeMillis(); val dt = min(0.1f, (ahora - antes) / 1000f); antes = ahora
        val t = (ahora - t0) / 1000f
        val e = Centro.estado; val meta = Centro.nivel
        nivel += (meta - nivel) * (if (meta > nivel) 0.55f else 0.16f)
        val n = nivel; val col = color()
        fase += dt * when (e) { Estado.PENSANDO, Estado.CARGANDO -> 3.2f; Estado.HABLANDO -> 1.6f; Estado.ESCUCHANDO -> 1.2f; Estado.APAGADO -> 0.08f; else -> 0.5f }
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2; val cy = h / 2
        val r0 = min(w, h) / if (chico) 2.95f else 3.56f; val u = context.dp(1f)

        p.reset(); p.isAntiAlias = true
        if (!chico) fijo?.let { c.drawBitmap(it, 0f, 0f, null) }

        // ondas cuando el volumen pega fuerte
        val r = r0 * (0.60f + 0.30f * n)
        p.style = Paint.Style.STROKE; if (!chico && n > 0.42f && t - ultimaOnda > 0.32f && ondas.size < 5) { ultimaOnda = t; ondas += floatArrayOf(0f, r) }
        p.strokeWidth = 2 * u
        ondas.removeAll { it[0] += dt * 1.4f; if (it[0] < 1f) { p.color = mezclar(col, Hud.FONDO, it[0]); c.drawCircle(cx, cy, it[1] + it[0] * r0 * 1.1f, p) }; it[0] >= 1f }

        // barras del espectro
        val base = r0 * 1.10f + 0.3f * r - 0.18f * r0
        p.strokeWidth = 3 * u; p.strokeCap = Paint.Cap.ROUND
        // Callado, todas las barras son iguales: se dibujan de un jalón.
        if (!chico && n < 0.015f) { for (i in 0 until BARRAS) { val a = i * TAU / BARRAS - TAU / 4; val k = i * 4; rayas[k] = cx + cos(a) * base; rayas[k + 1] = cy + sin(a) * base; rayas[k + 2] = cx + cos(a) * (base + 3 * u); rayas[k + 3] = cy + sin(a) * (base + 3 * u) }; p.color = mezclar(col, Hud.FONDO, 0.69f); c.drawLines(rayas, p) }
        else if (!chico) for (i in 0 until BARRAS) {
            val onda = 0.5f + 0.5f * sin(i * 0.9f + t * 7.5f + desfase[i]) * sin(i * 0.37f - t * 3.1f)
            val largo = 3 * u + n * r0 * 0.30f * (0.35f + 0.65f * abs(onda))
            p.color = mezclar(col, Hud.FONDO, 0.75f - 0.65f * min(1f, n * 1.4f * abs(onda) + 0.1f))
            radial(c, cx, cy, i * TAU / BARRAS - TAU / 4, base, base + largo)
        }
        p.strokeCap = Paint.Cap.BUTT

        // arcos que giran y el acento rosa
        val g = 180 / PI.toFloat()
        for (k in 0..2) { p.strokeWidth = (if (k == 0) 3 else 2) * u; p.color = mezclar(col, Hud.FONDO, 0.15f + 0.2f * k); arco(c, cx, cy, r0 * RADIOS[k], -(fase * g * SENTIDOS[k] + k * 120), -EXTENSION[k]) }
        p.strokeWidth = 3 * u; p.color = if (e == Estado.APAGADO) mezclar(Hud.ROSA, Hud.FONDO, 0.6f) else Hud.ROSA
        arco(c, cx, cy, r0 * 1.40f, fase * 1.6f * g - 200, 14 + 26 * n)

        // núcleo: se expande como el cono de una bocina
        p.style = Paint.Style.FILL; p.color = NUCLEO; c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE
        for (k in (if (chico) 2 else 0)..3) { p.strokeWidth = GROSOR[k] * u / (if (chico) 2 else 1); p.color = mezclar(col, Hud.FONDO, MEZCLA[k]); c.drawCircle(cx, cy, r + 2 * u + k * 1.5f * u, p) }
        val ri = r * 0.78f; val rc = r * (0.16f + 0.10f * n)
        p.strokeWidth = u; p.color = mezclar(col, Hud.FONDO, 0.55f); c.drawCircle(cx, cy, ri, p)
        p.strokeWidth = 2 * u; p.color = mezclar(col, Hud.FONDO, 0.35f)
        for (k in 0..2) radial(c, cx, cy, fase * 0.8f + k * TAU / 3, rc, ri)
        p.style = Paint.Style.FILL; p.color = mezclar(col, NUCLEO, 0.7f - 0.5f * n); c.drawCircle(cx, cy, rc, p)
        p.style = Paint.Style.STROKE; p.color = col; c.drawCircle(cx, cy, rc, p)

        // En reposo se dibuja más lento para cuidar la batería.
        // Si se fue de la vista al bajar, solo se asoma de vez en cuando a ver si ya regresó.
        if (!getGlobalVisibleRect(aLaVista)) { ritmo.sigue(this, 300L); return }
        ritmo.sigue(this, when (e) { Estado.APAGADO, Estado.PAUSADO, Estado.OCUPADO -> 120L; Estado.ESPERA -> 33L; else -> 16L })
    }

    private fun radial(c: Canvas, cx: Float, cy: Float, a: Float, r1: Float, r2: Float) = c.drawLine(cx + cos(a) * r1, cy + sin(a) * r1, cx + cos(a) * r2, cy + sin(a) * r2, p)
    private fun arco(c: Canvas, cx: Float, cy: Float, r: Float, inicio: Float, largo: Float) { o.set(cx - r, cy - r, cx + r, cy + r); c.drawArc(o, inicio % 360, largo, false, p) }

    private companion object {
        const val BARRAS = 72
        const val TAU = 6.2831855f
        const val NUCLEO = 0xFF04131D.toInt()
        val RADIOS = floatArrayOf(1.32f, 1.40f, 0.92f); val EXTENSION = floatArrayOf(70f, 40f, 120f); val SENTIDOS = floatArrayOf(1f, -1.6f, 2.2f)
        val GROSOR = floatArrayOf(16f, 10f, 6f, 3f); val MEZCLA = floatArrayOf(0.86f, 0.68f, 0.42f, 0f)
    }
}
