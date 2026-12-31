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
import mx.digipyme.bark.Tiempos
import mx.digipyme.bark.audio.Modelos
import mx.digipyme.bark.texto.Texto
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * La voz de Bark, de lo más rápido a lo más lento: 1) frases ya grabadas (Clips), 2) lo que ya dijo antes,
 * 3) Supertonic 3, la misma voz generada aquí, y 4) la voz de Android cuando la mía haría esperar o no se pudo cargar.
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
    private fun cargar() {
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
        if (sinVozAndroid) throw IllegalStateException("Este teléfono no tiene voz en español.")
        val listo = CountDownLatch(1); var bien = false
        val t = TextToSpeech(ctx) { bien = it == TextToSpeech.SUCCESS; listo.countDown() }
        listo.await(8, TimeUnit.SECONDS)
        if (!bien) { t.shutdown(); throw IllegalStateException("La voz de Android no respondió.") }
        t.setAudioAttributes(atributos)
        if (t.setLanguage(Locale("es", "MX")) < 0 && t.setLanguage(Locale("es", "US")) < 0) t.setLanguage(Locale("es"))
        // De preferencia una voz que ya esté en el teléfono, para que funcione sin red.
        runCatching { t.voices?.filter { it.locale.language == "es" && !it.isNetworkConnectionRequired && "notInstalled" !in it.features }
            ?.maxByOrNull { (if (it.locale.country in setOf("MX", "US")) 1000 else 0) + it.quality }?.let { t.voice = it } }
        // En automático solo sirve si está en el teléfono: una voz que necesita red tardaría igual.
        if (ajustes.motorVoz == "auto" && (t.voice == null || t.voice.locale.language != "es" || t.voice.isNetworkConnectionRequired)) { sinVozAndroid = true; t.shutdown(); throw IllegalStateException("Sin voz en español.") }
        sistema = t
    }
    @Volatile private var sinVozAndroid = false

    /** Suelta la memoria de los motores (al cambiar de voz o apagar Bark). */
    @Synchronized
    /** Si justo está generando, espera a que acabe antes de soltar el modelo, sin detener la pantalla. */
    fun cerrar() { cerrada = true; soltar() }
    /** Suelta los modelos de voz, pero puede volver a cargarlos. */
    fun soltar() { callar(); sistema?.shutdown(); sistema = null; Thread { synchronized(this) { motor?.release(); motor = null } }.start() }
    val cargada get() = motor != null || sistema != null
    @Volatile private var cerrada = false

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

    /** Lo ya grabado (clips.bin). null si el usuario eligió otra voz: mezclar dos voces suena raro. */
    private val grabado by lazy { runCatching { Clips(ctx.assets.openFd("clips.bin").use { f -> FileInputStream(f.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, f.startOffset, f.declaredLength) }) }.onFailure { Log.w("Bark", "clips", it) }.getOrNull() }
    private val clips get() = grabado?.takeIf { ajustes.motorVoz != "sistema" && ajustes.voz == Ajustes.VOZ_GRABADA }

    /** Abre lo grabado y lo deja en memoria: la primera respuesta ya no espera al disco. */
    fun calentar() { if (ajustes.hablar) clips?.sonido("dime .") }

    inner class Locucion internal constructor(private val alTerminar: (Boolean) -> Unit) {
        private val frases = LinkedBlockingQueue<Any>()
        private val sonidos = ArrayBlockingQueue<FloatArray>(24)
        @Volatile private var cortada = false
        @Volatile var terminada = false; private set
        @Volatile var diceNombre = false; private set

        fun agregar(texto: String) {
            val t = Texto.paraVoz(texto)
            if (t.contains("bark", true)) diceNombre = true
            val c = clips
            if (c == null) { Texto.frases(t).forEach { frases.put(it) }; return }
            val partes = c.partir(t)
            // Si algo de la frase lo tendrá que decir la voz de Android, que la diga completa: dos voces en una frase suenan mal.
            if (ajustes.motorVoz == "auto" && !sinVozAndroid && partes.any { it is Clips.Parte.Libre && !guardada(it.texto).isFile && tardaria(it.texto) }) { frases.put(Entera(t, partes)); return }
            poner(partes) { frases.put(it) }
        }

        private fun poner(partes: List<Clips.Parte>, a: (Any) -> Unit) { for (p in partes) if (p is Clips.Parte.Libre) trocear(p.texto).forEach(a) else a(p) }

        /** El primer pedazo corto, para que empiece a sonar pronto. */
        private fun trocear(t: String): List<String> {
            val l = Texto.frases(t); val a = l.firstOrNull() ?: return l
            val corte = a.indexOf(", ", 12)
            return if (a.length > 70 && corte in 12..70) listOf(a.substring(0, corte + 1), a.substring(corte + 1).trim()) + l.drop(1) else l
        }

        fun cerrar() { frases.put(FIN) }
        internal fun cortar() { cortada = true; frases.clear(); frases.put(FIN); sonidos.poll(); sistema?.stop() }

        internal fun arrancar() {
            thread(name = "bark-voz", priority = Thread.MAX_PRIORITY) {
                val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(atributos).build()
                audio.requestAudioFocus(foco)
                try { reproducir() } catch (e: Exception) { Log.e("Bark", "No pude hablar", e) }
                finally {
                    audio.abandonAudioFocusRequest(foco)
                    Centro.nivel = 0f; terminada = true
                    alTerminar(!cortada)
                }
            }
        }

        private fun preparar() {
            val resto = ArrayDeque<Any>()
            try {
                while (!cortada) {
                    val f = resto.removeFirstOrNull() ?: frases.take()
                    val s = when (f) {
                        FIN -> break
                        is Entera -> conAndroid(f.texto) ?: run { poner(f.partes) { resto.addLast(it) }; null } ?: continue
                        is Clips.Parte.Grabada -> Adpcm.doble(clips?.sonido(f.clave) ?: continue)
                        is Clips.Parte.Pausa -> FloatArray(HZ * f.ms / 1000)
                        else -> sintetizar(f as String) { cortada } ?: continue
                    }
                    if (!cortada) sonidos.put(s)
                }
            } catch (e: Exception) { Log.e("Bark", "sintesis", e) }
            finally { if (!cortada) sonidos.put(FloatArray(0)) }
        }

        private fun reproducir() {
            val sintesis = thread(name = "bark-sintesis", priority = Thread.MAX_PRIORITY) { preparar() }
            var pista: AudioTrack? = null
            var escritos = 0L
            try {
                while (!cortada) {
                    val s = sonidos.poll(200, TimeUnit.MILLISECONDS) ?: if (sintesis.isAlive) continue else break
                    if (s.isEmpty()) break
                    val p = pista ?: AudioTrack.Builder().setAudioAttributes(atributos)
                        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(HZ).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setTransferMode(AudioTrack.MODE_STREAM).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(HZ, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), HZ / 5 * 4))
                        .build().also { if (abs(ajustes.ritmo - 1f) > 0.02f && ajustes.voz == Ajustes.VOZ_GRABADA) runCatching { it.playbackParams = it.playbackParams.setSpeed(ajustes.ritmo) }
                            it.play(); pista = it; Tiempos.suena() }
                    var i = 0
                    val trozo = HZ / 25 // 40 ms: el orbe sigue la voz y la interrupción es inmediata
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
    }

    // ------------------------------------------------------------ lo que no está grabado
    /** Convierte una frase en audio a 44 100 Hz: de lo que ya dijo antes, con mi voz, o con la de Android si mi voz tardaría. */
    private fun sintetizar(f: String, cortada: () -> Boolean = { false }): FloatArray? {
        val propia = ajustes.motorVoz != "sistema"
        val guardada = guardada(f)
        if (propia && guardada.isFile) runCatching { guardada.setLastModified(System.currentTimeMillis()); val b = guardada.readBytes(); return Adpcm.doble(Adpcm.abrir(ByteBuffer.wrap(b), 0, b.size * 2)) }
        if (!propia || (ajustes.motorVoz == "auto" && tardaria(f))) conAndroid(f)?.let { return it }
        try { cargar() } catch (e: Throwable) { Log.w("Bark", "voz propia", e); return if (propia) conAndroid(f) else null } // sin la voz propia, mejor la de Android que quedarse callado
        val t0 = System.nanoTime()
        val pasos = if (ajustes.pasosVoz > 0) ajustes.pasosVoz else ajustes.pasosMedidos
        val a = synchronized(this) {
            val m = motor ?: return null
            m.generateWithConfigAndCallback(f, GenerationConfig(speed = if (ajustes.voz == Ajustes.VOZ_GRABADA) 1f else ajustes.ritmo, sid = ajustes.voz, numSteps = pasos, extra = mapOf("lang" to "es"))) { if (cortada()) 0 else 1 }
        }
        if (cortada() || a.samples.isEmpty()) return null
        medir((System.nanoTime() - t0) / 1e9f / (a.samples.size.toFloat() / a.sampleRate), pasos, a.samples.size / a.sampleRate)
        val s = Adpcm.aCuarentaYCuatro(recortar(a.samples, a.sampleRate), a.sampleRate)
        if (ajustes.voz == Ajustes.VOZ_GRABADA) runCatching { guardada.parentFile!!.mkdirs(); guardada.writeBytes(Adpcm.cerrar(Adpcm.mitad(s))); limpiar(guardada.parentFile!!) }
        return s
    }

    private class Entera(val texto: String, val partes: List<Clips.Parte>)
    private fun guardada(f: String) = File(ctx.cacheDir, "voz/" + java.lang.Long.toHexString(f.hashCode().toLong() * 1_000_003 + f.length * 31L + ajustes.voz) + ".adp")

    /** ¿Mi voz haría esperar más de un segundo? (o nunca se cargó, porque este teléfono no puede) */
    private fun tardaria(f: String): Boolean {
        if (noPuede) return true
        val r = ajustes.velocidadVoz
        return motor == null && r == 0f || f.length / 14f * (if (r == 0f) 0.6f else r) > ESPERA_MAXIMA
    }
    @Volatile private var noPuede = false

    /** Guarda lo que Bark ha dicho (nunca lo que oyó), para decirlo al instante la próxima vez. */
    private fun limpiar(d: File) { val l = d.listFiles() ?: return; if (l.size < 40 || l.sumOf { it.length() } < 40_000_000) return; l.sortedBy { it.lastModified() }.take(l.size / 4).forEach { it.delete() } }

    /** La voz que trae Android, en archivo para que pase por la misma salida. null si no hay una en español que funcione sin red. */
    @Synchronized
    private fun conAndroid(f: String): FloatArray? {
        try { cargarSistema() } catch (e: Exception) { return null }
        val t = sistema ?: return null
        val archivo = File(ctx.cacheDir, "tts.wav"); val listo = CountDownLatch(1); var bien = false
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { bien = true; listo.countDown() }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = listo.countDown()
            override fun onError(id: String?, codigo: Int) = listo.countDown()
        })
        t.setSpeechRate(ajustes.ritmo)
        if (t.synthesizeToFile(f, null, archivo, "b") != TextToSpeech.SUCCESS || !listo.await(8, TimeUnit.SECONDS) || !bien) return null
        return runCatching { leerWav(archivo.readBytes()) }.getOrNull().also { archivo.delete() }
    }

    private fun leerWav(b: ByteArray): FloatArray? {
        val x = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); var i = 12; var hz = 22050
        while (i + 8 <= b.size) {
            val id = String(b, i, 4); val n = x.getInt(i + 4)
            if (id == "fmt ") hz = x.getInt(i + 12)
            if (id == "data") { val m = minOf(n.toLong() and 0xffffffffL, (b.size - i - 8).toLong()).toInt() / 2; return Adpcm.aCuarentaYCuatro(recortar(FloatArray(m) { x.getShort(i + 8 + it * 2) / 32768f }, hz), hz) }
            i += 8 + n
        }
        return null
    }

    /** Carga mi voz y mide qué tan rápido va aquí, sin que se oiga. */
    fun prepararPropia() {
        if (!ajustes.hablar) return
        if (ajustes.motorVoz == "sistema") { runCatching { cargarSistema() }; return }
        try { cargar(); if (cerrada || !ajustes.hablar) return soltar(); if (ajustes.velocidadVoz == 0f) { val f = "Esta es una frase para medir mi velocidad."; repeat(2) { val t = System.nanoTime(); val a = synchronized(this) { (motor ?: return).generateWithConfigAndCallback(f, GenerationConfig(sid = ajustes.voz, numSteps = ajustes.pasosMedidos, extra = mapOf("lang" to "es"))) { 1 } }
            if (it == 1) medir((System.nanoTime() - t) / 1e9f / (a.samples.size.toFloat() / a.sampleRate), ajustes.pasosMedidos, 2) } } }
        catch (e: Throwable) { Log.w("Bark", "voz propia", e); noPuede = true; motor = null }
        if (ajustes.motorVoz == "auto") runCatching { cargarSistema() }
    }

    /** Aprende qué tan rápido es este teléfono y ajusta la calidad para que no haya silencios entre frases. */
    private fun medir(rtf: Float, pasos: Int, segundos: Int) {
        if (segundos < 1) return
        medidas++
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
        return FloatArray(b - a + hz / 9) { if (it < b - a) s[a + it] else 0f }
    }

    companion object {
        /** Cuántas veces se ha medido, para las pruebas: la calidad puede subir y bajar, y quedar igual. */
        @Volatile var medidas = 0; private set

        private val FIN = Any()
        private const val HZ = 44100
        /** Segundos que se aguanta esperar a mi voz antes de usar la de Android, en modo automático. */
        private const val ESPERA_MAXIMA = 1.2f
        const val PASOS_MIN = 3
        const val PASOS_MAX = 8
        /** Nombres de las voces incluidas, en el orden del archivo voice.bin. */
        val VOCES = listOf("Mujer 1", "Mujer 2", "Mujer 3 (locutora)", "Mujer 4", "Mujer 5",
            "Hombre 1 (animado)", "Hombre 2 (grave)", "Hombre 3 (locutor)", "Hombre 4", "Hombre 5")
    }
}
