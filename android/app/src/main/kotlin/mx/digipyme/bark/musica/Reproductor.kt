package mx.digipyme.bark.musica

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.util.Size
import mx.digipyme.bark.R
import mx.digipyme.bark.sistema
import java.util.concurrent.CopyOnWriteArraySet

/** El reproductor propio: la música del teléfono, sin anuncios. Se controla desde la pantalla, la notificación, los audífonos y la voz. */
class Reproductor : Service() {
    private var mp: MediaPlayer? = null
    private lateinit var sesion: MediaSession
    private lateinit var foco: AudioFocusRequest
    private val principal = Handler(Looper.getMainLooper())
    private var porFoco = false
    private var caratula: Bitmap? = null
    private var fallas = 0
    private val ruido = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = pausar() } // se desconectaron los audífonos

    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate(); actual = this
        val at = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(at).setOnAudioFocusChangeListener({ f -> when (f) {
            AudioManager.AUDIOFOCUS_GAIN -> { mp?.setVolume(1f, 1f); if (porFoco) { porFoco = false; seguir() } }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> mp?.setVolume(0.25f, 0.25f)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (sonando) { pausar(); porFoco = true }
            AudioManager.AUDIOFOCUS_LOSS -> pausar()
        } }, principal).build()
        sesion = MediaSession(this, "Bark música").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = seguir(); override fun onPause() = pausar(); override fun onSkipToNext() = siguiente(); override fun onSkipToPrevious() = anterior(); override fun onStop() = cerrar()
                override fun onSeekTo(p: Long) = irA(p)
            }, principal)
            setSessionActivity(abrir()); isActive = true
        }
        registerReceiver(ruido, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        if (Build.VERSION.SDK_INT >= 26) sistema<NotificationManager>().createNotificationChannel(NotificationChannel(CANAL, "Música", NotificationManager.IMPORTANCE_LOW))
    }

    /** El último encargo recibido. Se cierra con su número: si Android trae otro en camino, el servicio sigue vivo para atenderlo, en vez de tronar la app. */
    private var encargo = -1

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        encargo = id; actual = this
        when (i?.action) { PAUSA -> if (sonando) pausar() else seguir(); SIGUIENTE -> siguiente(); ANTERIOR -> anterior(); CERRAR -> { cerrar(); return START_NOT_STICKY }; else -> if (cola.isNotEmpty()) poner() else { mostrar(); cerrar() } }
        return START_NOT_STICKY
    }

    private fun poner() {
        val c = cancion ?: return cerrar()
        mostrar()
        mp?.release(); caratula = null
        mp = MediaPlayer().apply {
            setWakeMode(this@Reproductor, PowerManager.PARTIAL_WAKE_LOCK)
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            setOnPreparedListener { fallas = 0; if (sistema<AudioManager>().requestAudioFocus(foco) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) it.start(); mostrar() }
            setOnCompletionListener { if (repetir == 1) { it.seekTo(0); it.start(); mostrar() } else if (indice < cola.lastIndex || repetir == 2) siguiente() else { pausar(); it.seekTo(0) } }
            setOnErrorListener { _, w, e -> Log.w("Bark", "música: $w $e"); if (++fallas < minOf(5, cola.size)) siguiente() else cerrar(); true }
        }
        try { mp!!.setDataSource(this, c.uri); mp!!.prepareAsync() } catch (e: Exception) { Log.w("Bark", "música", e); if (++fallas < minOf(5, cola.size)) siguiente() else cerrar() }
        Thread { val b = runCatching { if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(c.uri, Size(512, 512), null) else null }.getOrNull(); principal.post { if (cancion?.id == c.id && b != null) { caratula = b; mostrar() } } }.start()
    }

    val sonando get() = runCatching { mp?.isPlaying == true }.getOrDefault(false)
    val posicion get() = runCatching { mp?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)
    fun seguir() { val m = mp ?: return poner(); if (sistema<AudioManager>().requestAudioFocus(foco) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { m.setVolume(1f, 1f); runCatching { m.start() } }; mostrar() }
    fun pausar() { runCatching { if (sonando) mp?.pause() }; mostrar() }
    fun siguiente() { if (cola.isEmpty()) return; indice = (indice + 1) % cola.size; poner() }
    fun anterior() { if (cola.isEmpty()) return; if (posicion > 4000) irA(0) else { indice = (indice - 1 + cola.size) % cola.size; poner() } }
    fun irA(ms: Long) { runCatching { mp?.seekTo(ms, MediaPlayer.SEEK_CLOSEST) }; mostrar() }
    fun cerrar() { runCatching { mp?.release() }; mp = null; sistema<AudioManager>().abandonAudioFocusRequest(foco); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(encargo); actual = null; pedida = 0; avisar() }
    override fun onDestroy() { unregisterReceiver(ruido); mp?.release(); mp = null; sesion.release(); if (actual === this) actual = null; avisar(); super.onDestroy() }
    override fun onTaskRemoved(i: Intent?) { if (!sonando) cerrar() }

    private fun abrir() = PendingIntent.getActivity(this, 20, Intent(this, MusicaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
    private fun boton(a: String, icono: Int, t: String) = Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icono), t, PendingIntent.getService(this, a.hashCode(), Intent(this, Reproductor::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)).build()

    private fun mostrar() {
        val c = cancion; val va = sonando
        sesion.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, c?.titulo).putString(MediaMetadata.METADATA_KEY_ARTIST, c?.artista).putString(MediaMetadata.METADATA_KEY_ALBUM, c?.album).putLong(MediaMetadata.METADATA_KEY_DURATION, c?.duracion ?: 0).apply { caratula?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }.build())
        sesion.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP)
            .setState(if (va) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, posicion, if (va) 1f else 0f).build())
        val n = Notification.Builder(this, CANAL).setSmallIcon(R.drawable.ic_bark).setContentTitle(c?.titulo ?: "Bark música").setContentText(c?.artista.orEmpty()).setLargeIcon(caratula).setContentIntent(abrir()).setOngoing(va).setShowWhen(false).setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(boton(ANTERIOR, android.R.drawable.ic_media_previous, "Anterior")).addAction(boton(PAUSA, if (va) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (va) "Pausa" else "Reproducir")).addAction(boton(SIGUIENTE, android.R.drawable.ic_media_next, "Siguiente")).addAction(boton(CERRAR, android.R.drawable.ic_menu_close_clear_cancel, "Cerrar"))
            .setStyle(Notification.MediaStyle().setMediaSession(sesion.sessionToken).setShowActionsInCompactView(0, 1, 2)).build()
        try { if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(ID, n) } catch (e: Exception) { Log.w("Bark", "música en primer plano", e); sistema<NotificationManager>().notify(ID, n) }
        avisar()
    }

    companion object {
        private const val ID = 30; private const val CANAL = "musica"
        private const val PAUSA = "pausa"; private const val SIGUIENTE = "siguiente"; private const val ANTERIOR = "anterior"; private const val CERRAR = "cerrar"
        @Volatile var actual: Reproductor? = null; private set
        @Volatile var cola: List<Cancion> = emptyList(); private set
        @Volatile var indice = 0; private set
        /** 0 no, 1 la misma, 2 toda la lista. */
        @Volatile var repetir = 0
        val cancion get() = cola.getOrNull(indice)
        @Volatile private var pedida = 0L
        /** Ya hay música puesta, o se acaba de pedir y todavía va arrancando. */
        val puesta get() = actual != null || (pedida > 0 && android.os.SystemClock.uptimeMillis() - pedida < 10_000)
        private val oyentes = CopyOnWriteArraySet<() -> Unit>()
        fun oir(f: () -> Unit) { oyentes += f }
        fun dejarDeOir(f: () -> Unit) { oyentes -= f }
        private fun avisar() { oyentes.forEach { it() } }

        fun tocar(ctx: Context, l: List<Cancion>, desde: Int = 0, revuelto: Boolean = false) {
            if (l.isEmpty()) return
            cola = if (revuelto) l.shuffled() else l; indice = if (revuelto) 0 else desde.coerceIn(0, l.lastIndex)
            pedida = android.os.SystemClock.uptimeMillis(); ctx.startForegroundService(Intent(ctx, Reproductor::class.java))
        }
        /** Lo borrado o renombrado no debe seguir en la cola con el nombre viejo. */
        fun olvidar(ids: Set<Long>) { val c = cancion; if (c != null && c.id in ids) actual?.let { r -> Handler(Looper.getMainLooper()).post { r.cerrar() } }; cola = cola.filter { it.id !in ids }; indice = cola.indexOfFirst { it.id == c?.id }.coerceAtLeast(0) }
    }
}
