package mx.digipyme.bark.servicio

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.audio.Grabacion
import mx.digipyme.bark.audio.Modelos
import mx.digipyme.bark.audio.Oido
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Bark como asistente predeterminado de Android (en lugar de Gemini). Con eso Android le permite
 * abrir apps desde atrás y volver a tomar el micrófono solo, incluso después de reiniciar.
 */
class BarkInteraccion : VoiceInteractionService() {
    override fun onReady() {
        super.onReady(); actual = this
        val permiso = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (permiso && Ajustes(this).atento && ServicioBark.actual == null) runCatching { ServicioBark.encender(this) }
    }

    override fun onShutdown() { if (actual === this) actual = null; super.onShutdown() }
    override fun onDestroy() { if (actual === this) actual = null; super.onDestroy() }

    companion object {
        @Volatile private var actual: BarkInteraccion? = null
        /** Android ya me conectó como asistente: puedo salir encima de otras apps. */
        val lista get() = actual != null
        /** Sale encima, con lo que hay en la pantalla. [chico]: solo un renglón, mientras atiendo lo que dijiste. */
        fun mostrar(chico: Boolean) { actual?.showSession(Bundle().apply { putBoolean(mx.digipyme.bark.encima.SesionBark.CHICO, chico) }, VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT) }
        fun esAsistente(ctx: Context) = isActiveService(ctx, ComponentName(ctx, BarkInteraccion::class.java))
    }
}

class BarkSesiones : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = mx.digipyme.bark.encima.SesionBark(this)
}

/** Android exige que un asistente ofrezca dictado a las demás apps; aquí también es sin internet. */
class BarkDictado : RecognitionService() {
    @Volatile private var activo = false

    override fun onStartListening(i: Intent?, c: Callback) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { c.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS); return }
        activo = true
        thread(name = "bark-dictado") {
            var rec: AudioRecord? = null
            try {
                Modelos.preparar(this)
                val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 32000); rec = r
                r.startRecording(); c.readyForSpeech(Bundle())
                val b = ShortArray(1600); val g = Grabacion().apply { empezar(FloatArray(0), null, 6f) }; var ruido = 0.01f; var empezo = false
                while (activo) {
                    val n = r.read(b, 0, b.size); if (n <= 0) break
                    val f = FloatArray(n) { b[it] / 32768f }; var e = 0f; for (v in f) e += v * v
                    val rms = sqrt(e / n); val voz = rms > max(0.006f, ruido * 2.5f); if (!voz) ruido = ruido * 0.9f + rms * 0.1f
                    if (voz && !empezo) { empezo = true; c.beginningOfSpeech() }
                    c.rmsChanged(rms * 40); g.agregar(f, n)
                    if (g.paso(voz, n / 16000f) == Grabacion.Paso.FIN) break
                }
                r.stop(); c.endOfSpeech()
                val o = Oido(this); val t = try { o.transcribir(g.audio()) } finally { o.cerrar() }
                if (t.isBlank()) c.error(SpeechRecognizer.ERROR_NO_MATCH) else c.results(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(t)) })
            } catch (e: Exception) { runCatching { c.error(SpeechRecognizer.ERROR_AUDIO) } }
            finally { rec?.release(); activo = false }
        }
    }
    override fun onCancel(c: Callback) { activo = false }
    override fun onStopListening(c: Callback) { activo = false }
}
