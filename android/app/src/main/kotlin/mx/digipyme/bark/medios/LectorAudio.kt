package mx.digipyme.bark.medios

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

/** Algo que se le puede explicar a la persona tal cual. */
class NoSePuede(mensaje: String) : Exception(mensaje)

/** Saca el sonido de cualquier audio o video que Android sepa abrir, por partes, sin cargarlo completo en memoria. */
object LectorAudio {
    class Pista(val indice: Int, val formato: MediaFormat) { val mime: String get() = formato.getString(MediaFormat.KEY_MIME).orEmpty() }

    fun abrir(ctx: Context, uri: Uri) = MediaExtractor().also { e ->
        try { if (uri.scheme == "file") e.setDataSource(uri.path!!) else e.setDataSource(ctx, uri, null) }
        catch (x: Exception) { e.release(); throw NoSePuede("No pude abrir ese archivo. Puede estar dañado, o ya no está ahí.") }
    }

    fun pista(e: MediaExtractor, tipo: String): Pista? = (0 until e.trackCount).firstNotNullOfOrNull { i -> e.getTrackFormat(i).let { f -> if (f.getString(MediaFormat.KEY_MIME)?.startsWith("$tipo/") == true) Pista(i, f) else null } }

    /** ¿Se ve más alto que ancho, ya girado? */
    fun parado(ctx: Context, u: Uri): Boolean { val e = abrir(ctx, u); return try { pista(e, "video")?.formato?.let { f -> val g = if (f.containsKey(MediaFormat.KEY_ROTATION)) f.getInteger(MediaFormat.KEY_ROTATION) else 0; val w = f.getInteger(MediaFormat.KEY_WIDTH); val h = f.getInteger(MediaFormat.KEY_HEIGHT); if (g % 180 == 0) h > w else w > h } == true } finally { e.release() } }

    fun duracionMs(f: MediaFormat) = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1000 else 0

    /**
     * Entrega el sonido a 16 kHz en un solo canal. [desdeMs] permite retomar a la mitad. [parte] recibe el audio; si devuelve false, se detiene.
     * Antes de la primera parte, [inicio] dice en qué milisegundo empieza de verdad lo que se entrega.
     */
    fun voz(ctx: Context, uri: Uri, desdeMs: Long = 0, inicio: (Long) -> Unit = {}, parte: (FloatArray) -> Boolean) {
        var r: Habla.Remuestreo? = null; var hz = 0; var primero = true; var sigue = true; var tirar = 0L
        crudo(ctx, uri, desdeMs) { x, canales, frecuencia, us ->
            if (primero) { primero = false; val ms = us / 1000; if (ms < desdeMs) tirar = (desdeMs - ms) * frecuencia / 1000; inicio(maxOf(ms, desdeMs)) }
            if (hz != frecuencia) { r?.let { sigue = parte(it.fin()) }; hz = frecuencia; r = Habla.Remuestreo(frecuencia) }
            val n = x.size / canales; val d = minOf(tirar, n.toLong()).toInt(); tirar -= d
            val m = FloatArray(n - d) { i -> var s = 0; for (c in 0 until canales) s += x[(i + d) * canales + c]; s / (32768f * canales) }
            sigue = sigue && parte(r!!.pasar(m)); sigue
        }
        if (sigue) r?.let { parte(it.fin()) }
    }

    /** El sonido tal como viene: muestras de 16 bits intercaladas, canales, frecuencia y tiempo en microsegundos. */
    fun crudo(ctx: Context, uri: Uri, desdeMs: Long = 0, parte: (ShortArray, Int, Int, Long) -> Boolean) {
        val e = abrir(ctx, uri); var c: MediaCodec? = null
        try {
            val p = pista(e, "audio") ?: throw NoSePuede("Ese archivo no tiene sonido."); e.selectTrack(p.indice)
            if (desdeMs > 0) e.seekTo(desdeMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            c = try { MediaCodec.createDecoderByType(p.mime).apply { configure(p.formato, null, null, 0); start() } } catch (x: Exception) { throw NoSePuede("Tu teléfono no sabe leer ese tipo de audio (${p.mime.substringAfter('/')}).") }
            val info = MediaCodec.BufferInfo(); var canales = p.formato.getInteger(MediaFormat.KEY_CHANNEL_COUNT); var hz = p.formato.getInteger(MediaFormat.KEY_SAMPLE_RATE); var flotante = false
            var acabo = false; var vacias = 0
            while (true) {
                if (!acabo) { val i = c.dequeueInputBuffer(5000); if (i >= 0) { val n = e.readSampleData(c.getInputBuffer(i)!!, 0); if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); acabo = true } else { c.queueInputBuffer(i, 0, n, maxOf(0, e.sampleTime), 0); e.advance() } } }
                val o = c.dequeueOutputBuffer(info, 5000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { val f = c.outputFormat; canales = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT); hz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); flotante = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT }
                if (o < 0) { if (acabo && ++vacias > 400) break; continue }
                vacias = 0; var sigue = true
                if (info.size > 0) {
                    val b = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder()); b.position(info.offset); b.limit(info.offset + info.size)
                    val x = if (flotante) b.asFloatBuffer().let { f -> ShortArray(f.remaining()) { (f.get().coerceIn(-1f, 1f) * 32767).toInt().toShort() } } else b.asShortBuffer().let { s -> ShortArray(s.remaining()).also { a -> s.get(a) } }
                    sigue = parte(x, canales, hz, info.presentationTimeUs)
                }
                c.releaseOutputBuffer(o, false)
                if (!sigue || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        } catch (x: MediaCodec.CodecException) { throw NoSePuede("Tu teléfono no pudo leer ese audio completo.") } finally { runCatching { c?.stop() }; c?.release(); e.release() }
    }
}
