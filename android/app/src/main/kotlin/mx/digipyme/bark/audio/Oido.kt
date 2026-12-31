package mx.digipyme.bark.audio

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import java.io.File

/** Dictado en español sin internet (NVIDIA FastConformer CTC, sobre sherpa-onnx). */
class Oido(ctx: Context) {
    private val motor: OfflineRecognizer
    private var usos = 1

    init {
        val d = File(Modelos.carpeta(ctx), "oido")
        motor = OfflineRecognizer(null, OfflineRecognizerConfig(modelConfig = OfflineModelConfig(
            nemo = OfflineNemoEncDecCtcModelConfig(model = File(d, "model.int8.onnx").path),
            tokens = File(d, "tokens.txt").path, numThreads = Modelos.nucleosRapidos)))
    }

    /** El audio solo existe en memoria: se transcribe y se descarta. */
    @Synchronized
    fun transcribir(audio: FloatArray): String {
        var pico = 0.02f
        for (v in audio) if (kotlin.math.abs(v) > pico) pico = kotlin.math.abs(v)
        val g = (0.5f / pico).coerceAtMost(12f)
        return conTiempos(FloatArray(audio.size + 6400) { if (it < audio.size) audio[it] * g else 0f }).texto
    }

    class Dicho(val texto: String, val pedazos: Array<String>, val segundos: FloatArray)
    /** Lo mismo, tal cual llega el audio y con el momento en que se dijo cada pedacito de palabra. */
    @Synchronized
    fun conTiempos(audio: FloatArray): Dicho {
        val s = motor.createStream()
        try { s.acceptWaveform(audio, 16000); motor.decode(s); val r = motor.getResult(s); return Dicho(r.text.trim(), r.tokens, r.timestamps) } finally { s.release() }
    }

    /** Se libera cuando lo suelta el último que lo usaba. */
    fun cerrar() { synchronized(Companion) { if (--usos > 0) return; if (comun === this) comun = null }; synchronized(this) { motor.release() } }

    companion object {
        private var comun: Oido? = null
        /** El mismo dictado para la escucha y para transcribir archivos: cargarlo dos veces gastaría el doble de memoria. */
        fun tomar(ctx: Context): Oido = synchronized(this) { comun?.also { it.usos++ } ?: Oido(ctx).also { comun = it } }
    }
}
