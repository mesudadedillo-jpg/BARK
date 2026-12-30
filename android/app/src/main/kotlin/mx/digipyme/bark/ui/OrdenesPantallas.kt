package mx.digipyme.bark.ui

import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Taller

/** Llegar hablando a cualquier pantalla o ajuste de Bark: «abre mis notas», «abre los ajustes de voz», «dónde cambio la voz». */
object OrdenesPantallas : Modulo {
    override val nombre = "pantallas"
    override val tema = "La app"
    private const val ABRE = "(?:abre|abreme|ver|quiero ver|dejame ver|ve a|vamos a|llevame a|entra a|enseñame)"
    private val MIAS = listOf(
        "notas" to Regex("$ABRE (?:a )?(?:mis notas|mis apuntes|la pantalla de notas)"),
        "pendientes" to Regex("(?:abre|abreme|ve a|vamos a|llevame a|entra a) (?:a )?(?:mis pendientes|mis tareas|mi lista de pendientes|la pantalla de pendientes)"),
        "avisos" to Regex("(?:$ABRE|muestrame|cuales son) (?:a )?(?:mis (?:recordatorios|avisos|temporizadores)|la pantalla de recordatorios)|mis recordatorios|que recordatorios tengo"),
        "recuerdos" to Regex("$ABRE (?:a )?mis recuerdos"),
        "ensenado" to Regex("$ABRE (?:a )?(?:mis ordenes|las ordenes que te enseñe|mis rutinas|mis atajos)"),
        "todo" to Regex("$ABRE (?:a )?(?:todas (?:las|tus) (?:opciones|funciones|herramientas)|el buscador|todo lo que (?:tienes|hay))|(?:busca|buscar) (?:una )?opcion"),
    )
    private val AJUSTES = Regex("(?:$ABRE|muestrame|cambia|cambiar) (?:a )?(?:los |las |la |tus )?(?:ajustes|opciones|configuracion) (?:de |del |para )(?:la |el |lo |los |las |tu )?(.+?)(?: de bark)?")
    private val DONDE = Regex("(?:en )?donde (?:se )?(?:cambio|cambia|pongo|pone|quito|quita|apago|apaga|activo|activa|desactivo|desactiva|prendo|prende|ajusto|ajusta|configuro|configura|elijo|elige|conecto|conecta|encuentro|esta (?:la opcion|el ajuste|el boton|la opcion para|el ajuste para)|viene la opcion)(?: (?:de|para|que))? (?:cambiar |poner |quitar |apagar |activar )?(?:la |el |lo |los |las |mi |mis |tu |una? )?(.+)")
    /** Estos son ajustes de Android, no míos: los abre la orden de siempre. */
    private val DE_ANDROID = Regex("(?:del? )?(?:bark|wi ?-?fi|internet|bluetooth|datos(?: moviles)?|avion|modo avion|ubicacion|gps|telefono|celular|pantalla|android|bateria|sonido|red(?:es)?|fecha|hora|idioma|teclado|pagina|apps?|aplicaciones|sim|llamadas)")

    override fun entender(t: String): Orden? {
        if (t.length > 90) return null
        MIAS.firstOrNull { it.second.matches(t) }?.let { return Orden.Propia(nombre, it.first) }
        AJUSTES.matchEntire(t)?.groupValues?.get(1)?.let { x -> if (!DE_ANDROID.matches(x)) seccion(x)?.let { return Orden.Propia(nombre, "ajuste", mapOf("que" to it)) } }
        DONDE.matchEntire(t)?.groupValues?.get(1)?.let { x -> if (!DE_ANDROID.matches(x)) Indice.buscar(x, exacto = true, tope = 1).firstOrNull()?.takeIf { it.donde != "Cómo se usa" }?.let { return Orden.Propia(nombre, "ir", mapOf("que" to it.titulo)) } }
        return null
    }
    private val NOMBRES = mapOf("voz" to "voz", "habla" to "voz", "escucha" to "escucha", "microfono" to "escucha", "oido" to "escucha", "permisos" to "permisos", "ia" to "ia", "ia externa" to "ia", "inteligencia artificial" to "ia", "gemini" to "ia", "modelo" to "cerebro", "cerebro" to "cerebro", "memoria" to "memoria", "datos en vivo" to "datos", "clima" to "datos", "ciudad" to "datos", "ordenes" to "ensenado")
    private fun seccion(x: String) = NOMBRES[x]

    override val ejemplos = listOf("abre mis notas", "abre mis pendientes", "abre mis recordatorios", "abre los ajustes de voz", "dónde cambio la voz", "abre todas las opciones")
    override val guias = listOf(
        Guia("Encontrar cualquier opción", listOf("buscador", "buscar una opcion", "opciones", "encontrar opciones", "menu"), listOf("Toca la lupa de la pantalla principal y escribe una palabra, por ejemplo «brillo».", "También sale lo que buscas al escribir en el campo de abajo.", "O pregúntame dónde está y te llevo."), listOf("dónde cambio la voz", "abre los ajustes de voz", "abre mis notas", "abre todas las opciones"), "abre todas las opciones"),
    )
    private val DICE = mapOf("notas" to "Aquí están tus notas.", "pendientes" to "Aquí están tus pendientes.", "avisos" to "Aquí están tus recordatorios.", "recuerdos" to "Aquí están tus recuerdos.", "ensenado" to "Aquí están tus órdenes.", "todo" to "Aquí está todo lo que hay.", "ajuste" to "Aquí están mis ajustes.", "ir" to "Aquí está.")
    override val frases = DICE.values.toList()

    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta {
        val a = when (o.accion) {
            "todo" -> Destino(BuscarActivity::class.java); "ensenado" -> Destino(AjustesActivity::class.java, "ir" to "ensenado"); "ajuste" -> Destino(AjustesActivity::class.java, "ir" to o["que"])
            "ir" -> Indice.TODO.first { it.titulo == o["que"] }.a; else -> Destino(NotasActivity::class.java, "ver" to o.accion)
        }
        return Respuesta(taller.abrir(a.intent(taller.ctx), "esa pantalla", DICE.getValue(o.accion)))
    }
}
