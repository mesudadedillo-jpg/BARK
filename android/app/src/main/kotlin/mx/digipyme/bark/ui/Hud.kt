package mx.digipyme.bark.ui

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import mx.digipyme.bark.R

/** Las piezas con las que se arman todas las pantallas, con los colores y medidas de Estilo.kt: placa oscura, línea fina y texto claro. Lo único que brilla fuerte es el núcleo. */
object Hud {
    const val FONDO = Estilo.NEGRO
    const val PANEL = Estilo.PANEL
    const val PANEL2 = Estilo.ALTO
    const val CONTROL = Estilo.CONTROL
    const val BORDE = Estilo.BORDE
    const val BORDE_FUERTE = Estilo.BORDE_FUERTE
    /** El cyan: lo que se puede tocar o está elegido. */
    const val LINEA = Estilo.REPOSO
    const val LINEA_SUAVE = 0xFF0B4A66.toInt()
    const val TEXTO = Estilo.TEXTO
    const val SUAVE = Estilo.SUAVE
    const val TENUE = Estilo.TENUE
    const val ACENTO = 0xFF7DE6FF.toInt()
    /** El morado: solo mientras Bark piensa, o para pedirle algo a la IA. */
    const val ACENTO2 = Estilo.PENSANDO
    /** El rojo: solo para borrar, para las fallas y para el puntero de presentar. */
    const val ROSA = Estilo.PELIGRO
    const val AMBAR = Estilo.OJO
    const val VERDE = Estilo.BIEN
    val FUERTE: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val TECNICA: Typeface = Typeface.create("sans-serif-condensed-medium", Typeface.NORMAL)

    fun mezclar(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun c(d: Int): Int { val x = a shr d and 255; val y = b shr d and 255; return (x + (y - x) * k).toInt() shl d }
        return (255 shl 24) or c(16) or c(8) or c(0)
    }

    fun Context.dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
    fun Context.dp(v: Float) = v * resources.displayMetrics.density

    /**
     * La placa: la firma de Bark. Lleva cortadas la esquina de arriba a la izquierda y la de abajo a la derecha, relleno parejo, una orilla fina y un trazo en cada corte.
     * [luz]: el color de ese trazo. Metal para lo quieto, cyan para lo que se toca o está elegido.
     */
    class Bisel(private val relleno: Int, private val borde: Int, private val d: Float, private val luz: Int = Estilo.METAL, private val corte: Float = Estilo.CORTE_CONTROL) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val f = Path(); private var c = 0f
        override fun onBoundsChange(b: Rect) {
            val m = d / 2; val x = b.left + m; val y = b.top + m; val w = b.right - m; val h = b.bottom - m; c = minOf(corte * d, b.height() / 3f, b.width() / 3f)
            f.reset(); f.moveTo(x, y + c); f.lineTo(x + c, y); f.lineTo(w, y); f.lineTo(w, h - c); f.lineTo(w - c, h); f.lineTo(x, h); f.close()
        }
        override fun draw(q: Canvas) {
            if (relleno ushr 24 != 0) { p.style = Paint.Style.FILL; p.color = relleno; q.drawPath(f, p) }
            p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = borde; if (borde ushr 24 != 0) q.drawPath(f, p)
            val z = if (luz == 0) Estilo.METAL else luz; val b = bounds; val m = d * 0.8f; p.color = z; p.strokeWidth = 1.6f * d
            q.drawLine(b.left + m, b.top + c + m / 2, b.left + c + m / 2, b.top + m, p); q.drawLine(b.right - c - m / 2, b.bottom - m, b.right - m, b.bottom - c - m / 2, p)
        }
        override fun getOutline(o: android.graphics.Outline) { if (android.os.Build.VERSION.SDK_INT >= 30) o.setPath(f) else super.getOutline(o) }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** El fondo del encabezado: negro, con una pista de circuito abajo que termina en su nodo. */
    class Barra(private val d: Float) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) { val b = bounds; p.style = Paint.Style.FILL; p.color = FONDO; c.drawRect(b, p); circuito(c, p, b.left + 16 * d, b.right - 16 * d, b.bottom - 5 * d, d) }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
    }
    /** La línea de circuito: separa grupos. Nunca va detrás de un texto. */
    fun circuito(c: Canvas, p: Paint, x0: Float, x1: Float, y: Float, d: Float, color: Int = BORDE) {
        val q = x0 + (x1 - x0) * 0.42f; val s = 4 * d; val r = 2.2f * d; p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = color; p.strokeCap = Paint.Cap.ROUND
        c.drawLine(x0, y - s, q, y - s, p); c.drawLine(q, y - s, q + s, y, p); c.drawLine(q + s, y, x1 - 2 * r, y, p); c.drawCircle(x1 - r, y, r, p); p.strokeCap = Paint.Cap.BUTT
    }
    class Circuito(private val d: Float) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) = circuito(c, p, bounds.left.toFloat(), bounds.right.toFloat(), bounds.exactCenterY() + 2 * d, d)
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Lo único redondo aparte del núcleo: tocar música y el micrófono grande. Lleva alrededor el aro de cinco tramos. */
    class Redondo(private val color: Int) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val o = RectF()
        override fun draw(c: Canvas) { val r = minOf(bounds.width(), bounds.height()) / 2f; val x = bounds.exactCenterX(); val y = bounds.exactCenterY()
            p.style = Paint.Style.FILL; p.color = color; c.drawCircle(x, y, r * 0.80f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.055f; p.color = mezclar(color, FONDO, 0.45f); o.set(x - r * 0.94f, y - r * 0.94f, x + r * 0.94f, y + r * 0.94f); for (k in 0..4) c.drawArc(o, k * 72f - 86, 64f, false, p) }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    fun texto(ctx: Context, t: CharSequence, tam: Float = 15f, color: Int = TEXTO, tecnica: Boolean = false) = TextView(ctx).apply {
        text = t; textSize = tam; setTextColor(color); if (tecnica) { typeface = TECNICA }; setLineSpacing(0f, 1.15f)
    }

    /** [color]: verde es «lo principal de aquí» y sale en cyan lleno; rojo es borrar o parar; morado, pedirle algo a la IA; lo demás, una placa. */
    fun boton(ctx: Context, t: String, color: Int = LINEA, alTocar: () -> Unit) = Button(ctx, null, 0).apply {
        text = t; isAllCaps = false; textSize = 15f; typeface = FUERTE; gravity = Gravity.CENTER; vestir(this, color)
        minHeight = ctx.dp(48); minWidth = ctx.dp(72); setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8)); isClickable = true; isFocusable = true
        setOnClickListener { alTocar() }
    }.seHunde()
    /** Le pone a un botón los colores de lo que hace. */
    fun vestir(b: TextView, color: Int) {
        val d = b.context.dp(1f); val lleno = color == VERDE || color == ACENTO2; val vivo = if (color == VERDE) LINEA else color
        b.setTextColor(when { lleno -> Estilo.TINTA; color == ROSA -> ROSA; else -> TEXTO })
        b.background = RippleDrawable(ColorStateList.valueOf(if (lleno) 0x55FFFFFF else LINEA_SUAVE), when { lleno -> Bisel(vivo, vivo, d, vivo); color == ROSA -> Bisel(mezclar(ROSA, PANEL, 0.86f), mezclar(ROSA, PANEL, 0.5f), d, ROSA); else -> Bisel(CONTROL, BORDE_FUERTE, d, vivo) }, null)
    }

    fun columna(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun fila(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun panel(ctx: Context, titulo: String) = columna(ctx).apply {
        background = Bisel(PANEL, BORDE, ctx.dp(1f), corte = Estilo.CORTE_TARJETA); setPadding(ctx.dp(16), ctx.dp(14), ctx.dp(16), ctx.dp(16))
        if (titulo.isNotEmpty()) addView(texto(ctx, titulo, 16f).apply { typeface = FUERTE; accessibilityHeading() })
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = ctx.dp(12) }
    }

    // ------------------------------------------------------------ piezas que se repiten en todas las pantallas
    fun icono(ctx: Context, cual: Int, tam: Int = 24, color: Int = LINEA) = ImageView(ctx).apply { setImageResource(cual); imageTintList = ColorStateList.valueOf(color); layoutParams = LinearLayout.LayoutParams(ctx.dp(tam), ctx.dp(tam)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Un botón de puro icono. [dice] es lo que lee el teléfono en voz alta y lo que sale al dejarlo oprimido. */
    fun botonIcono(ctx: Context, cual: Int, dice: String, color: Int = TEXTO, alTocar: () -> Unit) = ImageButton(ctx).apply {
        setImageResource(cual); imageTintList = ColorStateList.valueOf(color); contentDescription = dice; tooltipText = dice; layoutParams = LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(48))
        background = RippleDrawable(ColorStateList.valueOf(LINEA_SUAVE), null, null); setOnClickListener { alTocar() }
    }

    /** El renglón de arriba, igual en todas: flecha para regresar, dónde estás y, a la derecha, lo que se puede hacer. */
    /** El cuadro para marcar que algo ya está hecho o elegido. */
    fun marca(ctx: Context, puesta: Boolean, dice: String, alTocar: () -> Unit) = botonIcono(ctx, 0, dice, LINEA, alTocar).apply { imageTintList = null; setImageDrawable(casilla(ctx, puesta)) }
    fun encabezado(ctx: Context, titulo: String, nota: String = "", atras: (() -> Unit)? = null, acciones: List<View> = emptyList()) = fila(ctx).apply {
        background = Barra(ctx.dp(1f)); minimumHeight = ctx.dp(62); setPadding(ctx.dp(if (atras == null) 16 else 4), 0, ctx.dp(4), ctx.dp(8))
        if (atras != null) addView(botonIcono(ctx, R.drawable.i_atras, "Regresar", alTocar = atras))
        addView(columna(ctx).apply {
            addView(texto(ctx, titulo, 20f, tecnica = true).apply { tag = "titulo"; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; accessibilityHeading() })
            addView(texto(ctx, nota, 13f, SUAVE).apply { tag = "nota"; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; visibility = if (nota.isEmpty()) View.GONE else View.VISIBLE })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dp(4); marginEnd = ctx.dp(8) })
        for (a in acciones) addView(a)
    }
    /** El signo de pregunta de cada herramienta: abre sus pasos. */
    fun ayuda(ctx: Context, tema: String) = botonIcono(ctx, R.drawable.i_guia, "Cómo se usa", SUAVE) { ctx.startActivity(Intent(ctx, GuiaActivity::class.java).putExtra("tema", tema)) }
    /** Acción de texto para el encabezado. */
    fun accion(ctx: Context, t: String, color: Int = LINEA, alTocar: () -> Unit) = boton(ctx, t, color, alTocar).apply { minHeight = ctx.dp(40); minimumHeight = ctx.dp(40); minWidth = ctx.dp(48); setPadding(ctx.dp(12), ctx.dp(4), ctx.dp(12), ctx.dp(4)); textSize = 14f; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = ctx.dp(4) } }

    /** Al tocar algo se hunde un poco y regresa: se siente que respondió, sin esperar a que abra. */
    private fun <T : View> T.seHunde(): T = apply {
        fun va(a: Float, ms: Long) = android.animation.AnimatorSet().apply { playTogether(android.animation.ObjectAnimator.ofFloat(this@seHunde, View.SCALE_X, a), android.animation.ObjectAnimator.ofFloat(this@seHunde, View.SCALE_Y, a)); duration = ms; interpolator = android.view.animation.DecelerateInterpolator() }
        stateListAnimator = android.animation.StateListAnimator().apply { addState(intArrayOf(android.R.attr.state_pressed), va(0.97f, 90)); addState(intArrayOf(), va(1f, 160)) }
    }
    private fun tocable(ctx: Context, relleno: Int = PANEL, borde: Int = BORDE, corte: Float = Estilo.CORTE_CONTROL) = RippleDrawable(ColorStateList.valueOf(LINEA_SUAVE), Bisel(relleno, borde, ctx.dp(1f), corte = corte), null)

    /** Un renglón grande que se toca completo: icono, nombre, para qué sirve y la flecha de que lleva a otro lado. */
    fun renglon(ctx: Context, titulo: String, nota: String = "", icono: Int = 0, colorNota: Int = SUAVE, relleno: Int = PANEL, alTocar: () -> Unit) = fila(ctx).apply {
        background = tocable(ctx, relleno); setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(10), ctx.dp(10)); minimumHeight = ctx.dp(60); isClickable = true; isFocusable = true
        if (icono != 0) addView(icono(ctx, icono), LinearLayout.LayoutParams(ctx.dp(24), ctx.dp(24)).apply { marginStart = ctx.dp(2); marginEnd = ctx.dp(16) })
        addView(columna(ctx).apply { addView(texto(ctx, titulo, 16f)); if (nota.isNotBlank()) addView(texto(ctx, nota, 13f, colorNota)) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(icono(ctx, R.drawable.i_entrar, 20, TENUE)); setOnClickListener { alTocar() }
    }.seHunde()

    /** La barra que abre todas las herramientas: se lee de lejos y se distingue de los botones. */
    fun barraHerramientas(ctx: Context, titulo: String, nota: String, flecha: View, alTocar: () -> Unit) = fila(ctx).apply {
        background = RippleDrawable(ColorStateList.valueOf(LINEA_SUAVE), Bisel(PANEL2, BORDE_FUERTE, ctx.dp(1f), LINEA), null); setPadding(ctx.dp(14), ctx.dp(8), ctx.dp(12), ctx.dp(8)); minimumHeight = ctx.dp(52); isClickable = true; isFocusable = true
        addView(icono(ctx, R.drawable.i_opciones, 22).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = ctx.dp(12) })
        addView(texto(ctx, titulo, 17f).apply { typeface = FUERTE }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(texto(ctx, nota, 13f, SUAVE).apply { gravity = Gravity.END; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dp(10); marginEnd = ctx.dp(8) })
        addView(flecha); contentDescription = "$titulo. Toca para ver todo lo que hago."; setOnClickListener { alTocar() }
    }.seHunde()

    /** Un cuadro con icono y nombre, para ver de un vistazo lo que hay. */
    fun cuadro(ctx: Context, titulo: String, icono: Int, alTocar: () -> Unit) = columna(ctx).apply {
        background = tocable(ctx, corte = Estilo.CORTE_TARJETA); gravity = Gravity.CENTER; setPadding(ctx.dp(4), ctx.dp(8), ctx.dp(4), ctx.dp(7)); minimumHeight = ctx.dp(84); isClickable = true; isFocusable = true
        addView(icono(ctx, icono, 26)); addView(texto(ctx, titulo, 13f).apply { gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(0f, 1f) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(5) })
        contentDescription = titulo; setOnClickListener { alTocar() }
    }.seHunde()

    /** Renglones de [porFila] vistas del mismo ancho y alto, para que en una pantalla angosta no se salga nada. */
    fun rejilla(ctx: Context, vistas: List<View>, porFila: Int = 2, hueco: Int = 8) = columna(ctx).apply {
        vistas.chunked(porFila).forEachIndexed { i, f -> addView(fila(ctx).apply {
            f.forEachIndexed { k, v -> addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { if (k > 0) marginStart = ctx.dp(hueco) }) }
            repeat(porFila - f.size) { addView(View(ctx), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = ctx.dp(hueco) }) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (i > 0) topMargin = ctx.dp(hueco) }) }
    }

    /** Un botón que se queda marcado: la opción elegida. */
    /** El fondo de lo elegido, en opciones, días y fechas. */
    val ELEGIDO = mezclar(LINEA, PANEL, 0.84f)
    fun opcion(ctx: Context, t: String, elegida: Boolean, alTocar: () -> Unit) = boton(ctx, t, LINEA, alTocar).apply { isSelected = elegida; background = RippleDrawable(ColorStateList.valueOf(LINEA_SUAVE), if (elegida) Bisel(ELEGIDO, LINEA, ctx.dp(1f), LINEA, Estilo.CORTE_CHICO + 1) else Bisel(PANEL, BORDE, ctx.dp(1f), BORDE, Estilo.CORTE_CHICO + 1), null); setTextColor(if (elegida) Estilo.REPOSO_CLARO else SUAVE); if (elegida) contentDescription = "$t, elegido"; minWidth = 0; minimumWidth = 0; textSize = 14f; setPadding(ctx.dp(6), ctx.dp(8), ctx.dp(6), ctx.dp(8)) }

    /** Pestañas parejas, con una raya bajo la que estás viendo. */
    fun pestanas(ctx: Context, l: List<Pair<String, String>>, elegida: String, alTocar: (String) -> Unit) = fila(ctx).apply {
        setBackgroundColor(FONDO)
        for ((id, t) in l) addView(columna(ctx).apply {
            val si = id == elegida; isClickable = true; isFocusable = true; isSelected = si; contentDescription = if (si) "$t, elegido" else t; background = RippleDrawable(ColorStateList.valueOf(LINEA_SUAVE), null, null); setOnClickListener { alTocar(id) }
            addView(texto(ctx, t, 14f, if (si) TEXTO else SUAVE).apply { gravity = Gravity.CENTER; maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP); if (si) typeface = FUERTE }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(46)))
            addView(View(ctx).apply { setBackgroundColor(if (si) LINEA else BORDE) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(if (si) 3 else 1)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, t.length + 4f))
    }

    /** Título de un grupo de renglones. */
    fun grupo(ctx: Context, t: String) = texto(ctx, t, 16f).apply { typeface = FUERTE; setPadding(ctx.dp(2), ctx.dp(18), 0, ctx.dp(4)); accessibilityHeading() }

    /** Algo que se encontró o se pregunta, con sus botones. Se ve igual aquí que encima de otras apps. */
    fun carta(ctx: Context, x: mx.digipyme.bark.Centro.Tarjeta, seleccionable: Boolean = true) = columna(ctx).apply {
        background = Bisel(PANEL2, BORDE_FUERTE, ctx.dp(1f), corte = Estilo.CORTE_TARJETA); setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(12), ctx.dp(10))
        addView(fila(ctx).apply {
            if (x.icono != 0) addView(icono(ctx, x.icono, 22), LinearLayout.LayoutParams(ctx.dp(22), ctx.dp(22)).apply { marginEnd = ctx.dp(10) })
            addView(columna(ctx).apply {
                addView(texto(ctx, x.titulo, 16f).apply { setTextIsSelectable(seleccionable); maxLines = 12; ellipsize = android.text.TextUtils.TruncateAt.END })
                if (x.nota.isNotBlank()) addView(texto(ctx, x.nota, 13f, SUAVE).apply { maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END })
                if (x.ojo.isNotBlank()) addView(texto(ctx, x.ojo, 13f, AMBAR))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        if (x.acciones.isNotEmpty()) agregar(android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(fila(ctx).apply { for ((t, f) in x.acciones) addView(accion(ctx, t) { f() }.apply { minHeight = ctx.dp(44); minimumHeight = ctx.dp(44) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = ctx.dp(8) }) }) }, 8)
    }

    fun campo(ctx: Context, pista: String, valor: String = "") = EditText(ctx).deBark().apply { setText(valor); hint = pista }

    /** El cuerpo de una pantalla que se desliza, debajo de un encabezado que no se mueve. */
    fun pantalla(ctx: Context, arriba: View, cuerpo: View, abajo: View? = null) = columna(ctx).apply {
        setBackgroundColor(FONDO); fitsSystemWindows = true; addView(arriba)
        addView(if (cuerpo is ScrollView || cuerpo is android.widget.ListView) cuerpo else ScrollView(ctx).apply { isFillViewport = true; addView(cuerpo) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)); abajo?.let { addView(it) }
    }

    /** Llegar desde el buscador: se desliza hasta lo que se buscaba y lo ilumina un momento. Se reconoce por lo que dice. */
    fun senalar(s: ScrollView, cual: String) {
        fun buscar(v: View): TextView? = if (v is TextView) v.takeIf { it.text.toString().removePrefix("✓ ").startsWith(cual) } else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { buscar(g.getChildAt(it)) } }
        val v = buscar(s) ?: return; val r = android.graphics.Rect(); v.getDrawingRect(r); s.offsetDescendantRectToMyCoords(v, r); s.scrollTo(0, maxOf(0, r.top - s.context.dp(96)))
        val luz = android.graphics.drawable.GradientDrawable().apply { setColor(LINEA); cornerRadius = s.context.dp(8f); setBounds(-s.context.dp(6), -s.context.dp(4), v.width + s.context.dp(6), v.height + s.context.dp(4)) }
        (v.parent as? ViewGroup)?.clipChildren = false; v.overlay.add(luz)
        android.animation.ValueAnimator.ofInt(110, 0, 110, 0).apply { duration = 1800; addUpdateListener { luz.alpha = it.animatedValue as Int }; addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) = v.overlay.remove(luz) }); start() }
    }

    private val SOLO_CIERRAN = setOf("Cerrar", "Entendido", "Aceptar", "Listo"); private val BORRA = Regex("^¿(Borro|Olvido|Quito)")
    fun dialogo(ctx: Context, titulo: String = ""): AlertDialog.Builder = object : AlertDialog.Builder(ctx, R.style.Dialogo) {
        override fun create(): AlertDialog = super.create().apply { window?.setBackgroundDrawable(android.graphics.drawable.InsetDrawable(Bisel(PANEL2, BORDE_FUERTE, ctx.dp(1f), LINEA, Estilo.CORTE_VENTANA), ctx.dp(16))) }
        override fun show(): AlertDialog = super.show().apply {
            findViewById<TextView>(ctx.resources.getIdentifier("alertTitle", "id", "android"))?.apply { typeface = TECNICA; textSize = Estilo.T_TITULO; setTextColor(TEXTO) }
            for (n in listOf(AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL, AlertDialog.BUTTON_POSITIVE)) getButton(n)?.let { b ->
                b.setTextColor(LINEA); b.minHeight = ctx.dp(44); b.minimumHeight = ctx.dp(44); b.setLineSpacing(0f, 1f) // Android le suma aire abajo a la letra y la sube del centro
                (b.layoutParams as? ViewGroup.MarginLayoutParams)?.let { m -> m.topMargin = ctx.dp(8); m.bottomMargin = ctx.dp(6); if (n == AlertDialog.BUTTON_POSITIVE) { m.marginStart = ctx.dp(10); m.marginEnd = ctx.dp(6) }; b.layoutParams = m }
            }
            (getButton(AlertDialog.BUTTON_POSITIVE)?.parent as? View)?.let { v -> v.layoutParams = v.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT } }
            // El que hace la acción va sólido, y en rojo si lo que hace es borrar. El que solo cierra se queda como texto.
            val si = getButton(AlertDialog.BUTTON_POSITIVE) ?: return@apply; val dice = si.text.toString(); val pregunta = (findViewById<TextView>(android.R.id.message)?.text ?: "").toString()
            if (dice !in SOLO_CIERRAN) {
                vestir(si, if (dice.startsWith("Borrar") || dice == "Quitar" || dice == "Sí" && BORRA.containsMatchIn(pregunta)) ROSA else VERDE); si.setPadding(ctx.dp(18), ctx.dp(8), ctx.dp(18), ctx.dp(8))
            }
        }
    }.apply { if (titulo.isNotEmpty()) setTitle(titulo) }

    private fun View.accessibilityHeading() { isAccessibilityHeading = true }

    fun ViewGroup.agregar(v: View, arriba: Int = 8, ancho: Int = ViewGroup.LayoutParams.MATCH_PARENT): View {
        addView(v, LinearLayout.LayoutParams(ancho, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(arriba) }); return v
    }
}
