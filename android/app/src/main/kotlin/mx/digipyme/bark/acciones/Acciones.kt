package mx.digipyme.bark.acciones

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import mx.digipyme.bark.sistema
import mx.digipyme.bark.servicio.Avisos
import mx.digipyme.bark.servicio.BarkInteraccion
import mx.digipyme.bark.texto.Texto
import mx.digipyme.bark.ui.AjustesActivity
import mx.digipyme.bark.ui.MainActivity
import java.time.LocalDateTime
import kotlin.math.roundToInt

/** Lo que Bark hace en el teléfono. Cada función devuelve lo que de verdad pasó, para decirlo tal cual. */
class Acciones(private val ctx: Context) {
    private val audio = ctx.sistema<AudioManager>()

    // ------------------------------------------------------------ abrir pantallas
    /**
     * Android no deja abrir pantallas a una app que está atrás, salvo que sea el asistente
     * predeterminado. Si no se puede, se deja una notificación para abrirla con un toque.
     */
    private fun abrir(i: Intent, que: String, listo: String): String {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val bloqueado = ctx.sistema<KeyguardManager>().isKeyguardLocked
        if (!MainActivity.visible && !BarkInteraccion.esAsistente(ctx)) {
            Avisos.tocarParaAbrir(ctx, que, PendingIntent.getActivity(ctx, que.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return "Android no me deja abrirlo desde atrás. Te dejé una notificación para abrir $que. Si me pones como asistente predeterminado, lo abro directo."
        }
        return try { ctx.startActivity(i); if (bloqueado) "$listo Desbloquea el teléfono para verlo." else listo }
        catch (e: Exception) { "No pude abrir $que en este teléfono." }
    }

    data class App(val nombre: String, val plano: String, val componente: ComponentName)

    fun apps(): List<App> {
        val pm = ctx.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map {
            val n = it.loadLabel(pm).toString()
            App(n, Texto.plano(n), ComponentName(it.activityInfo.packageName, it.activityInfo.name))
        }.filter { it.componente.packageName != ctx.packageName }
    }

    fun abrirApp(dicho: String): String {
        val (app, dudas) = elegirApp(dicho, apps())
        if (app == null) return if (dudas.isEmpty()) "No encontré una app que se llame $dicho." else "No estoy seguro de cuál. ¿${dudas.joinToString(" o ")}?"
        return abrir(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.componente), app.nombre, "Abriendo ${app.nombre}.")
    }

    fun abrirAjustes(seccion: String): String {
        val (accion, nombre) = when (seccion) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS to "los ajustes de Wi-Fi"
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
    fun volumen(accion: String, porcentaje: Int?): String {
        val s = AudioManager.STREAM_MUSIC
        val tope = audio.getStreamMaxVolume(s)
        val antes = audio.getStreamVolume(s)
        val nuevo = when (accion) {
            "subir" -> antes + maxOf(1, tope / 6)
            "bajar" -> antes - maxOf(1, tope / 6)
            "silenciar" -> 0
            else -> ((porcentaje ?: 50) * tope / 100.0).roundToInt()
        }.coerceIn(0, tope)
        return try {
            audio.setStreamVolume(s, nuevo, AudioManager.FLAG_SHOW_UI)
            if (nuevo == 0) "Volumen en silencio." else "Volumen al ${(nuevo * 100.0 / tope).roundToInt()} por ciento."
        } catch (e: SecurityException) { "El modo No molestar no me deja cambiar el volumen." }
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
    fun musica(accion: String): String {
        val tecla = when (accion) { "pausa" -> KeyEvent.KEYCODE_MEDIA_PAUSE; "siguiente" -> KeyEvent.KEYCODE_MEDIA_NEXT; "anterior" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS; else -> KeyEvent.KEYCODE_MEDIA_PLAY }
        val sonaba = audio.isMusicActive
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, tecla)); audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, tecla))
        return when (accion) { "pausa" -> if (sonaba) "Pausado." else "No escucho nada sonando."; "siguiente" -> "Siguiente."; "anterior" -> "Anterior."; else -> "Listo." }
    }

    fun ponerMusica(que: String, app: String): String {
        if (app.startsWith("youtube") && app != "youtube music") return buscar(que, "youtube")
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra("query", que)
        val paquete = when { app == "youtube music" -> "com.google.android.apps.youtube.music"; instalada("com.spotify.music") -> "com.spotify.music"; app == "spotify" -> return "No tienes Spotify instalado."; else -> null }
        if (paquete != null) i.setPackage(paquete)
        return abrir(i, que, "Buscando $que.")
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
        return abrir(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "$q en $donde", "Busco $q en $donde. Para eso sí hace falta internet.")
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
            "mapas" to "maps", "tienda" to "play store", "x" to "twitter", "calculadora" to "calculadora", "mensajes" to "mensajes", "espotifai" to "spotify", "espotify" to "spotify")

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
