package mx.digipyme.bark.ui

/** Bark: colores y medidas, iguales a los de la PC. Sale de fuente/generar.js. No editar a mano. */
object Estilo {
    const val NEGRO = 0xFF000000.toInt()
    const val PANEL = 0xFF0A0F18.toInt()
    const val ALTO = 0xFF101827.toInt()
    const val CONTROL = 0xFF18233A.toInt()
    const val HUECO = 0xFF04070C.toInt()
    const val BORDE = 0xFF22304A.toInt()
    const val BORDE_FUERTE = 0xFF3A4E70.toInt()
    const val METAL = 0xFF5A6C8A.toInt()
    const val TEXTO = 0xFFE8F2FB.toInt()
    const val SUAVE = 0xFFA0B2C7.toInt()
    const val TENUE = 0xFF7D91A9.toInt()
    const val TINTA = 0xFF00131C.toInt()
    const val REPOSO = 0xFF00CFFF.toInt()
    const val REPOSO_2 = 0xFF2674FF.toInt()
    const val REPOSO_HONDO = 0xFF092662.toInt()
    const val REPOSO_CLARO = 0xFFD6F8FF.toInt()
    const val PENSANDO = 0xFFB66BFF.toInt()
    const val PENSANDO_LUZ = 0xFFA020F0.toInt()
    const val PENSANDO_2 = 0xFF6248FF.toInt()
    const val PENSANDO_HONDO = 0xFF281068.toInt()
    const val PENSANDO_CLARO = 0xFFECD8FF.toInt()
    const val HABLANDO = 0xFF00CFFF.toInt()
    const val HABLANDO_LUZ = 0xFF00CFFF.toInt()
    const val HABLANDO_2 = 0xFF2674FF.toInt()
    const val HABLANDO_HONDO = 0xFF092662.toInt()
    const val HABLANDO_CLARO = 0xFFD6F8FF.toInt()
    const val BIEN = 0xFF3FE0A0.toInt()
    const val OJO = 0xFFFFC24D.toInt()
    const val PELIGRO = 0xFFFF5468.toInt()

    // Esquinas cortadas, en dp
    const val CORTE_CHICO = 6f
    const val CORTE_CONTROL = 9f
    const val CORTE_TARJETA = 13f
    const val CORTE_VENTANA = 18f

    // Letra, en sp
    const val T_NOTA = 13f
    const val T_CHICA = 14f
    const val T_BASE = 16f
    const val T_LEER = 16f
    const val T_GRUPO = 16f
    const val T_TITULO = 20f
    const val T_PORTADA = 28f

    // Movimiento, en milisegundos
    const val MS_TOQUE = 90L
    const val MS_RAPIDO = 140L
    const val MS_NORMAL = 220L
    const val MS_LENTO = 420L
    const val MS_ESTADO = 600L
}
