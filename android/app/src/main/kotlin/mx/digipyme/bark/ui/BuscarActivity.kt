package mx.digipyme.bark.ui

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import mx.digipyme.bark.ui.Hud.dp

/** Todo lo que hay en Bark, en una lista, con un buscador arriba. */
class BuscarActivity : Activity() {
    private var filas: List<Any> = emptyList() // Opcion, o el título de un grupo
    private var busca = ""

    override fun onStart() { super.onStart(); Pantallas.entra() }
    override fun onStop() { super.onStop(); Pantallas.sale() }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("busca", busca) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); busca = b?.getString("busca") ?: intent.getStringExtra("busca").orEmpty()
        val a = Adaptador(); val lista = ListView(this).apply { divider = null; adapter = a; clipToPadding = false; setPadding(0, 0, 0, dp(24)); isVerticalScrollBarEnabled = true }
        val nada = Hud.texto(this, "", 15f, Hud.SUAVE).apply { setPadding(dp(20), dp(16), dp(20), dp(8)); visibility = View.GONE; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        fun pintar() {
            val l = Indice.buscar(busca)
            filas = if (busca.isBlank()) Indice.TODO.groupBy { it.donde }.flatMap { (g, x) -> listOf<Any>(g) + x } else l
            nada.text = if (busca.isNotBlank() && l.isEmpty()) "No encontré nada con «${busca.trim()}». Prueba con otra palabra, o pídemelo tal cual en la pantalla principal." else ""; nada.visibility = if (nada.text.isEmpty()) View.GONE else View.VISIBLE
            a.notifyDataSetChanged(); lista.setSelection(0)
        }
        val campo = Hud.campo(this, "¿Qué buscas? Por ejemplo: brillo", busca).apply {
            isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING; setSelection(text.length)
            addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable) { busca = s.toString(); pintar() }; override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit })
        }
        setContentView(Hud.columna(this).apply {
            setBackgroundColor(Hud.FONDO); fitsSystemWindows = true; addView(Hud.encabezado(context, "Buscar en Bark", atras = { finish() }))
            addView(campo, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(12), dp(16), dp(4)) }); addView(nada); addView(lista, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        })
        if (intent.getBooleanExtra("teclado", false)) { campo.requestFocus(); @Suppress("DEPRECATION") window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) } else lista.requestFocus()
        pintar()
    }

    private inner class Adaptador : BaseAdapter() {
        override fun getCount() = filas.size
        override fun getItem(i: Int) = filas[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(i: Int) = if (filas[i] is Opcion) 0 else 1
        override fun isEnabled(i: Int) = false
        override fun getView(i: Int, v: View?, g: ViewGroup): View {
            val x = filas[i]
            if (x !is Opcion) return (v as? TextView ?: Hud.grupo(this@BuscarActivity, "").apply { setPadding(dp(18), dp(18), dp(16), dp(4)) }).apply { text = x.toString() }
            val f = Hud.renglon(this@BuscarActivity, x.titulo, if (busca.isBlank()) x.nota else listOf(x.nota, if (x.donde == "Herramientas") "" else x.donde).filter { it.isNotEmpty() }.joinToString(" · "), x.icono) { startActivity(x.a.intent(this@BuscarActivity)) }
            return android.widget.FrameLayout(this@BuscarActivity).apply { setPadding(dp(16), dp(4), dp(16), dp(4)); addView(f, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        }
    }
}
