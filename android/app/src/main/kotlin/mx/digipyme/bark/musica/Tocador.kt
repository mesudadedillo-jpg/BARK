package mx.digipyme.bark.musica

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.texto.Texto
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Tu reproductor preferido y cómo pedirle una canción. Cada app acepta cosas distintas; se intenta de la mejor a la menos buena y se dice qué pasó. */
class Tocador(private val ctx: Context, private val abrir: (Intent, String, String) -> String) {
    private val ajustes = Ajustes(ctx); private val pm = ctx.packageManager

    class App(val paquete: String, val nombre: String, val busca: Boolean)

    /** Las que se anuncian como reproductores. La tuya puede no salir si no lo hace: por eso también se puede escoger cualquier app. */
    fun apps(): List<App> {
        val buscan = pm.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0).map { it.activityInfo.packageName }.toSet()
        val navegan = pm.queryIntentServices(Intent(NAVEGADOR), 0).map { it.serviceInfo.packageName }
        val musica = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), 0).map { it.activityInfo.packageName }
        val abren = pm.queryIntentActivities(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://media/external/audio/media/1"), "audio/mpeg"), 0).map { it.activityInfo.packageName }
        return (buscan + navegan + musica + abren).distinct().filter { it != ctx.packageName && it !in NO_SON && pm.getLaunchIntentForPackage(it) != null }.map { App(it, nombre(it), it in buscan) }.sortedWith(compareByDescending<App> { it.busca }.thenBy { it.nombre.lowercase() })
    }
    fun todas(): List<App> = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.distinct().filter { it != ctx.packageName }.map { App(it, nombre(it), false) }.sortedBy { it.nombre.lowercase() }

    private fun nombre(p: String) = if (p == BARK) "Bark" else runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrDefault(p)
    private fun instalada(p: String) = pm.getLaunchIntentForPackage(p) != null

    /** Lo que elegiste. Si no has elegido (o la desinstalaste): Spotify si está, y si no, la música del teléfono con Bark. */
    val elegido: String get() = ajustes.reproductor.takeIf { it == BARK || it.isNotEmpty() && instalada(it) } ?: if (instalada(SPOTIFY)) SPOTIFY else BARK
    val nombreElegido get() = nombre(elegido)

    fun elegir(dicho: String): String {
        val d = Texto.plano(dicho)
        if (d in setOf("bark", "el de bark", "tu reproductor", "el tuyo")) { ajustes.reproductor = BARK; return "Listo, la música la pongo yo." }
        val a = (apps() + todas()).distinctBy { it.paquete }.map { it to Buscador.parecido(d, it.nombre) }.filter { it.second >= 0.75 }.maxByOrNull { it.second }?.first ?: return "No encontré una app que se llame $dicho."
        ajustes.reproductor = a.paquete; return "Listo, de ahora en adelante pongo la música en ${a.nombre}."
    }

    /** null = que lo resuelva quien llamó (YouTube). */
    fun poner(que: String, donde: String): String? {
        val p = when (donde) { "" -> elegido; "bark", "mi telefono", "el telefono", "mi musica", "mis canciones" -> BARK; "spotify" -> if (instalada(SPOTIFY)) SPOTIFY else return "No tienes Spotify instalado."; "youtube music" -> if (instalada(YTM)) YTM else return "No tienes YouTube Music instalado."; "mi reproductor" -> elegido; else -> return null }
        val b = Biblioteca(ctx); val mias by lazy { b.canciones() }
        if (p == BARK) {
            if (!b.conPermiso) return if (donde.isEmpty() && ajustes.reproductor.isEmpty()) null else abrir(Intent(ctx, MusicaActivity::class.java), "tu música", "Primero necesito tu permiso para ver tu música. Te lo pido aquí.")
            val h = Buscador.mejor(que, mias); val de = if (h == null || h.puntos < 0.9) Buscador.deArtista(que, mias) else emptyList()
            if (de.isNotEmpty()) { Reproductor.tocar(ctx, de, revuelto = true); return "Va, ${if (de.size == 1) "una canción" else "${de.size} canciones"} de ${de[0].artista}." }
            if (h == null) return if (donde.isEmpty() && ajustes.reproductor.isEmpty()) null else "No tengo ${que.trim()} en tu teléfono. Di «busca $que en YouTube» y te la abro."
            val i = mias.indexOf(h.cancion); Reproductor.tocar(ctx, listOf(h.cancion) + mias.drop(i + 1) + mias.take(i))
            return if (h.puntos >= 0.85) "Va, ${h.cancion.nombre}." else "La más parecida que tengo es ${h.cancion.nombre}."
        }
        // A una app con tu propia música le sirve más el nombre exacto que lo que se oyó.
        val local = if (p in SOLO_LINEA || !b.conPermiso) null else Buscador.mejor(que, mias)?.takeIf { it.puntos >= 0.8 }?.cancion
        val pedido = Pedido.de(que); val busqueda = local?.let { listOf(it.titulo, it.artista).filter { x -> x.isNotBlank() }.joinToString(" ") } ?: pedido.texto
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(p).putExtras(datos(local?.titulo ?: pedido.titulo, local?.artista ?: pedido.artista, busqueda))
        val n = nombre(p)
        if (pm.queryIntentActivities(i, 0).isNotEmpty()) return abrir(i, que, "Va, te la pongo.")
        if (porSuServicio(p, busqueda, i.extras!!)) return "Va, te la pongo."
        if (local != null) {
            val v = Intent(Intent.ACTION_VIEW).setPackage(p).setDataAndType(local.uri, local.mime.ifBlank { "audio/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (pm.queryIntentActivities(v, 0).isNotEmpty()) return abrir(v, local.titulo, "Va, ${local.nombre}, en $n.")
        }
        val s = Intent(Intent.ACTION_SEARCH).setPackage(p).putExtra(SearchManager.QUERY, busqueda)
        if (pm.queryIntentActivities(s, 0).isNotEmpty()) return abrir(s, que, "$n no deja que le pidan una canción. Te abrí su búsqueda.")
        return abrir(pm.getLaunchIntentForPackage(p) ?: return "No pude abrir $n.", n, "$n no deja que le pidan una canción. Te la abrí para que la busques.")
    }

    /** «Pon música», sin decir cuál. true = ya la puso Bark. */
    fun seguir(): Boolean {
        Reproductor.actual?.let { r -> Handler(Looper.getMainLooper()).post { r.seguir() }; return true }
        if (elegido != BARK) return false
        val l = Biblioteca(ctx).canciones(); if (l.isEmpty()) return false
        Reproductor.tocar(ctx, l, revuelto = true); return true
    }

    private fun datos(titulo: String, artista: String, busqueda: String) = Bundle().apply {
        putString(SearchManager.QUERY, busqueda)
        if (titulo.isEmpty()) putString(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        else { putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE); putString(MediaStore.EXTRA_MEDIA_TITLE, titulo); if (artista.isNotEmpty()) putString(MediaStore.EXTRA_MEDIA_ARTIST, artista) }
    }

    /** Muchas apps de música no tienen pantalla para esto, pero sí el servicio que usan Android Auto y los relojes. */
    internal fun porSuServicio(p: String, q: String, extras: Bundle): Boolean {
        val s = pm.queryIntentServices(Intent(NAVEGADOR).setPackage(p), 0).firstOrNull()?.serviceInfo ?: return false
        val listo = CountDownLatch(1); var pudo = false; val h = Handler(Looper.getMainLooper()); var nav: MediaBrowser? = null
        h.post {
            try {
                nav = MediaBrowser(ctx, ComponentName(p, s.name), object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() {
                        runCatching { val c = MediaController(ctx, nav!!.sessionToken); val a = c.playbackState?.actions ?: 0L
                            if (a and PlaybackState.ACTION_PLAY_FROM_SEARCH != 0L) { c.transportControls.playFromSearch(q, extras); pudo = true } }
                        listo.countDown(); h.postDelayed({ runCatching { nav!!.disconnect() } }, 8000)
                    }
                    override fun onConnectionFailed() = listo.countDown()
                    override fun onConnectionSuspended() = listo.countDown()
                }, null).also { it.connect() }
            } catch (_: Exception) { listo.countDown() }
        }
        listo.await(3, TimeUnit.SECONDS); return pudo
    }

    /** «La bikina del artista Luis Miguel»: solo se separa cuando lo dices claro, porque «Canción de cuna» también lleva «de». */
    class Pedido(val titulo: String, val artista: String, val texto: String) {
        companion object {
            private val CLARO = Regex("^(.+?),? (?:(?:del?|por) (?:el |la |los )?(?:artista|cantante|grupo|banda|autor)|que canta(?:n)?|cantada por|interpretada por|en la version de) (.+)$")
            fun de(q: String): Pedido { val m = CLARO.find(q.trim()) ?: return Pedido("", "", q.trim()); return Pedido(m.groupValues[1], m.groupValues[2], m.groupValues[1] + " " + m.groupValues[2]) }
        }
    }

    companion object {
        const val BARK = "bark"; const val SPOTIFY = "com.spotify.music"; private const val YTM = "com.google.android.apps.youtube.music"; private const val NAVEGADOR = "android.media.browse.MediaBrowserService"
        private val SOLO_LINEA = setOf(SPOTIFY, YTM, "deezer.android.app", "com.amazon.mp3", "com.apple.android.music", "com.aspiro.tidal", "com.soundcloud.android")
        private val NO_SON = setOf("com.google.android.googlequicksearchbox", "com.google.android.gms", "com.google.android.documentsui", "com.google.android.apps.nbu.files", "com.android.bluetooth", "com.whatsapp", "com.android.chrome", "com.mi.globalbrowser", "com.mi.android.globalFileexplorer", "org.telegram.messenger")
    }
}
