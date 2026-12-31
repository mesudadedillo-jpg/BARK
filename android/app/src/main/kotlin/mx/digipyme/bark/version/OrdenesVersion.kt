package mx.digipyme.bark.version

import mx.digipyme.bark.cerebro.Cerebro
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Taller

/** «Actualízate», «¿hay una versión nueva?», «¿qué versión tienes?». */
object OrdenesVersion : Modulo {
    override val nombre = "version"
    override val tema = "La app"
    private const val VER = "(?:una |alguna |la |tu )?(?:nueva )?(?:actualizacion(?:es)?|version(?:es)?)(?: (?:nuevas?|mas (?:nueva|reciente)|disponibles?|pendientes?|ultima))*"
    private const val TUYA = "(?: (?:de bark|de la app|de ti|tuya|para ti|para bark|para la app|disponible))?"
    private val BUSCAR = Regex("(?:busca(?:me|r)?|revisa(?:r)?|checa(?:r)?|hay|tienes|ve si hay|checa si hay|revisa si hay|dime si hay|ya hay|ya salio|salio) $VER$TUYA|(?:busca|revisa|checa|hay) (?:si (?:hay|tienes) )?actualizaciones$TUYA|estas actualizad[oa]|ya estas actualizad[oa]")
    private val PONER = Regex("actualizate(?: (?:ya|solo|sola|a la (?:nueva|ultima)(?: version)?))?|actualiza|actualiza(?:r)? (?:a )?(?:bark|la app|la aplicacion|esta app|tu app|tu version|la version de bark)|(?:instala|pon|ponte|baja|descarga)(?:te)? (?:la |tu )?(?:nueva |ultima )?(?:version nueva|actualizacion|nueva version|ultima version)$TUYA")
    private val CUAL = Regex("(?:en )?(?:que|cual) version (?:tienes|eres|traes|tengo|es|estas|usas|de bark tengo|de bark es)(?: tu)?|(?:cual es )?(?:tu|la) version(?: de(?: bark)?| actual)?|version de(?: bark)?|que version|(?:que hay de nuevo|que trae de nuevo|que novedades (?:hay|trae|tienes?|traes)) (?:en )?(?:bark|la app|esta version|la nueva version|la version nueva)|que hay de nuevo en|que (?:te )?(?:cambiaron|cambio) (?:en )?(?:la app|bark|esta version)|(?:abre|ve a|muestrame) (?:las )?actualizaciones")

    override fun entender(t: String): Orden? = if (t.length > 70) null else when { PONER.matches(t) -> "poner"; BUSCAR.matches(t) -> "buscar"; CUAL.matches(t) -> "ver"; else -> null }?.let { Orden.Propia(nombre, it) }

    override val ejemplos = listOf("actualízate", "busca una versión nueva", "qué versión tienes")
    override val frases = listOf("Ya tienes la versión más nueva.", "Hay una versión nueva. ¿La instalo?", "Va, la bajo y se instala. Tus cosas se quedan.", "Aquí está mi versión y lo que trae.", "Ya me estoy actualizando.", "Primero dame permiso de instalar. Es un solo toque.", "Va, la dejo para después.", "Aquí está la versión nueva.")
    override val guias = listOf(Guia("Actualizar Bark", listOf("actualizar", "version", "actualizacion", "version nueva", "novedades"), listOf("Di «actualízate» o entra a Ajustes, Actualizaciones.", "Bajo solo lo que cambió y Android la instala encima: tus notas y ajustes se quedan.", "La primera vez Android te pide permitir que Bark instale. Es una sola vez.", "Una vez al día reviso si hay versión nueva y te aviso. Eso se apaga en la misma pantalla."), listOf("actualízate", "qué versión tienes"), "busca una versión nueva"))

    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta {
        val ctx = taller.ctx; fun pantalla(listo: String) = Respuesta(taller.abrir(pantallaVersion(ctx), "la pantalla de actualizaciones", listo))
        if (o.accion == "ver") return pantalla(frases[3]); if (Actualizador.ocupado) return pantalla(frases[4])
        val n = try { Actualizador.buscar(ctx) } catch (e: Actualizador.Falla) { return Respuesta(e.message!!) } ?: return Respuesta(frases[0])
        fun poner(): Respuesta = if (!Actualizador.permitido(ctx)) pantalla(frases[5]) else if (Actualizador.conDatos(ctx)) pantalla(frases[7]) else { val r = pantalla(frases[2]); if (ServicioVersion.empezar(ctx)) r else Respuesta("Abre Bark y pídemelo otra vez.") }
        if (o.accion == "poner") return poner()
        return Respuesta(frases[1], seguir = true, siNo = true, fuente = "Bark ${n.nombre}", luego = { t -> when (Cerebro.siONo(t)) { true -> poner(); false -> Respuesta(frases[6]); null -> null } })
    }
}
