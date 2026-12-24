package mx.digipyme.bark

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

enum class Estado(val etiqueta: String, val pista: String) {
    APAGADO("APAGADO", "Toca el orbe para encender la escucha"),
    CARGANDO("PREPARANDO", "Cargando el oído y la voz…"),
    ESPERA("EN ESPERA", "Di «Bark» o toca el orbe"),
    ESCUCHANDO("ESCUCHANDO", "Habla con naturalidad"),
    PENSANDO("PROCESANDO", "Razonando…"),
    HABLANDO("RESPONDIENDO", "Toca el orbe o di «Bark» para interrumpir"),
    PAUSADO("EN PAUSA", "No estoy usando el micrófono"),
    OCUPADO("MICRÓFONO OCUPADO", "Otra app lo está usando"),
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
    fun oido(t: String) { dijiste = t; respuesta = ""; fuente = ""; avisar() }
    fun responde(t: String, fuente: String = "") { respuesta = t; this.fuente = fuente; avisar() }
    fun preguntar(p: String?) { pregunta = p; avisar() }
    fun avisar() { principal.post { oyentes.forEach { it.cambio() } } }
}
