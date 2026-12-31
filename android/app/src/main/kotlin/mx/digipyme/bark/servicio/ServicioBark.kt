package mx.digipyme.bark.servicio

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.util.Log
import mx.digipyme.bark.sistema
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Centro
import mx.digipyme.bark.Estado
import mx.digipyme.bark.Tiempos
import mx.digipyme.bark.R
import mx.digipyme.bark.audio.Escucha
import mx.digipyme.bark.audio.Modelos
import mx.digipyme.bark.audio.Oido
import mx.digipyme.bark.audio.OidoAndroid
import mx.digipyme.bark.cerebro.Catalogo
import mx.digipyme.bark.cerebro.Cerebro
import mx.digipyme.bark.cerebro.ModeloLocal
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.texto.Texto
import mx.digipyme.bark.ui.MainActivity
import mx.digipyme.bark.limpieza.AvisoLimpieza
import mx.digipyme.bark.voz.Voz
import java.util.concurrent.Executors

/** Mantiene a Bark atento con su notificación siempre a la vista. Apagarlo suelta el micrófono al momento. */
class ServicioBark : Service(), Escucha.Eventos, Cerebro.Servicio {
    lateinit var ajustes: Ajustes; private set
    lateinit var voz: Voz; private set
    lateinit var escucha: Escucha; private set
    lateinit var cerebro: Cerebro; private set
    private lateinit var memoria: Memoria
    private lateinit var modelo: ModeloLocal
    @Volatile private var oido: Oido? = null
    private lateinit var oidoAndroid: OidoAndroid
    private val cola = Executors.newSingleThreadExecutor { Thread(it, "bark-cerebro") }
    /** El dictado va en su propio hilo: así una pausa se entiende mientras el cerebro hace otra cosa. */
    private val oidos = Executors.newSingleThreadExecutor { Thread(it, "bark-oido").apply { priority = Thread.MAX_PRIORITY } }
    private val principal = Handler(Looper.getMainLooper())
    private lateinit var despierto: PowerManager.WakeLock
    private var primerPlano = false
    @Volatile private var turno = 0
    @Volatile private var preparado = false
    /** Ya se cerró. Si su dictado termina de cargar después, no debe tocar nada: puede haber otro servicio encendido y lo daría por apagado. */
    @Volatile private var cerrado = false
    private var soloUnaVez = false // se tocó el orbe con la escucha continua apagada

    override val hablando get() = voz.hablando
    override val ignorarNombre get() = voz.diceSuNombre

    private val condiciones = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { evaluar(); if (i.action == Intent.ACTION_POWER_CONNECTED) cola.execute { runCatching { AvisoLimpieza.revisar(c) } } } }
    private val finPausa = Runnable { evaluar() }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        actual = this
        ajustes = Ajustes(this); memoria = Memoria(this); voz = Voz(this, ajustes); modelo = ModeloLocal(this, ajustes)
        cerebro = Cerebro(this, ajustes, memoria, modelo, this); escucha = Escucha(this, ajustes, this)
        despierto = sistema<PowerManager>().newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bark:orden").apply { setReferenceCounted(false) }
        Avisos.canales(this)
        val f = IntentFilter().apply { for (a in listOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_BATTERY_LOW, Intent.ACTION_BATTERY_OKAY)) addAction(a) }
        registerReceiver(condiciones, f)
        oidoAndroid = OidoAndroid(this)
        Centro.fijar(Estado.CARGANDO)
        cola.execute { runCatching { voz.calentar(); cerebro.calentar(); AvisoLimpieza.programar(this); mx.digipyme.bark.version.AvisoVersion.programar(this); AvisoLimpieza.revisar(this) } } // escribir ya funciona, aunque el dictado siga cargando
        oidos.execute { cargarOido() }
    }

    /** ¿Conviene cargar mi dictado? Con poca memoria, en automático, se usa el del teléfono. */
    private fun oidoPropio(): Boolean = when (ajustes.motorOido) {
        "bark" -> true; "android" -> false
        else -> !((sistema<ActivityManager>().isLowRamDevice || Catalogo.ramGb(this) < 3) && oidoAndroid.disponible)
    }

    private fun cargarOido() {
        var falla = ""
        if (oidoPropio()) try {
            Modelos.preparar(this) { if (!cerrado) Centro.fijar(Estado.CARGANDO, "Primera vez: guardando mis modelos, $it %") }
            oido = Oido.tomar(this).also { it.transcribir(FloatArray(8000)) } // la primera pasada siempre es la lenta: que no te toque a ti
        } catch (e: Throwable) { Log.e("Bark", "dictado", e); falla = e.message.orEmpty() }
        if (cerrado) return
        if (oido == null && !oidoAndroid.disponible) { Centro.fijar(Estado.APAGADO, "No pude cargar mi dictado y este teléfono no trae otro. Escríbeme y te contesto igual. $falla"); return }
        preparado = true
        principal.post { evaluar(); if (porSaludar) { porSaludar = false; saludar() } }
        if (oido != null) voz.prepararPropia()
    }

    @Volatile private var porSaludar = false
    /** Lo llamaste encima de otra app: pregunta qué necesitas y se queda escuchando. */
    private fun saludar() {
        val mio = ++turno; voz.callar(); cerebro.cancelar(); cerebro.soltarPregunta()
        if (!ajustes.hablar || !ajustes.saludar) { escucha.escucharYa(8f); return }
        Centro.fijar(Estado.HABLANDO)
        voz.decir(mx.digipyme.bark.encima.Capa.SALUDO) { if (mio == turno) escucha.escucharYa(8f) }
    }

    /** Cambiaron los ajustes del dictado. */
    fun recargarOido() { oidos.execute { preparado = false; oido?.cerrar(); oido = null; cargarOido() } }

    /** El último encargo recibido. Se cierra con su número: si Android trae otro en camino, el servicio sigue vivo para atenderlo, en vez de tronar la app. */
    private var encargo = -1

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        encargo = id
        when (i?.action) {
            APAGAR -> { apagar(); return START_NOT_STICKY }
            PAUSAR -> pausar(3600)
            ESCUCHAR -> { if (!ajustes.atento) soloUnaVez = true; ajustes.pausaHasta = 0; enPrimerPlano(); if (preparado) { evaluar(); escucha.escucharYa() } }
            SALUDAR -> { if (!ajustes.atento) soloUnaVez = true; ajustes.pausaHasta = 0; enPrimerPlano(); if (preparado) { evaluar(); saludar() } else porSaludar = true }
            TEXTO -> i.getStringExtra("texto")?.let { t -> atender(t, null) }
            else -> { // encender, o Android volvió a crear el servicio
                if (i != null) { ajustes.atento = true; ajustes.pausaHasta = 0 }
                enPrimerPlano(); evaluar()
            }
        }
        // START_STICKY: si Android lo mata por memoria, intenta volver a crearlo.
        return if (ajustes.atento) START_STICKY else START_NOT_STICKY
    }

    private fun enPrimerPlano() {
        try {
            val n = notificacion()
            if (Build.VERSION.SDK_INT >= 30) startForeground(Avisos.ID_ESCUCHA, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(Avisos.ID_ESCUCHA, n)
            primerPlano = true
        } catch (e: Exception) {
            // Desde Android 14, el micrófono solo se puede tomar con la app a la vista (o siendo el asistente).
            Log.w("Bark", "primer plano", e); primerPlano = false
            Avisos.ofrecerVolver(this)
        }
    }

    private fun notificacion(): Notification {
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun accion(a: String, t: String) = Notification.Action.Builder(null as android.graphics.drawable.Icon?, t, PendingIntent.getService(this, a.hashCode(), Intent(this, ServicioBark::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)).build()
        val razon = motivoPausa()
        return Notification.Builder(this, Avisos.CANAL_ESCUCHA).setSmallIcon(R.drawable.ic_bark).setContentTitle(if (razon == null) "Bark está atento" else "Bark está en pausa")
            .setContentText(razon ?: "Di «Bark». El audio no se guarda ni sale del teléfono.").setContentIntent(abrir).setOngoing(true).setShowWhen(false).setColor(0xFF18C8DC.toInt())
            .addAction(accion(APAGAR, "Apagar")).addAction(accion(if (razon == null) PAUSAR else ENCENDER, if (razon == null) "Pausar 1 hora" else "Reanudar"))
            .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }.build()
    }

    /** Por qué no debería estar usando el micrófono ahora; null = puede escuchar. */
    private fun motivoPausa(): String? {
        val b = sistema<BatteryManager>()
        val falta = ajustes.pausaHasta - System.currentTimeMillis()
        return when {
            falta > 0 -> "Vuelvo en ${Cerebro.duracion(falta / 1000 / 60 * 60 + 60)}."
            ajustes.soloCargando && !b.isCharging -> "Solo escucho mientras se carga."
            ajustes.soloPantalla && !sistema<PowerManager>().isInteractive -> "Solo escucho con la pantalla encendida."
            ajustes.pausaBateriaBaja && !b.isCharging && b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..15 -> "Queda poca batería; vuelvo cuando la cargues."
            else -> null
        }
    }

    /** Enciende o suelta el micrófono según los ajustes y el estado del teléfono. */
    fun evaluar() {
        if (cerrado) return
        principal.removeCallbacks(finPausa)
        if (!preparado) return
        val permiso = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!permiso || (!ajustes.atento && !soloUnaVez) || !primerPlano) {
            escucha.detener(); if (!voz.hablando) Centro.fijar(Estado.APAGADO, if (!permiso) "Falta el permiso del micrófono" else "")
        } else {
            val razon = if (soloUnaVez) null else motivoPausa()
            if (razon == null) { if (!escucha.encendida) escucha.iniciar() }
            else {
                escucha.detener(); Centro.fijar(Estado.PAUSADO, razon)
                val falta = ajustes.pausaHasta - System.currentTimeMillis()
                if (falta > 0) principal.postDelayed(finPausa, falta + 500)
            }
        }
        if (primerPlano) sistema<NotificationManager>().notify(Avisos.ID_ESCUCHA, notificacion())
        TileService.requestListeningState(this, android.content.ComponentName(this, Azulejo::class.java))
    }

    // ------------------------------------------------------------ lo que oye la escucha
    override fun despertar(puntaje: Float) {
        turno++
        if (voz.hablando) voz.callar()
        cerebro.cancelar()
        // Si el detector duda, primero se confirma con el dictado: que no vibre por cada palabra parecida.
        if (puntaje >= escucha.umbral + MARGEN_SEGURO) principal.post { vibrar(); mx.digipyme.bark.encima.Encima.asomar(this) }
    }

    private fun vibrar() = runCatching {
        sistema<android.os.Vibrator>().vibrate(android.os.VibrationEffect.createOneShot(28, 120))
    }

    private fun transcribir(audio: FloatArray): String = oido?.transcribir(audio) ?: oidoAndroid.deAudio(audio).orEmpty()

    /** Lo que va después de «Bark». null = falsa alarma. */
    private fun limpiar(dicho: String, puntaje: Float?): String? {
        if (puntaje == null) return dicho
        val tras = Texto.despuesDelLlamado(dicho)
        // Dos pruebas distintas: si el detector dudó y el dictado tampoco oyó «Bark», fue una falsa alarma.
        if (tras == null && puntaje < escucha.umbral + MARGEN_SEGURO && !Texto.quizaLlamado(dicho)) return null
        return tras ?: Texto.quitarLlamado(dicho)
    }

    private class Adelanto(val pausa: Int, val dicho: String)
    @Volatile private var adelanto: Adelanto? = null

    /** Hizo una pausa corta: se entiende de una vez y, si ya estaba completo, no se espera más. */
    override fun pausa(audio: FloatArray, puntaje: Float?, huboVoz: Boolean, pausa: Int) {
        if (oido == null) return
        val mio = turno
        oidos.execute {
            if (mio != turno || escucha.pausaActual != pausa) return@execute
            val dicho = transcribir(audio); adelanto = Adelanto(pausa, dicho)
            val texto = limpiar(dicho, puntaje) ?: return@execute
            if (texto.isBlank()) { if (!huboVoz) escucha.invitar() } else if (cerebro.completa(texto)) escucha.cerrarEn(pausa)
        }
    }

    override fun orden(audio: FloatArray, puntaje: Float?, huboVoz: Boolean, pausa: Int) {
        val mio = ++turno
        oidos.execute {
            if (mio != turno) return@execute
            Tiempos.decidio()
            if (oido == null && oidoAndroid.porMicrofono) { conMicrofonoDeAndroid(puntaje, mio); return@execute }
            val dicho = adelanto?.takeIf { pausa != 0 && it.pausa == pausa }?.dicho ?: if (huboVoz || puntaje != null) transcribir(audio) else ""
            adelanto = null
            if (mio != turno) return@execute
            Tiempos.entendio()
            // El dictado del teléfono no supo leer el audio guardado: se le presta el micrófono.
            if (oido == null && dicho.isBlank() && oidoAndroid.porMicrofono) { conMicrofonoDeAndroid(puntaje, mio); return@execute }
            val texto = limpiar(dicho, puntaje)
            if (texto == null || texto.isBlank() && !huboVoz) { if (texto != null) cerebro.soltarPregunta(); volverAEsperar(); return@execute }
            cola.execute { if (mio == turno) procesar(texto, mio) }
        }
    }

    /** Sin mi dictado: suelto el micrófono, oye el del teléfono, y lo retomo. */
    private fun conMicrofonoDeAndroid(puntaje: Float?, mio: Int) {
        if (puntaje != null && puntaje < escucha.umbral + 0.5f) { volverAEsperar(); return }
        escucha.detener(); Centro.fijar(Estado.ESCUCHANDO)
        val t = oidoAndroid.escuchar { Centro.nivel = it }
        Tiempos.termino(SystemClock.elapsedRealtime()); Tiempos.decidio(); Tiempos.entendio()
        principal.post { evaluar() }
        val texto = t?.let { Texto.quitarLlamado(it) }
        if (mio == turno) { if (texto.isNullOrBlank()) { cerebro.soltarPregunta(); volverAEsperar() } else cola.execute { if (mio == turno) procesar(texto, mio) } }
    }

    /** Texto escrito, o respuesta tocada en pantalla. */
    fun atender(texto: String, @Suppress("UNUSED_PARAMETER") origen: Any?) {
        val mio = ++turno; escucha.olvidar(); voz.callar(); cerebro.cancelar()
        Tiempos.termino(SystemClock.elapsedRealtime()); Tiempos.decidio(); Tiempos.entendio()
        cola.execute { procesar(texto, mio) }
    }

    private fun procesar(texto: String, mio: Int) {
        despierto.acquire(120_000)
        try {
            Centro.fijar(Estado.PENSANDO); mx.digipyme.bark.encima.Encima.asomar(this)
            var locucion: Voz.Locucion? = null
            var seguir = false
            val alTerminar = { completa: Boolean -> if (mio == turno) { if (completa && seguir) seguirEscuchando() else volverAEsperar() } }
            val r = cerebro.atender(texto) { frase ->
                if (mio != turno || !ajustes.hablar) return@atender
                val l = locucion ?: voz.abrir(alTerminar).also { locucion = it; Centro.fijar(Estado.HABLANDO) }
                Tiempos.respondio(); l.agregar(frase)
            }
            if (mio != turno) { locucion?.cerrar(); return }
            Tiempos.respondio()
            seguir = r.seguir || (ajustes.seguirPlatica && r.yaDicha)
            val l = locucion
            when {
                l != null -> l.cerrar()
                r.texto.isBlank() -> volverAEsperar()
                !ajustes.hablar -> { mostrar(r.texto); if (seguir) seguirEscuchando() else volverAEsperar() }
                else -> { Centro.fijar(Estado.HABLANDO); voz.decir(r.voz, alTerminar) }
            }
        } finally { if (despierto.isHeld) despierto.release() }
    }

    private fun seguirEscuchando() { if (escucha.encendida) { Thread.sleep(150); escucha.escucharYa(5f) } else volverAEsperar() }

    private fun volverAEsperar() {
        escucha.terminado()
        if (soloUnaVez) { soloUnaVez = false; principal.post { evaluar(); if (!ajustes.atento) { stopForeground(STOP_FOREGROUND_REMOVE); primerPlano = false } } }
        else Centro.fijar(if (escucha.encendida) Estado.ESPERA else if (ajustes.atento && preparado) Estado.PAUSADO else Estado.APAGADO, if (escucha.encendida) "" else motivoPausa().orEmpty().takeIf { ajustes.atento }.orEmpty())
    }

    /** Toque del orbe: interrumpe si está hablando o pensando; si no, escucha una orden. */
    fun tocarOrbe() {
        when (Centro.estado) {
            Estado.HABLANDO, Estado.PENSANDO -> { turno++; voz.callar(); cerebro.cancelar(); volverAEsperar() }
            else -> if (escucha.encendida) escucha.escucharYa() else startService(Intent(this, ServicioBark::class.java).setAction(ESCUCHAR))
        }
    }

    /** Sin voz: la respuesta se lee en la pantalla de Bark y, si no está a la vista, en una notificación. */
    private fun mostrar(t: String) {
        if (MainActivity.visible) return
        val e = mx.digipyme.bark.encima.Encima
        if (!e.presente) Avisos.respuesta(this, t)
        // Iba a salir encima y no salió: entonces sí se avisa.
        else if (e.casa == null) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (e.casa == null && Centro.respuesta == t && !MainActivity.visible) Avisos.respuesta(this, t) }, 1600)
    }

    /** Hablar o solo escribir. Apagarlo suelta los modelos de voz; el micrófono no cambia. */
    override fun cambiarVoz(si: Boolean) { ajustes.hablar = si; if (si) oidos.execute { runCatching { voz.calentar(); voz.prepararPropia() } } else voz.soltar() }

    val platicaCargada get() = modelo.despierto
    /** Suelta el modelo de plática si está cargado. Vuelve solo cuando haga falta. */
    fun soltarPlatica(): Boolean = modelo.despierto.also { if (it) modelo.cerrar() }

    fun callar() { principal.post { voz.callar() } }
    fun anunciar(t: String) { if (!ajustes.hablar) { Centro.responde(t); mostrar(t) } else if (Centro.estado != Estado.ESCUCHANDO) principal.post { val mio = ++turno; Centro.responde(t); Centro.fijar(Estado.HABLANDO); voz.decir(t) { if (mio == turno) volverAEsperar() } } }

    override fun dormir() { ajustes.atento = false; principal.postDelayed({ apagarSiCallado() }, 1500) }
    private fun apagarSiCallado() { if (voz.hablando) principal.postDelayed({ apagarSiCallado() }, 500) else apagar() }
    override fun pausar(segundos: Long) { ajustes.pausaHasta = System.currentTimeMillis() + segundos * 1000; principal.postDelayed({ evaluar() }, 200) }

    private fun apagar() {
        ajustes.atento = false; soloUnaVez = false; turno++
        voz.callar(); cerebro.cancelar(); escucha.detener()
        stopForeground(STOP_FOREGROUND_REMOVE); primerPlano = false
        Centro.fijar(Estado.APAGADO)
        TileService.requestListeningState(this, android.content.ComponentName(this, Azulejo::class.java))
        stopSelf(encargo)
    }

    override fun onDestroy() {
        cerrado = true; actual = null; turno++
        principal.removeCallbacksAndMessages(null); unregisterReceiver(condiciones)
        escucha.detener(); oidos.execute { oido?.cerrar(); oido = null }; oidos.shutdown(); cola.execute { voz.cerrar(); modelo.cerrar(); memoria.close() }; cola.shutdown()
        if (despierto.isHeld) despierto.release()
        Centro.fijar(Estado.APAGADO)
        super.onDestroy()
    }

    companion object {
        @Volatile var actual: ServicioBark? = null; private set
        const val ENCENDER = "mx.digipyme.bark.ENCENDER"
        const val APAGAR = "mx.digipyme.bark.APAGAR"
        const val PAUSAR = "mx.digipyme.bark.PAUSAR"
        const val ESCUCHAR = "mx.digipyme.bark.ESCUCHAR"
        const val SALUDAR = "mx.digipyme.bark.SALUDAR"
        const val TEXTO = "mx.digipyme.bark.TEXTO"
        /** Por encima de esto el detector está seguro y no hace falta que el dictado también oiga «Bark». */
        const val MARGEN_SEGURO = 2f

        fun encender(ctx: Context) { ctx.startForegroundService(Intent(ctx, ServicioBark::class.java).setAction(ENCENDER)) }
        fun apagar(ctx: Context) { ctx.startService(Intent(ctx, ServicioBark::class.java).setAction(APAGAR)) }
        fun texto(ctx: Context, t: String) { ctx.startService(Intent(ctx, ServicioBark::class.java).setAction(TEXTO).putExtra("texto", t)) }
        fun escuchar(ctx: Context) { ctx.startForegroundService(Intent(ctx, ServicioBark::class.java).setAction(ESCUCHAR)) }
    }
}
