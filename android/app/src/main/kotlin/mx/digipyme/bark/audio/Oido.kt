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

    init {
        val d = File(Modelos.carpeta(ctx), "oido")
        motor = OfflineRecognizer(null, OfflineRecognizerConfig(modelConfig = OfflineModelConfig(
            nemo = OfflineNemoEncDecCtcModelConfig(model = File(d, "model.int8.onnx").path),
            tokens = File(d, "tokens.txt").path, numThreads = Modelos.nucleosRapidos)))
    }

    /** El audio solo existe en memoria: se transcribe y se descarta. */
    @Synchronized
    fun transcribir(audio: FloatArray): String {
        val s = motor.createStream()
        try {
            var pico = 0.02f
            for (v in audio) if (kotlin.math.abs(v) > pico) pico = kotlin.math.abs(v)
            val g = (0.5f / pico).coerceAtMost(12f)
            s.acceptWaveform(FloatArray(audio.size + 6400) { if (it < audio.size) audio[it] * g else 0f }, 16000)
            motor.decode(s)
            return motor.getResult(s).text.trim()
        } finally { s.release() }
    }

    fun cerrar() = motor.release()
}
