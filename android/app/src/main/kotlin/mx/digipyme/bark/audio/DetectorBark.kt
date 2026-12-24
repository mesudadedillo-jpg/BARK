package mx.digipyme.bark.audio

import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Detector de la palabra «Bark»: el promedio de dos redes muy pequeñas (77 mil pesos cada una)
 * entrenadas con voces sintéticas en español; juntas se equivocan menos que cualquiera sola. Está escrito en Kotlin puro porque corre todo el tiempo: gasta mucho
 * menos que un reconocedor completo y no depende de ninguna librería.
 *
 * Recibe audio de 16 kHz en bloques de 100 ms y devuelve qué tan segura está de haber oído
 * «Bark» en el último segundo (0 = indiferente, positivo = parece «Bark»).
 */
class DetectorBark(entrada: InputStream) {

    private class Capa(val ancho: Int, val entra: Int, val sale: Int, val paso: Int, val pesos: FloatArray, val sesgo: FloatArray)

    private class Red(val convoluciones: List<Capa>, val densa1: Capa, val densa2: Capa)

    private val redes: List<Red>

    init {
        val d = DataInputStream(entrada.buffered())
        require(d.readInt() == MAGIA) { "El archivo del detector no es válido." }
        fun flotantes(n: Int) = FloatArray(n) { d.readFloat() }
        fun capa(): Capa {
            val ancho = d.readInt(); val entra = d.readInt(); val sale = d.readInt(); val paso = d.readInt()
            return Capa(ancho, entra, sale, paso, flotantes(ancho * entra * sale), flotantes(sale))
        }
        redes = List(d.readInt()) { Red(List(3) { capa() }, capa(), capa()) }
        d.close()
    }

    private val mel = RasgosMel()
    private val rasgos = FloatArray(CONTEXTO * RasgosMel.BANDAS)   // anillo de tramas
    private var trama = 0                                         // tramas escritas en total
    private val resto = FloatArray(RasgosMel.VENTANA + BLOQUE)
    private var enResto = 0
    private var anterior = 0f

    fun reiniciar() {
        trama = 0; enResto = 0; anterior = SILENCIO
    }

    /** Procesa audio nuevo (−1..1) y devuelve la puntuación suavizada de los dos últimos bloques. */
    fun procesar(audio: FloatArray, desde: Int = 0, hasta: Int = audio.size): Float {
        var i = desde
        while (i < hasta) {
            val n = min(hasta - i, resto.size - enResto)
            System.arraycopy(audio, i, resto, enResto, n)
            enResto += n; i += n
            var inicio = 0
            while (enResto - inicio >= RasgosMel.VENTANA) {
                mel.calcular(resto, inicio, rasgos, (trama % CONTEXTO) * RasgosMel.BANDAS)
                trama++
                inicio += RasgosMel.SALTO
            }
            System.arraycopy(resto, inicio, resto, 0, enResto - inicio)
            enResto -= inicio
        }
        if (trama < CONTEXTO) return SILENCIO
        val ahora = puntuar()
        val suave = (ahora + anterior) / 2
        anterior = ahora
        return suave
    }

    private fun puntuar(): Float {
        val bandas = RasgosMel.BANDAS
        val x = FloatArray(CONTEXTO * bandas)
        val inicio = trama % CONTEXTO
        for (t in 0 until CONTEXTO) System.arraycopy(rasgos, ((inicio + t) % CONTEXTO) * bandas, x, t * bandas, bandas)
        // Se resta la media de la ventana: así da igual hablar de cerca o de lejos.
        val media = x.sum() / x.size
        for (k in x.indices) x[k] = (x[k] - media) / 4f
        var suma = 0f
        for (r in redes) suma += evaluar(r, x)
        return suma / redes.size
    }

    private fun evaluar(red: Red, entrada: FloatArray): Float {
        var x = entrada
        var largo = CONTEXTO
        for (c in red.convoluciones) {
            val salida = (largo - c.ancho) / c.paso + 1
            x = convolucion(c, x, salida)
            largo = salida
        }
        x = densa(red.densa1, x, true)
        return densa(red.densa2, x, false)[0]
    }

    private fun convolucion(c: Capa, x: FloatArray, salida: Int): FloatArray {
        val y = FloatArray(salida * c.sale)
        for (t in 0 until salida) {
            val by = t * c.sale
            System.arraycopy(c.sesgo, 0, y, by, c.sale)
            for (w in 0 until c.ancho) {
                val bx = (t * c.paso + w) * c.entra
                for (e in 0 until c.entra) {
                    val v = x[bx + e]
                    if (v == 0f) continue
                    val bp = (w * c.entra + e) * c.sale
                    for (s in 0 until c.sale) y[by + s] += v * c.pesos[bp + s]
                }
            }
            for (s in 0 until c.sale) if (y[by + s] < 0f) y[by + s] = 0f
        }
        return y
    }

    private fun densa(c: Capa, x: FloatArray, relu: Boolean): FloatArray {
        val y = c.sesgo.copyOf()
        for (e in x.indices) {
            val v = x[e]
            if (v == 0f) continue
            val bp = e * c.sale
            for (s in 0 until c.sale) y[s] += v * c.pesos[bp + s]
        }
        if (relu) for (s in y.indices) if (y[s] < 0f) y[s] = 0f
        return y
    }

    companion object {
        const val MAGIA = 0x4241524C
        const val CONTEXTO = 98      // tramas de 10 ms: un segundo de audio
        const val BLOQUE = 1600      // 100 ms a 16 kHz
        const val SILENCIO = -9f
    }
}

/** Energía en 40 bandas mel, igual que en el entrenamiento (ver herramientas/detector/feat.py). */
class RasgosMel {
    private val hann = FloatArray(VENTANA) { (0.5 - 0.5 * cos(2 * PI * it / VENTANA)).toFloat() }
    private val re = FloatArray(FFT)
    private val im = FloatArray(FFT)
    private val potencia = FloatArray(FFT / 2 + 1)
    private val coseno = FloatArray(FFT / 2) { cos(2 * PI * it / FFT).toFloat() }
    private val seno = FloatArray(FFT / 2) { -sin(2 * PI * it / FFT).toFloat() }
    private val desde = IntArray(BANDAS)
    private val filtros: Array<FloatArray>

    init {
        fun aMel(f: Double) = 2595 * log10(1 + f / 700)
        fun aHz(m: Double) = 700 * (10.0.pow(m / 2595) - 1)
        val a = aMel(60.0); val b = aMel(7600.0)
        val puntos = DoubleArray(BANDAS + 2) { aHz(a + (b - a) * it / (BANDAS + 1)) }
        filtros = Array(BANDAS) { i ->
            val (x, y, z) = Triple(puntos[i], puntos[i + 1], puntos[i + 2])
            val todos = FloatArray(FFT / 2 + 1) { k ->
                val f = k * 16000.0 / FFT
                max(0.0, min((f - x) / (y - x), (z - f) / (z - y))).toFloat()
            }
            val primero = todos.indexOfFirst { it > 0f }.coerceAtLeast(0)
            val ultimo = todos.indexOfLast { it > 0f }
            desde[i] = primero
            if (ultimo < primero) FloatArray(0) else todos.copyOfRange(primero, ultimo + 1)
        }
    }

    fun calcular(audio: FloatArray, inicio: Int, destino: FloatArray, posicion: Int) {
        for (i in 0 until FFT) { re[i] = if (i < VENTANA) audio[inicio + i] * hann[i] else 0f; im[i] = 0f }
        fft()
        for (k in potencia.indices) potencia[k] = re[k] * re[k] + im[k] * im[k]
        for (b in 0 until BANDAS) {
            var suma = 0f
            val f = filtros[b]
            for (k in f.indices) suma += f[k] * potencia[desde[b] + k]
            destino[posicion + b] = ln(suma + 1e-6f)
        }
    }

    private fun fft() {
        var j = 0
        for (i in 1 until FFT) {
            var bit = FFT shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val r = re[i]; re[i] = re[j]; re[j] = r; val m = im[i]; im[i] = im[j]; im[j] = m }
        }
        var tam = 2
        while (tam <= FFT) {
            val mitad = tam / 2; val salto = FFT / tam
            var i = 0
            while (i < FFT) {
                for (k in 0 until mitad) {
                    val c = coseno[k * salto]; val s = seno[k * salto]
                    val a = i + k; val b = a + mitad
                    val r = re[b] * c - im[b] * s; val m = re[b] * s + im[b] * c
                    re[b] = re[a] - r; im[b] = im[a] - m
                    re[a] += r; im[a] += m
                }
                i += tam
            }
            tam *= 2
        }
    }

    companion object {
        const val VENTANA = 400
        const val SALTO = 160
        const val FFT = 512
        const val BANDAS = 40
    }
}
