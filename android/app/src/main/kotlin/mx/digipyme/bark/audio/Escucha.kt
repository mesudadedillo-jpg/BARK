package mx.digipyme.bark.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import mx.digipyme.bark.sistema
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Centro
import mx.digipyme.bark.Estado
import mx.digipyme.bark.Tiempos
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * El micrófono de Bark. Escucha de forma continua en tres escalones, del más barato al más caro:
 * 1. Mide el volumen. En silencio no hace nada más.
 * 2. Si hay sonido, el detector chico busca la palabra «Bark».
 * 3. Solo después de oírla graba la orden, en memoria, hasta que dejas de hablar.
 * Nunca escribe audio en disco: lo que no es una orden se pisa a los tres segundos.
 */
class Escucha(private val ctx: Context, private val ajustes: Ajustes, private val eventos: Eventos) {
    interface Eventos {
        /** Audio de una orden. [puntaje] es la seguridad del detector; null si se tocó el orbe o era una respuesta. */
        fun orden(audio: FloatArray, puntaje: Float?, huboVoz: Boolean, pausa: Int)
        /** Hizo una pausa corta: conviene ir entendiendo ya. [pausa] la identifica; si sigue hablando, no vale. */
        fun pausa(audio: FloatArray, puntaje: Float?, huboVoz: Boolean, pausa: Int)
        /** Dijeron «Bark»: hay que callarse si estaba hablando. */
        fun despertar(puntaje: Float)
        val hablando: Boolean
        val ignorarNombre: Boolean
    }

    private enum class Modo { ESPERA, ORDEN, PROCESANDO }

    @Volatile private var activa = false
    @Volatile private var modo = Modo.ESPERA
    @Volatile private var pedido: Float? = null      // escuchar ya, sin decir «Bark» (segundos de espera)
    @Volatile private var silenciada = false
    private var hilo: Thread? = null
    /** Calibración: mientras no sea null, Bark no se activa y cada palabra dicha entrega su puntaje. */
    @Volatile var calibrando: ((Float) -> Unit)? = null

    private val anillo = FloatArray(HZ * 3)
    private var pos = 0L

    val encendida get() = activa

    /** Del ajuste de sensibilidad (0..100) al puntaje mínimo del detector. */
    val umbral get() = umbralDe(ajustes.sensibilidad)

    fun iniciar() {
        if (activa) return
        activa = true; modo = Modo.ESPERA
        hilo = thread(name = "bark-escucha", priority = Thread.MAX_PRIORITY) { try { escuchar() } catch (e: Exception) {
            Log.e("Bark", "escucha", e); activa = false; Centro.fijar(Estado.OCUPADO, e.message.orEmpty()) } }
    }

    fun detener() { activa = false; hilo?.join(1500); hilo = null }

    /** Escuchar una orden sin decir «Bark» (al tocar el orbe o cuando Bark hizo una pregunta). */
    fun escucharYa(espera: Float = 6f) { pedido = espera }

    /** La orden de esa pausa ya estaba completa: no esperar más silencio. */
    fun cerrarEn(pausa: Int) { cerrar = pausa }
    @Volatile private var cerrar = 0
    /** La pausa en curso, o 0 si ya siguió hablando: lo que se entendió de una anterior ya no sirve. */
    @Volatile var pausaActual = 0; private set
    /** Dijo solo «Bark»: suena el tono para que siga. */
    fun invitar() { invita = true }
    @Volatile private var invita = false

    /** Escribiste o tocaste algo mientras escuchaba: esa espera ya no cuenta. Si no, su silencio llegaba después y borraba la pregunta nueva. */
    fun olvidar() { olvida = true }
    @Volatile private var olvida = false
    /** El cerebro terminó: vuelve a esperar la palabra. */
    fun terminado() { if (modo == Modo.PROCESANDO) modo = Modo.ESPERA }

    @SuppressLint("MissingPermission") // el servicio comprueba el permiso antes de iniciar
    private fun escuchar() {
        val detector = DetectorBark(ctx.assets.open("bark_detector.bin"))
        // Si la librería de modelos no carga en este teléfono, basta con medir el volumen.
        val vad = try { Vad(ctx.assets, VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(model = "silero_vad.onnx", windowSize = 512), sampleRate = HZ, numThreads = 1)) } catch (e: Throwable) { Log.w("Bark", "vad", e); null }
        val minimo = AudioRecord.getMinBufferSize(HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(minimo, HZ * 2))
        check(rec.state == AudioRecord.STATE_INITIALIZED) { "No pude abrir el micrófono." }
        val eco = if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
        val am = ctx.sistema<AudioManager>()
        val aviso = if (Build.VERSION.SDK_INT >= 29) object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(c: MutableList<AudioRecordingConfiguration>) {
                val mia = c.firstOrNull { it.clientAudioSessionId == rec.audioSessionId } ?: return
                silenciada = mia.isClientSilenced
                if (modo == Modo.ESPERA && !eventos.hablando) Centro.fijar(if (silenciada) Estado.OCUPADO else Estado.ESPERA)
            }
        } else null
        aviso?.let { am.registerAudioRecordingCallback(it, Handler(Looper.getMainLooper())) }
        val tono = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 45) }.getOrNull()

        val crudo = ShortArray(DetectorBark.BLOQUE)
        val bloque = FloatArray(DetectorBark.BLOQUE)
        val orden = Grabacion(); var pausas = 0; var pausa = 0
        val paraVad = FloatArray(512); var enVad = 0
        var ruido = 0.002f; var abierta = 0; var reposo = 0; var mejor = DetectorBark.SILENCIO
        rec.startRecording()
        check(rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Otra app tiene el micrófono." }
        if (!eventos.hablando) Centro.fijar(Estado.ESPERA)
        try {
            while (activa) {
                val n = prueba?.invoke(crudo) ?: rec.read(crudo, 0, crudo.size)
                if (n < 0) throw IllegalStateException("El micrófono dejó de responder ($n).")
                if (n == 0) continue
                var e = 0f
                for (i in 0 until n) { val v = crudo[i] / 32768f; bloque[i] = v; e += v * v; anillo[(pos++ % anillo.size).toInt()] = v }
                val rms = sqrt(e / n)

                if (olvida) { olvida = false; if (modo == Modo.ORDEN) modo = Modo.ESPERA }
                pedido?.let { espera ->
                    pedido = null; modo = Modo.ORDEN; orden.empezar(FloatArray(0), null, espera); vad?.reset(); enVad = 0; pausa = 0; cerrar = 0; invita = false
                    Centro.fijar(Estado.ESCUCHANDO); if (ajustes.tonos) tono?.startTone(ToneGenerator.TONE_PROP_BEEP, 60)
                }

                when (modo) {
                    Modo.ORDEN -> {
                        Centro.nivel = min(1f, rms * 9f)
                        orden.agregar(bloque, n)
                        var voz = false
                        for (i in 0 until n) { paraVad[enVad++] = bloque[i]; if (enVad == 512) { enVad = 0; if (vad != null && vad.compute(paraVad) > 0.5f) voz = true } }
                        if (vad == null) voz = rms > max(0.004f, ruido * 3f)
                        if (voz && orden.cuenta(n / HZ.toFloat())) { pausa = 0; pausaActual = 0 }
                        if (invita) { invita = false; if (pausa != 0 && !orden.huboVoz && ajustes.tonos && !eventos.hablando) tono?.startTone(ToneGenerator.TONE_PROP_BEEP, 60) }
                        val paso = orden.paso(voz, n / HZ.toFloat())
                        when (if (cerrar != 0 && cerrar == pausa) Grabacion.Paso.FIN else paso) {
                            Grabacion.Paso.PAUSA -> { pausa = ++pausas; pausaActual = pausa; eventos.pausa(orden.copia(), orden.puntaje, orden.huboVoz, pausa) }
                            Grabacion.Paso.FIN -> if (olvida) modo = Modo.ESPERA else {
                                modo = Modo.PROCESANDO; Centro.fijar(Estado.PENSANDO); cerrar = 0
                                Tiempos.termino(SystemClock.elapsedRealtime() - (orden.silencio * 1000).toLong())
                                eventos.orden(orden.audio(), orden.puntaje, orden.huboVoz, pausa)
                            }
                            Grabacion.Paso.SIGUE -> Unit
                        }
                    }
                    else -> {
                        if (modo == Modo.ESPERA && !eventos.hablando) Centro.nivel = min(0.35f, rms * 4f)
                        // Escalón 1: en silencio el ruido de fondo se aprende y no se calcula nada más.
                        val suena = rms > max(0.0016f, ruido * 1.7f)
                        ruido = if (rms < ruido) ruido * 0.7f + rms * 0.3f else ruido * 0.995f + rms * 0.005f
                        if (suena) { if (abierta == 0) { detector.reiniciar(); detector.procesar(ultimos(HZ * 12 / 10)) ; abierta = COLA; continue }; abierta = COLA }
                        else if (abierta > 0) abierta--
                        if (abierta == 0) { if (mejor > DetectorBark.SILENCIO) { calibrando?.invoke(mejor); mejor = DetectorBark.SILENCIO }; continue }
                        // Escalón 2: el detector de «Bark».
                        val p = detector.procesar(bloque, 0, n)
                        if (calibrando != null) { mejor = max(mejor, p); continue }
                        if (reposo > 0) { reposo--; continue }
                        val exige = umbral + if (eventos.hablando) 1.5f else 0f
                        if (p >= exige && !(eventos.hablando && eventos.ignorarNombre)) {
                            reposo = 10
                            eventos.despertar(p)
                            // Escalón 3: la orden, incluida la palabra «Bark» y lo que siga pegado a ella.
                            modo = Modo.ORDEN; orden.empezar(ultimos(HZ * 14 / 10), p, 6f); vad?.reset(); enVad = 0; pausa = 0; cerrar = 0; invita = false
                            Centro.fijar(Estado.ESCUCHANDO)
                        }
                    }
                }
            }
        } finally {
            aviso?.let { am.unregisterAudioRecordingCallback(it) }
            runCatching { rec.stop() }; rec.release(); eco?.release(); vad?.release(); tono?.release()
            anillo.fill(0f); orden.empezar(FloatArray(0), null, 0f)
        }
    }

    private fun ultimos(n: Int): FloatArray {
        val k = min(n.toLong(), pos).toInt().coerceAtMost(anillo.size)
        return FloatArray(k) { anillo[((pos - k + it) % anillo.size).toInt()] }
    }

    companion object {
        /** Solo para las pruebas: sustituye al micrófono por una grabación. */
        @Volatile var prueba: ((ShortArray) -> Int)? = null
        const val HZ = 16000
        private const val COLA = 12 // bloques de 100 ms que el detector sigue atento tras el último sonido
        fun umbralDe(sensibilidad: Int) = UMBRAL_ESTRICTO + (UMBRAL_FACIL - UMBRAL_ESTRICTO) * sensibilidad / 100f
        /** La sensibilidad con la que se habrían aceptado casi todas las muestras de calibración. */
        fun sensibilidadPara(muestras: List<Float>): Int {
            val u = muestras.sorted()[min(1, muestras.size - 1)] - 0.7f
            return ((u - UMBRAL_ESTRICTO) / (UMBRAL_FACIL - UMBRAL_ESTRICTO) * 100).toInt().coerceIn(10, 100)
        }
        const val UMBRAL_ESTRICTO = 1.5f
        const val UMBRAL_FACIL = -3.5f
    }
}

/** Junta el audio de una orden y decide cuándo terminó. Sin Android, para poder probarla. */
class Grabacion {
    enum class Paso { SIGUE, PAUSA, FIN }

    private val trozos = ArrayList<FloatArray>()
    private var total = 0
    private var t = 0f; private var conVoz = 0f; private var ultimaVoz = 0f; private var espera = 6f; private var pausada = false
    var puntaje: Float? = null; private set
    val huboVoz get() = conVoz >= 0.25f

    fun empezar(previo: FloatArray, puntaje: Float?, espera: Float) {
        trozos.clear(); total = 0; if (previo.isNotEmpty()) { trozos += previo; total = previo.size }
        t = 0f; conVoz = 0f; ultimaVoz = 0f; pausada = false; this.puntaje = puntaje; this.espera = espera
    }

    fun agregar(b: FloatArray, n: Int) { trozos += b.copyOf(n); total += n }

    fun paso(voz: Boolean, dt: Float): Paso {
        t += dt
        // Los primeros instantes pueden ser todavía el final de la palabra «Bark».
        if (voz) { if (cuenta(0f)) conVoz += dt; ultimaVoz = t; pausada = false }
        if (huboVoz && t - ultimaVoz >= SILENCIO_FINAL || t >= MAXIMO || !huboVoz && t >= espera) return Paso.FIN
        // «Bark, hola» es tan corto que casi todo ya se dijo al despertar: también esa pausa cuenta.
        if (!pausada && (huboVoz || puntaje != null) && t - ultimaVoz >= PAUSA) { pausada = true; return Paso.PAUSA }
        return Paso.SIGUE
    }

    fun cuenta(dt: Float) = puntaje == null || t + dt > 0.25f
    /** Segundos de silencio desde la última palabra. */
    val silencio get() = t - ultimaVoz
    fun copia(): FloatArray { val r = FloatArray(total); var i = 0; for (x in trozos) { System.arraycopy(x, 0, r, i, x.size); i += x.size }; return r }

    fun audio(): FloatArray {
        val r = FloatArray(total); var i = 0
        for (x in trozos) { System.arraycopy(x, 0, r, i, x.size); i += x.size }
        trozos.clear(); total = 0
        return r
    }

    companion object { const val SILENCIO_FINAL = 0.9f; const val PAUSA = 0.2f; const val MAXIMO = 15f }
}
