package mx.digipyme.bark.ui

import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * El movimiento del núcleo, igual al de la PC (nucleo-visual/CoreAnimation.js): recibe qué hace Bark y qué tan fuerte suena la voz, y dice cómo va cada pieza en este cuadro.
 * Depende del tiempo y no de cuántos cuadros hubo, y nada salta: cada valor persigue a su meta.
 */
class Latido(private val azar: Random = Random.Default) {
    enum class Modo { REPOSO, PENSANDO, HABLANDO }
    class Pulso(val pista: Int, val sector: Int, val vel: Float, val fuerza: Float) { var t = 0f }
    class Onda(val fuerza: Float) { var edad = 0f; var r = 0.25f; var a = 0f }

    var modo = Modo.REPOSO
    /** Escuchando: sigue en su azul, y se mueve con la voz de la persona. */
    var escucha = 0f
    /** Menos movimiento, si el teléfono lo pide. */
    var calma = false
    /** Cuánto morado lleva: 0 es el azul de siempre; 1, pensando. Al hablar se queda azul. */
    var morado = 0f; private set
    val giro = FloatArray(6); val escala = floatArrayOf(0f, 1f, 1f, 1f, 1f); val brillo = BRILLO[0].copyOf()
    val pulsos = ArrayList<Pulso>(); val ondas = ArrayList<Onda>()

    private val vel = GIRO[0].copyOf(); private val voz = FloatArray(5); private val base = BRILLO[0].copyOf(); private val fases = FloatArray(3) { azar.nextFloat() * TAU }
    private var t = 0f; private var golpe = 0f; private var ultima = -1f; private var proximo = 0f; private var agudo = 0f; private var hablo = 0f; private var antes = 0f

    fun avanzar(dt0: Float, sonido: Float) {
        val dt = dt0.coerceIn(0f, 0.1f); val real = dt0.coerceIn(0f, 1f); t += dt; // el color sí usa el tiempo real: en un teléfono lento no se queda morado de más
         val k = modo.ordinal; val hablando = modo == Modo.HABLANDO
        morado = hacia(morado, if (modo == Modo.PENSANDO) 1f else 0f, real, if (hablando) AZUL_AL_HABLAR else 0.42f).let { if (it < 0.002f) 0f else if (it > 0.998f) 1f else it }
        hablo = hacia(hablo, if (hablando) 1f else 0f, real, if (hablando) AZUL_AL_HABLAR else 0.42f)
        for (i in giro.indices) { vel[i] = hacia(vel[i], GIRO[k][i] * if (calma) 0.4f else 1f, dt, 0.7f); giro[i] = (giro[i] + vel[i] * 6 * dt) % 360 }

        val nivel = when (modo) { Modo.HABLANDO -> sonido; Modo.REPOSO -> sonido * escucha; else -> 0f }
        for (i in voz.indices) voz[i] = hacia(voz[i], nivel, dt, if (nivel > voz[i]) SUBE[i] else BAJA[i])
        val sube = maxOf(0f, sonido - antes) * 2.2f; antes = sonido; val filo = if (hablando) min(1f, sonido * 0.35f + sube) else 0f; agudo = hacia(agudo, filo, dt, if (filo > agudo) 0.02f else 0.09f)
        val tope = if (calma) 0.5f else 1f
        val lenta = (sin(t * 0.9f + fases[0]) + 0.6f * sin(t * 0.53f + fases[1])) / 1.6f; val viva = (sin(t * 5.3f + fases[0]) + 0.8f * sin(t * 8.9f + fases[1]) + 0.6f * sin(t * 3.1f + fases[2])) / 2.4f
        val respira = (1 - morado) * (1 - hablo) * (0.035f + 0.035f * lenta) + morado * (0.20f + 0.055f * viva) + hablo * 0.05f
        escala[NUCLEO] = min(1f, respira * tope + voz[0] * 0.95f); for (i in 1..4) escala[i] = 1 + voz[i] * CRECE[i] * tope
        for (i in base.indices) base[i] = hacia(base[i], BRILLO[k][i], dt, 0.35f)
        brillo[0] = base[0] + 0.05f * morado * viva + 0.40f * voz[1]; brillo[1] = base[1] + 0.06f * morado * viva + 1.05f * voz[1]; brillo[2] = base[2] + 0.45f * voz[1] + 0.75f * agudo
        brillo[3] = base[3] + 0.55f * voz[2]; brillo[4] = base[4] + 0.60f * voz[3]; brillo[5] = base[5] + 0.70f * voz[1]
        pulsos(dt, nivel); ondas(dt, nivel, hablando)
    }

    /** Luces que corren por los circuitos: de vez en cuando en reposo, seguidas al pensar, y con las sílabas al hablar. */
    private fun pulsos(dt: Float, nivel: Float) {
        pulsos.removeAll { it.t += dt * it.vel; it.t >= 1 }; proximo -= dt * if (calma) 0.4f else 1f; val k = modo.ordinal
        if (proximo > 0 || pulsos.size >= TOPE[k] || (modo == Modo.HABLANDO && nivel < 0.12f)) return
        proximo = CADA[k] * (0.5f + azar.nextFloat()); val larga = azar.nextFloat() < if (k == 0) 0.7f else 0.45f
        pulsos += Pulso(if (larga) PISTAS - 1 - azar.nextInt(2) else azar.nextInt(PISTAS - 2), azar.nextInt(5), VEL[k] * (0.8f + 0.5f * azar.nextFloat()), when (k) { 0 -> 0.55f; 1 -> 1f; else -> 0.55f + 0.45f * nivel })
    }

    /** Una onda por cada arranque de sílaba: cuando la voz sube de golpe. */
    private fun ondas(dt: Float, nivel: Float, hablando: Boolean) {
        ondas.removeAll { o -> o.edad += dt / 0.85f; if (o.edad < 1) { o.r = 0.25f + 0.74f * (1 - (1 - o.edad).pow(1.8f)); o.a = o.fuerza * (1 - o.edad).pow(1.6f) * min(1f, o.edad * 8) }; o.edad >= 1 }
        golpe = hacia(golpe, nivel, dt, 0.16f)
        if (hablando && !calma && nivel > 0.45f && nivel - golpe > 0.24f && t - ultima > 0.26f && ondas.size < 3) { ultima = t; ondas += Onda(0.10f + 0.22f * nivel) }
    }
    /** ¿Ya se quedó quieto, sin voz ni cambios de color? Entonces se puede dibujar más despacio. */
    val quieto get() = modo == Modo.REPOSO && morado == 0f && voz[0] < 0.01f && ondas.isEmpty()

    companion object {
        const val PISTAS = 8; const val TAU = 6.2831855f
        const val BORDE = 0; const val MARCAS = 1; const val ARO = 2; const val HELICES = 3; const val COLLAR = 4; const val IRIS = 5 // giros
        const val NUCLEO = 0; const val E_COLLAR = 1; const val E_HELICES = 2; const val E_ARO = 3; const val E_BORDE = 4 // escalas
        const val B_NUCLEO = 0; const val B_HALO = 1; const val B_CIRCUITOS = 2; const val B_HELICES = 3; const val B_ARO = 4; const val B_COLLAR = 5
        /** Al hablar, el azul entra casi con la primera sílaba, también en respuestas cortas. */
        private const val AZUL_AL_HABLAR = 0.14f
        /** Vueltas por minuto de cada pieza en reposo, pensando y hablando. */
        private val GIRO = arrayOf(floatArrayOf(0.35f, -0.22f, 0.16f, 0.20f, -0.5f, 0.4f), floatArrayOf(2.6f, -1.8f, 0.9f, 1.1f, -4.5f, 5f), floatArrayOf(0.9f, -0.7f, 0.35f, 0.45f, -1.2f, 1.2f))
        private val BRILLO = arrayOf(floatArrayOf(0.80f, 0.62f, 0.52f, 0.88f, 0.80f, 0.80f), floatArrayOf(1.12f, 1.05f, 0.95f, 1.10f, 1.05f, 1.20f), floatArrayOf(0.92f, 0.75f, 0.72f, 0.95f, 0.88f, 0.95f))
        private val CRECE = floatArrayOf(1f, 0.075f, 0.030f, 0.034f, 0.050f); private val SUBE = floatArrayOf(0.042f, 0.060f, 0.075f, 0.110f, 0.150f); private val BAJA = floatArrayOf(0.080f, 0.130f, 0.220f, 0.280f, 0.340f)
        private val TOPE = intArrayOf(3, 22, 16); private val CADA = floatArrayOf(1.5f, 0.075f, 0.13f); private val VEL = floatArrayOf(0.45f, 1.15f, 1.4f)
        private fun hacia(x: Float, meta: Float, dt: Float, tau: Float) = meta + (x - meta) * exp(-dt / tau)
    }
}
