package mx.digipyme.bark.cerebro

import java.time.LocalDateTime

/** Lo que Bark entendió que quieres. [delicada] = pide permiso antes de hacerlo, como el de la PC. */
sealed class Orden(val delicada: Boolean = false) {
    /**
     * De un [Modulo]. [pide]: necesita tu permiso (borrar, mandar, cambiar un archivo). [completa]: ya no hace falta esperar a que siga hablando.
     * [mira]: solo lee, no cambia nada. [ajena]: trae texto que escribió alguien más. [privada]: con el teléfono bloqueado no se dice, y a la IA externa no le llega.
     */
    data class Propia(val modulo: String, val accion: String, val datos: Map<String, String> = emptyMap(), val pide: Boolean = false, val completa: Boolean = true, val mira: Boolean = false, val ajena: Boolean = false, val privada: Boolean = false) : Orden(pide) {
        operator fun get(k: String) = datos[k].orEmpty()
    }
    data class Ensenar(val frase: String, val pasos: String) : Orden()
    object LeerEnsenadas : Orden()
    data class ComoSeUsa(val titulo: String) : Orden()
    data class OlvidarEnsenada(val frase: String) : Orden(delicada = true)
    data class AbrirApp(val nombre: String) : Orden()
    data class AbrirAjustes(val seccion: String) : Orden()
    data class Volumen(val accion: String, val porcentaje: Int? = null, /** musica, alarma, timbre, notificaciones, llamada o todo */ val canal: String = "musica") : Orden()
    data class Linterna(val encender: Boolean) : Orden()
    data class Alarma(val cuando: LocalDateTime, val nombre: String) : Orden()
    data class Temporizador(val segundos: Long, val nombre: String) : Orden()
    data class Recordatorio(val cuando: LocalDateTime, val texto: String) : Orden()
    data class CuantoFalta(val que: String = "") : Orden()
    data class CancelarAvisos(val que: String) : Orden()
    data class Anotar(val texto: String) : Orden()
    object LeerNotas : Orden()
    data class BorrarNotas(val cual: String) : Orden(delicada = true)
    data class AgregarPendiente(val texto: String) : Orden()
    object LeerPendientes : Orden()
    data class CompletarPendiente(val cual: String) : Orden()
    data class Recordar(val dato: String) : Orden()
    object LeerRecuerdos : Orden()
    data class Olvidar(val que: String) : Orden(delicada = true)
    data class Musica(val accion: String) : Orden()
    data class PonerMusica(val busqueda: String, val app: String) : Orden()
    data class Buscar(val consulta: String, val sitio: String) : Orden()
    data class GuardarContacto(val nombre: String, val numero: String) : Orden()
    data class Llamar(val quien: String) : Orden(delicada = true)
    data class Mensaje(val quien: String, val texto: String) : Orden(delicada = true)
    object Hora : Orden()
    data class Fecha(val dias: Int = 0) : Orden()
    object Bateria : Orden()
    object Espacio : Orden()
    data class Calcular(val expresion: String) : Orden()
    object Ayuda : Orden()
    object Callar : Orden()
    /** Decir las respuestas en voz alta, o solo escribirlas. */
    data class Hablar(val si: Boolean) : Orden()
    object Dormir : Orden()
    data class PausarEscucha(val segundos: Long) : Orden()
    /** silencio, vibrar o normal. */
    data class Sonido(val modo: String) : Orden()
    data class NoMolestar(val encender: Boolean) : Orden()
    data class Brillo(val accion: String, val porcentaje: Int? = null) : Orden()
    /** Las apps abiertas (la vista de recientes): es a lo que casi todos llaman «pestañas» en un teléfono. */
    object CerrarRecientes : Orden()
    object PestanasNavegador : Orden()
    /** [nombre] vacío = la que está a la vista. */
    data class CerrarApp(val nombre: String) : Orden()
    object BorrarNotificaciones : Orden()
    /** inicio, atras, recientes, notificaciones, bloquear, captura o apagar. */
    data class Pantalla(val accion: String) : Orden()
    /** foto, selfie o video. */
    data class Camara(val modo: String) : Orden()
    object Repetir : Orden()
    data class MiNombre(val nombre: String) : Orden()
    object ComoMeLlamo : Orden()
    // Datos en vivo: necesitan internet
    /** [tipo]: general, lluvia, sale, mete, uv. [mudar]: guardar esa ciudad como la mía. */
    data class Clima(val ciudad: String = "", val dia: Int = 0, val tipo: String = "general", val mudar: Boolean = false) : Orden()
    data class Aire(val ciudad: String = "") : Orden()
    data class MiCiudad(val ciudad: String) : Orden()
    data class Cambio(val de: String, val a: String, val cantidad: Double) : Orden()
    data class Cripto(val id: String, val nombre: String) : Orden()
    data class Noticias(val tema: String = "") : Orden()
    data class Saber(val tema: String) : Orden()
    object Sismos : Orden()
    data class UsarIA(val encender: Boolean) : Orden()
    data class PreguntarIA(val pregunta: String) : Orden()

    /** Ya está completa: no hace falta esperar a ver si la persona sigue hablando («…a las siete» puede seguir con «y media»). */
    val cerrada get() = when (this) {
        is Linterna, is Sonido, is NoMolestar, CerrarRecientes, PestanasNavegador, BorrarNotificaciones, is Pantalla, is Camara, is Musica, Hora, Bateria, Espacio, Callar, Dormir, Repetir, Ayuda, ComoMeLlamo, LeerNotas, LeerPendientes, LeerRecuerdos, Sismos, is Fecha, is AbrirAjustes, is Cripto, is CuantoFalta, is UsarIA, is Hablar, is ComoSeUsa -> true
        is AbrirApp -> nombre.length >= 3
        is Propia -> completa
        // «sube el volumen… de la alarma», «ponlo al cinco… cincuenta»: con número ya dicho sí está completa
        is Volumen -> porcentaje != null && porcentaje >= 10 || accion == "silenciar" || canal != "musica"
        is Brillo -> porcentaje != null && porcentaje >= 10
        else -> false
    }
    /** No cambia nada en el teléfono. */
    val soloLee get() = when (this) { Hora, is Fecha, Bateria, Espacio, is Calcular, Ayuda, ComoMeLlamo, is Clima, is Aire, is Cambio, is Cripto, is Noticias, is Saber, Sismos, is CuantoFalta, LeerNotas, LeerPendientes, LeerRecuerdos, Repetir, LeerEnsenadas, is ComoSeUsa -> true; is Propia -> mira; else -> false }
    /** Trae texto que escribió alguien más. */
    val traeTexto get() = this is Noticias || this is Saber || this is Propia && ajena

    /** Falta un dato: Bark pregunta en vez de inventarlo. */
    data class Preguntar(val pregunta: String, val completar: String) : Orden()
}
