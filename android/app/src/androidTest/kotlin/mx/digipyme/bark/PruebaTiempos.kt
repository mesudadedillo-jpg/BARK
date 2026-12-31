package mx.digipyme.bark

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import mx.digipyme.bark.audio.Escucha
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cuánto pasa desde la última sílaba hasta el primer sonido de la respuesta, medido desde fuera de la app.
 * No usa nada nuevo de Bark a propósito: el trabajo «comparar» de CI la corre también sobre una versión anterior.
 */
@RunWith(AndroidJUnit4::class)
class PruebaTiempos {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = ins.targetContext

    @Test fun tiempos() {
        val aj = Ajustes(ctx).apply { bienvenida = true; pausaBateriaBaja = false; atento = false }
        aj.datos.edit().putString("ciudad", "Pachuca").putFloat("latitud", 20.117f).putFloat("longitud", -98.733f).apply()
        val cola = ArrayDeque<Short>(); val azar = java.util.Random(1); var fin = 0L; var ultimaVoz = 0
        Escucha.prueba = { b -> SystemClock.sleep(b.size / 16L); synchronized(cola) { for (i in b.indices) { val x = cola.removeFirstOrNull(); if (x != null && --ultimaVoz == 0) fin = SystemClock.elapsedRealtime(); b[i] = ((x?.toInt() ?: 0) + azar.nextGaussian() * 25).toInt().toShort() } }; b.size }
        ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("encender", true))
        fun esperar(ms: Long, c: () -> Boolean): Boolean { val t = SystemClock.uptimeMillis(); while (!c()) { if (SystemClock.uptimeMillis() - t > ms) return false; SystemClock.sleep(5) }; return true }
        assertTrue("no encendió: ${Centro.detalle}", esperar(120_000) { Centro.estado == Estado.ESPERA })
        SystemClock.sleep(15_000) // que terminen de cargar las voces: se mide el uso normal, no el arranque
        var bien = 0
        for (vuelta in 1..3) for (n in ins.context.assets.list("")!!.filter { it.startsWith("t_") && it.endsWith(".wav") }.sorted()) {
            val b = ins.context.assets.open(n).readBytes(); val s = ShortArray((b.size - 44) / 2) { ((b[45 + it * 2].toInt() shl 8) or (b[44 + it * 2].toInt() and 255)).toShort() }
            esperar(30_000) { Centro.estado == Estado.ESPERA }; SystemClock.sleep(1200)
            fin = 0; synchronized(cola) { cola.clear(); s.forEach { cola.addLast(it) }; ultimaVoz = s.indexOfLast { kotlin.math.abs(it.toInt()) > 700 } + 1 }
            val sono = esperar(25_000) { fin > 0 && Centro.estado == Estado.HABLANDO && Centro.nivel > 0.001f }
            val ms = SystemClock.elapsedRealtime() - fin
            Log.i("BarkMedida", "$n vuelta $vuelta: ${if (sono) "$ms ms" else "sin respuesta"} «${Centro.dijiste}» → «${Centro.respuesta.take(90)}»")
            if (sono) bien++
        }
        ServicioBark.apagar(ctx); Escucha.prueba = null
        assertTrue("contestó $bien", bien >= 12)
    }
}
