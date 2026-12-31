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
    var caratula: Bitmap? = null; private set
    var tinte: Int? = null; private set
    private var fallas = 0
    private val ruido = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = pausar(true) } // se desconectaron los audífonos

    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate(); actual = this
        val at = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(at).setOnAudioFocusChangeListener({ f -> when (f) {
            AudioManager.AUDIOFOCUS_GAIN -> { mp?.setVolume(1f, 1f); if (porFoco) { porFoco = false; seguir() } }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> mp?.setVolume(0.25f, 0.25f)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (sonando) { pausar(true); porFoco = true }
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

    private fun armar(c: Cancion) = MediaPlayer().apply {
        setWakeMode(this@Reproductor, PowerManager.PARTIAL_WAKE_LOCK)
        setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        setOnCompletionListener { acabo(it) }; setDataSource(this@Reproductor, c.uri)
    }
    private fun poner() {
        val c = cancion ?: return cerrar()
        quieto(); soltarOtra(); mp?.release(); mp = null; caratula = null; tinte = null; mostrar()
        try { mp = armar(c).apply {
            setOnPreparedListener { fallas = 0; if (sistema<AudioManager>().requestAudioFocus(foco) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) it.start(); mostrar(); alistar() }
            setOnErrorListener { _, w, e -> Log.w("Bark", "música: $w $e"); if (++fallas < minOf(5, cola.size)) siguiente() else cerrar(); true }; prepareAsync() }
        } catch (e: Exception) { Log.w("Bark", "música", e); if (++fallas < minOf(5, cola.size)) siguiente() else cerrar(); return }
        verPortada(c)
    }
    private fun verPortada(c: Cancion) = Thread { val b = runCatching { if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(c.uri, Size(512, 512), null) else null }.getOrNull(); val t = b?.let { colorDe(it) }; principal.post { if (cancion?.id == c.id && b != null) { caratula = b; tinte = t; mostrar() } } }.start()
    /** El color más vivo de la carátula, aclarado para que se lea sobre el fondo oscuro. */
    private fun colorDe(b: Bitmap): Int? { val m = Bitmap.createScaledBitmap(b, 12, 12, true); val h = FloatArray(3); var mejor = 0f; var x: Int? = null
        for (i in 0 until 144) { val c = m.getPixel(i % 12, i / 12); android.graphics.Color.colorToHSV(c, h); val v = h[1] * (0.3f + h[2]); if (v > mejor) { mejor = v; x = android.graphics.Color.HSVToColor(floatArrayOf(h[0], h[1].coerceIn(0.35f, 0.8f), 0.95f)) } }
        return x?.takeIf { mejor > 0.28f } }

    // ------------------------------------------------------------ sin huecos: la que sigue ya está lista antes de que acabe esta
    private var otra: MediaPlayer? = null; private var otraDe = -1L; private var otraLista = false
    private fun queSigue() = when { repetir == 1 -> -1; indice < cola.lastIndex -> indice + 1; repetir == 2 && cola.size > 1 -> 0; else -> -1 }
    private fun soltarOtra() { runCatching { mp?.setNextMediaPlayer(null) }; otra?.release(); otra = null; otraLista = false; otraDe = -1 }
    private fun alistar() { soltarOtra(); val c = cola.getOrNull(queSigue()) ?: return
        otra = runCatching { armar(c).apply { setOnPreparedListener { x -> if (otra === x) { otraLista = true; runCatching { mp?.setNextMediaPlayer(x) } } }; setOnErrorListener { x, _, _ -> if (otra === x) soltarOtra(); true }; prepareAsync() } }.getOrNull(); otraDe = c.id }
    private fun acabo(m: MediaPlayer) {
        if (m !== mp) return; val n = queSigue(); val x = otra
        if (repetir == 1) { m.seekTo(0); m.start(); mostrar() }
        else if (n >= 0 && x != null && otraLista && cola[n].id == otraDe) { m.release(); mp = x; otra = null; otraLista = false; indice = n; caratula = null; tinte = null; x.setOnErrorListener { _, _, _ -> siguiente(); true }; mostrar(); verPortada(cola[n]); alistar() }
        else if (n >= 0) siguiente() else { m.seekTo(0); quieto(); runCatching { m.pause() }; mostrar() }
    }

    // ------------------------------------------------------------ subir y bajar suave
    private var bajando = false; private var volumen = 1f
    private var paso: Runnable? = null
    private fun quieto() { paso?.let { principal.removeCallbacks(it) }; paso = null; bajando = false; if (volumen != 1f) runCatching { mp?.setVolume(1f, 1f) }; volumen = 1f }
    private fun rampa(a: Float, fin: () -> Unit) { paso?.let { principal.removeCallbacks(it) }; val de = volumen; var k = 0; paso = object : Runnable { override fun run() { k++; volumen = de + (a - de) * k / 7f; runCatching { mp?.setVolume(volumen, volumen) }; if (k < 7) principal.postDelayed(this, 25) else { paso = null; fin() } } }.also { it.run() } }

    val sonando get() = !bajando && runCatching { mp?.isPlaying == true }.getOrDefault(false)
    val posicion get() = runCatching { mp?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)
    val sesionDeAudio get() = runCatching { mp?.audioSessionId ?: 0 }.getOrDefault(0)
    fun seguir() { val m = mp ?: return poner(); if (sistema<AudioManager>().requestAudioFocus(foco) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { if (!sonando) { if (!bajando) volumen = 0f; bajando = false; runCatching { m.setVolume(volumen, volumen); m.start() } }; rampa(1f) {} }; mostrar() }
    /** [ya]: sin bajar el volumen poco a poco, cuando otra app necesita el sonido. */
    fun pausar(ya: Boolean = false) { val m = mp; if (sonando && m != null) { if (ya) { quieto(); runCatching { m.pause() } } else { bajando = true; rampa(0f) { bajando = false; runCatching { m.pause() }; mostrar() } } }; mostrar() }
    fun siguiente() { if (cola.isEmpty()) return; indice = (indice + 1) % cola.size; poner() }
    fun anterior() { if (cola.isEmpty()) return; if (posicion > 4000) irA(0) else { indice = (indice - 1 + cola.size) % cola.size; poner() } }
    fun irAIndice(i: Int) { if (i in cola.indices) { indice = i; poner() } }
    fun irA(ms: Long) { runCatching { mp?.seekTo(ms, MediaPlayer.SEEK_CLOSEST) }; mostrar() }
    private val dormir = Runnable { apagaA = 0; pausar() }
    /** 0 = ya no apagarla. */
    fun apagarEn(minutos: Int) { principal.removeCallbacks(dormir); apagaA = if (minutos > 0) System.currentTimeMillis() + minutos * 60_000L else 0; if (minutos > 0) principal.postDelayed(dormir, minutos * 60_000L); avisar() }
    fun refrescar() = avisar()
    fun cerrar() { quieto(); soltarOtra(); principal.removeCallbacks(dormir); apagaA = 0; runCatching { mp?.release() }; mp = null; sistema<AudioManager>().abandonAudioFocusRequest(foco); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(encargo); actual = null; pedida = 0; avisar() }
    override fun onDestroy() { unregisterReceiver(ruido); quieto(); soltarOtra(); mp?.release(); mp = null; sesion.release(); if (actual === this) actual = null; avisar(); super.onDestroy() }
    override fun onTaskRemoved(i: Intent?) { if (!sonando) cerrar() }

    private fun abrir() = PendingIntent.getActivity(this, 20, Intent(this, MusicaActivity::class.java).putExtra("ver", "sonando").addCategory("mx.digipyme.bark.SONANDO").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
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
        @Volatile var repetir = 0; set(v) { field = v; relista() }
        /** Cuándo se apaga sola; 0 = no. */
        @Volatile var apagaA = 0L; private set
        /** El orden de antes de revolver, para poder regresar a él. */
        @Volatile private var enOrden: List<Cancion>? = null
        val aleatorio get() = enOrden != null
        private fun relista() { actual?.let { r -> r.principal.post { r.alistar() } } }
        /** La que suena sigue sonando: solo cambia lo que viene después. */
        fun revolver(si: Boolean) {
            val c = cancion ?: return; if (si == aleatorio) return
            if (si) { enOrden = cola; cola = listOf(c) + cola.filter { it.id != c.id }.shuffled(); indice = 0 } else { val l = enOrden!!; enOrden = null; cola = l; indice = l.indexOfFirst { it.id == c.id }.coerceAtLeast(0) }
            relista(); avisar()
        }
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
            enOrden = if (revuelto) l else null; cola = if (revuelto) l.shuffled() else l; indice = if (revuelto) 0 else desde.coerceIn(0, l.lastIndex)
            pedida = android.os.SystemClock.uptimeMillis(); ctx.startForegroundService(Intent(ctx, Reproductor::class.java))
        }
        /** Lo borrado o renombrado no debe seguir en la cola con el nombre viejo. */
        fun olvidar(ids: Set<Long>) { val c = cancion; if (c != null && c.id in ids) actual?.let { r -> Handler(Looper.getMainLooper()).post { r.cerrar() } }; cola = cola.filter { it.id !in ids }; enOrden = enOrden?.filter { it.id !in ids }; indice = cola.indexOfFirst { it.id == c?.id }.coerceAtLeast(0) }
    }
}
