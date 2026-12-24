package mx.digipyme.bark.musica

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import mx.digipyme.bark.cerebro.Taller
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import kotlin.concurrent.thread

/** Baja un audio cuando el enlace va directo al archivo que el sitio ofrece. No saca audio de YouTube ni de otros servicios que no lo permiten. */
object Enlaces {
    private val EXT = mapOf("mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "ogg" to "audio/ogg", "oga" to "audio/ogg", "opus" to "audio/ogg", "wav" to "audio/x-wav", "flac" to "audio/flac")
    private val SERVICIOS = listOf("youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com", "spotify.com", "scdn.co", "tiktok.com", "instagram.com", "facebook.com", "fb.watch", "soundcloud.com", "sndcdn.com", "deezer.com", "vimeo.com", "twitch.tv", "x.com", "twitter.com", "netflix.com", "music.apple.com", "music.amazon.com", "tidal.com", "dailymotion.com")
    private const val TOPE = 500_000_000L

    fun sitio(u: String) = runCatching { URL(u).host.lowercase().removePrefix("www.") }.getOrDefault("")
    fun esServicio(u: String) = sitio(u).let { h -> SERVICIOS.any { h == it || h.endsWith(".$it") } }
    private fun extension(u: String) = runCatching { URL(u).path.substringAfterLast('/').substringAfterLast('.', "").lowercase() }.getOrDefault("")
    fun pareceAudio(u: String) = extension(u) in EXT && !esServicio(u)

    /** Lo que se contesta al momento; la descarga sigue atrás y avisa al terminar. */
    fun pedir(taller: Taller, u: String): String {
        if (sitio(u).isEmpty()) return "Ese enlace no se ve completo. Cópialo otra vez y pégamelo."
        if (esServicio(u)) return taller.abrir(Intent(Intent.ACTION_VIEW, Uri.parse(u)), "el enlace", "De ahí no descargo, porque el sitio no lo permite. Te lo abro en su app.")
        if (u.startsWith("http:", true)) return "Ese enlace no es seguro, no usa https. Busca uno que sí."
        val ctx = taller.ctx
        thread {
            val r = try { val (n, _) = bajar(ctx, u); "Listo, guardé $n en tu música." } catch (e: NoEsAudio) { e.message!! } catch (e: Exception) { "No pude bajar ese audio. Revisa el enlace o tu internet." }
            taller.avisar(r, Intent(ctx, MusicaActivity::class.java).putExtra("ver", "recientes"))
        }
        return "Lo estoy bajando. Te aviso cuando esté."
    }

    class NoEsAudio(m: String) : IOException(m)

    /** El sitio manda: solo si dice que es un audio (o el nombre termina como uno y el contenido no es una página). */
    fun conectar(u: String): Triple<HttpURLConnection, String, String> {
        var actual = u
        repeat(6) {
            val c = (URL(actual).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = false; setRequestProperty("User-Agent", "Bark/0.4 (Android)"); setRequestProperty("Accept", "audio/*,*/*;q=0.5") }
            when (val k = c.responseCode) {
                in 300..399 -> { actual = URL(URL(actual), c.getHeaderField("Location") ?: throw IOException("sin destino")).toString(); c.disconnect()
                    if (esServicio(actual)) throw NoEsAudio("Ese enlace lleva a un sitio que no deja descargar."); if (!actual.startsWith("https:", true) && URL(actual).host != "127.0.0.1") throw NoEsAudio("Ese enlace lleva a un sitio que no es seguro.") }
                200 -> {
                    val tipo = c.contentType.orEmpty().substringBefore(';').trim().lowercase()
                    val nombre = nombre(c.getHeaderField("Content-Disposition"), actual)
                    val ext = nombre.substringAfterLast('.', "").lowercase()
                    if (!(tipo.startsWith("audio/") || tipo == "application/ogg" || (tipo == "application/octet-stream" || tipo.isEmpty()) && ext in EXT)) { c.disconnect(); throw NoEsAudio("Ese enlace no va directo a un audio, sino a una página. Necesito el enlace del archivo.") }
                    if (c.contentLengthLong > TOPE) { c.disconnect(); throw NoEsAudio("Ese audio pesa más de 500 megas, es demasiado.") }
                    val e = if (ext in EXT) ext else EXT.entries.firstOrNull { it.value == tipo }?.key ?: "mp3"
                    return Triple(c, (if (ext in EXT) nombre.substringBeforeLast('.') else nombre).ifBlank { "Audio" }, e)
                }
                401, 403 -> throw NoEsAudio("Ese sitio no me dejó bajar el archivo."); 404, 410 -> throw NoEsAudio("Ese archivo ya no está en el sitio."); else -> throw IOException("código $k")
            }
        }
        throw IOException("demasiados saltos")
    }

    private fun nombre(cd: String?, u: String): String {
        val n = cd?.let { Regex("filename\\*=(?:UTF-8'')?([^;]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.let { x -> runCatching { URLDecoder.decode(x, "UTF-8") }.getOrNull() } ?: Regex("filename=\"?([^\";]+)").find(it)?.groupValues?.get(1) }
            ?: runCatching { URLDecoder.decode(URL(u).path.substringAfterLast('/').replace("+", "%2B"), "UTF-8") }.getOrDefault("Audio")
        return limpio(n)
    }
    /** El nombre viene de fuera: nada de carpetas, puntos al inicio ni signos raros. */
    fun limpio(n: String) = n.replace('\\', '/').substringAfterLast('/').replace(Regex("[\\x00-\\x1f:*?\"<>|]"), " ").trimStart('.', ' ').replace(Regex("\\s+"), " ").trim().take(120)

    private fun bajar(ctx: Context, u: String): Pair<String, Uri> {
        val (c, n, e) = conectar(u)
        try { return n to c.inputStream.use { guardar(ctx, n, e, EXT.getValue(e)) { s -> copiar(it, s) } } } finally { c.disconnect() }
    }
    private fun copiar(de: InputStream, a: java.io.OutputStream) { val b = ByteArray(65536); var t = 0L; while (true) { val k = de.read(b); if (k < 0) break; t += k; if (t > TOPE) throw NoEsAudio("Ese audio pesa más de 500 megas, es demasiado."); a.write(b, 0, k) }; if (t < 1000) throw NoEsAudio("Ese enlace no trae un audio.") }

    /** Guarda en Música/Bark. No aparece en otras apps hasta que está completo. */
    fun guardar(ctx: Context, nombre: String, ext: String, mime: String, escribir: (java.io.OutputStream) -> Unit): Uri {
        val r = ctx.contentResolver
        if (Build.VERSION.SDK_INT < 29) {
            @Suppress("DEPRECATION") val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Bark").apply { mkdirs() }
            var f = File(d, "$nombre.$ext"); var k = 1; while (f.exists()) f = File(d, "$nombre (${k++}).$ext")
            try { f.outputStream().use(escribir) } catch (e: Exception) { f.delete(); throw e }
            @Suppress("DEPRECATION") return r.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DATA, f.path); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.TITLE, nombre) }) ?: Uri.fromFile(f)
        }
        val u = r.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "$nombre.$ext"); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/Bark"); put(MediaStore.MediaColumns.IS_PENDING, 1) }) ?: throw IOException("sin lugar")
        try { r.openOutputStream(u, "w")!!.use(escribir); r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) } catch (e: Exception) { r.delete(u, null, null); throw e }
        return u
    }
}
