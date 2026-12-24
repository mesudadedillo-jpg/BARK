package mx.digipyme.bark.medios

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.dp
import kotlin.math.min

/** La foto recortada sobre el fondo elegido. Un dedo repasa lo que falló; dos dedos acercan y mueven. */
class VistaRecorte(ctx: Context) : View(ctx) {
    enum class Pincel { NADA, BORRAR, REGRESAR }
    private class Trazo(val camino: Path, val ancho: Float, val borra: Boolean)

    private var foto: Bitmap? = null; private var base: Bitmap? = null; private var lienzo: Canvas? = null; private var capa: Bitmap? = null; private val trazos = ArrayList<Trazo>(); private var enCurso: Trazo? = null
    var pincel = Pincel.NADA; var grosor = 28f
    /** Lo que se ve detrás: null = cuadritos, que quiere decir transparente. */
    var detras: Bitmap? = null; set(v) { field = v; invalidate() }
    var color: Int? = null; set(v) { field = v; invalidate() }
    var alCambiar: () -> Unit = {}
    val editada get() = trazos.isNotEmpty()

    private val m = Matrix(); private val inversa = Matrix(); private var ajustada = false; private var ux = 0f; private var uy = 0f; private var dedos = 1
    private val filtro = Paint(Paint.FILTER_BITMAP_FLAG); private val cuadros = Paint()
    private val pinza = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() { override fun onScale(d: ScaleGestureDetector): Boolean { m.postScale(d.scaleFactor, d.scaleFactor, d.focusX, d.focusY); sujetar(); return true } })

    fun poner(original: Bitmap, recorte: Bitmap?) { foto = original; base = recorte; trazos.clear(); enCurso = null; ajustada = false; rehacer() }
    /** El recorte con lo que repasaste con el dedo. */
    fun resultado(): Bitmap? = capa ?: foto
    fun deshacer() { if (trazos.isNotEmpty()) { trazos.removeAt(trazos.size - 1); rehacer(); alCambiar() } }

    private fun rehacer() { capa = base?.copy(Bitmap.Config.ARGB_8888, true); lienzo = capa?.let { Canvas(it) }; trazos.forEach { pintar(it) }; invalidate() }
    private fun pintar(t: Trazo) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = t.ancho; maskFilter = BlurMaskFilter(t.ancho * 0.12f + 0.5f, BlurMaskFilter.Blur.NORMAL) }
        if (t.borra) p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) else p.shader = BitmapShader(foto!!, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        lienzo?.drawPath(t.camino, p)
    }

    private fun ajustar() { val f = foto ?: return; if (width == 0) return; val k = min(width.toFloat() / f.width, height.toFloat() / f.height) * 0.96f; m.setScale(k, k); m.postTranslate((width - f.width * k) / 2, (height - f.height * k) / 2); ajustada = true }
    /** Que la foto no se pierda fuera de la pantalla ni se haga diminuta. */
    private fun sujetar() {
        val f = foto ?: return; val r = RectF(0f, 0f, f.width.toFloat(), f.height.toFloat()); m.mapRect(r); val minimo = min(width.toFloat() / f.width, height.toFloat() / f.height) * 0.96f; val k = r.width() / f.width
        if (k < minimo) { ajustar(); invalidate(); return }; if (k > 12f * maxOf(minimo, 0.2f)) { val s = 12f * maxOf(minimo, 0.2f) / k; m.postScale(s, s, width / 2f, height / 2f); r.setEmpty(); r.set(0f, 0f, f.width.toFloat(), f.height.toFloat()); m.mapRect(r) }
        val dx = if (r.width() <= width) (width - r.width()) / 2 - r.left else if (r.left > 0) -r.left else if (r.right < width) width - r.right else 0f; val dy = if (r.height() <= height) (height - r.height()) / 2 - r.top else if (r.top > 0) -r.top else if (r.bottom < height) height - r.bottom else 0f
        m.postTranslate(dx, dy); invalidate()
    }
    override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { ajustar() }

    override fun onDraw(c: Canvas) {
        val f = foto ?: return; if (!ajustada) ajustar(); val r = RectF(0f, 0f, f.width.toFloat(), f.height.toFloat()); m.mapRect(r); val x = capa
        if (x == null) { c.drawBitmap(f, m, filtro); return }
        c.save(); c.clipRect(r); val d = detras; val k = color
        if (d != null) { val e = maxOf(r.width() / d.width, r.height() / d.height); val w = d.width * e; val h = d.height * e; c.drawBitmap(d, null, RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2), filtro) }
        else if (k != null) c.drawColor(k)
        else { val l = context.dp(10f); c.drawColor(0xFFCFD8DC.toInt()); cuadros.color = 0xFF9FB0B8.toInt(); var y = 0; while (r.top + y * l < r.bottom) { var i = y % 2; while (r.left + i * l < r.right) { c.drawRect(r.left + i * l, r.top + y * l, r.left + (i + 1) * l, r.top + (y + 1) * l, cuadros); i += 2 }; y++ } }
        c.drawBitmap(x, m, filtro)
        if (pincel == Pincel.REGRESAR) { filtro.alpha = 60; c.drawBitmap(f, m, filtro); filtro.alpha = 255 } // se asoma la foto original, para ver qué recuperar
        c.restore()
    }

    @SuppressLint("ClickableViewAccessibility") // lo mismo se puede hacer con los botones y con «Deshacer»
    override fun onTouchEvent(e: MotionEvent): Boolean {
        pinza.onTouchEvent(e); val f = foto ?: return false
        if (e.pointerCount > 1 || pinza.isInProgress) { if (dedos == 1 && enCurso != null) { enCurso = null; rehacer() }; dedos = 2 }
        var sx = 0f; var sy = 0f; for (i in 0 until e.pointerCount) { sx += e.getX(i); sy += e.getY(i) }; sx /= e.pointerCount; sy /= e.pointerCount
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dedos = 1; parent?.requestDisallowInterceptTouchEvent(true); if (pincel != Pincel.NADA && capa != null) { m.invert(inversa); val q = floatArrayOf(e.x, e.y); inversa.mapPoints(q); enCurso = Trazo(Path().apply { moveTo(q[0], q[1]); lineTo(q[0] + 0.1f, q[1]) }, inversa.mapRadius(context.dp(grosor)), pincel == Pincel.BORRAR).also { pintar(it) } } }
            MotionEvent.ACTION_MOVE -> { val t = enCurso
                if (dedos == 1 && t != null) { val q = FloatArray(2); val nuevo = Path(); val u = floatArrayOf(ux, uy); inversa.mapPoints(u); nuevo.moveTo(u[0], u[1]); for (i in 0 until e.historySize) { q[0] = e.getHistoricalX(i); q[1] = e.getHistoricalY(i); inversa.mapPoints(q); t.camino.lineTo(q[0], q[1]); nuevo.lineTo(q[0], q[1]) }; q[0] = e.x; q[1] = e.y; inversa.mapPoints(q); t.camino.lineTo(q[0], q[1]); nuevo.lineTo(q[0], q[1]); pintar(Trazo(nuevo, t.ancho, t.borra)); invalidate() }
                else if (dedos == 2 || pincel == Pincel.NADA) { m.postTranslate(sx - ux, sy - uy); sujetar() } }
            MotionEvent.ACTION_UP -> { enCurso?.let { trazos += it; alCambiar() }; enCurso = null; performClick() }
            MotionEvent.ACTION_CANCEL -> if (enCurso != null) { enCurso = null; rehacer() }
        }
        // Al subir o bajar un dedo cambia el centro: se toma de nuevo para que la foto no brinque.
        if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) { var a = 0f; var b = 0f; for (i in 0 until e.pointerCount) if (i != e.actionIndex) { a += e.getX(i); b += e.getY(i) }; sx = a / (e.pointerCount - 1); sy = b / (e.pointerCount - 1) }
        ux = sx; uy = sy; invalidate(); return f.width > 0
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
