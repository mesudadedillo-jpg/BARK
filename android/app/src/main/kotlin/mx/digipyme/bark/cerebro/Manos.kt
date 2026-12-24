package mx.digipyme.bark.cerebro

import mx.digipyme.bark.ia.Herramienta
import mx.digipyme.bark.ia.Llamada
import org.json.JSONObject

/** Lo que la IA externa puede pedirle a Bark: las mismas órdenes que se dicen en voz alta, con los mismos permisos. */
internal object Manos {
    private const val FORMAS = "abre APP; cierra APP; cierra todas las apps; ve al inicio; bloquea el teléfono; toma una captura; toma una foto; borra las notificaciones; " +
        "pon CANCIÓN de ARTISTA; pausa la música; siguiente canción; canción anterior; sube el volumen; pon el volumen al 40; pon el volumen de la alarma al 100; pon el teléfono en vibrador; activa no molestar; quita no molestar; pon el brillo al 50; prende la linterna; apaga la linterna; " +
        "pon una alarma a las 7 de la mañana; pon un temporizador de 10 minutos; recuérdame mañana a las 5 de la tarde TEXTO; cancela los recordatorios; cuánto falta; " +
        "anota TEXTO; lee mis notas; agrega TEXTO a mis pendientes; qué pendientes tengo; completa el pendiente TEXTO; recuerda que TEXTO; " +
        "qué clima hace en CIUDAD mañana; a cuánto está el dólar; precio del bitcoin; noticias de TEMA; hubo sismos; quién es PERSONA; qué es TEMA; " +
        "busca TEXTO en google; busca TEXTO en youtube; cómo llego a LUGAR; llama a NOMBRE; mándale un mensaje a NOMBRE que diga TEXTO; " +
        "cuánta batería tengo; cuánto espacio tengo; abre los ajustes de wifi; abre los ajustes de bluetooth"
    private val TODAS_LAS_FORMAS get() = (listOf(FORMAS) + Modulos.TODOS.flatMap { it.ejemplos }).joinToString("; ")
    /** Para «¿quisiste decir…?»: solo lo que no lleva datos. */
    val COMUNES: List<String> by lazy { TODAS_LAS_FORMAS.split(';').map { it.trim() }.filter { f -> f.isNotEmpty() && !f.contains(Regex("\\b[A-ZÁÉÍÓÚ]{3,}\\b")) } }

    val TODAS by lazy { listOf(Herramienta("hacer_en_el_telefono", "Ejecuta una o varias órdenes en el teléfono, en el orden dado, y devuelve qué pasó con cada una. Cada orden es una frase corta en español con una de estas formas, cambiando las mayúsculas por el dato: $TODAS_LAS_FORMAS.",
        JSONObject("""{"type":"object","properties":{"ordenes":{"type":"array","items":{"type":"string"},"description":"Una frase por orden"}},"required":["ordenes"]}"""))) }

    fun frases(l: Llamada): List<String> = l.datos.optJSONArray("ordenes")?.let { a -> (0 until minOf(a.length(), 10)).map { a.optString(it).take(300) } }?.filter { it.isNotBlank() } ?: emptyList()
}
