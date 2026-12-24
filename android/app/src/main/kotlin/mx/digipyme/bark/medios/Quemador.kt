package mx.digipyme.bark.medios

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Hace un video nuevo con los subtítulos puestos. Cada cuadro pasa por la tarjeta gráfica (video + letras) y se vuelve a comprimir;
 * el sonido se copia tal cual, y solo se convierte si no es AAC. El original solo se lee.
 */
class Quemador(private val ctx: Context, private val origen: Uri, private val salida: File, private val pintor: Pintor, private val sigue: () -> Boolean, private val avance: (Int) -> Unit) {

    fun hacer() {
        val ex = LectorAudio.abrir(ctx, origen); val temporal = File(salida.path + ".audio.m4a")
        var deco: MediaCodec? = null; var enco: MediaCodec? = null; var gl: Pantalla? = null; var mux: MediaMuxer? = null; var arrancado = false; var bien = false
        try {
            val v = LectorAudio.pista(ex, "video") ?: throw NoSePuede("Ese archivo no tiene imagen, solo sonido."); ex.selectTrack(v.indice)
            val f = v.formato; val giro = if (f.containsKey(MediaFormat.KEY_ROTATION)) f.getInteger(MediaFormat.KEY_ROTATION) else 0
            f.setInteger(MediaFormat.KEY_ROTATION, 0) // el giro lo hago yo: no todos los teléfonos lo aplican igual
            if (Build.VERSION.SDK_INT >= 31 && f.containsKey(MediaFormat.KEY_COLOR_TRANSFER) && f.getInteger(MediaFormat.KEY_COLOR_TRANSFER) in setOf(MediaFormat.COLOR_TRANSFER_HLG, MediaFormat.COLOR_TRANSFER_ST2084)) f.setInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            val (cw, ch) = visible(f); val acostado = giro % 180 == 0; val w0 = if (acostado) cw else ch; val h0 = if (acostado) ch else cw
            val cuadros = (if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) runCatching { f.getInteger(MediaFormat.KEY_FRAME_RATE) }.getOrElse { f.getFloat(MediaFormat.KEY_FRAME_RATE).roundToInt() } else 30).coerceIn(10, 60)
            val total = LectorAudio.duracionMs(f).coerceAtLeast(1)

            // Primero el sonido: si hay que convertirlo, se deja listo en un archivo aparte.
            val (exAudio, audio) = sonido(temporal)

            val (e, w, h) = codificador(w0, h0, cuadros, total); enco = e
            gl = Pantalla(e.createInputSurface(), w, h, giro); e.start()
            deco = try { MediaCodec.createDecoderByType(v.mime).apply { configure(f, gl.entrada, null, 0); start() } } catch (x: Exception) { throw NoSePuede("Tu teléfono no sabe leer ese tipo de video (${v.mime.substringAfter('/')}).") }
            mux = MediaMuxer(salida.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val info = MediaCodec.BufferInfo(); val infoS = MediaCodec.BufferInfo(); var pistaV = -1; var pistaA = -1
            val bufA = if (audio != null) ByteBuffer.allocate(max(1 shl 18, if (audio.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) audio.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0)) else null
            fun copiarAudio(hastaUs: Long) { val a = exAudio ?: return; while (true) { if (a.sampleTrackIndex < 0) return; val t = a.sampleTime; if (t < 0) { a.advance(); continue }; if (t > hastaUs) return; val n = a.readSampleData(bufA!!, 0); if (n < 0) return
                infoS.set(0, n, t, if (a.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); mux.writeSampleData(pistaA, bufA, infoS); a.advance() } }
            /** Escribe lo que ya comprimió. Devuelve true al llegar al final. */
            fun vaciar(esperaUs: Long): Boolean {
                while (true) {
                    val o = e.dequeueOutputBuffer(infoS2, esperaUs)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { pistaV = mux.addTrack(e.outputFormat); if (audio != null) pistaA = mux.addTrack(audio); mux.start(); arrancado = true; continue }
                    if (o < 0) return false
                    if (infoS2.size > 0 && infoS2.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) { copiarAudio(infoS2.presentationTimeUs); mux.writeSampleData(pistaV, e.getOutputBuffer(o)!!, infoS2) }
                    e.releaseOutputBuffer(o, false); if (infoS2.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
                }
            }
            var leido = false; var ultimo = -1L; var quieto = System.nanoTime()
            while (true) {
                if (!sigue()) throw InterruptedException()
                if (!leido) { val i = deco.dequeueInputBuffer(2000); if (i >= 0) { val n = ex.readSampleData(deco.getInputBuffer(i)!!, 0); if (n < 0) { deco.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); leido = true } else { deco.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() } } }
                val o = deco.dequeueOutputBuffer(info, 2000)
                if (o >= 0) {
                    quieto = System.nanoTime(); val fin = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    // Se descartan los cuadros que traigan un tiempo repetido: el archivo final no los acepta.
                    val sirve = info.size > 0 && info.presentationTimeUs > ultimo && info.presentationTimeUs >= 0; deco.releaseOutputBuffer(o, sirve)
                    if (sirve) { ultimo = info.presentationTimeUs; gl.cuadro(); gl.pintar(pintor, ultimo / 1000); gl.entregar(ultimo * 1000); avance((ultimo / 10 / total).toInt().coerceIn(0, 99)) }
                    if (fin) { e.signalEndOfInputStream(); val t = System.nanoTime(); while (!vaciar(10_000)) { if (!sigue()) throw InterruptedException(); if (System.nanoTime() - t > 30e9) throw NoSePuede("El video se quedó atorado al terminar.") }; break }
                } else if (System.nanoTime() - quieto > 30e9) throw NoSePuede("Tu teléfono dejó de leer el video a la mitad.")
                vaciar(0)
            }
            if (!arrancado) throw NoSePuede("No pude leer ningún cuadro de ese video.")
            copiarAudio(Long.MAX_VALUE); exAudio?.release(); mux.stop(); bien = true; avance(100)
        } catch (x: MediaCodec.CodecException) { throw NoSePuede("Tu teléfono no pudo procesar ese video.") } finally {
            runCatching { deco?.stop() }; deco?.release(); runCatching { enco?.stop() }; enco?.release(); gl?.cerrar(); runCatching { mux?.release() }; ex.release(); temporal.delete(); if (!bien) salida.delete()
        }
    }
    private val infoS2 = MediaCodec.BufferInfo()

    private fun visible(f: MediaFormat): Pair<Int, Int> = if (f.containsKey("crop-right")) f.getInteger("crop-right") - f.getInteger("crop-left") + 1 to f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1 else f.getInteger(MediaFormat.KEY_WIDTH) to f.getInteger(MediaFormat.KEY_HEIGHT)

    /** H.264, que se abre en todos lados. Hasta 1080p: es lo que muestran las redes y lo que cualquier teléfono comprime bien. */
    private fun codificador(w0: Int, h0: Int, cuadros: Int, totalMs: Long): Triple<MediaCodec, Int, Int> {
        val bits = Archivos.nombre(ctx, origen).second * 8000 / totalMs
        var e = min(1.0, min(1920.0 / max(w0, h0), 1080.0 / min(w0, h0)))
        repeat(4) {
            val w = (w0 * e / 2).roundToInt() * 2; val h = (h0 * e / 2).roundToInt() * 2
            val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface); setInteger(MediaFormat.KEY_FRAME_RATE, cuadros); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                // Un poco más que el original, porque se comprime por segunda vez; con un piso para que no se vea mal.
                setInteger(MediaFormat.KEY_BIT_RATE, max(bits * 5 / 4, (w.toLong() * h * cuadros * 0.07).toLong()).coerceIn(600_000, 20_000_000).toInt())
            }
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            try { c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); return Triple(c, w, h) } catch (x: Exception) { c.release(); e *= 0.75 }
        }
        throw NoSePuede("Tu teléfono no pudo preparar un video de ese tamaño.")
    }

    /** El sonido listo para copiar: el mismo si ya es AAC; si no, uno convertido. */
    private fun sonido(temporal: File): Pair<MediaExtractor?, MediaFormat?> {
        val a = LectorAudio.abrir(ctx, origen); val p = LectorAudio.pista(a, "audio") ?: run { a.release(); return null to null }
        if (p.mime == MediaFormat.MIMETYPE_AUDIO_AAC) { a.selectTrack(p.indice); return a to p.formato }
        a.release(); Aac.convertir(ctx, origen, temporal, sigue)
        val b = LectorAudio.abrir(ctx, Uri.fromFile(temporal)); val q = LectorAudio.pista(b, "audio")!!; b.selectTrack(q.indice); return b to q.formato
    }

    /** La superficie donde se junta el video con las letras. */
    private class Pantalla(private val destino: Surface, private val w: Int, private val h: Int, giro: Int) {
        private val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); private val cx: android.opengl.EGLContext; private val sup: android.opengl.EGLSurface
        private val hilo = HandlerThread("bark-cuadros").apply { start() }; private val llego = Semaphore(0)
        private val tex = IntArray(2); private val st: SurfaceTexture; val entrada: Surface
        private val pv: Int; private val pl: Int; private val mTex = FloatArray(16); private val mPos = FloatArray(16)
        private val letras = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); private val lienzo = Canvas(letras); private var visto = Long.MIN_VALUE; private var hay = false
        private val puntos = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer().put(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f))

        init {
            val v = IntArray(2); check(EGL14.eglInitialize(dpy, v, 0, v, 1)); val cfg = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            EGL14.eglChooseConfig(dpy, intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142 /* EGL_RECORDABLE_ANDROID */, 1, EGL14.EGL_NONE), 0, cfg, 0, 1, n, 0)
            if (n[0] == 0) throw NoSePuede("Tu teléfono no pudo preparar la imagen del video.")
            cx = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            sup = EGL14.eglCreateWindowSurface(dpy, cfg[0], destino, intArrayOf(EGL14.EGL_NONE), 0); check(EGL14.eglMakeCurrent(dpy, sup, sup, cx)) { "EGL ${EGL14.eglGetError()}" }
            GLES20.glGenTextures(2, tex, 0)
            for ((i, t) in listOf(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_2D).withIndex()) { GLES20.glBindTexture(t, tex[i])
                GLES20.glTexParameteri(t, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR); GLES20.glTexParameteri(t, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR); GLES20.glTexParameteri(t, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE); GLES20.glTexParameteri(t, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE) }
            pv = programa("#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 c; uniform samplerExternalOES t; void main() { gl_FragColor = vec4(texture2D(t, c).rgb, 1.0); }")
            pl = programa("precision mediump float; varying vec2 c; uniform sampler2D t; void main() { gl_FragColor = texture2D(t, c); }")
            st = SurfaceTexture(tex[0]).apply { setOnFrameAvailableListener({ llego.release() }, Handler(hilo.looper)) }; entrada = Surface(st)
            Matrix.setIdentityM(mPos, 0); Matrix.rotateM(mPos, 0, -giro.toFloat(), 0f, 0f, 1f); GLES20.glViewport(0, 0, w, h)
        }

        private fun programa(frag: String): Int {
            fun s(tipo: Int, t: String) = GLES20.glCreateShader(tipo).also { GLES20.glShaderSource(it, t); GLES20.glCompileShader(it); val ok = IntArray(1); GLES20.glGetShaderiv(it, GLES20.GL_COMPILE_STATUS, ok, 0); check(ok[0] != 0) { GLES20.glGetShaderInfoLog(it) } }
            return GLES20.glCreateProgram().also { GLES20.glAttachShader(it, s(GLES20.GL_VERTEX_SHADER, "attribute vec4 p; attribute vec4 q; uniform mat4 m; uniform mat4 n; varying vec2 c; void main() { gl_Position = m * p; c = (n * q).xy; }")); GLES20.glAttachShader(it, s(GLES20.GL_FRAGMENT_SHADER, frag)); GLES20.glLinkProgram(it) }
        }

        fun cuadro() { if (!llego.tryAcquire(5, TimeUnit.SECONDS)) throw NoSePuede("Tu teléfono dejó de entregar los cuadros del video."); st.updateTexImage(); st.getTransformMatrix(mTex) }

        private fun dibujar(prog: Int, tipo: Int, t: Int, pos: FloatArray, m: FloatArray) {
            GLES20.glUseProgram(prog); GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(tipo, t); GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "t"), 0)
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "m"), 1, false, pos, 0); GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "n"), 1, false, m, 0)
            for ((k, d) in listOf("p" to 0, "q" to 2)) { val a = GLES20.glGetAttribLocation(prog, k); puntos.position(d); GLES20.glVertexAttribPointer(a, 2, GLES20.GL_FLOAT, false, 16, puntos); GLES20.glEnableVertexAttribArray(a) }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        fun pintar(pintor: Pintor, ms: Long) {
            GLES20.glDisable(GLES20.GL_BLEND); dibujar(pv, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0], mPos, mTex)
            val c = pintor.cuadro(ms)
            if (c != visto) { visto = c; hay = c >= 0; if (hay) { letras.eraseColor(Color.TRANSPARENT); pintor.pintar(lienzo, w, h, ms); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[1]); GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, letras, 0) } }
            if (hay) { GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA); dibujar(pl, GLES20.GL_TEXTURE_2D, tex[1], IGUAL, VOLTEA) }
        }
        fun entregar(ns: Long) { EGLExt.eglPresentationTimeANDROID(dpy, sup, ns); EGL14.eglSwapBuffers(dpy, sup) }

        fun cerrar() {
            entrada.release(); st.release(); EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(dpy, sup); EGL14.eglDestroyContext(dpy, cx); EGL14.eglReleaseThread(); destino.release(); hilo.quitSafely(); letras.recycle()
        }
        private companion object { val IGUAL = FloatArray(16).also { Matrix.setIdentityM(it, 0) }; val VOLTEA = FloatArray(16).also { Matrix.setIdentityM(it, 0); it[5] = -1f; it[13] = 1f } }
    }
}

/** Convierte cualquier sonido a AAC, el formato que aceptan los videos MP4. */
object Aac {
    fun convertir(ctx: Context, origen: Uri, destino: File, sigue: () -> Boolean) {
        var c: MediaCodec? = null; var mux: MediaMuxer? = null; var pista = -1; val info = MediaCodec.BufferInfo(); var us = 0L; var hz = 0; var canales = 0
        fun vaciar(fin: Boolean) { val e = c!!; while (true) { val o = e.dequeueOutputBuffer(info, if (fin) 20_000 else 0)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { pista = mux!!.addTrack(e.outputFormat); mux!!.start(); continue }
            if (o < 0) return
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) mux!!.writeSampleData(pista, e.getOutputBuffer(o)!!, info)
            e.releaseOutputBuffer(o, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return } }
        fun meter(x: ShortArray, fin: Boolean) { val e = c!!; var i = 0
            while (i < x.size || fin) { val b = e.dequeueInputBuffer(20_000); if (b < 0) { vaciar(false); continue }
                val buf = e.getInputBuffer(b)!!.order(ByteOrder.nativeOrder()); buf.clear(); val n = min(x.size - i, buf.remaining() / 2 / canales * canales); buf.asShortBuffer().put(x, i, n)
                e.queueInputBuffer(b, 0, n * 2, us, if (fin && i + n >= x.size) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0); us += n / canales * 1_000_000L / hz; i += n; vaciar(false); if (fin && i >= x.size) return } }
        try {
            LectorAudio.crudo(ctx, origen) { x, n, f, t ->
                if (c == null) { hz = f; canales = min(n, 2); us = max(0, t)
                    c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply { configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, f, canales).apply { setInteger(MediaFormat.KEY_BIT_RATE, 96_000 * canales); setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start() }
                    mux = MediaMuxer(destino.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) }
                meter(if (n <= 2) x else ShortArray(x.size / n * 2) { x[it / 2 * n + it % 2] }, false); sigue()
            }
            if (!sigue()) throw InterruptedException(); if (c == null) throw NoSePuede("No pude leer el sonido de ese video.")
            meter(ShortArray(0), true); vaciar(true); mux!!.stop()
        } finally { runCatching { c?.stop() }; c?.release(); runCatching { mux?.release() } }
    }
}
