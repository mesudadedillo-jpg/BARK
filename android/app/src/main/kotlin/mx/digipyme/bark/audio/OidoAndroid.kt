package mx.digipyme.bark.audio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * El dictado que trae el teléfono, para cuando no se puede (o no se quiere) cargar el de Bark.
 * No usa memoria de la app, pero según el teléfono puede necesitar internet, y ahí sí sale el audio a quien lo hizo.
 */
class OidoAndroid(private val ctx: Context) {
    private val principal = Handler(Looper.getMainLooper())
    @Volatile private var actual: SpeechRecognizer? = null

    private fun servicio(): ComponentName? = ctx.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }.filter { it.packageName != ctx.packageName }
        .minByOrNull { listOf("com.google.android.tts", "com.google.android.googlequicksearchbox").indexOf(it.packageName).let { i -> if (i < 0) 9 else i } }
    private val dentro get() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
    val disponible get() = dentro || servicio() != null

    /** Desde Android 13 se le puede dar el audio ya grabado, y así no se pierde lo que dijiste junto a «Bark». No todos lo aceptan. */
    @Volatile var porMicrofono = Build.VERSION.SDK_INT < 33; private set

    fun deAudio(audio: FloatArray): String? {
        if (porMicrofono) return null
        val (leer, escribir) = ParcelFileDescriptor.createPipe()
        thread(name = "bark-tubo") { runCatching { ParcelFileDescriptor.AutoCloseOutputStream(escribir).use { s ->
            val b = ByteArray(audio.size * 2 + 16000); for (i in audio.indices) { val v = (audio[i].coerceIn(-1f, 1f) * 32767).toInt(); b[i * 2] = v.toByte(); b[i * 2 + 1] = (v shr 8).toByte() }
            s.write(b)
        } } }
        val t = escuchar(leer) {}
        runCatching { leer.close() }
        if (t == null) porMicrofono = true
        return t
    }

    /** Oye una orden y devuelve lo que entendió, o null. Bloquea: no llamarla en el hilo principal. */
    fun escuchar(fuente: ParcelFileDescriptor? = null, alHablar: (Float) -> Unit): String? {
        val listo = CountDownLatch(1); var texto: String? = null
        principal.post {
            val r = try { if (dentro) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx, servicio()) } catch (e: Exception) { listo.countDown(); return@post }
            actual = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) { texto = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(); listo.countDown() }
                override fun onError(e: Int) = listo.countDown()
                override fun onRmsChanged(v: Float) = alHablar(((v + 2) / 12).coerceIn(0f, 1f))
                override fun onReadyForSpeech(b: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onBufferReceived(b: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(b: Bundle?) = Unit
                override fun onEvent(t: Int, b: Bundle?) = Unit
            })
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX").putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1).apply {
                    if (fuente != null && Build.VERSION.SDK_INT >= 33) putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, fuente).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16000)
                })
        }
        listo.await(if (fuente != null) 6 else 15, TimeUnit.SECONDS)
        principal.post { actual?.destroy(); actual = null }
        return texto?.takeIf { it.isNotBlank() }
    }

    fun cancelar() { principal.post { actual?.cancel() } }
}
