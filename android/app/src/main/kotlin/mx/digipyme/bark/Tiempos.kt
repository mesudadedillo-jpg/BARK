package mx.digipyme.bark

import android.os.SystemClock
import android.util.Log

/** Mide lo que se tarda Bark desde que terminas de hablar hasta que suena la respuesta. Se ve en Ajustes. */
object Tiempos {
    data class Medida(val esperar: Long, val entender: Long, val pensar: Long, val voz: Long) { val total get() = esperar + entender + pensar + voz }

    private var fin = 0L; private var oido = 0L; private var listo = 0L; private var inicioOido = 0L; private var abierta = false
    private val ultimas = ArrayDeque<Medida>()

    /** Terminó de hablar en [cuando]. */
    @Synchronized fun termino(cuando: Long) { fin = cuando; inicioOido = 0; oido = 0; listo = 0; abierta = true }
    @Synchronized fun decidio() { if (abierta && inicioOido == 0L) inicioOido = SystemClock.elapsedRealtime() }
    @Synchronized fun entendio() { if (abierta && oido == 0L) oido = SystemClock.elapsedRealtime() }
    @Synchronized fun respondio() { if (abierta && listo == 0L) listo = SystemClock.elapsedRealtime() }
    @Synchronized fun suena() {
        if (!abierta || oido == 0L) return
        abierta = false
        val a = SystemClock.elapsedRealtime(); val l = if (listo == 0L) a else listo
        val i = if (inicioOido in fin..oido) inicioOido else oido
        val m = Medida(i - fin, oido - i, l - oido, a - l); ultimas.addFirst(m); if (ultimas.size > 20) ultimas.removeLast()
        Log.i("BarkTiempo", "total=${m.total} esperar=${m.esperar} entender=${m.entender} pensar=${m.pensar} voz=${m.voz}")
    }
    @Synchronized fun ultimas(): List<Medida> = ultimas.toList()
}
