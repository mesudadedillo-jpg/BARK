package mx.digipyme.bark.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import mx.digipyme.bark.Centro
import mx.digipyme.bark.Estado
import kotlin.math.min

/** Cada cuánto se vuelve a dibujar algo que se mueve. Si el teléfono no alcanza a dibujar tan seguido, espera más para dejarle aire al resto de la app. */
class Ritmo {
    private var antes = 0L; private var pedido = 0L; private var extra = 0L
    fun sigue(v: View, cada: Long) {
        val ya = android.os.SystemClock.uptimeMillis(); if (pedido > 0) extra = if (ya - antes - pedido > 40) minOf(extra + 30, 250) else maxOf(0, extra - 2)
        antes = ya; pedido = cada + extra; if (v.isShown) v.postInvalidateDelayed(pedido) else pedido = 0
    }
}

/** El logo de Bark, vivo: gira despacio en reposo, se enciende de morado al pensar, y se abre con la voz, la suya y la tuya. Es lo único que brilla fuerte en la pantalla. */
class OrbeView(ctx: Context, /** Para lugares pequeños: se dibuja un poco más grande, porque no necesita aire alrededor. */ private val chico: Boolean = false) : View(ctx) {
    private val ritmo = Ritmo(); private val latido = Latido(); private val aLaVista = android.graphics.Rect(); private var nucleo: Nucleo? = null; private var previo: Nucleo? = null; private var completo = 0f
    private var nivel = 0f; private var fuerza = 1f; private var antes = SystemClock.uptimeMillis()
    init { isClickable = true; isFocusable = true; setWillNotDraw(false) }

    override fun onSizeChanged(an: Int, al: Int, a0: Int, l0: Int) { super.onSizeChanged(an, al, a0, l0); val l = (min(an, al) * if (chico) 1.12f else 1f).toInt(); 
        // Primero lo sencillo, para que nunca salga el hueco vacío; encima aparece el completo.
        nucleo = if (l < 16) null else { val p = if (Nucleo.hecho(l)) null else Nucleo.previo(context, l) { postInvalidateOnAnimation() }; Nucleo.de(context, l) { postInvalidateOnAnimation() }.also { previo = if (it.listo) null else p; completo = if (it.listo) 1f else 0f } } }

    override fun onDraw(c: Canvas) {
        val ahora = SystemClock.uptimeMillis(); val dt = min(1f, (ahora - antes) / 1000f); antes = ahora; val e = Centro.estado; val meta = Centro.nivel; val n = nucleo ?: return
        nivel += (meta - nivel) * (if (meta > nivel) 0.7f else 0.35f); latido.calma = !ValueAnimator.areAnimatorsEnabled()
        latido.modo = when (e) { Estado.PENSANDO, Estado.CARGANDO -> Latido.Modo.PENSANDO; Estado.HABLANDO -> Latido.Modo.HABLANDO; else -> Latido.Modo.REPOSO }; latido.escucha = if (e == Estado.ESCUCHANDO) 1f else 0.35f
        fuerza += (when (e) { Estado.APAGADO -> 0.38f; Estado.PAUSADO, Estado.OCUPADO -> 0.6f; else -> 1f } - fuerza) * min(1f, dt * 4)
        latido.avanzar(dt, nivel); if (n.listo) completo = min(1f, completo + min(0.1f, dt) * 3)
        if (completo < 1f) previo?.dibujar(c, width / 2f, height / 2f, latido, fuerza * (1f - completo)) else previo = null
        n.dibujar(c, width / 2f, height / 2f, latido, fuerza * completo)
        // En reposo gira tan despacio que con pocos cuadros se ve igual, y cuida la batería. Si se fue de la vista al bajar, solo se asoma de vez en cuando a ver si ya regresó.
        if (!getGlobalVisibleRect(aLaVista)) { ritmo.sigue(this, 300L); return }
        ritmo.sigue(this, if (completo < 1f) 33L else when (e) { Estado.APAGADO, Estado.PAUSADO, Estado.OCUPADO -> 120L; Estado.ESPERA -> if (latido.quieto) 50L else 16L; else -> 16L })
    }
}
