package mx.digipyme.bark.voz

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import mx.digipyme.bark.sistema
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Centro
import mx.digipyme.bark.audio.Modelos
import mx.digipyme.bark.texto.Texto
import java.io.File
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * La voz de Bark. Usa Supertonic 3 (neuronal, incluida en la app) y prepara la frase siguiente
 * mientras suena la actual. Si el usuario lo prefiere, usa la voz de Android.
 */
class Voz(private val ctx: Context, private val ajustes: Ajustes) {
    private val audio = ctx.sistema<AudioManager>()
    private val atributos = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var motor: OfflineTts? = null
    private var sistema: TextToSpeech? = null
    @Volatile private var actual: Locucion? = null

    val hablando get() = actual?.let { !it.terminada } ?: false
    /** Bark no debe despertarse con su propia voz diciendo su nombre. */
    val diceSuNombre get() = actual?.diceNombre ?: false

    @Synchronized
    fun cargar() {
        if (ajustes.motorVoz == "sistema") { cargarSistema(); return }
        if (motor != null) return
        val d = File(Modelos.carpeta(ctx), "voz")
        fun r(n: String) = File(d, n).path
        motor = OfflineTts(null, OfflineTtsConfig(model = OfflineTtsModelConfig(
            supertonic = OfflineTtsSupertonicModelConfig(
                durationPredictor = r("duration_predictor.int8.onnx"), textEncoder = r("text_encoder.int8.onnx"),
                vectorEstimator = r("vector_estimator.int8.onnx"), vocoder = r("vocoder.int8.onnx"),
                ttsJson = r("tts.json"), unicodeIndexer = r("unicode_indexer.bin"), voiceStyle = r("voice.bin")),
            numThreads = Modelos.nucleosRapidos)))
    }

    private fun cargarSistema() {
        if (sistema != null) return
        val listo = CountDownLatch(1); var bien = false
        val t = TextToSpeech(ctx) { bien = it == TextToSpeech.SUCCESS; listo.countDown() }
        listo.await(8, TimeUnit.SECONDS)
        if (!bien) { t.shutdown(); throw IllegalStateException("La voz de Android no respondió.") }
        t.setAudioAttributes(atributos)
        if (t.setLanguage(Locale("es", "MX")) < 0 && t.setLanguage(Locale("es", "US")) < 0) t.setLanguage(Locale("es"))
        // De preferencia una voz que ya esté en el teléfono, para que funcione sin red.
        runCatching { t.voices?.filter { it.locale.language == "es" && !it.isNetworkConnectionRequired && "notInstalled" !in it.features }
            ?.maxByOrNull { (if (it.locale.country in setOf("MX", "US")) 1000 else 0) + it.quality }?.let { t.voice = it } }
        sistema = t
    }

    /** Suelta la memoria de los motores (al cambiar de voz o apagar Bark). */
    @Synchronized
    fun cerrar() { callar(); motor?.release(); motor = null; sistema?.shutdown(); sistema = null }

    fun callar() { actual?.cortar(); actual = null }

    /** Dice un texto completo. [alTerminar] recibe true si terminó sin que lo interrumpieran. */
    fun decir(texto: String, alTerminar: (Boolean) -> Unit = {}) {
        val l = abrir(alTerminar)
        l.agregar(texto); l.cerrar()
    }

    /** Abre una locución a la que se le van agregando frases (para hablar mientras el modelo escribe). */
    fun abrir(alTerminar: (Boolean) -> Unit = {}): Locucion {
        callar()
        return Locucion(alTerminar).also { actual = it; it.arrancar() }
    }

    inner class Locucion internal constructor(private val alTerminar: (Boolean) -> Unit) {
        private val frases = LinkedBlockingQueue<String>()
        private val sonidos = ArrayBlockingQueue<Pair<FloatArray, Int>>(2)
        @Volatile private var cortada = false
        @Volatile var terminada = false; private set
        @Volatile var diceNombre = false; private set

        fun agregar(texto: String) {
            for (f in Texto.frases(Texto.paraVoz(texto))) {
                if (f.contains("bark", true)) diceNombre = true
                frases.put(f)
            }
        }
        fun cerrar() { frases.put(FIN) }
        internal fun cortar() { cortada = true; frases.put(FIN); sonidos.poll(); if (sistema?.isSpeaking == true) sistema?.stop() }

        internal fun arrancar() {
            thread(name = "bark-voz") {
                val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(atributos).build()
                audio.requestAudioFocus(foco)
                try {
                    try { this@Voz.cargar() } catch (e: Exception) {
                        // Sin la voz propia, mejor la de Android que quedarse callado.
                        Log.w("Bark", "voz", e); runCatching { cargarSistema() }
                    }
                    if (ajustes.motorVoz != "sistema" && motor != null) propia() else delSistema()
                } catch (e: Exception) { Log.e("Bark", "No pude hablar", e) }
                finally {
                    audio.abandonAudioFocusRequest(foco)
                    Centro.nivel = 0f; terminada = true
                    alTerminar(!cortada)
                }
            }
        }

        private fun propia() {
            val sintesis = thread(name = "bark-sintesis") {
                try {
                    while (!cortada) {
                        val f = frases.take()
                        if (f === FIN) break
                        val t0 = System.nanoTime()
                        val pasos = if (ajustes.pasosVoz > 0) ajustes.pasosVoz else ajustes.pasosMedidos
                        val a = synchronized(this@Voz) {
                            val m = motor ?: return@thread
                            m.generateWithConfigAndCallback(f, GenerationConfig(speed = ajustes.ritmo, sid = ajustes.voz, numSteps = pasos,
                                extra = mapOf("lang" to "es"))) { if (cortada) 0 else 1 }
                        }
                        if (cortada || a.samples.isEmpty()) continue
                        medir((System.nanoTime() - t0) / 1e9f / (a.samples.size.toFloat() / a.sampleRate), pasos, a.samples.size / a.sampleRate)
                        sonidos.put(recortar(a.samples, a.sampleRate) to a.sampleRate)
                    }
                } catch (e: Exception) { Log.e("Bark", "sintesis", e) }
                finally { if (!cortada) sonidos.put(FloatArray(0) to 0) }
            }
            var pista: AudioTrack? = null
            var escritos = 0L
            try {
                while (!cortada) {
                    val (s, hz) = sonidos.poll(200, TimeUnit.MILLISECONDS) ?: if (sintesis.isAlive) continue else break
                    if (hz == 0) break
                    val p = pista ?: AudioTrack.Builder().setAudioAttributes(atributos)
                        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(hz).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(hz, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), hz / 5 * 4))
                        .build().also { it.play(); pista = it }
                    var i = 0
                    val trozo = hz / 25 // 40 ms: el orbe sigue la voz y la interrupción es inmediata
                    while (i < s.size && !cortada) {
                        val n = minOf(trozo, s.size - i)
                        var e = 0f
                        for (k in i until i + n) e += s[k] * s[k]
                        Centro.nivel = (sqrt(e / n) * 5f).coerceAtMost(1f)
                        val w = p.write(s, i, n, AudioTrack.WRITE_BLOCKING)
                        if (w <= 0) break
                        i += w; escritos += w
                    }
                }
                pista?.let { p ->
                    if (!cortada) { // espera a que suene lo que quedó en el búfer
                        p.stop()
                        val limite = System.currentTimeMillis() + 1500
                        while (!cortada && p.playbackHeadPosition.toLong() < escritos && System.currentTimeMillis() < limite) Thread.sleep(20)
                    } else { p.pause(); p.flush() }
                }
            } finally { pista?.release() }
        }

        private fun delSistema() {
            val t = sistema ?: return
            var enviados = 0; val hechos = java.util.concurrent.Semaphore(0)
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) { Centro.nivel = 0.5f }
                override fun onDone(id: String?) = hechos.release()
                @Deprecated("Deprecated in Java") override fun onError(id: String?) = hechos.release()
                override fun onError(id: String?, codigo: Int) = hechos.release()
                override fun onStop(id: String?, interrumpida: Boolean) = hechos.release()
            })
            t.setSpeechRate(ajustes.ritmo)
            while (!cortada) {
                val f = frases.take()
                if (f === FIN) break
                if (t.speak(f, TextToSpeech.QUEUE_ADD, null, "b${enviados}") == TextToSpeech.SUCCESS) enviados++
            }
            var fase = 0.0
            var faltan = enviados
            while (faltan > 0 && !cortada) {
                if (hechos.tryAcquire(60, TimeUnit.MILLISECONDS)) faltan--
                fase += 0.5; Centro.nivel = (0.35 + 0.25 * abs(Math.sin(fase))).toFloat()
            }
            if (cortada) t.stop()
        }
    }

    /** Aprende qué tan rápido es este teléfono y ajusta la calidad para que no haya silencios entre frases. */
    private fun medir(rtf: Float, pasos: Int, segundos: Int) {
        if (segundos < 1) return
        val previo = ajustes.velocidadVoz
        val nuevo = if (previo == 0f) rtf else previo * 0.6f + rtf * 0.4f
        ajustes.velocidadVoz = nuevo
        if (ajustes.pasosVoz != 0) return
        if (nuevo > 0.85f && pasos > PASOS_MIN) { ajustes.pasosMedidos = pasos - 1; ajustes.velocidadVoz = 0f }
        else if (nuevo < 0.35f && pasos < PASOS_MAX) { ajustes.pasosMedidos = pasos + 1; ajustes.velocidadVoz = 0f }
    }

    /** Quita el silencio de los bordes y deja una pausa corta y natural al final. */
    private fun recortar(s: FloatArray, hz: Int): FloatArray {
        var a = 0; var b = s.size - 1
        while (a < b && abs(s[a]) < 0.008f) a++
        while (b > a && abs(s[b]) < 0.008f) b--
        a = maxOf(0, a - hz / 40); b = minOf(s.size, b + hz / 25)
        return FloatArray(b - a + hz / 6) { if (it < b - a) s[a + it] else 0f }
    }

    companion object {
        private val FIN = String(charArrayOf('\u0000'))
        const val PASOS_MIN = 3
        const val PASOS_MAX = 8
        /** Nombres de las voces incluidas, en el orden del archivo voice.bin. */
        val VOCES = listOf("Mujer 1", "Mujer 2", "Mujer 3 (locutora)", "Mujer 4", "Mujer 5",
            "Hombre 1 (animado)", "Hombre 2 (grave)", "Hombre 3 (locutor)", "Hombre 4", "Hombre 5")
    }
}
