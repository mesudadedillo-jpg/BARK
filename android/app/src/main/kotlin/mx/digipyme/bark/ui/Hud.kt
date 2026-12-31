package mx.digipyme.bark.ui

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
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

/** La misma paleta de interfaz/hud.py de la PC, y las piezas con las que se arman todas las pantallas. */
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
    val FUERTE: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val TECNICA: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    fun mezclar(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun c(d: Int): Int { val x = a shr d and 255; val y = b shr d and 255; return (x + (y - x) * k).toInt() shl d }
        return (255 shl 24) or c(16) or c(8) or c(0)
    }

    fun Context.dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
    fun Context.dp(v: Float) = v * resources.displayMetrics.density

    /**
     * Fondo de paneles, botones y campos: dos esquinas cortadas, el relleno que se apaga hacia abajo y un trazo de luz en los cortes, como los anillos del orbe.
     * [luz]: el color de ese trazo. 0 = sin luz, para lo que no se toca.
     */
    class Bisel(private val relleno: Int, private val borde: Int, private val d: Float, private val luz: Int = LINEA, private val corte: Float = 10f) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val f = Path(); private var fondo: Shader? = null; private var orilla: Shader? = null
        override fun onBoundsChange(b: Rect) {
            val x = b.left + d / 2; val y = b.top + d / 2; val w = b.right - d / 2; val h = b.bottom - d / 2; val c = minOf(corte * d, b.height() / 3f, b.width() / 3f)
            f.reset(); f.moveTo(x, y + c); f.lineTo(x + c, y); f.lineTo(w, y); f.lineTo(w, h - c); f.lineTo(w - c, h); f.lineTo(x, h); f.close()
            fondo = LinearGradient(0f, y, 0f, h, mezclar(relleno, if (luz == 0) relleno else luz, 0.05f), mezclar(relleno, FONDO, 0.35f), Shader.TileMode.CLAMP)
            orilla = LinearGradient(x, y, w, h, intArrayOf(if (luz == 0) borde else mezclar(luz, borde, 0.25f), borde, borde, if (luz == 0) borde else mezclar(luz, borde, 0.25f)), floatArrayOf(0f, 0.28f, 0.72f, 1f), Shader.TileMode.CLAMP)
        }
        override fun draw(c: Canvas) {
            p.style = Paint.Style.FILL; p.color = relleno; p.shader = fondo; c.drawPath(f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = d; p.shader = orilla; c.drawPath(f, p); p.shader = null
            if (luz == 0) return
            val b = bounds; val k = minOf(corte * d, b.height() / 3f, b.width() / 3f); p.color = luz; p.strokeWidth = 2 * d; p.strokeCap = Paint.Cap.ROUND
            c.drawLine(b.left + d, b.top + k, b.left + k, b.top + d, p); c.drawLine(b.right - k, b.bottom - d, b.right - d, b.bottom - k, p); p.strokeCap = Paint.Cap.BUTT
        }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** El fondo del encabezado: abajo, una línea de luz que se desvanece hacia la derecha. */
    class Barra(private val d: Float) : Drawable() {
        private val p = Paint(); private var luz: Shader? = null
        override fun onBoundsChange(b: Rect) { luz = LinearGradient(b.left.toFloat(), 0f, b.right.toFloat(), 0f, intArrayOf(LINEA, LINEA_SUAVE, BORDE), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP) }
        override fun draw(c: Canvas) {
            val b = bounds; p.shader = null; p.color = PANEL; c.drawRect(b, p)
            p.shader = luz; c.drawRect(b.left.toFloat(), b.bottom - 1.5f * d, b.right.toFloat(), b.bottom.toFloat(), p)
        }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
    }

    /** El anillo que rodea a los iconos: el mismo círculo con arcos del orbe, quieto para no gastar batería. */
    /** El botón redondo grande de tocar y pausar, con un anillo de luz. */
    class Redondo(private val color: Int) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) { val r = minOf(bounds.width(), bounds.height()) / 2f; val x = bounds.exactCenterX(); val y = bounds.exactCenterY()
            p.style = Paint.Style.FILL; p.shader = LinearGradient(0f, y - r, 0f, y + r, mezclar(color, -1, 0.25f), mezclar(color, FONDO, 0.25f), Shader.TileMode.CLAMP); c.drawCircle(x, y, r * 0.86f, p); p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.045f; p.color = mezclar(color, FONDO, 0.35f); c.drawCircle(x, y, r * 0.96f, p) }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
    class Anillo(private val color: Int, private val d: Float, private val giro: Float = 0f) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }; private val o = RectF()
        override fun draw(c: Canvas) {
            val r = minOf(bounds.width(), bounds.height()) / 2f - 1.5f * d; val x = bounds.exactCenterX(); val y = bounds.exactCenterY(); o.set(x - r, y - r, x + r, y + r)
            p.style = Paint.Style.FILL; p.color = mezclar(color, FONDO, 0.9f); c.drawCircle(x, y, r, p); p.style = Paint.Style.STROKE
            p.strokeWidth = d; p.color = mezclar(color, FONDO, 0.68f); c.drawCircle(x, y, r, p)
            p.strokeWidth = 2 * d; p.color = color; c.drawArc(o, giro + 200, 62f, false, p); p.color = mezclar(color, FONDO, 0.25f); c.drawArc(o, giro + 40, 34f, false, p)
            p.color = ROSA; c.drawArc(o, giro + 110, 9f, false, p)
        }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    fun texto(ctx: Context, t: CharSequence, tam: Float = 15f, color: Int = TEXTO, tecnica: Boolean = false) = TextView(ctx).apply {
        text = t; textSize = tam; setTextColor(color); if (tecnica) { typeface = TECNICA; letterSpacing = 0.08f }; setLineSpacing(0f, 1.15f)
    }

    fun boton(ctx: Context, t: String, color: Int = LINEA, alTocar: () -> Unit) = Button(ctx, null, 0).apply {
        text = t; isAllCaps = false; setTextColor(TEXTO); textSize = 15f; typeface = FUERTE; letterSpacing = 0.02f; gravity = Gravity.CENTER
        minHeight = ctx.dp(48); minWidth = ctx.dp(72); setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8)); isClickable = true; isFocusable = true
        background = RippleDrawable(ColorStateList.valueOf(mezclar(color, FONDO, 0.4f)), Bisel(mezclar(color, FONDO, 0.78f), mezclar(color, FONDO, 0.45f), ctx.dp(1f), color), null)
        setOnClickListener { alTocar() }
    }.seHunde()

    fun columna(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun fila(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun panel(ctx: Context, titulo: String) = columna(ctx).apply {
        background = Bisel(PANEL, BORDE, ctx.dp(1f), 0); setPadding(ctx.dp(16), ctx.dp(14), ctx.dp(16), ctx.dp(16))
        if (titulo.isNotEmpty()) addView(texto(ctx, titulo, 16f, LINEA).apply { typeface = FUERTE; accessibilityHeading() })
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
    fun encabezado(ctx: Context, titulo: String, nota: String = "", atras: (() -> Unit)? = null, acciones: List<View> = emptyList()) = fila(ctx).apply {
        background = Barra(ctx.dp(1f)); minimumHeight = ctx.dp(56); setPadding(ctx.dp(if (atras == null) 16 else 4), 0, ctx.dp(4), 0)
        if (atras != null) addView(botonIcono(ctx, R.drawable.i_atras, "Regresar", alTocar = atras))
        addView(columna(ctx).apply {
            addView(texto(ctx, titulo, 18f).apply { tag = "titulo"; typeface = FUERTE; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; accessibilityHeading() })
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
        stateListAnimator = android.animation.StateListAnimator().apply { addState(intArrayOf(android.R.attr.state_pressed), va(0.95f, 70)); addState(intArrayOf(), va(1f, 160)) }
    }
    private fun tocable(ctx: Context, relleno: Int = PANEL, borde: Int = BORDE) = RippleDrawable(ColorStateList.valueOf(LINEA_SUAVE), Bisel(relleno, borde, ctx.dp(1f)), null)

    /** Un renglón grande que se toca completo: icono, nombre, para qué sirve y la flecha de que lleva a otro lado. */
    fun renglon(ctx: Context, titulo: String, nota: String = "", icono: Int = 0, colorNota: Int = SUAVE, relleno: Int = PANEL, alTocar: () -> Unit) = fila(ctx).apply {
        background = tocable(ctx, relleno); setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(10), ctx.dp(10)); minimumHeight = ctx.dp(60); isClickable = true; isFocusable = true
        if (icono != 0) addView(icono(ctx, icono).apply { background = Anillo(LINEA, ctx.dp(1f), titulo.hashCode() % 360f); val m = ctx.dp(8); setPadding(m, m, m, m) }, LinearLayout.LayoutParams(ctx.dp(38), ctx.dp(38)).apply { marginEnd = ctx.dp(12) })
        addView(columna(ctx).apply { addView(texto(ctx, titulo, 16f)); if (nota.isNotBlank()) addView(texto(ctx, nota, 13f, colorNota)) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(icono(ctx, R.drawable.i_entrar, 20, TENUE)); setOnClickListener { alTocar() }
    }.seHunde()

    /** La barra que abre todas las herramientas: se lee de lejos y se distingue de los botones. */
    fun barraHerramientas(ctx: Context, titulo: String, nota: String, flecha: View, alTocar: () -> Unit) = fila(ctx).apply {
        background = RippleDrawable(ColorStateList.valueOf(LINEA_SUAVE), Bisel(mezclar(LINEA, FONDO, 0.8f), LINEA_SUAVE, ctx.dp(1f)), null); setPadding(ctx.dp(14), ctx.dp(8), ctx.dp(12), ctx.dp(8)); minimumHeight = ctx.dp(52); isClickable = true; isFocusable = true
        addView(icono(ctx, R.drawable.i_opciones, 22).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = ctx.dp(12) })
        addView(texto(ctx, titulo, 17f).apply { typeface = FUERTE }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(texto(ctx, nota, 13f, SUAVE).apply { gravity = Gravity.END; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dp(10); marginEnd = ctx.dp(8) })
        addView(flecha); contentDescription = "$titulo. Toca para ver todo lo que hago."; setOnClickListener { alTocar() }
    }.seHunde()

    /** Un cuadro con icono y nombre, para ver de un vistazo lo que hay. */
    fun cuadro(ctx: Context, titulo: String, icono: Int, alTocar: () -> Unit) = columna(ctx).apply {
        background = tocable(ctx); gravity = Gravity.CENTER; setPadding(ctx.dp(4), ctx.dp(8), ctx.dp(4), ctx.dp(7)); minimumHeight = ctx.dp(84); isClickable = true; isFocusable = true
        addView(icono(ctx, icono, 42).apply { background = Anillo(LINEA, ctx.dp(1f), titulo.hashCode() % 360f); val m = ctx.dp(10); setPadding(m, m, m, m) }); addView(texto(ctx, titulo, 13f).apply { gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(0f, 1f) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(5) })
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
    fun opcion(ctx: Context, t: String, elegida: Boolean, alTocar: () -> Unit) = boton(ctx, t, if (elegida) VERDE else LINEA_SUAVE, alTocar).apply { isSelected = elegida; if (elegida) contentDescription = "$t, elegido"; minWidth = 0; minimumWidth = 0; textSize = 14f; setPadding(ctx.dp(6), ctx.dp(8), ctx.dp(6), ctx.dp(8)) }

    /** Pestañas parejas, con una raya bajo la que estás viendo. */
    fun pestanas(ctx: Context, l: List<Pair<String, String>>, elegida: String, alTocar: (String) -> Unit) = fila(ctx).apply {
        setBackgroundColor(PANEL)
        for ((id, t) in l) addView(columna(ctx).apply {
            val si = id == elegida; isClickable = true; isFocusable = true; isSelected = si; contentDescription = if (si) "$t, elegido" else t; background = RippleDrawable(ColorStateList.valueOf(LINEA_SUAVE), null, null); setOnClickListener { alTocar(id) }
            addView(texto(ctx, t, 14f, if (si) TEXTO else SUAVE).apply { gravity = Gravity.CENTER; maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP); if (si) typeface = FUERTE }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(46)))
            addView(View(ctx).apply { setBackgroundColor(if (si) LINEA else BORDE) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(if (si) 3 else 1)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, t.length + 4f))
    }

    /** Título de un grupo de renglones. */
    fun grupo(ctx: Context, t: String) = texto(ctx, t, 14f, LINEA).apply { typeface = FUERTE; setPadding(ctx.dp(2), ctx.dp(18), 0, ctx.dp(2)); accessibilityHeading() }

    /** Algo que se encontró o se pregunta, con sus botones. Se ve igual aquí que encima de otras apps. */
    fun carta(ctx: Context, x: mx.digipyme.bark.Centro.Tarjeta, seleccionable: Boolean = true) = columna(ctx).apply {
        background = Bisel(PANEL2, BORDE, ctx.dp(1f), 0); setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
        addView(fila(ctx).apply {
            if (x.icono != 0) addView(icono(ctx, x.icono, 22), LinearLayout.LayoutParams(ctx.dp(22), ctx.dp(22)).apply { marginEnd = ctx.dp(10) })
            addView(columna(ctx).apply {
                addView(texto(ctx, x.titulo, 16f).apply { setTextIsSelectable(seleccionable); maxLines = 12; ellipsize = android.text.TextUtils.TruncateAt.END })
                if (x.nota.isNotBlank()) addView(texto(ctx, x.nota, 13f, SUAVE).apply { maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END })
                if (x.ojo.isNotBlank()) addView(texto(ctx, x.ojo, 13f, AMBAR))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        if (x.acciones.isNotEmpty()) agregar(android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(fila(ctx).apply { for ((t, f) in x.acciones) addView(accion(ctx, t, if (t == x.acciones.first().first) VERDE else LINEA) { f() }.apply { minHeight = ctx.dp(44); minimumHeight = ctx.dp(44) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = ctx.dp(8) }) }) }, 8)
    }

    fun campo(ctx: Context, pista: String, valor: String = "") = EditText(ctx).apply {
        setText(valor); hint = pista; setHintTextColor(TENUE); setTextColor(TEXTO); textSize = 16f; background = Bisel(PANEL2, LINEA_SUAVE, ctx.dp(1f)); setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(14), ctx.dp(12)); minimumHeight = ctx.dp(48)
    }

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

    fun dialogo(ctx: Context, titulo: String = ""): AlertDialog.Builder = object : AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert) {
        override fun create(): AlertDialog = super.create().apply { window?.setBackgroundDrawable(android.graphics.drawable.InsetDrawable(Bisel(PANEL, LINEA_SUAVE, ctx.dp(1f), corte = 14f), ctx.dp(16))) }
    }.apply { if (titulo.isNotEmpty()) setTitle(titulo) }

    private fun View.accessibilityHeading() { isAccessibilityHeading = true }

    fun ViewGroup.agregar(v: View, arriba: Int = 8, ancho: Int = ViewGroup.LayoutParams.MATCH_PARENT): View {
        addView(v, LinearLayout.LayoutParams(ancho, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(arriba) }); return v
    }
}
