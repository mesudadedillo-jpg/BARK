package mx.digipyme.bark.acciones

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.BatteryManager
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import mx.digipyme.bark.musica.Reproductor
import mx.digipyme.bark.musica.Tocador
import mx.digipyme.bark.sistema
import mx.digipyme.bark.servicio.Avisos
import mx.digipyme.bark.servicio.BarkBotones
import mx.digipyme.bark.servicio.BarkInteraccion
import mx.digipyme.bark.servicio.BarkLimpiador
import mx.digipyme.bark.texto.Texto
import mx.digipyme.bark.ui.AjustesActivity
import mx.digipyme.bark.ui.GuiaActivity
import mx.digipyme.bark.ui.MainActivity
import mx.digipyme.bark.ui.Pantallas
import java.time.LocalDateTime
import kotlin.math.roundToInt

/** Lo que Bark hace en el teléfono. Cada función devuelve lo que de verdad pasó, para decirlo tal cual. */
class Acciones(private val ctx: Context) {
    private val audio = ctx.sistema<AudioManager>()

    // ------------------------------------------------------------ abrir pantallas
    /** Android no deja abrir pantallas a una app que está atrás, salvo con uno de estos permisos. */
    private fun puedeAbrir() = MainActivity.visible || AjustesActivity.visible || Pantallas.visible || BarkInteraccion.esAsistente(ctx) || BarkBotones.actual != null || Settings.canDrawOverlays(ctx)

    /** Si no se puede abrir, se deja una notificación para hacerlo con un toque. */
    fun abrir(i: Intent, que: String, listo: String): String {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); if (i.component?.packageName == ctx.packageName) i.addCategory("mx.digipyme.bark.vez.${System.nanoTime()}") // ver Destino.intent
        if (!puedeAbrir()) {
            Avisos.tocarParaAbrir(ctx, que, PendingIntent.getActivity(ctx, que.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return "Android no me dejó abrirlo desde atrás. Te dejé una notificación. En Ajustes te digo cómo quitar ese paso."
        }
        return try { ctx.startActivity(i); mx.digipyme.bark.encima.Encima.hacerseAUnLado(); if (ctx.sistema<KeyguardManager>().isKeyguardLocked) "$listo Desbloquea el teléfono para verlo." else listo }
        catch (e: Exception) { "No pude abrir $que en este teléfono." }
    }

    private fun falta(que: String): String {
        if (puedeAbrir()) runCatching { ctx.startActivity(mx.digipyme.bark.ui.Destino(AjustesActivity::class.java, "ir" to "permisos").intent(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        return "$que Actívalo en mis Ajustes, en «Permisos opcionales»."
    }

    /** Con el teléfono en la mano se ve la guía; desde atrás basta con decirla, sin dejar notificaciones. */
    fun abrirGuia(tema: String?) { if (puedeAbrir()) runCatching { ctx.startActivity(Intent(ctx, GuiaActivity::class.java).putExtra("tema", tema).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) } }
    fun abrirIA() = abrir(Intent(ctx, AjustesActivity::class.java).putExtra("ir", "ia"), "los ajustes de la IA", "Para eso falta conectar una IA. Aquí se pone tu clave.")

    data class App(val nombre: String, val plano: String, val componente: ComponentName)

    fun apps(): List<App> {
        val pm = ctx.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map {
            val n = it.loadLabel(pm).toString()
            App(n, Texto.plano(n), ComponentName(it.activityInfo.packageName, it.activityInfo.name))
        }.filter { it.componente.packageName != ctx.packageName }
    }

    /** La lista de apps casi no cambia: se guarda un minuto para no pedirla en cada frase. */
    @Volatile private var guardadas: Pair<Long, List<App>>? = null
    private fun lista() = guardadas?.takeIf { System.currentTimeMillis() - it.first < 60_000 }?.second ?: apps().also { guardadas = System.currentTimeMillis() to it }

    /** «Spotify», así nada más: solo si se llama exactamente igual. */
    fun esApp(dicho: String): Boolean = Texto.plano(dicho).removePrefix("el ").removePrefix("la ").replace(" ", "").let { q -> q.length >= 3 && lista().any { it.plano.replace(" ", "") == q } }

    /** ¿Hay una app que se llame así, o cuyo nombre empiece así? «Disney» es «Disney+». */
    fun hayApp(dicho: String) = Texto.plano(dicho).let { q -> lista().any { a -> a.plano == q || q.length >= 3 && (a.plano.startsWith("$q ") || a.plano.replace(" ", "").trimEnd('+') == q.replace(" ", "")) } }

    fun abrirApp(dicho: String): String = abrirSiHay(dicho) ?: "No encontré esa app."
    /** Cómo se llama de verdad la app que pediste, o null. */
    fun elegida(dicho: String): String? = elegirApp(dicho, lista()).first?.nombre
    /** null = no hay ninguna que se le parezca. */
    fun abrirSiHay(dicho: String): String? {
        val (una, dudas) = elegirApp(dicho, lista())
        // Con empate se abre la más parecida: corregirlo cuesta menos que contestar una pregunta.
        val app = una ?: lista().firstOrNull { it.nombre == dudas.firstOrNull() }
        if (app == null) return porFuncion(dicho)
        return abrir(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.componente).addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED), app.nombre, "Abriendo ${app.nombre}.")
    }

    /** «El navegador», «la calculadora»: cada marca les pone su nombre, así que se piden por lo que hacen. */
    private fun porFuncion(dicho: String): String? {
        val q = Texto.plano(dicho)
        val c = when {
            q in setOf("camara", "la camara") -> return camara("foto")
            q in setOf("telefono", "marcador", "llamadas") -> return abrir(Intent(Intent.ACTION_DIAL), "el teléfono", "Te abro el teléfono.")
            q in setOf("chrome", "navegador", "internet", "google") -> Intent.CATEGORY_APP_BROWSER
            q == "calculadora" -> Intent.CATEGORY_APP_CALCULATOR; q in setOf("calendario", "agenda") -> Intent.CATEGORY_APP_CALENDAR; q == "contactos" -> Intent.CATEGORY_APP_CONTACTS
            q in setOf("gmail", "correo") -> Intent.CATEGORY_APP_EMAIL; q in setOf("galeria", "fotos", "album") -> Intent.CATEGORY_APP_GALLERY; q in setOf("maps", "mapas") -> Intent.CATEGORY_APP_MAPS
            q in setOf("mensajes", "sms") -> Intent.CATEGORY_APP_MESSAGING; q in setOf("musica", "reproductor") -> Intent.CATEGORY_APP_MUSIC
            q in setOf("reloj", "alarmas") -> return abrirAjustes("alarmas")
            else -> return null
        }
        return abrir(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, c), q, "Listo.")
    }

    fun abrirAjustes(seccion: String): String {
        val (accion, nombre) = when (seccion) {
            "wifi" -> (if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS) to "los ajustes de Wi-Fi"
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS to "los ajustes de Bluetooth"
            "pantalla" -> Settings.ACTION_DISPLAY_SETTINGS to "los ajustes de pantalla"
            "avion" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS to "el modo avión"
            "datos" -> Settings.ACTION_DATA_ROAMING_SETTINGS to "los datos móviles"
            "ubicacion" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS to "la ubicación"
            "no_molestar" -> "android.settings.ZEN_MODE_SETTINGS" to "No molestar"
            "alarmas" -> AlarmClock.ACTION_SHOW_ALARMS to "tus alarmas"
            "bark" -> return abrir(Intent(ctx, AjustesActivity::class.java), "los ajustes de Bark", "Aquí están mis ajustes.")
            else -> Settings.ACTION_SETTINGS to "los ajustes"
        }
        val nota = if (seccion in setOf("wifi", "bluetooth", "avion", "datos", "ubicacion")) " Android no me deja cambiarlo por ti, así que ahí lo mueves tú." else ""
        return abrir(Intent(accion), nombre, "Te abro $nombre.$nota")
    }

    // ------------------------------------------------------------ volumen y linterna
    fun volumen(accion: String, porcentaje: Int?, canal: String): String {
        val canales = when (canal) { "alarma" -> listOf(AudioManager.STREAM_ALARM); "timbre" -> listOf(AudioManager.STREAM_RING); "notificaciones" -> listOf(AudioManager.STREAM_NOTIFICATION); "llamada" -> listOf(AudioManager.STREAM_VOICE_CALL)
            "todo" -> listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM); else -> listOf(AudioManager.STREAM_MUSIC) }
        var final = 0
        try {
            for (s in canales.reversed()) {
                val tope = audio.getStreamMaxVolume(s); val minimo = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(s) else 0; val antes = audio.getStreamVolume(s)
                val nuevo = when (accion) { "subir" -> antes + maxOf(1, tope / 6); "bajar" -> antes - maxOf(1, tope / 6); "silenciar" -> 0; else -> ((porcentaje ?: 50) * tope / 100.0).roundToInt() }.coerceIn(minimo, tope)
                audio.setStreamVolume(s, nuevo, if (s == canales.first()) AudioManager.FLAG_SHOW_UI else 0)
                final = (audio.getStreamVolume(s) * 100.0 / tope).roundToInt()
            }
        } catch (e: SecurityException) { return "El modo No molestar no me deja cambiar el volumen." }
        val cual = when (canal) { "alarma" -> "Volumen de la alarma"; "timbre" -> "Volumen del timbre"; "notificaciones" -> "Volumen de las notificaciones"; "llamada" -> "Volumen de la llamada"; "todo" -> "Todo el volumen"; else -> "Volumen" }
        // Cada volumen tiene unos cuantos escalones: 50 puede quedar en 53. Se dice lo que pidió si quedó en ese escalón.
        val di = porcentaje?.takeIf { accion == "fijar" && kotlin.math.abs(it - final) <= 8 } ?: final
        return if (final == 0) "$cual en silencio." else "$cual al $di por ciento."
    }

    fun sonido(modo: String): String = try {
        when (modo) {
            "normal" -> { audio.ringerMode = AudioManager.RINGER_MODE_NORMAL; "Listo, el teléfono ya suena." }
            "vibrar" -> { audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE; "Listo, en vibrador." }
            else -> if (ctx.sistema<NotificationManager>().isNotificationPolicyAccessGranted) { audio.ringerMode = AudioManager.RINGER_MODE_SILENT; "Listo, en silencio." }
                else { audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE; "Lo dejé en vibrador. Para silencio total me falta un permiso, está en Ajustes." }
        }
    } catch (e: SecurityException) { falta("Para eso me falta el permiso de No molestar.") }

    fun noMolestar(encender: Boolean): String {
        val nm = ctx.sistema<NotificationManager>()
        if (!nm.isNotificationPolicyAccessGranted) return falta("Para eso me falta el permiso de No molestar.")
        nm.setInterruptionFilter(if (encender) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return if (encender) "No molestar encendido." else "No molestar apagado."
    }

    fun brillo(accion: String, porcentaje: Int?): String {
        if (!Settings.System.canWrite(ctx)) return falta("Para el brillo me falta un permiso.")
        val r = ctx.contentResolver
        val tope = ctx.resources.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android").let { if (it != 0) ctx.resources.getInteger(it) else 255 }.coerceAtLeast(255)
        val antes = Settings.System.getInt(r, Settings.System.SCREEN_BRIGHTNESS, tope / 2)
        val v = when (accion) { "subir" -> antes + tope / 5; "bajar" -> antes - tope / 5; else -> (porcentaje ?: 50) * tope / 100 }.coerceIn(tope / 50, tope)
        Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS, v)
        return "Brillo al ${porcentaje?.takeIf { accion == "fijar" } ?: (v * 100 / tope)} por ciento."
    }

    // ------------------------------------------------------------ apps abiertas, notificaciones y botones
    fun cerrarRecientes(): String {
        val b = BarkBotones.actual ?: return falta("Para cerrar tus apps me falta el permiso de accesibilidad.")
        return if (b.cerrarRecientes()) "Listo, cerré tus apps abiertas." else "No encontré el botón de cerrar todo en este teléfono."
    }

    fun borrarNotificaciones(): String = when {
        !BarkLimpiador.permitido(ctx) -> falta("Para borrarlas me falta el permiso de notificaciones.")
        BarkLimpiador.limpiar(ctx) -> "Listo, borré tus notificaciones."
        else -> "Android no me dejó borrarlas. Intenta otra vez."
    }

    /** Ninguna app puede cerrar a otra: lo que sí se puede es salir de ella (y callarla, si estaba sonando). */
    fun cerrarApp(nombre: String): String {
        if (nombre.isNotBlank()) {
            val (a, d) = elegirApp(nombre, lista()); if (a == null && d.isEmpty()) return "No encontré esa app."
            if (audio.isMusicActive && a?.componente?.packageName.orEmpty().contains(Regex("music|spotify|youtube|deezer|podcast|video|netflix"))) musica("pausa")
        }
        return pantalla("inicio").let { if (it == "Listo.") "Listo, salí de la app." else it }
    }

    fun pantalla(accion: String): String {
        val b = BarkBotones.actual
        val sin = "Para eso me falta el permiso de accesibilidad."
        fun toca(id: Int, listo: String) = if (b == null) falta(sin) else if (b.performGlobalAction(id)) listo.also { mx.digipyme.bark.encima.Encima.hacerseAUnLado() } else "Android no me dejó."
        return when (accion) {
            "inicio" -> if (b != null) toca(AccessibilityService.GLOBAL_ACTION_HOME, "Listo.") else abrir(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "el inicio", "Listo.")
            "atras" -> toca(AccessibilityService.GLOBAL_ACTION_BACK, "Listo.")
            "recientes" -> toca(AccessibilityService.GLOBAL_ACTION_RECENTS, "Listo.")
            "notificaciones" -> if (b != null) toca(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Listo.")
                else runCatching { @Suppress("WrongConstant") val s = ctx.getSystemService("statusbar"); s!!.javaClass.getMethod("expandNotificationsPanel").invoke(s); "Listo." }.getOrElse { falta(sin) }
            "bloquear" -> if (Build.VERSION.SDK_INT < 28) "Tu versión de Android no me deja." else toca(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "Listo.")
            "captura" -> if (Build.VERSION.SDK_INT < 28) "Tu versión de Android no me deja." else toca(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "Listo.")
            else -> toca(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG, "Te abrí el menú de apagado. Tú eliges.")
        }
    }

    fun pestanasNavegador(): String = abrirApp("chrome").let { if (it.startsWith("Abriendo") || it == "Listo.") "Te abrí el navegador. Toca el cuadrito con el número, luego los tres puntos, y ahí está cerrar todas las pestañas. Android no me deja tocarlo por ti." else it }

    fun camara(modo: String): String {
        val i = Intent(if (modo == "video") MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        // No hay una forma oficial de pedir la cámara de enfrente; la mayoría respeta alguna de estas.
        if (modo == "selfie") i.putExtra("android.intent.extras.CAMERA_FACING", 1).putExtra("android.intent.extras.LENS_FACING_FRONT", 1).putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
        return abrir(i, "la cámara", "Cámara lista. Tú disparas.")
    }

    fun linterna(encender: Boolean): String {
        val cm = ctx.sistema<CameraManager>()
        return try {
            val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return "Este teléfono no tiene linterna."
            cm.setTorchMode(id, encender)
            if (encender) "Linterna encendida." else "Linterna apagada."
        } catch (e: Exception) { "La cámara está ocupada y no pude usar la linterna." }
    }

    // ------------------------------------------------------------ reloj
    /** La alarma se la dejo al reloj del teléfono: suena aunque el sistema cierre a Bark. */
    fun alarma(c: LocalDateTime, nombre: String, cuandoDicho: String): String {
        val i = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, c.hour).putExtra(AlarmClock.EXTRA_MINUTES, c.minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, nombre.ifBlank { "Bark" }).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return abrir(i, "la alarma de $cuandoDicho", "Le pedí a tu reloj una alarma para $cuandoDicho.")
    }

    // ------------------------------------------------------------ música
    private fun tecla(t: Int) { audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, t)); audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, t)) }

    fun musica(accion: String): String {
        val sonaba = audio.isMusicActive
        when (accion) {
            "pausa" -> { if (!sonaba) return "No escucho nada sonando."; tecla(KeyEvent.KEYCODE_MEDIA_PAUSE); return "Pausado." }
            "siguiente" -> { tecla(KeyEvent.KEYCODE_MEDIA_NEXT); return "Siguiente." }
            "anterior" -> { tecla(KeyEvent.KEYCODE_MEDIA_PREVIOUS); return "Anterior." }
        }
        val tocador = Tocador(ctx, ::abrir)
        if (!sonaba && tocador.seguir()) return "Va, pongo música."
        tecla(KeyEvent.KEYCODE_MEDIA_PLAY)
        if (sonaba) return "Sigue la música."
        // Si nadie contestó al botón de play, se abre tu reproductor y se vuelve a intentar.
        val app = tocador.elegido.takeIf { it != Tocador.BARK && instalada(it) }
        if (app != null && puedeAbrir()) insistir(1500) { runCatching { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(app)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; insistir(3500) { tecla(KeyEvent.KEYCODE_MEDIA_PLAY) } }
        return "Va, pongo música."
    }

    private fun insistir(ms: Long, hacer: () -> Unit) { Handler(Looper.getMainLooper()).postDelayed({ if (!audio.isMusicActive) hacer() }, ms) }

    fun ponerMusica(que: String, app: String): String {
        if (app.startsWith("youtube") && app != "youtube music") return abrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(que)}")), "$que en YouTube", "Lo busco en YouTube.")
        // Lo que está en el teléfono lo pongo yo y no hace falta abrir nada; a otra app hay que darle un empujón.
        val eraMia = Reproductor.actual?.sonando == true
        if (audio.isMusicActive && !eraMia) tecla(KeyEvent.KEYCODE_MEDIA_PAUSE) // para que «ya suena algo» signifique la nueva
        val r = Tocador(ctx, ::abrir).poner(que, app.replace("yutub", "youtube")) ?: return ponerMusica(que, "youtube")
        if (r == "Va, te la pongo.") { if (eraMia) tecla(KeyEvent.KEYCODE_MEDIA_PAUSE); insistir(4500) { tecla(KeyEvent.KEYCODE_MEDIA_PLAY) } }
        return r
    }

    private fun instalada(p: String) = ctx.packageManager.getLaunchIntentForPackage(p) != null

    // ------------------------------------------------------------ web, llamadas y mensajes
    fun buscar(q: String, sitio: String): String {
        val e = Uri.encode(q)
        val (url, donde) = when (sitio) {
            "youtube", "yutub" -> "https://www.youtube.com/results?search_query=$e" to "YouTube"
            "maps", "mapas" -> "geo:0,0?q=$e" to "Maps"
            "mercado libre" -> "https://listado.mercadolibre.com.mx/$e" to "Mercado Libre"
            "amazon" -> "https://www.amazon.com.mx/s?k=$e" to "Amazon"
            "wikipedia" -> "https://es.wikipedia.org/w/index.php?search=$e" to "Wikipedia"
            "spotify" -> "spotify:search:$e" to "Spotify"
            else -> "https://www.google.com/search?q=$e" to "Google"
        }
        return abrir(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "$q en $donde", if (donde in setOf("Google", "YouTube", "Maps")) "Lo busco en $donde." else "Busco $q en $donde.")
    }

    /** Solo deja el número marcado: tú tocas llamar. */
    fun marcar(numero: String, nombre: String) = abrir(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$numero")), "la llamada a $nombre", "Ya marqué el número de $nombre. Tú tocas llamar.")

    /** Deja el mensaje escrito en WhatsApp: tú tocas enviar. */
    fun mensaje(numero: String?, nombre: String, texto: String): String {
        val limpio = numero?.filter { it.isDigit() }?.let { if (it.length == 10) "52$it" else it }
        val i = if (limpio != null) Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$limpio?text=${Uri.encode(texto)}"))
            else Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto), "Mensaje para $nombre")
        return abrir(i, "el mensaje para $nombre", if (limpio != null) "Te dejé el mensaje para $nombre escrito. Tú tocas enviar." else "No tengo el número de $nombre, así que elige tú el chat.")
    }

    // ------------------------------------------------------------ estado
    fun bateria(): String {
        val b = ctx.sistema<BatteryManager>()
        val n = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return "Tienes $n por ciento de batería" + if (b.isCharging) " y está cargando." else "."
    }

    fun espacio(): String {
        val s = StatFs(Environment.getDataDirectory().path)
        return "Te quedan ${(s.availableBytes / 1e9).roundToInt()} gigas libres de ${(s.totalBytes / 1e9).roundToInt()}."
    }

    companion object {

        private val SINONIMOS = mapOf("wasap" to "whatsapp", "guasap" to "whatsapp", "watsap" to "whatsapp", "whats" to "whatsapp", "face" to "facebook", "insta" to "instagram",
            "yutub" to "youtube", "yutube" to "youtube", "tik tok" to "tiktok", "navegador" to "chrome", "internet" to "chrome", "correo" to "gmail", "fotos" to "galeria",
            "mapas" to "maps", "tienda" to "play store", "x" to "twitter", "calculadora" to "calculadora", "mensajes" to "mensajes", "espotifai" to "spotify", "espotify" to "spotify", "el face" to "facebook", "fb" to "facebook", "ig" to "instagram", "el insta" to "instagram", "camera" to "camara", "album" to "galeria", "google maps" to "maps", "playstore" to "play store", "la tienda" to "play store",
            "gugul" to "google", "gugle" to "google", "crome" to "chrome", "crom" to "chrome", "robux" to "roblox", "roblo" to "roblox", "mercadolibre" to "mercado libre", "chat gpt" to "chatgpt", "netflis" to "netflix", "mensajeria" to "mensajes", "messeger" to "messenger", "mesenger" to "messenger", "alarmas" to "reloj", "agenda" to "calendario", "archivo" to "archivos", "traductor" to "traductor")

        /** La app más parecida, o las opciones si hay empate. */
        fun elegirApp(dicho: String, apps: List<App>): Pair<App?, List<String>> {
            val q = Texto.plano(dicho).let { SINONIMOS[it] ?: it }
            val junto = q.replace(" ", "")
            val orden = apps.map { a ->
                val n = a.plano; val nj = n.replace(" ", "")
                val p = when {
                    n == q || nj == junto -> 1.0
                    junto.length >= 3 && nj.startsWith(junto) -> 0.93
                    junto.length >= 3 && n.split(' ').any { it == q } -> 0.9
                    junto.length >= 4 && nj.contains(junto) -> 0.85
                    else -> maxOf(Texto.parecido(junto, nj), n.split(' ').maxOf { Texto.parecido(junto, it) } * 0.92)
                }
                a to p
            }.filter { it.second >= 0.66 }.sortedByDescending { it.second }
            if (orden.isEmpty()) return null to emptyList()
            val (mejor, p) = orden.first()
            val empate = orden.drop(1).takeWhile { p < 0.99 && p - it.second < 0.03 && it.first.plano != mejor.plano }.map { it.first.nombre }
            return if (empate.isEmpty()) mejor to emptyList() else null to (listOf(mejor.nombre) + empate).distinct().take(3)
        }
    }
}
