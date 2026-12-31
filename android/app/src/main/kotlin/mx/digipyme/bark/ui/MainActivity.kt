package mx.digipyme.bark.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import mx.digipyme.bark.sistema
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Centro
import mx.digipyme.bark.Estado
import mx.digipyme.bark.R
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp

class MainActivity : Activity(), Centro.Oyente {
    private lateinit var ajustes: Ajustes
    private var orbe: OrbeView? = null
    private lateinit var etiqueta: TextView
    private lateinit var pista: TextView
    private lateinit var dijiste: TextView
    private lateinit var respuesta: TextView
    private lateinit var fuente: TextView
    private lateinit var platica: LinearLayout
    private lateinit var cartas: LinearLayout
    private var pintadas: List<Centro.Tarjeta>? = null
    private lateinit var rollo: ScrollView
    private lateinit var permiso: LinearLayout
    private lateinit var interruptor: TextView
    private lateinit var sonido: TextView
    private lateinit var marco: android.widget.FrameLayout
    private lateinit var flecha: View
    private lateinit var barra: View
    private lateinit var ahora: LinearLayout
    private var cajon: View? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ajustes = Ajustes(this)
        if (ajustes.bienvenida) armar() else bienvenida()
        atenderIntento(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); atenderIntento(i) }

    private fun atenderIntento(i: Intent?) {
        if (!ajustes.bienvenida || i == null) return
        if (i.getBooleanExtra("encender", false)) { i.removeExtra("encender"); encender() }
        if (i.getBooleanExtra("escuchar", false) || i.action == Intent.ACTION_ASSIST) {
            i.removeExtra("escuchar"); if (i.action == Intent.ACTION_ASSIST) i.action = Intent.ACTION_MAIN
            if (conMicrofono()) ServicioBark.escuchar(this)
        }
    }

    // ------------------------------------------------------------ primera vez
    private fun bienvenida() {
        val c = Hud.columna(this).apply { setPadding(dp(24), dp(24), dp(24), dp(32)) }
        c.addView(OrbeView(this).apply { isClickable = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(MATCH_PARENT, dp(240)))
        c.agregar(Hud.texto(this, "Soy Bark", 28f, Hud.TEXTO, true), 0)
        c.agregar(Hud.texto(this, "Vivo en tu teléfono y funciono sin internet. Di «Bark» y lo que necesitas.", 17f))
        for (t in listOf("Uso el micrófono todo el tiempo mientras esté encendido, para oír mi nombre. Android te lo muestra con un punto verde.",
            "No guardo ni mando audio. Lo que oigo se queda en la memoria unos segundos y se borra.",
            "Me apagas cuando quieras: aquí, en la notificación o en los ajustes rápidos.",
            "Solo te pido permiso de micrófono y de notificaciones.")) c.agregar(Hud.texto(this, "·  $t", 15f, Hud.SUAVE), 12)
        c.agregar(Hud.boton(this, "Empezar") { ajustes.bienvenida = true; armar(); encender() }, 24)
        setContentView(ScrollView(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true; isFillViewport = true; addView(c) })
    }

    // ------------------------------------------------------------ pantalla principal
    /**
     * Arriba, Bark: el orbe, lo que dijiste y lo que contestó. Debajo, todo lo que sabe hacer, con icono y nombre.
     * Lo de escribir y el Sí o No se quedan fijos abajo: siempre se ven, aunque la letra sea grande o la respuesta larga.
     */
    private fun armar() {
        val raiz = Hud.columna(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true }
        raiz.addView(Hud.fila(this).apply {
            setPadding(dp(16), dp(4), dp(4), 0); minimumHeight = dp(52)
            addView(android.widget.ImageView(context).apply { setImageBitmap(Nucleo.foto(context, dp(28))); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(10) })
            addView(Hud.texto(context, "Bark", 22f, Hud.TEXTO, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Hud.botonIcono(context, R.drawable.i_buscar, "Buscar una opción") { startActivity(Intent(context, BuscarActivity::class.java).putExtra("teclado", true)) })
            addView(Hud.botonIcono(context, R.drawable.i_ajustes, "Ajustes") { startActivity(Intent(context, AjustesActivity::class.java)) })
        })
        flecha = Hud.icono(this, R.drawable.i_entrar, 22, Hud.LINEA).apply { rotation = 90f }
        barra = Hud.barraHerramientas(this, "Herramientas", "Todo lo que hago", flecha) { herramientas(cajon?.visibility != View.VISIBLE) }
        raiz.addView(barra, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(2), dp(16), dp(4)) })
        val c = Hud.columna(this).apply { setPadding(0, 0, 0, dp(12)) }
        val o = OrbeView(this).apply { contentDescription = "Orbe de Bark. Toca para hablar o para interrumpir."; setOnClickListener { tocar() } }
        orbe = o; c.addView(o, LinearLayout.LayoutParams(MATCH_PARENT, dp((resources.configuration.screenHeightDp * 0.27f).toInt().coerceIn(150, 280))))
        etiqueta = Hud.texto(this, "", 16f, Hud.LINEA, true).apply { gravity = Gravity.CENTER; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        pista = Hud.texto(this, "", 13f, Hud.TENUE).apply { gravity = Gravity.CENTER; setPadding(dp(24), 0, dp(24), 0) }
        c.agregar(etiqueta, 0); c.agregar(pista, 0)
        dijiste = Hud.texto(this, "", 14f, Hud.SUAVE); fuente = Hud.texto(this, "", 12f, Hud.TENUE); respuesta = Hud.texto(this, "", 17f).apply { setTextIsSelectable(true) }
        platica = Hud.columna(this).apply { background = Hud.Bisel(Hud.PANEL2, Hud.BORDE_FUERTE, dp(1f), corte = Estilo.CORTE_TARJETA); setPadding(dp(16), dp(10), dp(14), dp(12)); agregar(dijiste, 0); agregar(respuesta, 4); agregar(fuente, 4) }; cartas = Hud.columna(this).apply { setPadding(dp(16), 0, dp(16), 0) }
        c.addView(platica, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(10), dp(16), 0) }); pintadas = null; c.addView(cartas)

        ahora = Hud.columna(this).apply { setPadding(dp(16), 0, dp(16), 0); visibility = View.GONE }; c.addView(ahora)
        c.addView(atajos(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
        interruptor = Hud.boton(this, "") { if (ajustes.atento) ServicioBark.apagar(this).also { ajustes.atento = false; cambio() } else encender() }
        sonido = Hud.boton(this, "") { val si = !ajustes.hablar; ServicioBark.actual?.cambiarVoz(si) ?: run { ajustes.hablar = si }; cambio(); android.widget.Toast.makeText(this, if (si) "Contesto en voz alta." else "Contesto solo por escrito. Te sigo escuchando.", android.widget.Toast.LENGTH_SHORT).show() }
        for (b in listOf(interruptor, sonido)) { b.setPadding(dp(8), dp(6), dp(8), dp(6)); b.textSize = 14f }
        c.addView(Hud.rejilla(this, listOf(interruptor, sonido)).apply { setPadding(dp(16), 0, dp(16), 0) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })

        // Tres por renglón; con letra muy grande, dos, para que los nombres quepan.
        val k = resources.configuration; val porFila = (k.screenWidthDp / (112 * k.fontScale.coerceAtLeast(1f))).toInt().coerceIn(2, 5)
        c.addView(Hud.rejilla(this, Indice.PRINCIPAL.map { x -> Hud.cuadro(this, x.titulo, x.icono) { startActivity(x.a.intent(this)) } }, porFila).apply { setPadding(dp(16), 0, dp(16), 0) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
        // Lo nuevo que hay que activar a mano: se ofrece aquí hasta que lo active o lo quite.
        if (!mx.digipyme.bark.encima.Encima.puede() && !mx.digipyme.bark.servicio.BarkInteraccion.esAsistente(this) && !ajustes.datos.getBoolean("encima_visto", false)) c.addView(Hud.fila(this).apply {
            addView(Hud.renglon(context, "Úsame encima de otras apps", "Me hablas o me escribes sin salir de donde estás", R.drawable.i_asistente, relleno = Hud.PANEL2) { startActivity(android.content.Intent(context, AjustesActivity::class.java).putExtra("ir", "encima")) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            val yo = this; addView(Hud.botonIcono(context, R.drawable.i_cerrar, "Quitar esta sugerencia", Hud.SUAVE) { ajustes.datos.edit().putBoolean("encima_visto", true).apply(); yo.visibility = View.GONE })
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(12), dp(8), 0) })
        rollo = ScrollView(this).apply { addView(c); isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(20)) }
        raiz.addView(rollo, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        permiso = Hud.fila(this).apply {
            gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), 0); visibility = View.GONE
            addView(Hud.boton(context, "Sí", Hud.VERDE) { contestar("sí") }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
            addView(Hud.boton(context, "No", Hud.ROSA) { contestar("no") }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        raiz.addView(permiso)
        val sugeridas = Hud.columna(this).apply { setPadding(dp(16), 0, dp(16), 0); visibility = View.GONE }; raiz.addView(sugeridas)
        val campo = Hud.campo(this, "Pídeme algo o busca una opción").apply { isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_SEND }
        // Mientras escribe, lo que se parezca de la app sale arriba del campo. «Enviar» se lo pide a Bark, como siempre.
        campo.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable) {
                sugeridas.removeAllViews(); val l = if (s.trim().length < 3) emptyList() else Indice.buscar(s.toString(), exacto = true, tope = 3)
                for (x in l) sugeridas.agregar(Hud.renglon(context, x.titulo, x.donde, x.icono) { campo.text.clear(); sinTeclado(campo); startActivity(x.a.intent(context)) }, 6)
                sugeridas.visibility = if (l.isEmpty()) View.GONE else View.VISIBLE
            }
            private val context get() = this@MainActivity
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        })
        val enviar = { val t = campo.text.toString().trim(); if (t.isNotEmpty()) { campo.text.clear(); sinTeclado(campo); contestar(t) } }
        campo.setOnEditorActionListener { _, a, _ -> if (a == EditorInfo.IME_ACTION_SEND) { enviar(); true } else false }
        raiz.addView(Hud.fila(this).apply {
            setPadding(dp(16), dp(8), dp(8), dp(10)); addView(campo, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.botonIcono(context, R.drawable.i_enviar, "Enviar", Hud.LINEA) { enviar() }, LinearLayout.LayoutParams(dp(52), dp(52)))
        })
        cajon = null; marco = android.widget.FrameLayout(this).apply { addView(raiz, MATCH_PARENT, MATCH_PARENT) }; setContentView(marco); raiz.isFocusableInTouchMode = true; raiz.requestFocus() // que el teclado no salga solo
        cambio()
    }
    // ------------------------------------------------------------ lo de este momento
    /** Órdenes de un toque. Cambian con la hora, y las que más tocas van primero; esa cuenta no sale del teléfono. */
    private fun atajos(): View {
        val (deHoy, l) = Indice.atajos(java.time.LocalTime.now().hour)
        val veces = { t: String -> ajustes.datos.getInt("atajo_$t", 0) }
        return android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(dp(24)); clipToPadding = false; setPadding(dp(16), 0, dp(16), 0)
            addView(Hud.fila(context).apply { for (t in l.sortedByDescending { if (it in deHoy) maxOf(veces(it), 3) else veces(it) }) addView(Hud.accion(context, t, Hud.LINEA_SUAVE) { ajustes.datos.edit().putInt("atajo_$t", veces(t) + 1).apply(); contestar(t) }.apply { setTextColor(Hud.TEXTO); minHeight = dp(44); minimumHeight = dp(44) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) }) }) }
    }
    /** Lo que sigue hoy. Se busca aparte para que la pantalla salga sin esperar. */
    private fun loQueSigue() {
        if (!::ahora.isInitialized) return
        Thread {
            val min = java.time.LocalTime.now().let { it.hour * 60 + it.minute }; val hoy = java.time.LocalDate.now()
            val x = runCatching { mx.digipyme.bark.datos.Memoria(this).use { m -> mx.digipyme.bark.dia.Dia(this, m).de(hoy).firstOrNull { !it.hecho && it.de != mx.digipyme.bark.dia.Dia.De.ALARMA && it.desde >= 0 && maxOf(it.hasta, it.desde + 10) >= min } } }.getOrNull()
            runOnUiThread { if (isDestroyed) return@runOnUiThread; ahora.removeAllViews(); ahora.visibility = if (x == null) View.GONE else View.VISIBLE; if (x != null) ahora.agregar(Hud.fila(this).apply {
                addView(Hud.renglon(context, x.texto, if (x.desde <= min) "Ahora, desde las ${mx.digipyme.bark.dia.DiaActivity.reloj(context, x.desde)}" else (x.desde - min).let { f -> "Sigue ${if (f < 60) "en $f min" else "a las ${mx.digipyme.bark.dia.DiaActivity.reloj(context, x.desde)}"}" }, R.drawable.i_calendario, relleno = Hud.PANEL2) { startActivity(Intent(context, mx.digipyme.bark.dia.DiaActivity::class.java)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                if (x.de == mx.digipyme.bark.dia.Dia.De.PLAN) addView(Hud.botonIcono(context, R.drawable.i_palomita, "Ya hice ${x.texto}", Hud.VERDE) { mx.digipyme.bark.datos.Memoria(context).use { m -> m.paso(x.id)?.let { p -> mx.digipyme.bark.dia.Dia(context, m).cambiar(p.copy(hecho = true)) } }; loQueSigue() })
            }, 10) }
        }.start()
    }
    override fun onResume() { super.onResume(); loQueSigue() }

    /** La barra de arriba: baja un cajón con todas las herramientas por temas. Se arma la primera vez y se queda listo. */
    private fun herramientas(abrir: Boolean) {
        val v = cajon ?: run { if (!abrir) return; cajonNuevo().also { cajon = it; marco.addView(it, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { topMargin = IntArray(2).let { p -> barra.getLocationInWindow(p); val m = IntArray(2); marco.getLocationInWindow(m); p[1] - m[1] + barra.height } }); it.visibility = View.GONE } }
        currentFocus?.let { if (it is android.widget.EditText) sinTeclado(it) }
        val suave = android.view.animation.DecelerateInterpolator(1.6f); flecha.animate().rotation(if (abrir) 270f else 90f).setDuration(180).setInterpolator(suave)
        barra.contentDescription = if (abrir) "Herramientas, abierto. Toca para cerrar." else "Herramientas. Toca para ver todo lo que hago."
        if (abrir) { v.visibility = View.VISIBLE; v.alpha = 0f; v.translationY = -dp(28).toFloat(); v.animate().alpha(1f).translationY(0f).setDuration(200).setInterpolator(suave).withEndAction { rollo.visibility = View.INVISIBLE } }
        else rollo.visibility = View.VISIBLE
        if (!abrir) v.animate().alpha(0f).translationY(-dp(20).toFloat()).setDuration(140).setInterpolator(suave).withEndAction { v.visibility = View.GONE }
        rollo.importantForAccessibility = if (abrir) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }
    private fun cajonNuevo(): View {
        val k = resources.configuration; val porFila = (k.screenWidthDp / (112 * k.fontScale.coerceAtLeast(1f))).toInt().coerceIn(2, 5)
        val c = Hud.columna(this).apply { setPadding(dp(16), 0, dp(16), dp(32)) }
        for ((t, l) in Indice.POR_TEMA) { c.addView(Hud.grupo(this, t)); c.agregar(Hud.rejilla(this, l.map { x -> Hud.cuadro(this, x.titulo, x.icono) { startActivity(x.a.intent(this)) } }, porFila), 8) }
        return ScrollView(this).apply { setBackgroundColor(Hud.FONDO); isClickable = true; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(20)); addView(c) }
    }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (cajon?.visibility == View.VISIBLE) herramientas(false) else @Suppress("DEPRECATION") super.onBackPressed() }

    private fun sinTeclado(v: View) { sistema<InputMethodManager>().hideSoftInputFromWindow(v.windowToken, 0); v.clearFocus() }

    private var dicho = ""
    override fun cambio() {
        if (orbe == null) return
        val e = Centro.estado
        etiqueta.text = e.etiqueta
        etiqueta.setTextColor(when (e) { Estado.PAUSADO, Estado.OCUPADO -> Hud.AMBAR; Estado.PENSANDO, Estado.CARGANDO -> Hud.ACENTO2; Estado.APAGADO -> Hud.SUAVE; else -> Hud.LINEA })
        pista.text = Centro.detalle.ifBlank { e.pista }
        fun TextView.poner(t: String) { if (text.toString() != t) text = t; visibility = if (t.isEmpty()) View.GONE else View.VISIBLE }
        dijiste.poner(if (Centro.dijiste.isBlank()) "" else "«${Centro.dijiste}»")
        fuente.poner(Centro.fuente.let { if (it.isBlank()) "" else "Fuente: $it" })
        respuesta.poner(Centro.respuesta)
        platica.visibility = if (Centro.dijiste.isBlank() && Centro.respuesta.isBlank()) View.GONE else View.VISIBLE
        if (Centro.tarjetas !== pintadas) { pintadas = Centro.tarjetas; cartas.removeAllViews(); for (x in Centro.tarjetas) cartas.agregar(Hud.carta(this, x), 8) }
        permiso.visibility = if (Centro.pregunta != null) View.VISIBLE else View.GONE
        // Si pidió o contestó algo nuevo, se regresa arriba para que se vea.
        val nuevo = Centro.dijiste + "\n" + Centro.respuesta; if (nuevo != dicho) { dicho = nuevo; rollo.smoothScrollTo(0, 0) }
        prendido(sonido, ajustes.hablar, "Voz: sí", "Voz: no", R.drawable.i_voz, R.drawable.i_vozno, if (ajustes.hablar) "Contesto en voz alta. Toca para que solo escriba." else "Contesto por escrito. Toca para que hable.")
        prendido(interruptor, ajustes.atento, "Siempre atento", "No te escucho", R.drawable.i_mic, R.drawable.i_micno, if (ajustes.atento) "Siempre atento, encendido. Toca para apagar." else "Siempre atento, apagado. Toca para encender.")
        orbe?.invalidate()
    }
    /** Encendido lleva luz en los cortes y apagado no: se entiende sin leer. */
    private fun prendido(b: TextView, si: Boolean, t: String, tNo: String, icono: Int, iconoNo: Int, dice: String) {
        if (b.tag == si) return; b.tag = si; b.text = if (si) t else tNo; b.contentDescription = dice
        b.background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Hud.LINEA_SUAVE), if (si) Hud.Bisel(Hud.CONTROL, Hud.BORDE_FUERTE, dp(1f), Hud.LINEA) else Hud.Bisel(Hud.PANEL, Hud.BORDE, dp(1f), Hud.BORDE), null)
        val d = getDrawable(if (si) icono else iconoNo)!!.mutate().apply { setTint(if (si) Hud.LINEA else Hud.SUAVE); setBounds(0, 0, dp(20), dp(20)) }; b.setCompoundDrawables(d, null, null, null); b.compoundDrawablePadding = dp(6); b.setTextColor(if (si) Hud.TEXTO else Hud.SUAVE)
    }

    private fun contestar(t: String) { ServicioBark.actual?.atender(t, null) ?: ServicioBark.texto(this, t) }

    private fun tocar() {
        if (!conMicrofono()) return
        ServicioBark.actual?.tocarOrbe() ?: ServicioBark.escuchar(this)
    }

    private fun encender() { ajustes.atento = true; if (conMicrofono()) ServicioBark.encender(this); if (orbe != null) cambio() }

    /** Pide el micrófono solo cuando hace falta, y las notificaciones para que se vea que Bark escucha. */
    private fun conMicrofono(): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return true
        requestPermissions(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        return false
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(c, p, r)
        val si = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (si) { if (ajustes.atento) ServicioBark.encender(this) else ServicioBark.escuchar(this) }
        else {
            ajustes.atento = false; Centro.fijar(Estado.APAGADO, "Sin el micrófono puedo leer lo que escribas, pero no oírte."); cambio()
            // Si ya lo negó para siempre, Android no vuelve a preguntar: se abre el ajuste.
            if (r.isNotEmpty() && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    override fun onStart() { super.onStart(); visible = true; Centro.agregar(this) }
    override fun onStop() { visible = false; Centro.quitar(this); super.onStop() }

    companion object { @Volatile var visible = false; private set }
}
