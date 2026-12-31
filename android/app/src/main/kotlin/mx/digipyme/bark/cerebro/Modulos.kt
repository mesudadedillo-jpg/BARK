package mx.digipyme.bark.cerebro

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.ia.IA
import mx.digipyme.bark.servicio.Avisos
import mx.digipyme.bark.servicio.ServicioBark

/**
 * Las funciones grandes (limpieza, música, documentos…) viven cada una en su paquete y se anuncian aquí.
 * Para agregar una: un `object` que implemente [Modulo] y una línea en [TODOS].
 */
object Modulos {
    val TODOS: List<Modulo> = listOf(
        mx.digipyme.bark.dia.OrdenesDia,
        mx.digipyme.bark.limpieza.OrdenesLimpieza,
        mx.digipyme.bark.musica.OrdenesMusica,
        mx.digipyme.bark.conectores.OrdenesConectores,
        mx.digipyme.bark.documentos.OrdenesDocumentos,
        mx.digipyme.bark.medios.OrdenesMedios,
        mx.digipyme.bark.version.OrdenesVersion,
        mx.digipyme.bark.ui.OrdenesPantallas,
        mx.digipyme.bark.encima.OrdenesEncima,
        mx.digipyme.bark.encima.Nombres,
        mx.digipyme.bark.encima.Paginas,
    )

    fun entender(t: String): Orden? = TODOS.firstNotNullOfOrNull { it.entender(t) }
    /** Nadie la reconoció tal cual: ¿trae palabras que apunten a una herramienta? */
    fun quiza(t: String): Quiza? = TODOS.firstNotNullOfOrNull { it.quiza(t) }
    fun de(o: Orden.Propia): Modulo = TODOS.first { it.nombre == o.modulo }
}

/** Una corazonada. [pregunta] null = está claro y se hace; si no, primero se pregunta. */
class Quiza(val orden: Orden, val pregunta: String? = null)

interface Modulo {
    /** Corto y sin espacios. Va en cada [Orden.Propia] que devuelve. */
    val nombre: String

    /** Cómo se llama su grupo en la pantalla «Qué puedo hacer». */
    val tema: String get() = nombre.replaceFirstChar { it.uppercase() }

    /**
     * ¿Esta frase es para mí? [t] llega en minúsculas, sin acentos, sin signos, sin «por favor» y con los números en cifras.
     * Se pregunta antes que a las órdenes de siempre y en cada frase: tiene que ser rápido y estricto (expresiones completas,
     * no «contiene»). null = no es mío. [Orden.Preguntar] = es mío pero falta un dato.
     */
    fun entender(t: String): Orden?

    /** Lo que se dijo con otras palabras, o con una sola palabra suelta. Se pregunta al final, cuando nadie más entendió la frase. */
    fun quiza(t: String): Quiza? = null

    /** Una frase de ejemplo por función, tal como se dice. Las aprende la IA y sirven para «¿quisiste decir…?». Los datos van en MAYÚSCULAS. */
    val ejemplos: List<String>

    /** Lo que contesta siempre igual: se graba con la voz de Bark para que suene al instante. */
    val frases: List<String> get() = emptyList()

    /** Cómo se usa cada herramienta, para «¿cómo uso…?» y la pantalla «Qué puedo hacer». */
    val guias: List<Guia> get() = emptyList()

    /** Hace la orden y dice lo que de verdad pasó. Corre fuera del hilo de la pantalla. Lo que tarde más de unos segundos va en otro hilo y termina con [Taller.avisar]. */
    fun hacer(taller: Taller, o: Orden.Propia): Cerebro.Respuesta

    /** Solo si la orden es [Orden.delicada]: la pregunta de permiso con los datos reales. null = no hay nada que hacer. */
    fun pregunta(taller: Taller, o: Orden.Propia): String? = "¿Lo hago?"
}

/** Lo que Bark le presta a un módulo. */
class Taller(val ctx: Context, val ajustes: Ajustes, val ia: IA, /** El modelo del teléfono: instrucciones y texto. null = no está descargado. */ val local: ((String, String) -> String?)? = null, private val abrir: (Intent, String, String) -> String) {
    /** Abre una pantalla aunque Bark esté atrás; si Android no deja, queda una notificación. Devuelve lo que hay que decir. */
    fun abrir(i: Intent, que: String, listo: String) = abrir.invoke(i, que, listo)

    /** Al terminar algo largo: lo dice si Bark está encendido, y deja una notificación que abre [alTocar]. */
    fun avisar(texto: String, alTocar: Intent? = null) {
        ServicioBark.actual?.anunciar(texto)
        if (alTocar != null) Avisos.tocarParaAbrir(ctx, texto, PendingIntent.getActivity(ctx, texto.hashCode(), alTocar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
}
