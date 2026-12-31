package mx.digipyme.bark.musica

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Saca el audio de un video del teléfono. Casi todos los videos traen AAC, y ese se copia tal cual a un .m4a: tarda un momento y suena idéntico.
 * No se hace MP3 porque Android no trae con qué codificarlo, y convertir empeora el sonido. El .m4a lo abren Spotify, WhatsApp, el coche y la PC.
 */
class AudioDeVideo(private val ctx: Context) {
    class Info(val nombre: String, val duracion: Long, val conAudio: Boolean)
    class Listo(val uri: Uri, val nombre: String, val ext: String, val copiado: Boolean)
    class SinAudio : IOException("Ese video no tiene audio.")

    fun info(v: Uri): Info {
        val n = runCatching { ctx.contentResolver.query(v, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
        val m = MediaMetadataRetriever()
        return try { m.setDataSource(ctx, v); Info(Enlaces.limpio(n?.substringBeforeLast('.') ?: "Audio de video").ifBlank { "Audio de video" }, m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L, m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes") } finally { m.release() }
    }

    fun sacar(v: Uri, nombre: String, sigue: () -> Boolean = { true }, avance: (Int) -> Unit = {}): Listo {
        val x = MediaExtractor(); val tmp = File.createTempFile("audio", null, ctx.cacheDir)
        try {
            x.setDataSource(ctx, v, null)
            val i = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: throw SinAudio()
            x.selectTrack(i); val f = x.getTrackFormat(i); val mime = f.getString(MediaFormat.KEY_MIME)!!
            val dur = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1) else 1L
            var ultimo = -1; fun va(us: Long) { if (!sigue()) throw InterruptedException(); val p = (us * 100 / dur).toInt().coerceIn(0, 100); if (p != ultimo) { ultimo = p; avance(p) } }
            val (ext, tipo) = when {
                mime == MediaFormat.MIMETYPE_AUDIO_AAC -> { copiar(x, f, tmp, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, ::va); "m4a" to "audio/mp4" }
                mime == MediaFormat.MIMETYPE_AUDIO_OPUS && Build.VERSION.SDK_INT >= 29 -> { copiar(x, f, tmp, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG, ::va); "ogg" to "audio/ogg" }
                mime == MediaFormat.MIMETYPE_AUDIO_MPEG -> { crudo(x, tmp, ::va); "mp3" to "audio/mpeg" }
                else -> { convertir(x, f, mime, tmp, ::va); "m4a" to "audio/mp4" }
            }
            val n = Enlaces.limpio(nombre).ifBlank { "Audio" }
            return Listo(Enlaces.guardar(ctx, n, ext, tipo) { s -> tmp.inputStream().use { it.copyTo(s) } }, n, ext, mime == MediaFormat.MIMETYPE_AUDIO_AAC || ext != "m4a")
        } finally { x.release(); tmp.delete() }
    }

    private fun copiar(x: MediaExtractor, f: MediaFormat, a: File, formato: Int, va: (Long) -> Unit) {
        val m = MediaMuxer(a.path, formato); var andando = false
        try {
            val t = m.addTrack(f); m.start(); andando = true
            val b = ByteBuffer.allocate(if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(65536, 1 shl 20) else 1 shl 18); val i = MediaCodec.BufferInfo(); val cero = x.sampleTime.coerceAtLeast(0)
            while (true) { val n = x.readSampleData(b, 0); if (n < 0) break; i.set(0, n, (x.sampleTime - cero).coerceAtLeast(0), MediaCodec.BUFFER_FLAG_KEY_FRAME); m.writeSampleData(t, b, i); va(x.sampleTime); x.advance() }
            m.stop(); andando = false
        } finally { if (andando) runCatching { m.stop() }; m.release() }
    }

    private fun crudo(x: MediaExtractor, a: File, va: (Long) -> Unit) = a.outputStream().buffered().use { s ->
        val b = ByteBuffer.allocate(1 shl 18); while (true) { val n = x.readSampleData(b, 0); if (n < 0) break; s.write(b.array(), 0, n); va(x.sampleTime); x.advance() }
    }

    /** Para lo que el .m4a no acepta (PCM, Vorbis, AC-3…): se abre y se vuelve a guardar en AAC a 192 kbps. */
    private fun convertir(x: MediaExtractor, f: MediaFormat, mime: String, a: File, va: (Long) -> Unit) {
        val abre = try { MediaCodec.createDecoderByType(mime) } catch (e: Exception) { throw IOException("Este teléfono no sabe abrir el audio de ese video.") }
        f.setInteger(MediaFormat.KEY_PCM_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT)
        var cierra: MediaCodec? = null; var m: MediaMuxer? = null; var pista = -1; var andando = false
        try {
            abre.configure(f, null, null, 0); abre.start()
            val i = MediaCodec.BufferInfo(); val j = MediaCodec.BufferInfo(); var leido = false; var abierto = false; var fin = false; var pcm: ByteBuffer? = null; var pcmN = -1; var pcmT = 0L; var bytesSeg = 0L
            while (!fin) {
                if (!leido) abre.dequeueInputBuffer(5000).let { k -> if (k >= 0) { val n = x.readSampleData(abre.getInputBuffer(k)!!, 0); if (n < 0) { abre.queueInputBuffer(k, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); leido = true } else { abre.queueInputBuffer(k, 0, n, x.sampleTime.coerceAtLeast(0), 0); va(x.sampleTime); x.advance() } } }
                if (!abierto && pcm == null) { val k = abre.dequeueOutputBuffer(i, 5000)
                    if (k == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || k >= 0 && cierra == null) {
                        val o = abre.outputFormat; val hz = o.getInteger(MediaFormat.KEY_SAMPLE_RATE); val ch = o.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (cierra == null) { bytesSeg = 2L * hz * ch; cierra = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply { configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, hz, ch).apply { setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 96_000 * ch.coerceIn(1, 4)); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 shl 17) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start() }; m = MediaMuxer(a.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) }
                    }
                    if (k >= 0) { if (i.size > 0) { pcm = abre.getOutputBuffer(k)!!.apply { position(i.offset); limit(i.offset + i.size) }; pcmN = k; pcmT = i.presentationTimeUs } else abre.releaseOutputBuffer(k, false); if (i.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) abierto = true }
                }
                val c = cierra ?: continue
                pcm?.let { p -> val k = c.dequeueInputBuffer(5000); if (k >= 0) { val e = c.getInputBuffer(k)!!; val n = minOf(p.remaining(), e.remaining()); val corte = p.duplicate().apply { limit(position() + n) }; e.put(corte); p.position(p.position() + n); c.queueInputBuffer(k, 0, n, pcmT, 0); pcmT += n * 1_000_000L / bytesSeg; if (!p.hasRemaining()) { abre.releaseOutputBuffer(pcmN, false); pcm = null } } }
                if (abierto && pcm == null && pcmN != -2) c.dequeueInputBuffer(5000).let { k -> if (k >= 0) { c.queueInputBuffer(k, 0, 0, pcmT, MediaCodec.BUFFER_FLAG_END_OF_STREAM); pcmN = -2 } }
                while (true) { val k = c.dequeueOutputBuffer(j, 0)
                    if (k == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { pista = m!!.addTrack(c.outputFormat); m.start(); andando = true } else if (k >= 0) {
                        if (j.size > 0 && j.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) m!!.writeSampleData(pista, c.getOutputBuffer(k)!!, j); c.releaseOutputBuffer(k, false); if (j.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { fin = true; break } } else break }
            }
            m!!.stop(); andando = false
        } finally { runCatching { abre.stop() }; abre.release(); cierra?.let { runCatching { it.stop() }; it.release() }; m?.let { if (andando) runCatching { it.stop() }; it.release() } }
    }
}
