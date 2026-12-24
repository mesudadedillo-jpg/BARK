package mx.digipyme.bark.cerebro

import java.time.LocalDateTime

/** Lo que Bark entendió que quieres. [delicada] = pide permiso antes de hacerlo, como el de la PC. */
sealed class Orden(val delicada: Boolean = false) {
    data class AbrirApp(val nombre: String) : Orden()
    data class AbrirAjustes(val seccion: String) : Orden()
    data class Volumen(val accion: String, val porcentaje: Int? = null) : Orden()
    data class Linterna(val encender: Boolean) : Orden()
    data class Alarma(val cuando: LocalDateTime, val nombre: String) : Orden()
    data class Temporizador(val segundos: Long, val nombre: String) : Orden()
    data class Recordatorio(val cuando: LocalDateTime, val texto: String) : Orden()
    data class CuantoFalta(val que: String = "") : Orden()
    data class CancelarAvisos(val que: String) : Orden(delicada = true)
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
    object Dormir : Orden()
    data class PausarEscucha(val segundos: Long) : Orden()
    object NoMolestarAjuste : Orden()
    /** Falta un dato: Bark pregunta en vez de inventarlo. */
    data class Preguntar(val pregunta: String, val completar: String) : Orden()
}
