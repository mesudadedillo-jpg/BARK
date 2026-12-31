package mx.digipyme.bark.musica

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.audiofx.Visualizer
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.DecelerateInterpolator
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import mx.digipyme.bark.R
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.Ritmo
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Las frecuencias de lo que suena, para que las barras se muevan de verdad con la canción. Solo oye a este reproductor, nunca el micrófono. */
class Espectro {
    val barras = FloatArray(N); private var v: Visualizer? = null; private var de = 0
    fun oir(sesion: Int) {
        if (sesion == de && v != null) return; soltar(); if (sesion == 0) return; de = sesion
        v = runCatching { Visualizer(sesion).apply {
            captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
            setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(x: Visualizer, b: ByteArray, r: Int) = Unit
                override fun onFftDataCapture(x: Visualizer, b: ByteArray, r: Int) {
                    val m = b.size / 2; var desde = 2f; val paso = Math.pow((m * 0.7 / 2), 1.0 / N).toFloat()
                    for (i in 0 until N) { val a = desde.toInt(); desde = maxOf(desde * paso, desde + 1); var s = 0f; for (k in a until min(desde.toInt(), m)) s = maxOf(s, hypot(b[2 * k].toFloat(), b[2 * k + 1].toFloat()))
                        val y = (s / 128f * (0.7f + 1.3f * i / N)).coerceIn(0f, 1f); barras[i] = if (y > barras[i]) y else barras[i] * 0.82f }
                }
            }, min(Visualizer.getMaxCaptureRate(), 20_000), false, true); enabled = true
        } }.getOrNull()
    }
    fun soltar() { runCatching { v?.enabled = false; v?.release() }; v = null; de = 0; barras.fill(0f) }
    companion object { const val N = 40 }
}

/** La carátula como disco: gira, late con la música, se desliza a los lados para cambiar de canción y hacia abajo para cerrar. */
class Disco(ctx: Context, private val espectro: Espectro) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val o = RectF(); private val m = Matrix(); private val ritmo = Ritmo()
    private var foto: BitmapShader? = null; private var ancho = 1; private var alto = 1; private var letra = ""; private var giro = 0f; private var antes = 0L
    var color = Hud.LINEA; var suena = false; set(v) { if (field != v) { field = v; antes = 0; invalidate() } }
    var alLado: (Int) -> Unit = {}; var alBajar: (Float, Boolean) -> Unit = { _, _ -> }; var alTocar: () -> Unit = {}
    private val suelto = FloatArray(Espectro.N)

    fun poner(b: Bitmap?, titulo: String) { foto = b?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }; ancho = b?.width ?: 1; alto = b?.height ?: 1; letra = titulo.trim().take(1).uppercase(); invalidate() }

    override fun onDraw(c: Canvas) {
        val ya = SystemClock.uptimeMillis(); val dt = if (antes == 0L) 0f else ((ya - antes) / 1000f).coerceAtMost(0.1f); antes = ya; if (suena) giro = (giro + dt * 14f) % 360f
        val cx = width / 2f; val cy = height / 2f; val r = min(width, height) * 0.335f; val u = context.dp(1f)
        p.style = Paint.Style.STROKE; p.shader = null; p.strokeCap = Paint.Cap.ROUND
        // las barras: dos mitades iguales, para que el disco se vea parejo
        var vivo = false; p.strokeWidth = 3 * u
        for (i in 0 until Espectro.N) { val y = if (suena) espectro.barras[i] else 0f; suelto[i] += (y - suelto[i]) * if (y > suelto[i]) 0.55f else 0.16f; if (suelto[i] > 0.01f) vivo = true
            val l = 3 * u + suelto[i] * r * 0.34f; p.color = Hud.mezclar(color, Hud.FONDO, 0.62f - 0.6f * suelto[i])
            for (s in intArrayOf(1, -1)) { val a = Math.toRadians(-90.0 + s * (i + 0.5) * 180.0 / Espectro.N); val x = cos(a).toFloat(); val z = sin(a).toFloat(); val d = r * 1.09f; c.drawLine(cx + x * d, cy + z * d, cx + x * (d + l), cy + z * (d + l), p) } }
        o.set(cx - r * 1.045f, cy - r * 1.045f, cx + r * 1.045f, cy + r * 1.045f); p.strokeWidth = 2 * u; p.color = Hud.mezclar(color, Hud.FONDO, 0.2f); c.drawArc(o, giro * 2 - 60, 70f, false, p); c.drawArc(o, giro * 2 + 130, 34f, false, p); p.color = Hud.ROSA; c.drawArc(o, giro * 2 + 60, 9f, false, p)
        p.style = Paint.Style.FILL; val f = foto
        if (f != null) { val k = 2 * r / min(ancho, alto); m.setScale(k, k); m.postTranslate(cx - ancho * k / 2, cy - alto * k / 2); m.postRotate(giro, cx, cy); f.setLocalMatrix(m); p.shader = f; p.color = -1; c.drawCircle(cx, cy, r, p); p.shader = null }
        else { p.color = Hud.PANEL2; c.drawCircle(cx, cy, r, p); p.style = Paint.Style.STROKE; p.strokeWidth = u; p.color = Hud.BORDE; for (k in 1..5) c.drawCircle(cx, cy, r * (0.36f + k * 0.11f), p)
            p.style = Paint.Style.FILL; p.color = Hud.mezclar(color, Hud.FONDO, 0.25f); p.textSize = r * 0.42f; p.textAlign = Paint.Align.CENTER; c.save(); c.rotate(giro, cx, cy); c.drawText(letra, cx, cy + r * 0.15f, p); c.restore() }
        if (f != null) { p.color = Hud.FONDO; c.drawCircle(cx, cy, r * 0.1f, p); p.style = Paint.Style.STROKE; p.strokeWidth = 2 * u; p.color = Hud.mezclar(color, Hud.FONDO, 0.2f); c.drawCircle(cx, cy, r * 0.1f, p) }
        if (suena || vivo) ritmo.sigue(this, 16L)
    }

    private var x0 = 0f; private var y0 = 0f; private var eje = 0; private var v: VelocityTracker? = null; private val roce = ViewConfiguration.get(ctx).scaledTouchSlop
    @android.annotation.SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(e: MotionEvent): Boolean = gesto(e, true)
    /** [propio]: el dedo cayó en el disco. Alrededor también se desliza, pero un toque ahí no pausa. */
    fun gesto(e: MotionEvent, propio: Boolean): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; eje = 0; v = VelocityTracker.obtain(); parent.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> { v?.addMovement(e); val dx = e.rawX - x0; val dy = e.rawY - y0
                if (eje == 0 && maxOf(abs(dx), abs(dy)) > roce) eje = if (abs(dx) > abs(dy)) 1 else 2
                if (eje == 1) { translationX = dx * 0.8f; alpha = 1f - (abs(dx) / width).coerceAtMost(0.7f) } else if (eje == 2) alBajar(maxOf(0f, dy), false) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v?.computeCurrentVelocity(1000); val vx = v?.xVelocity ?: 0f; val vy = v?.yVelocity ?: 0f; v?.recycle(); v = null; val dx = e.rawX - x0; val dy = e.rawY - y0; val si = e.actionMasked == MotionEvent.ACTION_UP
                if (eje == 0) { if (si && propio) alTocar() } else if (eje == 2) alBajar(if (si && (dy > context.dp(140) || vy > 1400)) Float.MAX_VALUE else 0f, true)
                else if (eje == 1) { if (si && (abs(dx) > width * 0.25f || abs(vx) > 1100)) alLado(if (dx < 0) 1 else -1) else animate().translationX(0f).alpha(1f).setDuration(180).setInterpolator(DecelerateInterpolator()) } }
        }
        return true
    }
    /** La que se va sale por un lado y la nueva entra por el otro. */
    fun cambiar(hacia: Int, listo: () -> Unit) { val w = width * 0.8f; animate().translationX(-hacia * w).alpha(0f).setDuration(130).setInterpolator(DecelerateInterpolator()).withEndAction { listo(); translationX = hacia * w; animate().translationX(0f).alpha(1f).setDuration(220).setInterpolator(DecelerateInterpolator(1.8f)) } }
}

/** La pantalla grande de lo que suena. Se arma una vez y solo cambia lo que cambió: por eso no parpadea. */
@android.annotation.SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class Sonando(ctx: Context, private val cerrar: () -> Unit, private val aLista: (Cancion) -> Unit, private val opciones: (Cancion) -> Unit) : FrameLayout(ctx) {
    private val espectro = Espectro(); private val disco = Disco(ctx, espectro)
    private val titulo = linea("", 22f, Hud.TEXTO).apply { gravity = Gravity.CENTER; ellipsize = TextUtils.TruncateAt.MARQUEE; marqueeRepeatLimit = -1; isSelected = true; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }
    private val artista = linea("", 15f, Hud.SUAVE).apply { gravity = Gravity.CENTER }
    private val va = Hud.texto(ctx, "0:00", 13f, Hud.SUAVE); private val falta = Hud.texto(ctx, "0:00", 13f, Hud.SUAVE)
    private val barra = SeekBar(ctx).apply { contentDescription = "Avance de la canción"; setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, v: Int, mio: Boolean) { if (mio) va.text = AudioActivity.tiempo(v.toLong()) }
        override fun onStartTrackingTouch(s: SeekBar) { s.tag = true }
        override fun onStopTrackingTouch(s: SeekBar) { s.tag = null; Reproductor.actual?.irA(s.progress.toLong()) } }) }
    private val play: ImageButton = boton(R.drawable.i_tocar, "Reproducir", 34) { Reproductor.actual?.let { if (it.sonando) it.pausar() else it.seguir() } }
    private val azar: ImageButton = boton(R.drawable.i_aleatorio, "Aleatorio") { Reproductor.revolver(!Reproductor.aleatorio) }
    private val repite: ImageButton = boton(R.drawable.i_repetir, "Repetir") { Reproductor.repetir = when (Reproductor.repetir) { 0 -> 2; 2 -> 1; else -> 0 }; pon() }
    private val gusta: ImageButton = boton(R.drawable.i_corazon, "Me gusta") { Reproductor.cancion?.let { c -> Listas(ctx).use { it.gustar(c.id) }; pon(); latido() } }
    private val luna: ImageButton = boton(R.drawable.i_luna, "Apagar la música en un rato") { dormir() }
    private val cola = ListView(ctx).apply { divider = null; visibility = GONE; adapter = Cola(); isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(ctx.dp(24)) }
    private val verCola: ImageButton = boton(R.drawable.i_cola, "Lo que sigue") { cambiarCola(cola.visibility != VISIBLE) }
    private val fondo = Fondo(); private var cual = -1L; private var conFoto: Bitmap? = null; private var tinte = Hud.LINEA; private var hacia = 0

    init {
        background = fondo; isClickable = true; fitsSystemWindows = true
        setOnTouchListener { _, e -> disco.gesto(e, false) }
        val c = Hud.columna(ctx).apply { setPadding(dp(20), dp(4), dp(20), dp(18)) }; addView(c, MATCH_PARENT, MATCH_PARENT)
        c.addView(Hud.fila(ctx).apply { addView(Hud.botonIcono(ctx, R.drawable.i_entrar, "Regresar a tus canciones") { cerrar() }.apply { rotation = 90f }); addView(Hud.texto(ctx, "Sonando", 15f, Hud.SUAVE).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.botonIcono(ctx, R.drawable.i_mas, "Más opciones") { Reproductor.cancion?.let(opciones) }) })
        c.addView(FrameLayout(ctx).apply { addView(disco, MATCH_PARENT, MATCH_PARENT); addView(cola, MATCH_PARENT, MATCH_PARENT) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        c.addView(titulo, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) }); c.addView(artista, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(2) })
        c.addView(Hud.fila(ctx).apply { gravity = Gravity.CENTER; for ((v, f) in listOf(gusta to 1f, verCola to 1f, boton(R.drawable.i_agregar, "Agregar a una lista") { Reproductor.cancion?.let(aLista) } to 1f, luna to 1f)) addView(v, LinearLayout.LayoutParams(0, dp(48), f)) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        c.addView(barra, LinearLayout.LayoutParams(MATCH_PARENT, dp(36)).apply { topMargin = dp(4) })
        c.addView(Hud.fila(ctx).apply { setPadding(dp(14), 0, dp(14), 0); addView(va, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(falta) })
        c.addView(Hud.fila(ctx).apply { gravity = Gravity.CENTER
            addView(azar, LinearLayout.LayoutParams(0, dp(56), 1f)); addView(boton(R.drawable.i_previa, "Anterior", 28) { mover(-1) }, LinearLayout.LayoutParams(0, dp(56), 1f))
            addView(play, LinearLayout.LayoutParams(dp(76), dp(76)).apply { marginStart = dp(6); marginEnd = dp(6) })
            addView(boton(R.drawable.i_sigue, "Siguiente", 28) { mover(1) }, LinearLayout.LayoutParams(0, dp(56), 1f)); addView(repite, LinearLayout.LayoutParams(0, dp(56), 1f))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        disco.alLado = { mover(it) }; disco.alTocar = { play.performClick() }
        disco.alBajar = { y, fin -> if (!fin) { translationY = y; alpha = 1f - (y / height).coerceAtMost(0.5f) } else if (y == Float.MAX_VALUE) cerrar() else animate().translationY(0f).alpha(1f).setDuration(180) }
    }
    private fun dp(v: Int) = context.dp(v)
    private fun linea(t: String, tam: Float, color: Int) = Hud.texto(context, t, tam, color).apply { maxLines = 1; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }
    private fun boton(i: Int, dice: String, tam: Int = 24, f: () -> Unit): ImageButton = Hud.botonIcono(context, i, dice, Hud.TEXTO, f).apply { scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE; val m = (context.dp(if (tam > 30) 76 else if (tam > 24) 56 else 48) - context.dp(tam)) / 2; setPadding(0, m, 0, m) }
    private fun pinta(b: ImageButton, si: Boolean) { b.imageTintList = ColorStateList.valueOf(if (si) tinte else Hud.SUAVE); b.isSelected = si }
    private fun latido() { gusta.animate().scaleX(1.3f).scaleY(1.3f).setDuration(110).withEndAction { gusta.animate().scaleX(1f).scaleY(1f).setDuration(180) } }
    private fun mover(d: Int) { hacia = d; Reproductor.actual?.let { if (d > 0) it.siguiente() else it.anterior() } }
    private fun cambiarCola(si: Boolean) { val (entra, sale) = if (si) cola to disco else disco to cola; if (si) { (cola.adapter as BaseAdapter).notifyDataSetChanged(); cola.setSelection(maxOf(0, Reproductor.indice - 1)) }
        entra.alpha = 0f; entra.visibility = VISIBLE; entra.animate().alpha(1f).setDuration(180); sale.animate().alpha(0f).setDuration(140).withEndAction { sale.visibility = GONE; sale.alpha = 1f }; pinta(verCola, si) }
    private fun dormir() { val o = listOf(0 to "No apagar", 15 to "En 15 minutos", 30 to "En 30 minutos", 45 to "En 45 minutos", 60 to "En una hora"); Hud.dialogo(context, "¿Apago la música en un rato?").setItems(o.map { it.second }.toTypedArray()) { _, i -> Reproductor.actual?.apagarEn(o[i].first); pon() }.show() }

    fun abrir() { visibility = VISIBLE; pon(); avance(); alpha = 0f; translationY = context.dp(120).toFloat(); animate().alpha(1f).translationY(0f).setDuration(240).setInterpolator(DecelerateInterpolator(1.8f)).withEndAction(null) }
    fun esconder() { espectro.soltar(); disco.suena = false; animate().alpha(0f).translationY(context.dp(160).toFloat()).setDuration(170).setInterpolator(DecelerateInterpolator()).withEndAction { visibility = GONE; if (cola.visibility == VISIBLE) { cola.visibility = GONE; disco.visibility = VISIBLE; disco.alpha = 1f; pinta(verCola, false) } } }
    fun parar() { espectro.soltar(); disco.suena = false }

    /** Pone lo que cambió: la canción, la carátula, los botones. */
    fun pon() {
        val r = Reproductor.actual; val c = Reproductor.cancion; if (r == null || c == null) return cerrar()
        val nueva = c.id != cual; val foto = r.caratula
        val cuerpo = { titulo.text = c.titulo; artista.text = c.artista.ifBlank { "Sin artista" }; disco.poner(foto, c.titulo); conFoto = foto }
        if (nueva) { val primera = cual == -1L; cual = c.id; barra.max = c.duracion.toInt().coerceAtLeast(1); falta.text = AudioActivity.tiempo(c.duracion); if (primera) cuerpo() else { disco.cambiar(if (hacia == 0) 1 else hacia, cuerpo); hacia = 0 }; (cola.adapter as BaseAdapter).notifyDataSetChanged() } else if (foto !== conFoto) { disco.poner(foto, c.titulo); conFoto = foto }
        val t = r.tinte ?: Hud.LINEA; if (t != tinte || nueva) { tinte = t; disco.color = t; fondo.va(t); barra.progressTintList = ColorStateList.valueOf(t); barra.thumbTintList = ColorStateList.valueOf(Hud.mezclar(t, -1, 0.35f)); play.background = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Hud.TEXTO), Hud.Redondo(t), null); play.imageTintList = ColorStateList.valueOf(Hud.FONDO) }
        val s = r.sonando; play.setImageResource(if (s) R.drawable.i_pausa else R.drawable.i_tocar); play.contentDescription = if (s) "Pausa" else "Reproducir"
        if (visibility == VISIBLE) { disco.suena = s; if (s) espectro.oir(r.sesionDeAudio) }
        pinta(azar, Reproductor.aleatorio); azar.contentDescription = if (Reproductor.aleatorio) "Aleatorio, encendido" else "Aleatorio, apagado"
        repite.setImageResource(if (Reproductor.repetir == 1) R.drawable.i_repetir1 else R.drawable.i_repetir); pinta(repite, Reproductor.repetir > 0); repite.contentDescription = listOf("Repetir, apagado", "Repite esta canción", "Repite toda la lista")[Reproductor.repetir]
        val me = Listas(context).use { it.gusta(c.id) }; gusta.setImageResource(if (me) R.drawable.i_corazonlleno else R.drawable.i_corazon); gusta.imageTintList = ColorStateList.valueOf(if (me) Hud.ROSA else Hud.SUAVE); gusta.contentDescription = if (me) "Ya no me gusta" else "Me gusta"
        pinta(luna, Reproductor.apagaA > 0); luna.contentDescription = if (Reproductor.apagaA > 0) "Se apaga en un rato. Toca para cambiarlo." else "Apagar la música en un rato"
    }
    fun avance() { val r = Reproductor.actual ?: return; if (barra.tag == null) { val x = r.posicion; barra.progress = x.toInt(); va.text = AudioActivity.tiempo(x) } }

    /** Un resplandor del color de la carátula que baja desde arriba. */
    private inner class Fondo : android.graphics.drawable.Drawable() {
        private val p = Paint(); private var de = Hud.LINEA; private var a = Hud.LINEA; private var t = 1f
        fun va(c: Int) { de = Hud.mezclar(de, a, t); a = c; android.animation.ValueAnimator.ofFloat(0f, 1f).apply { duration = 420; addUpdateListener { t = it.animatedValue as Float; invalidateSelf() }; start() } }
        override fun draw(c: Canvas) { val b = bounds; p.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.top + b.height() * 0.75f, Hud.mezclar(Hud.mezclar(de, a, t), Hud.FONDO, 0.74f), Hud.FONDO, Shader.TileMode.CLAMP); c.drawRect(b, p) }
        override fun setAlpha(x: Int) = Unit
        override fun setColorFilter(f: android.graphics.ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
    }
    /** Lo que sigue: tocar una la pone, y la que suena se ve del color del disco. */
    private inner class Cola : BaseAdapter() {
        override fun getCount() = Reproductor.cola.size
        override fun getItem(i: Int) = Reproductor.cola[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, g: android.view.ViewGroup): View {
            val f = v as? LinearLayout ?: Hud.fila(context).apply { setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(8)); minimumHeight = context.dp(56); addView(Hud.columna(context).apply { addView(linea("", 16f, Hud.TEXTO)); addView(linea("", 13f, Hud.SUAVE)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.texto(context, "", 13f, Hud.TENUE)) }
            val c = Reproductor.cola.getOrNull(i) ?: return f; val t = f.getChildAt(0) as LinearLayout; val si = i == Reproductor.indice
            (t.getChildAt(0) as TextView).apply { text = c.titulo; setTextColor(if (si) tinte else if (i < Reproductor.indice) Hud.SUAVE else Hud.TEXTO) }; (t.getChildAt(1) as TextView).text = c.artista.ifBlank { "Sin artista" }; (f.getChildAt(1) as TextView).text = AudioActivity.tiempo(c.duracion)
            f.setOnClickListener { hacia = if (i > Reproductor.indice) 1 else -1; Reproductor.actual?.irAIndice(i) }; f.contentDescription = "${c.nombre}${if (si) ", sonando" else ""}"; return f
        }
    }
}
