package mx.digipyme.bark.dia

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.Ritmo
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

/** Lo que se ve cuando suena: la hora en grande, y dos botones que se atinan con sueño. También se puede deslizar: a la derecha se apaga, a la izquierda te da cinco minutos. */
class SuenaActivity : Activity() {
    private val reloj = Handler(Looper.getMainLooper())
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); actual = this
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); volumeControlStream = android.media.AudioManager.STREAM_ALARM
        val a = ServicioAlarma.sonando; if (a == null) { finish(); return }
        val hora = Hud.texto(this, "", 76f).apply { typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL); gravity = Gravity.CENTER; setAutoSizeTextTypeUniformWithConfiguration(40, 76, 2, android.util.TypedValue.COMPLEX_UNIT_SP); maxLines = 1 }
        val pinta = object : Runnable { override fun run() { hora.text = DiaActivity.reloj(this@SuenaActivity, LocalDateTime.now().let { it.hour * 60 + it.minute }); reloj.postDelayed(this, 5000) } }; pinta.run()
        val c = Hud.columna(this).apply { setPadding(dp(24), dp(56), dp(24), dp(28))
            @Suppress("DEPRECATION") setOnApplyWindowInsetsListener { v, i -> v.setPadding(dp(24), dp(40) + i.systemWindowInsetTop, dp(24), dp(16) + i.systemWindowInsetBottom); i }
            addView(hora, MATCH_PARENT, dp(96))
            agregar(Hud.texto(context, LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale("es", "MX"))).replaceFirstChar { it.uppercase() }, 17f, Hud.SUAVE).apply { gravity = Gravity.CENTER }, 2)
            agregar(Hud.texto(context, a.nombre.ifBlank { "Alarma" }, 24f, Hud.LINEA).apply { gravity = Gravity.CENTER; maxLines = 3 }, 18)
            if (a.dicho.isNotEmpty()) agregar(Hud.texto(context, "♪  ${a.dicho}", 14f, Hud.TENUE).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, 6)
            addView(Perilla(context) { apaga -> if (apaga) apagar() else luego() }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            agregar(Hud.boton(context, "Apagar", Hud.VERDE) { apagar() }.apply { textSize = 20f; minHeight = dp(68) }, 8)
            agregar(Hud.boton(context, "5 minutos más") { luego() }.apply { textSize = 18f; minHeight = dp(60) }, 12)
        }
        setContentView(c.apply { setBackgroundColor(Hud.FONDO) })
    }
    override fun onWindowFocusChanged(si: Boolean) { super.onWindowFocusChanged(si); if (si) ServicioAlarma.pedir(this, ServicioAlarma.VISTA) }
    private fun apagar() { ServicioAlarma.pedir(this, ServicioAlarma.APAGAR); finish() }
    private fun luego() { ServicioAlarma.pedir(this, ServicioAlarma.LUEGO); finish() }
    /** Los botones de volumen dan cinco minutos, como en casi todos los teléfonos. */
    override fun onKeyDown(k: Int, e: KeyEvent?): Boolean { if (k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_UP) { luego(); return true }; return super.onKeyDown(k, e) }
    @Deprecated("Deprecated in Java") override fun onBackPressed() = Unit // que no se cierre sin querer mientras suena
    override fun onDestroy() { reloj.removeCallbacksAndMessages(null); if (actual === this) actual = null; super.onDestroy() }
    companion object { @Volatile var actual: SuenaActivity? = null; private set }

    /** Un círculo que late y se arrastra. */
    private class Perilla(ctx: Context, private val soltar: (Boolean) -> Unit) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val o = RectF(); private var dx = 0f; private var x0 = 0f; private val t0 = SystemClock.uptimeMillis(); private val ritmo = Ritmo()
        init { contentDescription = "Desliza a la derecha para apagar, o a la izquierda para cinco minutos más"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            val t = (SystemClock.uptimeMillis() - t0) / 1000f; val d = context.dp(1f); val cx = width / 2f + dx; val cy = height / 2f; val r = minOf(height * 0.26f, 58 * d)
            val lado = (dx / (width * 0.3f)).coerceIn(-1f, 1f); val color = Hud.mezclar(Hud.LINEA, if (lado > 0) Hud.VERDE else mx.digipyme.bark.ui.Estilo.REPOSO_2, abs(lado))
            p.style = Paint.Style.STROKE
            for (k in 0..3) { val f = (t * 0.55f + k / 4f) % 1f; p.color = color; p.alpha = ((1 - f) * 130).toInt(); p.strokeWidth = d * (3f - 2 * f); c.drawCircle(cx, cy, r * (1 + f * 0.95f), p) }
            p.style = Paint.Style.FILL; p.color = Hud.mezclar(color, Hud.FONDO, 0.72f); c.drawCircle(cx, cy, r, p)
            p.style = Paint.Style.STROKE; p.color = color; p.alpha = 255; p.strokeWidth = 2.5f * d; c.drawCircle(cx, cy, r, p); o.set(cx - r * .82f, cy - r * .82f, cx + r * .82f, cy + r * .82f); for (k in 0..2) c.drawArc(o, t * 60 + k * 120, 62f, false, p)
            // Una campana hecha con dos trazos: se mece con el sonido.
            c.save(); c.rotate(12 * sin(t * 14), cx, cy - r * .35f); p.strokeWidth = 3 * d; o.set(cx - r * .28f, cy - r * .36f, cx + r * .28f, cy + r * .3f); c.drawArc(o, 180f, 180f, false, p); c.drawLine(cx - r * .28f, cy - r * .03f, cx - r * .28f, cy + r * .18f, p); c.drawLine(cx + r * .28f, cy - r * .03f, cx + r * .28f, cy + r * .18f, p); c.drawLine(cx - r * .4f, cy + r * .2f, cx + r * .4f, cy + r * .2f, p); p.style = Paint.Style.FILL; c.drawCircle(cx, cy + r * .33f, r * .08f, p); c.restore()
            ritmo.sigue(this, 16L)
        }
        override fun onTouchEvent(e: MotionEvent): Boolean { when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { x0 = e.x; animate().cancel() }; MotionEvent.ACTION_MOVE -> { dx = (e.x - x0).coerceIn(-width * .36f, width * .36f); invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (e.actionMasked == MotionEvent.ACTION_UP && abs(dx) > width * .27f) soltar(dx > 0) else android.animation.ValueAnimator.ofFloat(dx, 0f).apply { duration = 220; interpolator = DecelerateInterpolator(); addUpdateListener { dx = it.animatedValue as Float; invalidate() }; start() } }; return true }
    }
}
