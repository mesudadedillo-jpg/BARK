package mx.digipyme.bark.encima

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.RoundedCorner
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Centro
import mx.digipyme.bark.Estado
import mx.digipyme.bark.R
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.sistema
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.OrbeView
import kotlin.math.min
import kotlin.math.sin

/** El contorno azul alrededor de la pantalla: dice que Bark está atento a lo que ves. Late con tu voz y con la suya, y no estorba al tocar. */
class Contorno(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val o = RectF(); private val m = Matrix(); private var luz: SweepGradient? = null
    private var nivel = 0f; private val ritmo = mx.digipyme.bark.ui.Ritmo(); private val t0 = SystemClock.uptimeMillis()
    /** Lo que encontró en la pantalla (un código), para rodearlo también. */
    var marcas: List<IntArray> = emptyList(); set(v) { field = v; invalidate() }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { luz = SweepGradient(w / 2f, h / 2f, intArrayOf(Hud.LINEA, AZUL, Hud.ACENTO2, AZUL, Hud.ACENTO, AZUL, Hud.LINEA), null) }

    private fun esquina(): Float { if (Build.VERSION.SDK_INT >= 31) rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.let { return it.radius.toFloat() }; return context.dp(26f) }

    override fun onDraw(c: Canvas) {
        val t = (SystemClock.uptimeMillis() - t0) / 1000f; val d = context.dp(1f); val e = Centro.estado
        val meta = Centro.nivel; nivel += (meta - nivel) * if (meta > nivel) 0.5f else 0.14f
        val viva = when (e) { Estado.ESCUCHANDO, Estado.HABLANDO, Estado.PENSANDO, Estado.CARGANDO -> 1f; else -> 0.6f }
        val entra = min(1f, t / 0.45f); val aire = 0.5f + 0.5f * sin(t * 2.2f)
        m.setRotate(t * (if (e == Estado.PENSANDO || e == Estado.CARGANDO) 170f else 46f) % 360f, width / 2f, height / 2f); luz?.setLocalMatrix(m); p.shader = luz
        val r = esquina()
        // Varios trazos cada vez más anchos y transparentes hacen el resplandor sin efectos pesados.
        for (k in 5 downTo 0) {
            val g = d * (2.5f + k * (3.2f + 4.5f * nivel + 1.4f * aire)) * entra; p.strokeWidth = g; p.alpha = (255 * viva * if (k == 0) 1f else 0.17f - 0.022f * k).toInt()
            o.set(g / 2, g / 2, width - g / 2, height - g / 2); c.drawRoundRect(o, r, r, p)
        }
        for (b in marcas) { p.strokeWidth = 3 * d; p.alpha = (150 + 105 * aire).toInt(); o.set(b[0].toFloat(), b[1].toFloat(), b[2].toFloat(), b[3].toFloat()); c.drawRoundRect(o, 14 * d, 14 * d, p); p.strokeWidth = 9 * d; p.alpha = 50; c.drawRoundRect(o, 14 * d, 14 * d, p) }
        ritmo.sigue(this, if (viva == 1f) 16L else 33L)
    }
    private companion object { const val AZUL = 0xFF2A7BFF.toInt() }
}

/** Un cuerpo que se desliza, pero no pasa de cierta altura. */
private class Rollo(ctx: Context, private val tope: () -> Int) : ScrollView(ctx) { override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(tope(), MeasureSpec.AT_MOST)) }

/**
 * Lo que sale abajo, encima de cualquier app. Chico: una sola línea mientras atiende lo que dijiste con «Bark».
 * Completo: pregunta qué necesitas, con botones para lo más útil de esa pantalla y un campo para escribir.
 */
class Capa(private val ctx: Context, private val casa: Encima.Casa) : Centro.Oyente {
    val contorno = Contorno(ctx)
    private val ajustes = Ajustes(ctx); private val reloj = Handler(Looper.getMainLooper())
    private val orbe = OrbeView(ctx, true).apply { contentDescription = "Hablar"; setOnClickListener { hablar() } }
    private val estado = Hud.texto(ctx, "", 12f, Hud.LINEA, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private val linea = Hud.texto(ctx, "", 17f).apply { typeface = Hud.FUERTE; maxLines = 3; ellipsize = TextUtils.TruncateAt.END }
    private val respuesta = Hud.texto(ctx, "", 16f).apply { setPadding(0, ctx.dp(6), 0, ctx.dp(4)) }
    private val cartas = Hud.columna(ctx)
    private val cuerpo = Rollo(ctx) { (ctx.resources.displayMetrics.heightPixels * if (casa.completo) 0.42f else 0.2f).toInt() }.apply { addView(Hud.columna(ctx).apply { addView(respuesta); addView(cartas) }); isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(ctx.dp(16)) }
    private val siNo = Hud.fila(ctx).apply {
        addView(Hud.boton(ctx, "Sí", Hud.VERDE) { pedir("sí") }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = ctx.dp(12) }); addView(Hud.boton(ctx, "No", Hud.ROSA) { pedir("no") }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }
    private val fichas = Hud.fila(ctx)
    private val tira = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(fichas) }
    private val campo = Hud.campo(ctx, "Escribe o háblame").apply { isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI }
    private val escribir = Hud.fila(ctx).apply {
        addView(campo, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.botonIcono(ctx, R.drawable.i_mic, "Hablar", Hud.LINEA) { hablar() }); addView(Hud.botonIcono(ctx, R.drawable.i_enviar, "Enviar", Hud.LINEA) { enviar() })
    }

    val panel: LinearLayout = object : LinearLayout(ctx) {
        override fun dispatchKeyEvent(e: KeyEvent): Boolean { if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) casa.cerrar(); return true }; return super.dispatchKeyEvent(e) }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); Centro.agregar(this@Capa) }
        override fun onDetachedFromWindow() { Centro.quitar(this@Capa); reloj.removeCallbacksAndMessages(null); super.onDetachedFromWindow() }
    }.apply {
        orientation = LinearLayout.VERTICAL; background = Hud.Bisel(Hud.PANEL, Hud.LINEA_SUAVE, ctx.dp(1f), Hud.LINEA, 14f); setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(8), ctx.dp(10)); elevation = ctx.dp(8f)
        addView(Hud.fila(ctx).apply {
            addView(orbe, LinearLayout.LayoutParams(ctx.dp(52), ctx.dp(52)))
            addView(Hud.columna(ctx).apply { addView(estado); addView(linea) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = ctx.dp(10); marginEnd = ctx.dp(4) })
            addView(Hud.botonIcono(ctx, R.drawable.i_cerrar, "Cerrar", Hud.SUAVE) { casa.cerrar() })
        })
        addView(cuerpo, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { marginEnd = ctx.dp(4) })
        agregar(siNo, 8); agregar(tira, 8); agregar(escribir, 8)
        setOnClickListener { if (!casa.completo) casa.crecer() }
    }

    init { campo.setOnEditorActionListener { _, a, _ -> if (a == EditorInfo.IME_ACTION_SEND) { enviar(); true } else false }; fichar(null); acomodar() }

    /** Cambia entre chico y completo. */
    fun acomodar() { val si = if (casa.completo) View.VISIBLE else View.GONE; tira.visibility = si; escribir.visibility = si; linea.maxLines = if (casa.completo) 3 else 2; cambio() }

    /** Los botones de abajo, según lo que se ve en la pantalla. */
    fun fichar(m: Mirada?) {
        fichas.removeAllViews()
        fun f(t: String, icono: Int, color: Int = Hud.LINEA, hacer: () -> Unit) = fichas.addView(Hud.accion(ctx, t, color, hacer).apply {
            minHeight = ctx.dp(44); minimumHeight = ctx.dp(44); ctx.getDrawable(icono)!!.mutate().let { d -> d.setTint(color); d.setBounds(0, 0, ctx.dp(18), ctx.dp(18)); setCompoundDrawables(d, null, null, null) }; compoundDrawablePadding = ctx.dp(6)
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = ctx.dp(8) })
        if (m != null) {
            if (m.codigos.isNotEmpty()) { contorno.marcas = m.codigos.mapNotNull { it.caja }; f(if (m.codigos.size == 1) "Leer el código" else "Leer ${m.codigos.size} códigos", R.drawable.i_escanear, Hud.VERDE) { pedir("lee el código QR de la pantalla") } }
            Hallazgos.codigo(m.texto)?.let { f("Copiar $it", R.drawable.i_copiar, Hud.VERDE) { pedir("copia el código de la pantalla") } }
            if (m.lectura.length > 60) f("Leer en voz alta", R.drawable.i_voz) { pedir("léeme la pantalla") }
            if (m.trozos.isNotEmpty()) f("Copiar texto", R.drawable.i_copiar) { pedir("copia el texto de la pantalla") }
        }
        f("Buscar", R.drawable.i_buscar) { campo.setText("busca "); campo.setSelection(campo.text.length); teclado() }
        f("Abrir una página", R.drawable.i_mundo) { campo.setText("abre la página de "); campo.setSelection(campo.text.length); teclado() }
        f("Anotar", R.drawable.i_nota) { campo.setText("anota "); campo.setSelection(campo.text.length); teclado() }
        f("Ver todo", R.drawable.i_guia) { casa.cerrar(); runCatching { ctx.startActivity(Intent(ctx, mx.digipyme.bark.ui.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    private fun teclado() { campo.requestFocus(); reloj.postDelayed({ ctx.sistema<InputMethodManager>().showSoftInput(campo, 0) }, 120) }
    private fun pedir(t: String) { ocultarTeclado(); ServicioBark.actual?.atender(t, null) ?: runCatching { ServicioBark.texto(ctx, t) } }
    private fun enviar() { val t = campo.text.toString().trim(); if (t.isNotEmpty()) { campo.text.clear(); pedir(t) } }
    private fun ocultarTeclado() { ctx.sistema<InputMethodManager>().hideSoftInputFromWindow(campo.windowToken, 0); campo.clearFocus() }
    private fun hablar() { ocultarTeclado(); if (!Encima.escuchar(ctx)) { Centro.responde("Sin el micrófono no te oigo, pero te leo."); teclado() } }

    private var pintadas: List<Centro.Tarjeta>? = null; private val irse = Runnable { if (!casa.completo) casa.cerrar() }
    private val olvidado = Runnable { if (casa.completo && !campo.hasFocus()) casa.cerrar() }
    override fun cambio() {
        val e = Centro.estado; val quieto = e == Estado.ESPERA || e == Estado.APAGADO || e == Estado.PAUSADO || e == Estado.OCUPADO
        estado.text = when { quieto && casa.completo -> "BARK"; else -> e.etiqueta }
        estado.setTextColor(when (e) { Estado.PENSANDO, Estado.CARGANDO -> Hud.ACENTO2; else -> Hud.LINEA })
        val r = Centro.respuesta; val hayPregunta = Centro.pregunta != null
        linea.text = when { Centro.dijiste.isNotBlank() -> "«${Centro.dijiste}»"; e == Estado.ESCUCHANDO -> "Te escucho…"; e == Estado.CARGANDO -> "Un momento…"; else -> SALUDO }
        fun View.si(v: Boolean) { visibility = if (v) View.VISIBLE else View.GONE }
        val dice = r.isNotBlank() && !(Centro.dijiste.isBlank() && r == SALUDO); respuesta.text = r; respuesta.si(dice)
        if (Centro.tarjetas !== pintadas) { pintadas = Centro.tarjetas; cartas.removeAllViews(); for (x in Centro.tarjetas) cartas.agregar(carta(x), 8); cuerpo.scrollTo(0, 0) }
        cuerpo.si(dice || Centro.tarjetas.isNotEmpty()); siNo.si(hayPregunta)
        if (!casa.completo && Centro.tarjetas.isNotEmpty()) { casa.crecer(); return }
        // Chico se va solo cuando ya contestó y te dio tiempo de leerlo.
        reloj.removeCallbacks(irse); reloj.removeCallbacks(olvidado)
        if (!casa.completo && quieto && !hayPregunta) reloj.postDelayed(irse, if (r.isBlank()) 350L else (if (ajustes.hablar) 2200L else 2500L + 45L * r.length).coerceAtMost(12_000L))
        else if (casa.completo && quieto) reloj.postDelayed(olvidado, OLVIDO)
    }

    private fun carta(x: Centro.Tarjeta) = Hud.columna(ctx).apply {
        background = Hud.Bisel(Hud.PANEL2, Hud.BORDE, ctx.dp(1f), 0); setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
        addView(Hud.fila(ctx).apply {
            if (x.icono != 0) addView(Hud.icono(ctx, x.icono, 22), LinearLayout.LayoutParams(ctx.dp(22), ctx.dp(22)).apply { marginEnd = ctx.dp(10) })
            addView(Hud.columna(ctx).apply {
                addView(Hud.texto(ctx, x.titulo, 16f).apply { setTextIsSelectable(casa.seleccionable); maxLines = 12; ellipsize = TextUtils.TruncateAt.END })
                if (x.nota.isNotBlank()) addView(Hud.texto(ctx, x.nota, 13f, Hud.SUAVE).apply { maxLines = 4; ellipsize = TextUtils.TruncateAt.END })
                if (x.ojo.isNotBlank()) addView(Hud.texto(ctx, x.ojo, 13f, Hud.AMBAR))
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        })
        if (x.acciones.isNotEmpty()) agregar(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(Hud.fila(ctx).apply { for ((t, f) in x.acciones) addView(Hud.accion(ctx, t, if (t == x.acciones.first().first) Hud.VERDE else Hud.LINEA) { f() }.apply { minHeight = ctx.dp(44); minimumHeight = ctx.dp(44) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = ctx.dp(8) }) }) }, 8)
    }

    companion object { const val SALUDO = "¿Qué necesitas?"; /** Olvidado y sin usar: se cierra solo para no gastar batería. */ private const val OLVIDO = 90_000L }
}
