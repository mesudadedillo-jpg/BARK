package mx.digipyme.bark.ui

/** ¿Hay alguna pantalla de Bark a la vista? Entonces Android sí lo deja abrir otras. Cada Activity llama [entra] en onStart y [sale] en onStop. */
object Pantallas {
    @Volatile private var n = 0
    val visible get() = n > 0
    fun entra() { n++ }
    fun sale() { n = maxOf(0, n - 1) }
}
