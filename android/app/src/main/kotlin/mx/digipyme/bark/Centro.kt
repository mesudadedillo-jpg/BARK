package mx.digipyme.bark

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

enum class Estado(val etiqueta: String, val pista: String) {
    APAGADO("Apagado", "Toca el núcleo para encender la escucha"),
    CARGANDO("Preparando", "Cargando el oído y la voz…"),
    ESPERA("En espera", "Di «Bark» o toca el núcleo"),
    ESCUCHANDO("Escuchando", "Habla con naturalidad"),
    PENSANDO("Pensando", "Razonando…"),
    HABLANDO("Hablando", "Toca el núcleo o di «Bark» para interrumpir"),
    PAUSADO("En pausa", "No estoy usando el micrófono"),
    OCUPADO("Micrófono ocupado", "Otra app lo está usando"),
}

/** Punto de encuentro entre el servicio y la pantalla: estado, nivel de audio, subtítulos y confirmaciones. */
object Centro {
    interface Oyente { fun cambio() }

    @Volatile var estado = Estado.APAGADO; private set
    @Volatile var detalle = ""; private set
    @Volatile var nivel = 0f
    @Volatile var dijiste = ""; private set
    @Volatile var respuesta = ""; private set
    /** De dónde salió, cuando vino de internet. */
    @Volatile var fuente = ""; private set
    /** Pregunta de sí o no que espera respuesta (también se puede tocar en pantalla). */
    @Volatile var pregunta: String? = null; private set

    /** Algo que se encontró (un código, un enlace, un texto) y lo que se puede hacer con eso. Nada pasa hasta que se toca. */
    class Tarjeta(val titulo: String, val nota: String = "", val icono: Int = 0, /** Lo que conviene mirar antes. */ val ojo: String = "", val acciones: List<Pair<String, () -> Unit>> = emptyList())
    @Volatile var tarjetas: List<Tarjeta> = emptyList(); private set
    fun ensenar(l: List<Tarjeta>) { tarjetas = l; avisar() }

    private val oyentes = CopyOnWriteArraySet<Oyente>()
    private val principal = Handler(Looper.getMainLooper())

    fun agregar(o: Oyente) { oyentes += o; o.cambio() }
    fun quitar(o: Oyente) { oyentes -= o }

    fun fijar(e: Estado, detalle: String = "") {
        if (estado == e && this.detalle == detalle) return
        estado = e; this.detalle = detalle
        if (e != Estado.ESCUCHANDO && e != Estado.HABLANDO && e != Estado.ESPERA) nivel = 0f
        avisar()
    }
    fun oido(t: String) { dijiste = t; respuesta = ""; fuente = ""; tarjetas = emptyList(); avisar() }
    fun responde(t: String, fuente: String = "") { respuesta = t; this.fuente = fuente; avisar() }
    /** Al cerrar lo que estaba encima, no queda nada de la pantalla que se vio. */
    fun limpiar() { dijiste = ""; respuesta = ""; fuente = ""; tarjetas = emptyList(); avisar() }
    fun preguntar(p: String?) { pregunta = p; avisar() }
    fun avisar() { principal.post { oyentes.forEach { it.cambio() } } }
}
