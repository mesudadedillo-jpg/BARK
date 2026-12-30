package mx.digipyme.bark.ui

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Guias
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp

/** Cómo se usa cada cosa, por temas, con ejemplos que se pueden probar aquí mismo. */
class GuiaActivity : Activity() {
    private var tema: String? = null
    private var donde = 0
    private var rollo: ScrollView? = null

    override fun onCreate(b: Bundle?) { super.onCreate(b); mostrar(if (b != null) b.getString("tema") else intent.getStringExtra("tema")) }
    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); setIntent(i); mostrar(i.getStringExtra("tema")) }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("tema", tema) }
    override fun onStart() { super.onStart(); Pantallas.entra() }
    override fun onStop() { super.onStop(); Pantallas.sale() }
    /** Se regresa a la lista solo si de ahí se vino; si otra pantalla abrió los pasos, se vuelve a ella. */
    private fun atras() { if (tema != null && intent.getStringExtra("tema") == null) mostrar(null) else finish() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() = atras()

    private fun mostrar(t: String?) {
        val una = t?.let { Guias.buscar(it) }; if (una != null && tema == null) donde = rollo?.scrollY ?: 0; tema = una?.titulo
        val c = Hud.columna(this).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        if (una != null) guia(c, una) else {
            c.agregar(Hud.texto(this, "Toca una para ver los pasos. También me puedes decir «¿cómo uso…?» y el nombre.", 14f, Hud.SUAVE), 0)
            for ((g, l) in Guias.POR_TEMA) { c.addView(Hud.grupo(this, g)); for (x in l) c.agregar(Hud.renglon(this, x.titulo, x.di.firstOrNull()?.let { "«$it»" }.orEmpty()) { mostrar(x.titulo) }, 8) }
        }
        val s = ScrollView(this).apply { addView(c) }; rollo = s
        setContentView(Hud.pantalla(this, Hud.encabezado(this, una?.titulo ?: "Qué puedo hacer", atras = { atras() }, acciones = if (una == null) emptyList() else listOf(Hud.accion(this, "Todas") { intent.removeExtra("tema"); mostrar(null) })), s))
        if (una == null && donde > 0) s.post { s.scrollTo(0, donde) }
    }

    private fun guia(c: LinearLayout, g: Guia) {
        c.addView(Hud.panel(this, "Paso a paso").apply { g.pasos.forEachIndexed { i, p -> agregar(Hud.texto(context, "${i + 1}.  $p", 16f), 10) } })
        c.addView(Hud.panel(this, "Dime, por ejemplo").apply {
            for (d in g.di) agregar(Hud.texto(context, "«$d»", 16f, Hud.ACENTO), 8)
            if (g.probar.isNotEmpty()) agregar(Hud.boton(context, "Probar «${g.probar}»", Hud.VERDE) { ServicioBark.actual?.atender(g.probar, null) ?: ServicioBark.texto(context, g.probar) }, 14)
        })
        Indice.herramienta(g.titulo)?.let { o -> c.agregar(Hud.renglon(this, "Abrir ${o.titulo}", o.nota, o.icono) { startActivity(o.a.intent(this)) }, 0) }
    }
}
