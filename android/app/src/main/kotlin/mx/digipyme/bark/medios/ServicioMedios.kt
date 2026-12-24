package mx.digipyme.bark.medios

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Centro
import mx.digipyme.bark.Estado
import mx.digipyme.bark.R
import mx.digipyme.bark.audio.Modelos
import mx.digipyme.bark.audio.Oido
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.sistema
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/** Un trabajo largo: se ve su avance, se puede cancelar y sigue aunque salgas de Bark. */
sealed class Trabajo(val titulo: String) {
    @Volatile var avance = 0; @Volatile var cancelado = false; @Volatile var acabo = false; @Volatile var falla: String? = null
    @Volatile var empezo = 0L
    class Transcribir(val p: Proyecto, val luegoSubtitulos: Boolean = false) : Trabajo(p.titulo)
    class Quemar(val p: Proyecto) : Trabajo(p.titulo) { @Volatile var hecho: Archivos.Guardado? = null }
    class Imagenes(val fotos: List<Uri>, val pedido: Fotos.Pedido) : Trabajo(if (fotos.size == 1) "Una foto" else "${fotos.size} fotos") { val hechas = java.util.concurrent.CopyOnWriteArrayList<Archivos.Guardado>(); @Volatile var antes = 0L; @Volatile var despues = 0L; @Volatile var nota = ""; @Volatile var ligeras = 0; @Volatile var fallas = 0 }

    /** «Faltan unos 4 minutos», cuando ya se puede calcular. */
    val falta: String get() = minutosFaltan?.let { if (it > 1) "Faltan unos $it minutos." else if (it == 1) "Falta un minuto." else "Falta menos de un minuto." }.orEmpty()
    private val minutosFaltan: Int? get() = if (avance < 3 || empezo == 0L) null else ((SystemClock.elapsedRealtime() - empezo) * (100 - avance) / avance / 60000).toInt()
}

/** La lista de trabajos y la grabación en curso. Las pantallas se apuntan aquí para enterarse. */
object Tareas {
    fun interface Oyente { fun cambio() }
    private val oyentes = CopyOnWriteArraySet<Oyente>(); private val principal = Handler(Looper.getMainLooper())
    @Volatile var actual: Trabajo? = null; internal set
    val cola = java.util.concurrent.ConcurrentLinkedQueue<Trabajo>()
    @Volatile var ultimo: Trabajo? = null; internal set
    /** Desde cuándo se está grabando; 0 = no. */
    @Volatile var grabando = 0L; internal set
    @Volatile var nivel = 0f; internal set

    fun agregar(o: Oyente) { oyentes += o; o.cambio() }
    fun quitar(o: Oyente) { oyentes -= o }
    internal fun olvidarUltimo() { ultimo = null }
    fun avisar() { principal.post { oyentes.forEach { it.cambio() } } }

    fun de(p: Proyecto): Trabajo? = actual?.takeIf { it is Trabajo.Transcribir && it.p === p } ?: cola.firstOrNull { it is Trabajo.Transcribir && it.p === p }
    fun quemando(p: Proyecto): Trabajo.Quemar? = (listOfNotNull(actual) + cola).filterIsInstance<Trabajo.Quemar>().firstOrNull { it.p === p }

    /** Lanza el trabajo. Si Android no deja empezar desde atrás, lo dice en vez de fingir que empezó. */
    fun poner(ctx: Context, t: Trabajo) {
        cola += t
        try { ctx.startForegroundService(Intent(ctx, ServicioMedios::class.java)) } catch (e: Exception) { cola -= t; Log.w("Bark", "medios", e); throw NoSePuede("Android no me deja empezar desde atrás. Abre Bark y pídemelo otra vez.") }
        avisar()
    }
    fun cancelar(t: Trabajo) { t.cancelado = true; if (cola.remove(t)) t.acabo = true; avisar() }
    fun transcribir(ctx: Context, p: Proyecto, luegoSubtitulos: Boolean = false) { if (de(p) == null && !p.listo) { p.falla = ""; poner(ctx, Trabajo.Transcribir(p, luegoSubtitulos)) } }
}

/** Mantiene vivos los trabajos largos con una notificación, y graba. Un trabajo a la vez, para no llenar la memoria. */
class ServicioMedios : Service() {
    private val hilo = Executors.newSingleThreadExecutor { r -> Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_LESS_FAVORABLE * 5); r.run() }, "bark-medios") }
    private lateinit var despierto: PowerManager.WakeLock; private lateinit var nm: NotificationManager
    private val principal = Handler(Looper.getMainLooper()); private var corriendo = false; private var tipos = 0; private var ultimaNota = 0L
    private var grabadora: MediaRecorder? = null; private var grabacion: Proyecto? = null; private var pausaAntes = 0L

    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate(); nm = sistema(); despierto = sistema<PowerManager>().newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bark:medios").apply { setReferenceCounted(false) }
        nm.createNotificationChannel(NotificationChannel(CANAL, "Audio, video y fotos: avance", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(CANAL_LISTO, "Audio, video y fotos: listo", NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** El último encargo recibido. Se cierra con su número: si Android trae otro en camino, el servicio sigue vivo para atenderlo, en vez de tronar la app. */
    private var encargo = -1

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        encargo = id
        when (i?.action) {
            CANCELAR -> Tareas.actual?.let { Tareas.cancelar(it) }
            GRABAR -> if (!grabar() && !corriendo) { runCatching { alFrente(trabajo = false) }; parar() }
            TERMINAR -> terminarGrabacion()
            else -> { alFrente(trabajo = true); seguir() }
        }
        if (!corriendo && Tareas.grabando == 0L && Tareas.cola.isEmpty()) parar()
        return START_NOT_STICKY
    }

    private fun alFrente(trabajo: Boolean = corriendo, microfono: Boolean = Tareas.grabando > 0) {
        val largo = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        tipos = (if (microfono && Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0) or (if (trabajo || !microfono) largo else 0)
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, nota(), tipos) else startForeground(ID, nota())
    }
    private fun parar() { stopForeground(STOP_FOREGROUND_REMOVE); if (despierto.isHeld) despierto.release(); stopSelf(encargo) }

    private fun nota(): Notification {
        val t: Trabajo? = Tareas.actual ?: Tareas.cola.peek(); val graba = Tareas.grabando > 0
        fun boton(a: String, x: String) = Notification.Action.Builder(null as android.graphics.drawable.Icon?, x, PendingIntent.getService(this, a.hashCode(), Intent(this, ServicioMedios::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)).build()
        val b = Notification.Builder(this, CANAL).setSmallIcon(R.drawable.ic_bark).setOngoing(true).setShowWhen(false).setColor(0xFF18C8DC.toInt()).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, 71, destino(t), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        if (graba) b.setContentTitle("Grabando").setContentText("Avísale a la gente que estás grabando.").setUsesChronometer(true).setShowWhen(true).setWhen(Tareas.grabando).addAction(boton(TERMINAR, "Terminar"))
        else b.setContentTitle(when (t) { is Trabajo.Quemar -> "Poniendo subtítulos"; is Trabajo.Imagenes -> "Trabajando en tus fotos"; else -> "Pasando a texto" }).setContentText(listOfNotNull(t?.titulo, t?.falta?.trimEnd('.')?.ifEmpty { null }).joinToString(" · "))
            .setProgress(100, t?.avance ?: 0, (t?.avance ?: 0) == 0).addAction(boton(CANCELAR, "Cancelar"))
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return b.build()
    }
    private fun destino(t: Trabajo?): Intent = when (t) { is Trabajo.Transcribir -> if (t.luegoSubtitulos) SubtitulosActivity.de(this, t.p) else TranscripcionActivity.de(this, t.p); is Trabajo.Quemar -> SubtitulosActivity.de(this, t.p); is Trabajo.Imagenes -> Intent(this, FotosActivity::class.java).putExtra("resultado", true); null -> Intent(this, MediosActivity::class.java) }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun avance(t: Trabajo, n: Int) { if (n == t.avance) return; t.avance = n; Tareas.avisar(); val a = SystemClock.elapsedRealtime(); if (a - ultimaNota > 1500) { ultimaNota = a; nm.notify(ID, nota()) } }

    private fun seguir() {
        if (corriendo) return; corriendo = true; despierto.acquire(7 * 3600_000L)
        hilo.execute {
            while (true) {
                val t = Tareas.cola.poll() ?: break; Tareas.actual = t; t.empezo = SystemClock.elapsedRealtime(); Tareas.avisar(); nm.notify(ID, nota())
                try { when (t) { is Trabajo.Transcribir -> transcribir(t); is Trabajo.Quemar -> quemar(t); is Trabajo.Imagenes -> fotos(t) } }
                catch (e: InterruptedException) { t.cancelado = true }
                catch (e: Throwable) { Log.e("Bark", "medios", e); t.falla = (e as? NoSePuede)?.message ?: if (e is OutOfMemoryError) "A tu teléfono no le alcanzó la memoria para eso." else "Algo falló y no pude terminar." }
                t.acabo = true; Tareas.ultimo = t; Tareas.actual = null
                if (t is Trabajo.Transcribir && t.falla != null) { t.p.falla = t.falla!!; t.p.guardar() }
                Tareas.avisar(); if (!t.cancelado) listo(t)
            }
            principal.post { corriendo = false; if (Tareas.cola.isNotEmpty()) seguir() else if (Tareas.grabando > 0) alFrente() else parar() }
        }
    }

    /** Lo dice si Bark está encendido y deja una notificación que abre el resultado. */
    private fun listo(t: Trabajo) {
        val voz = t.falla ?: when (t) {
            is Trabajo.Transcribir -> if (t.p.palabras.isEmpty()) "No oí a nadie hablando en ese audio." else if (t.luegoSubtitulos) "Ya están los subtítulos. Revísalos antes de ponerlos." else "Ya terminé de pasar el audio a texto."
            is Trabajo.Quemar -> "Tu video con subtítulos ya está listo."
            is Trabajo.Imagenes -> resumen(t)
        }
        nm.notify(ID + 1 + (t.hashCode() and 0xFFF), Notification.Builder(this, CANAL_LISTO).setSmallIcon(R.drawable.ic_bark).setContentTitle(if (t.falla != null) "No se pudo: ${t.titulo}" else t.titulo).setContentText(voz).setStyle(Notification.BigTextStyle().bigText(voz)).setAutoCancel(true).setColor(0xFF18C8DC.toInt())
            .setContentIntent(PendingIntent.getActivity(this, t.hashCode(), destino(t), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        ServicioBark.actual?.takeIf { Centro.estado == Estado.ESPERA }?.anunciar(voz)
    }

    // ------------------------------------------------------------ pasar a texto
    private fun transcribir(t: Trabajo.Transcribir) {
        val p = t.p
        LectorAudio.abrir(this, p.origen).let { e -> try { LectorAudio.pista(e, "audio")?.let { a -> p.duracionMs = LectorAudio.duracionMs(a.formato) } ?: throw NoSePuede("Ese archivo no tiene sonido.") } finally { e.release() } }
        if (p.esVideo) p.parado = LectorAudio.parado(this, p.origen)
        Modelos.preparar(this); val oido = Oido.tomar(this)
        try {
            var corta: Habla.Cortador? = null; var guardado = p.hechoMs; val desde = p.hechoMs // se guarda cada minuto de audio
            LectorAudio.voz(this, p.origen, p.hechoMs, inicio = { ms ->
                corta = Habla.Cortador(ms * Habla.HZ / 1000) { ini, audio ->
                    ceder(t); if (t.cancelado) throw InterruptedException()
                    Habla.preparar(audio)?.let { x -> val d = oido.conTiempos(x); p.palabras = Habla.coser(p.palabras, Habla.palabras(d.pedazos, d.segundos, ini, audio)) }
                    p.hechoMs = ini + audio.size * 1000L / Habla.HZ; if (p.hechoMs - guardado > 60_000) { guardado = p.hechoMs; p.guardar() }; avance(t, p.porcentaje); Tareas.avisar()
                }
            }) { x -> corta!!.agregar(x); !t.cancelado }
            if (t.cancelado) throw InterruptedException()
            corta?.fin(); Log.i("Bark", "transcribí ${(p.hechoMs - desde) / 1000} s de audio en ${(SystemClock.elapsedRealtime() - t.empezo) / 100 / 10f} s"); p.listo = true; if (p.duracionMs == 0L) p.duracionMs = p.hechoMs; p.guardar(); t.avance = 100
        } finally { if (!p.listo) p.guardar(); oido.cerrar() }
    }

    /** Si le estás hablando a Bark, primero tu orden: la transcripción espera a que termine. */
    private fun ceder(t: Trabajo) { val fin = SystemClock.elapsedRealtime() + 30_000; while (!t.cancelado && SystemClock.elapsedRealtime() < fin && (Centro.estado == Estado.ESCUCHANDO || Centro.estado == Estado.PENSANDO)) SystemClock.sleep(80) }

    // ------------------------------------------------------------ subtítulos dentro del video
    private fun quemar(t: Trabajo.Quemar) {
        val p = t.p; val s = File(cacheDir, "video-${p.id}.mp4")
        val falta = Archivos.nombre(this, p.origen).second * 5 / 2 + 50_000_000; if (cacheDir.usableSpace < falta) throw NoSePuede("Falta espacio: necesito unos ${Archivos.peso(falta)} libres para hacer el video.")
        try {
            Quemador(this, p.origen, s, Pintor(p.estilo, p.subtitulos()), { !t.cancelado }) { avance(t, it) }.hacer(); Log.i("Bark", "subtítulos en el video: ${p.duracionMs / 1000} s en ${(SystemClock.elapsedRealtime() - t.empezo) / 100 / 10f} s")
            t.hecho = Archivos.guardar(this, "${p.titulo} con subtítulos.mp4", "video/mp4") { o -> s.inputStream().use { it.copyTo(o, 1 shl 20) } }
        } finally { s.delete() }
    }

    // ------------------------------------------------------------ fotos, una o muchas
    private fun fotos(t: Trabajo.Imagenes) {
        var falla: String? = null
        for ((i, u) in t.fotos.withIndex()) {
            if (t.cancelado) throw InterruptedException()
            try {
                val h = Fotos.hacer(this, u, t.pedido)
                if (t.pedido.bajar && t.pedido.fondo == null && h.antes in 1..h.bytes.size.toLong() * 105 / 100) t.ligeras++ // no tiene caso una copia que pesa lo mismo
                else { val n = Archivos.nombre(this, u).first.substringBeforeLast('.') + if (t.pedido.fondo != null) " sin fondo" else if (t.pedido.bajar) " ligera" else ""
                    t.hechas += Archivos.guardar(this, "$n.${h.formato.ext}", h.formato.mime) { it.write(h.bytes) }; t.antes += h.antes; t.despues += h.bytes.size; if (h.nota.isNotEmpty()) t.nota = h.nota }
            } catch (e: NoSePuede) { t.fallas++; falla = e.message }
            avance(t, (i + 1) * 100 / t.fotos.size)
        }
        if (t.hechas.isEmpty() && t.ligeras == 0) throw NoSePuede(if (t.fotos.size == 1) falla!! else "No pude con ninguna de las fotos. $falla")
    }

    // ------------------------------------------------------------ grabar
    private fun grabar(): Boolean {
        if (Tareas.grabando > 0) return true
        return try {
            // Un solo dueño del micrófono: mientras grabo, Bark no escucha su nombre.
            val a = Ajustes(this); pausaAntes = a.pausaHasta; a.datos.edit().putBoolean(PAUSO, true).apply(); a.pausaHasta = System.currentTimeMillis() + 12 * 3600_000L; ServicioBark.actual?.evaluar()
            Tareas.grabando = System.currentTimeMillis(); alFrente(microfono = true)
            val p = Proyecto.nuevo(this, "Grabación del ${java.time.LocalDateTime.now().let { "${it.dayOfMonth} de ${it.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale("es", "MX"))}, %d.%02d".format(it.hour, it.minute) }}", Uri.EMPTY, false)
            val f = File(p.carpeta, "grabacion.aac"); p.origen = Uri.fromFile(f); p.guardar(); grabacion = p
            // ADTS se puede leer aunque se corte a la mitad: si el teléfono se apaga en plena clase, lo grabado se salva.
            @Suppress("DEPRECATION") val g = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder(); grabadora = g
            g.setAudioSource(MediaRecorder.AudioSource.MIC); g.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS); g.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); g.setAudioChannels(1); g.setAudioSamplingRate(44100); g.setAudioEncodingBitRate(72_000); g.setOutputFile(f.path)
            g.setOnErrorListener { _, _, _ -> principal.post { terminarGrabacion() } }; g.prepare(); g.start()
            despierto.acquire(12 * 3600_000L); principal.post(medir); Tareas.avisar(); nm.notify(ID, nota()); true
        } catch (e: Exception) { Log.w("Bark", "grabar", e); runCatching { grabadora?.release() }; grabadora = null; grabacion?.let { Proyecto.olvidar(it) }; grabacion = null; Tareas.grabando = 0; soltarMicrofono(); Tareas.avisar(); false }
    }
    private val medir = object : Runnable { override fun run() { val g = grabadora ?: return; Tareas.nivel = runCatching { g.maxAmplitude / 32768f }.getOrDefault(0f); Tareas.avisar(); principal.postDelayed(this, 200) } }

    private fun soltarMicrofono() { val a = Ajustes(this); a.pausaHasta = pausaAntes; a.datos.edit().remove(PAUSO).apply(); ServicioBark.actual?.evaluar() }

    private fun terminarGrabacion() {
        val g = grabadora ?: return; val p = grabacion; val duro = System.currentTimeMillis() - Tareas.grabando
        val bien = runCatching { g.stop() }.isSuccess; g.release(); grabadora = null; grabacion = null; Tareas.grabando = 0; Tareas.nivel = 0f; principal.removeCallbacks(medir); soltarMicrofono()
        if (p != null) if (bien && duro > 700) { p.duracionMs = duro; p.guardar(); Tareas.cola += Trabajo.Transcribir(p); alFrente(trabajo = true, microfono = false); seguir(); ultimaGrabacion = p.id } else Proyecto.olvidar(p)
        Tareas.avisar()
    }

    /** Android 15 pone un tope de horas al día: se guarda y se avisa para seguir después. */
    override fun onTimeout(startId: Int, tipo: Int) { Tareas.actual?.let { it.falla = "Android detuvo el trabajo por hoy. Ábrelo y toca «Seguir»."; it.cancelado = true }; parar() }

    override fun onDestroy() { terminarGrabacion(); hilo.shutdown(); if (despierto.isHeld) despierto.release(); super.onDestroy() }

    companion object {
        private const val CANAL = "medios"; private const val CANAL_LISTO = "medios_listo"; private const val ID = 7000
        const val CANCELAR = "mx.digipyme.bark.medios.CANCELAR"; const val GRABAR = "mx.digipyme.bark.medios.GRABAR"; const val TERMINAR = "mx.digipyme.bark.medios.TERMINAR"
        private const val PAUSO = "medios_pauso"
        @Volatile var ultimaGrabacion = ""
        fun grabar(ctx: Context) { ctx.startForegroundService(Intent(ctx, ServicioMedios::class.java).setAction(GRABAR)) }
        fun terminar(ctx: Context) { if (Tareas.grabando > 0) ctx.startService(Intent(ctx, ServicioMedios::class.java).setAction(TERMINAR)) }

        /** Si Android cerró Bark a media grabación, la pausa de la escucha no debe quedarse puesta. */
        fun reponer(ctx: Context) { val a = Ajustes(ctx); if (Tareas.grabando == 0L && a.datos.getBoolean(PAUSO, false)) { a.pausaHasta = 0; a.datos.edit().remove(PAUSO).apply(); ServicioBark.actual?.evaluar() } }

        fun resumen(t: Trabajo.Imagenes): String {
            val n = t.hechas.size; val p = t.pedido
            val que = when {
                p.fondo != null -> if (n == 1) "Listo, le quité el fondo." else "Listo, les quité el fondo a $n fotos."
                n == 0 && t.ligeras > 0 -> return if (t.ligeras == 1) "Esa foto ya está ligera. No hice otra copia." else "Esas fotos ya están ligeras. No hice copias."
                p.bajar -> (if (n == 1) "Listo, pesaba ${Archivos.peso(t.antes)} y ahora ${Archivos.peso(t.despues)}." else "Listo, $n fotos pesaban ${Archivos.peso(t.antes)} y ahora ${Archivos.peso(t.despues)}.")
                else -> if (n == 1) "Listo, la pasé a ${p.formato?.nombre ?: "otro formato"}." else "Listo, pasé $n fotos a ${p.formato?.nombre ?: "otro formato"}."
            }
            return listOf(que, t.nota, if (t.ligeras > 0) "${t.ligeras} ya estaban ligeras." else "", if (t.fallas > 0) "No pude con ${t.fallas}." else "", "Guardé ${if (n == 1) "la copia" else "las copias"} en la carpeta Bark.").filter { it.isNotEmpty() }.joinToString(" ")
        }
    }
}
