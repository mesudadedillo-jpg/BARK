package mx.digipyme.bark.ui

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Guias
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp

/** Cómo se usa cada cosa, con ejemplos que se pueden probar aquí mismo. */
class GuiaActivity : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); mostrar(intent.getStringExtra("tema")) }
    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); setIntent(i); mostrar(i.getStringExtra("tema")) }
    override fun onStart() { super.onStart(); Pantallas.entra() }
    override fun onStop() { super.onStop(); Pantallas.sale() }

    private fun mostrar(tema: String?) {
        val una = tema?.let { Guias.buscar(it) }
        val c = Hud.columna(this).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        c.addView(Hud.fila(this).apply {
            setPadding(0, 0, 0, dp(12))
            addView(Hud.texto(context, una?.titulo?.uppercase() ?: "QUÉ PUEDO HACER", 20f, Hud.LINEA, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Hud.boton(context, if (una == null) "Listo" else "Ver todo") { if (una == null) finish() else mostrar(null) })
        })
        if (una != null) c.addView(guia(una)) else {
            c.agregar(Hud.texto(this, "Toca una para ver los pasos. También me puedes decir «¿cómo uso…?» y el nombre.", 14f, Hud.SUAVE), 0)
            for (g in Guias.TODAS) c.agregar(Hud.boton(this, g.titulo) { mostrar(g.titulo) }, 10)
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true; addView(c) })
    }

    private fun guia(g: Guia) = Hud.panel(this, "Paso a paso").apply {
        g.pasos.forEachIndexed { i, p -> agregar(Hud.texto(context, "${i + 1}.  $p", 16f), 10) }
        agregar(Hud.texto(context, "Dime, por ejemplo:", 14f, Hud.SUAVE), 18)
        for (d in g.di) agregar(Hud.texto(context, "«$d»", 16f, Hud.ACENTO), 6)
        if (g.probar.isNotEmpty()) agregar(Hud.boton(context, "Probar «${g.probar}»", Hud.VERDE) { ServicioBark.actual?.atender(g.probar, null) ?: ServicioBark.texto(context, g.probar) }, 18)
    }
}
