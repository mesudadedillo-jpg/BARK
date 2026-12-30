package mx.digipyme.bark.cerebro

import mx.digipyme.bark.texto.Texto

/**
 * Cómo se usa una herramienta, para darla por voz o en pantalla sin ningún modelo.
 * [alias]: otras formas de nombrarla, en minúsculas y sin acentos. [pasos]: cortos, una acción cada uno. El primero se dice en voz alta.
 * [di]: frases que Bark entiende de verdad (una prueba lo revisa). [probar]: la que corre el botón «Probar»; vacía = sin botón.
 */
class Guia(val titulo: String, val alias: List<String>, val pasos: List<String>, val di: List<String>, val probar: String = "")

object Guias {
    private val BASE = listOf(
        Guia("Poner música", listOf("poner musica", "poner una cancion", "reproducir musica"), listOf("Di qué quieres oír, con el artista si hay varias parecidas.", "Para lo demás: pausa, siguiente, anterior, sube el volumen.", "Con qué app se reproduce lo eliges en «Música», en «Reproductor»."), listOf("pon La Bikina de Luis Miguel", "pausa la música", "siguiente canción", "sube el volumen"), "pausa la música"),
        Guia("Alarmas y recordatorios", listOf("alarmas", "alarma", "recordatorios", "recordatorio", "temporizador", "temporizadores"), listOf("Di la hora y, si quieres, para qué es.", "Las alarmas se las dejo al reloj de tu teléfono; los recordatorios y temporizadores te los digo yo.", "Para quitarlos di «cancela los recordatorios», o tócalos en la pantalla principal, en «Recordatorios»."), listOf("pon una alarma a las 7 de la mañana", "recuérdame mañana a las 5 de la tarde llamar a mamá", "pon un temporizador de 10 minutos", "cuánto falta"), "pon un temporizador de 10 segundos"),
        Guia("Notas y pendientes", listOf("notas", "nota", "pendientes", "lista", "tareas"), listOf("Di «anota» y lo que quieras guardar.", "Los pendientes se tachan con «ya hice…».", "Las ves, las corriges y las borras en la pantalla principal, en «Notas y pendientes». Todo se queda en este teléfono."), listOf("anota comprar leche", "lee mis notas", "agrega pagar la luz a mis pendientes", "qué pendientes tengo", "ya hice pagar la luz"), "qué pendientes tengo"),
        Guia("Clima, dólar y noticias", listOf("clima", "dolar", "noticias", "datos en vivo", "wikipedia", "sismos"), listOf("La primera vez te pregunto tu ciudad.", "Necesito internet; no hace falta cuenta ni clave.", "Se apaga en Ajustes, en «Datos en vivo»."), listOf("va a llover mañana", "a cómo está el dólar", "noticias de tecnología", "quién fue Benito Juárez", "último sismo"), "a cómo está el dólar"),
        Guia("Volumen, brillo y silencio", listOf("volumen", "brillo", "silencio", "no molestar", "vibrador"), listOf("Di cuál volumen y a cuánto.", "El brillo y No molestar necesitan un permiso que activas una vez en Ajustes."), listOf("pon el volumen de la alarma al 100", "pon el teléfono en vibrador", "pon el brillo al 50", "activa no molestar"), "pon el volumen al 40"),
        Guia("Abrir y cerrar apps", listOf("apps", "aplicaciones", "abrir apps", "cerrar apps", "pestañas"), listOf("Di «abre» y el nombre de la app.", "«Cierra todas las apps» necesita el permiso de accesibilidad, en Ajustes.", "Puedes pedir varias cosas juntas con «y»."), listOf("abre WhatsApp", "cierra todas las apps", "borra las notificaciones", "ve al inicio"), "abre los ajustes"),
        Guia("Llamadas y mensajes", listOf("llamadas", "llamar", "mensajes", "mensaje", "whatsapp"), listOf("Di a quién y qué le digo.", "Yo dejo todo listo y tú tocas llamar o enviar.", "Si no conozco el número, dime «el número de Ana es…»."), listOf("llama a Ana", "mándale un mensaje a Ana que diga ya llegué", "el número de Ana es 55 1234 5678")),
        Guia("Enseñarme cosas", listOf("enseñarte", "ordenes propias", "rutinas", "rutina", "trucos", "enseñarte cosas"), listOf("Di «cuando te diga…» con tu frase, y luego lo que tengo que hacer.", "Te repito lo que entendí antes de guardarlo.", "Las ves y las borras en la pantalla principal, en «Mis órdenes»."), listOf("cuando te diga modo tarea activa no molestar y pon lofi", "qué te he enseñado", "olvida la orden modo tarea"), "qué te he enseñado"),
        Guia("Varias cosas a la vez", listOf("varias ordenes", "varias cosas", "dos cosas"), listOf("Júntalas con «y», «y luego» o una pausa.", "Las hago en ese orden. Si una necesita permiso, te pregunto y sigo con las demás."), listOf("prende la linterna y sube el volumen", "cierra todas las apps y borra las notificaciones"), "qué hora es y cuánta batería tengo"),
        Guia("IA externa", listOf("ia", "inteligencia artificial", "gemini", "chatgpt", "ia externa"), listOf("Es opcional: en la pantalla principal, en «IA externa», pegas tu propia clave.", "Me ayuda cuando no sé algo o no te entiendo.", "Para preguntarle directo di «pregúntale a la IA»."), listOf("pregúntale a la IA cómo se hace un presupuesto", "usa la IA", "no uses la IA")),
        Guia("Que siempre esté atento", listOf("escucha", "despertarte", "que me escuches", "que no te cierres", "atento"), listOf("Enciéndeme en la pantalla principal y di «Bark».", "Si el teléfono me cierra, sigue los pasos de «Que no me cierren» en Ajustes.", "Para descansar di «deja de escucharme»."), listOf("deja de escucharme", "no escuches por una hora", "abre los ajustes de Bark"), "abre los ajustes de Bark"),
    )
    val TODAS: List<Guia> get() = BASE + Modulos.TODOS.flatMap { it.guias }
    /** Las mismas, por grupos, para la pantalla «Qué puedo hacer». */
    val POR_TEMA: List<Pair<String, List<Guia>>> get() = listOf("Lo de todos los días" to BASE) + Modulos.TODOS.map { it.tema to it.guias }.filter { it.second.isNotEmpty() }

    fun buscar(tema: String): Guia? {
        val x = Texto.plano(tema).replace(Regex("^(?:el |la |los |las |lo de |tus? |mis? |al |a |del? )+"), "").trim(); if (x.length < 2) return null
        return TODAS.firstOrNull { x == Texto.plano(it.titulo) || x in it.alias }
            ?: TODAS.map { g -> g to (g.alias + Texto.plano(g.titulo)).maxOf { Texto.parecido(it, x) } }.filter { it.second >= 0.82 }.maxByOrNull { it.second }?.first
            ?: TODAS.firstOrNull { g -> g.alias.any { it.length > 4 && Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(x) } && x.split(' ').size <= 5 }
    }
}
