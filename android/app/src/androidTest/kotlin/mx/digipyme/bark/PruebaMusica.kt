package mx.digipyme.bark

import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import mx.digipyme.bark.limpieza.Almacen
import mx.digipyme.bark.musica.AudioActivity
import mx.digipyme.bark.musica.AudioDeVideo
import mx.digipyme.bark.musica.Biblioteca
import mx.digipyme.bark.musica.Enlaces
import mx.digipyme.bark.musica.Listas
import mx.digipyme.bark.musica.MusicaActivity
import mx.digipyme.bark.musica.Reproductor
import mx.digipyme.bark.musica.Tocador
import mx.digipyme.bark.servicio.ServicioBark
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Canciones de verdad (tonos hechos aquí) en el almacenamiento del emulador, y un reproductor de mentiras como «app preferida». */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PruebaMusica : ConBark() {
    private val b get() = Biblioteca(ctx)
    /** Un tono de 31 segundos, a 8 kHz. */
    private fun tono(hz: Int): ByteArray { val n = 31 * 8000; val o = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); o.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) o.putShort((3000 * kotlin.math.sin(2 * Math.PI * hz * i / 8000)).toInt().toShort()); return o.array() }
    private fun borrarTodo() { ctx.contentResolver.delete(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "relative_path = ?", arrayOf("Music/Bark/")); shell("rm -rf /sdcard/Music/ajena"); Listas(ctx).use { l -> l.todas().forEach { l.borrar(it.id) } }; Ajustes(ctx).reproductor = "" }
    private fun ver(que: String, nombre: String, extra: String? = null) { ins.startActivitySync(Intent(ctx, MusicaActivity::class.java).putExtra("ver", que).putExtra("cancion", extra).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); SystemClock.sleep(2500); foto(nombre) }

    @Before fun poner() { borrarTodo(); listOf("Luis Miguel - La Bikina", "Queen - Bohemian Rhapsody", "Los Tucanes - La Chona").forEachIndexed { i, n -> Enlaces.guardar(ctx, n, "wav", "audio/x-wav") { it.write(tono(300 + i * 80)) } } }
    @After fun quitar() { ins.runOnMainSync { Reproductor.actual?.cerrar() }; ServicioBark.apagar(ctx); borrarTodo() }

    @Test fun a_pedirCanciones() {
        assertEquals(listOf("Bohemian Rhapsody", "La Bikina", "La Chona"), b.canciones().map { it.titulo }); prender(); Ajustes(ctx).reproductor = "bark"
        assertEquals("Va, La Bikina, de Luis Miguel.", pedir("pon la vikina")); esperar(8000, "que suene") { Reproductor.actual?.sonando == true || Centro.estado == Estado.HABLANDO }; assertEquals("La Bikina", Reproductor.cancion?.titulo)
        assertEquals("Es La Bikina, de Luis Miguel.", pedir("qué canción es esta")); esperar(15_000, "seguir después de hablar") { Centro.estado == Estado.ESPERA && Reproductor.actual?.sonando == true }
        ver("canciones", "20_musica"); pedir("pausa la música"); esperar(5000, "pausar") { Reproductor.actual?.sonando == false }
        pedir("siguiente canción"); esperar(5000, "pasar a otra") { Reproductor.cancion?.titulo == "La Chona" }
        assertEquals("No tengo despacito en tu teléfono. Di «busca despacito en YouTube» y te la abro.", pedir("pon despacito"))
        pedir("pon bohemian rapsodi de queen"); assertEquals("Bohemian Rhapsody", Reproductor.cancion?.titulo)
        assertEquals("Hice la lista Fiesta y ahí la puse.", pedir("agrega esta canción a la lista fiesta")); assertEquals("Agregada a Fiesta.", pedir("agrega la chona a mi playlist fiesta")); assertEquals("Va, la lista Fiesta.", pedir("pon la lista fiesta")); assertEquals(listOf("Bohemian Rhapsody", "La Chona"), Reproductor.cola.map { it.titulo })
        ver("listas", "21_listas")
    }

    @Test fun b_renombrarYBorrar() {
        val c = b.canciones().first { it.titulo == "La Chona" }; assertNull("es mía: no hace falta permiso", b.renombrar(c, "La Chona / en vivo")); assertEquals("La Chona   en vivo", b.canciones().first { it.id == c.id }.titulo); assertTrue(b.canciones().first { it.id == c.id }.ruta.contains("La Chona"))
        // Una que puso otra app: Android tiene que preguntar.
        shell("mkdir -p /sdcard/Music/ajena"); shell("cp ${b.canciones().first { it.titulo == "La Bikina" }.ruta.replace(" ", "?")} /sdcard/Music/ajena/Ajena.wav")
        val f = File(ctx.getExternalFilesDir(null), "t.wav").apply { writeBytes(tono(500)) }; shell("cp ${f.path} /sdcard/Music/ajena/Ajena.wav"); val l = CountDownLatch(1); MediaScannerConnection.scanFile(ctx, arrayOf(Environment.getExternalStorageDirectory().path + "/Music/ajena/Ajena.wav"), null) { _, _ -> l.countDown() }; l.await(20, TimeUnit.SECONDS)
        val x = b.canciones().first { it.titulo == "Ajena" }; if (!Almacen(ctx).veTodo) { assertNotNull(b.renombrar(x, "Otra")); assertNotNull(Almacen(ctx).tirar(listOf(x.comoCosa())).permiso) }
        ver("borrar", "22_borrar", x.id.toString()); ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
    }

    @Test fun c_audioDeVideos() {
        fun probar(n: String, ext: String, mime: String, seg: Double) {
            val v = File(ctx.cacheDir, n).apply { outputStream().use { s -> ins.context.assets.open(n).use { it.copyTo(s) } } }; val t = SystemClock.elapsedRealtime()
            val r = AudioDeVideo(ctx).sacar(Uri.fromFile(v), "Prueba $ext"); val x = MediaExtractor(); x.setDataSource(ctx, r.uri, null); val f = x.getTrackFormat(0)
            Log.i("BarkPrueba", "$n → ${r.nombre}.${r.ext} en ${SystemClock.elapsedRealtime() - t} ms: $f"); assertEquals(1, x.trackCount); assertEquals(ext, r.ext); assertEquals(mime, f.getString(MediaFormat.KEY_MIME)); assertTrue(abs(f.getLong(MediaFormat.KEY_DURATION) / 1e6 - seg) < 0.4)
            var bytes = 0L; x.selectTrack(0); val b = java.nio.ByteBuffer.allocate(1 shl 18); while (true) { val k = x.readSampleData(b, 0); if (k < 0) break; bytes += k; x.advance() }; assertTrue(bytes > 3000); x.release()
        }
        probar("v_aac.mp4", "m4a", "audio/mp4a-latm", 35.0); probar("v_opus.webm", "ogg", "audio/opus", 6.0); probar("v_vorbis.webm", "m4a", "audio/mp4a-latm", 6.0)
        val m = File(ctx.cacheDir, "v_mudo.mp4").apply { outputStream().use { s -> ins.context.assets.open("v_mudo.mp4").use { it.copyTo(s) } } }; try { AudioDeVideo(ctx).sacar(Uri.fromFile(m), "x"); throw AssertionError("no tiene audio") } catch (e: AudioDeVideo.SinAudio) { }
        assertTrue(b.canciones().any { it.titulo == "Prueba m4a" }); assertEquals(0, ctx.cacheDir.listFiles()!!.count { it.name.startsWith("audio") })
        ins.startActivitySync(Intent(ctx, AudioActivity::class.java).setData(Uri.fromFile(File(ctx.cacheDir, "v_aac.mp4"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(1500); foto("23_audio_de_video")
    }

    /** La pantalla grande: carátula, lo que sigue, favoritas, al azar sin cortar la que suena, y pasar a la otra sin silencio. */
    @Test fun e_sonando() {
        Enlaces.guardar(ctx, "Los de Prueba - Atardecer", "m4a", "audio/mp4") { o -> ins.context.assets.open("t_cancion.m4a").use { it.copyTo(o) } }
        prender(); Ajustes(ctx).reproductor = "bark"; val l = b.canciones().sortedBy { it.titulo }; assertEquals(4, l.size); ver("canciones", "25_canciones")
        val a = pantalla()!!; ins.runOnMainSync { Reproductor.tocar(ctx, l, l.indexOfFirst { it.titulo == "Atardecer" }) }; esperar(10_000, "que suene") { Reproductor.actual?.sonando == true }; esperar(8000, "carátula") { Reproductor.actual?.caratula != null }; foto("26_renglon")
        toca(a, "Sonando: "); SystemClock.sleep(2500); foto("27_grande"); val s0 = vistas(a.window.decorView).filterIsInstance<mx.digipyme.bark.musica.Sonando>().single(); assertTrue(s0.isShown)
        val e = s0.javaClass.getDeclaredField("espectro").apply { isAccessible = true }.get(s0) as mx.digipyme.bark.musica.Espectro; Log.i("BarkPrueba", "barras: ${e.barras.map { (it * 100).toInt() }}")
        toca(a, "Me gusta"); esperar(3000, "favorita") { Listas(ctx).use { it.gusta(Reproductor.cancion!!.id) } }; toca(a, "Lo que sigue"); SystemClock.sleep(700); foto("28_cola"); toca(a, "Lo que sigue"); SystemClock.sleep(500)
        val antes = Reproductor.cancion!!.id; val iba = Reproductor.actual!!.posicion; toca(a, "Aleatorio, apagado"); SystemClock.sleep(500); assertEquals(antes, Reproductor.cancion!!.id); assertEquals(0, Reproductor.indice); assertTrue(Reproductor.actual!!.posicion >= iba); assertEquals(4, Reproductor.cola.size)
        toca(a, "Aleatorio, encendido"); SystemClock.sleep(300); assertEquals(l.map { it.id }, Reproductor.cola.map { it.id }); assertEquals(antes, Reproductor.cancion!!.id)
        // Con el dedo: a un lado cambia, hacia abajo cierra.
        val m = ctx.resources.displayMetrics; shell("input swipe ${m.widthPixels * 4 / 5} ${m.heightPixels * 2 / 5} ${m.widthPixels / 6} ${m.heightPixels * 2 / 5} 220"); esperar(6000, "cambiar con el dedo") { Reproductor.cancion!!.id != antes }; SystemClock.sleep(1500); foto("29_otra")
        // Sin silencio entre una y otra.
        val esta = Reproductor.cancion!!; ins.runOnMainSync { Reproductor.actual!!.irA(esta.duracion - 2500) }; esperar(15_000, "pasar sola a la siguiente") { Reproductor.cancion!!.id != esta.id && Reproductor.actual!!.sonando }; Log.i("BarkPrueba", "sin hueco: ya iba en ${Reproductor.actual!!.posicion} ms")
        shell("input swipe ${m.widthPixels / 2} ${m.heightPixels / 3} ${m.widthPixels / 2} ${m.heightPixels * 5 / 6} 200"); esperar(5000, "cerrar hacia abajo") { !s0.isShown }; foto("29b_cerrada")
        assertEquals("Apago la música en 30 minutos.", pedir("apaga la música en media hora")); esperar(3000, "programar el apagado") { Reproductor.apagaA > 0 }; assertEquals("Ya no la apago.", pedir("ya no apagues la música")); assertEquals("Van tus favoritas.", pedir("pon mis favoritas")); assertEquals(listOf("Atardecer"), Reproductor.cola.map { it.titulo })
        assertEquals("La quité de tus favoritas.", pedir("ya no me gusta esta canción")); assertEquals("Aquí está lo que suena.", pedir("abre lo que está sonando")); SystemClock.sleep(2500); foto("29c_por_voz")
    }
    private fun vistas(v: android.view.View): List<android.view.View> = listOf(v) + ((v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).flatMap { vistas(g.getChildAt(it)) } } ?: emptyList())
    private fun pantalla(): MusicaActivity? { var a: MusicaActivity? = null; ins.runOnMainSync { a = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<MusicaActivity>().firstOrNull() }; return a }
    private fun toca(a: MusicaActivity, dice: String) { var hay = false; ins.runOnMainSync { vistas(a.window.decorView).lastOrNull { it.isShown && it.isClickable && it.contentDescription?.startsWith(dice) == true }?.let { hay = true; it.performClick() } }; assertTrue("no encontré «$dice»", hay) }

    @Test fun d_reproductorPreferido() {
        val falso = "mx.digipyme.bark.test"; val t = Tocador(ctx) { i, _, l -> ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); l }
        val a = t.apps(); Log.i("BarkPrueba", "reproductores: ${a.map { "${it.nombre} ${it.busca}" }}"); assertTrue(a.any { it.paquete == falso && it.busca })
        prender(); assertEquals("Listo, de ahora en adelante pongo la música en Tocadiscos.", pedir("usa Tocadiscos como mi reproductor")); assertEquals(falso, t.elegido); assertEquals("Pongo la música en Tocadiscos. Para cambiarlo di «elige mi reproductor».", pedir("cuál es mi reproductor"))
        fun dijo(): String = shell("logcat -d -s Tocadiscos:I").lines().last { "|" in it }.substringAfter("Tocadiscos: ")
        shell("logcat -c"); assertEquals("Va, te la pongo.", pedir("pon despacito de Luis Fonsi")); SystemClock.sleep(2500); assertEquals("pantalla|android.media.action.MEDIA_PLAY_FROM_SEARCH|despacito de luis fonsi|null|null", dijo())
        pedir("pon la chona que cantan los tucanes de tijuana"); SystemClock.sleep(2500); assertTrue(dijo(), dijo().startsWith("pantalla|android.media.action.MEDIA_PLAY_FROM_SEARCH|La Chona"))
        assertTrue(t.porSuServicio(falso, "querida", android.os.Bundle())); SystemClock.sleep(1000); assertEquals("servicio|querida", dijo())
        ver("elegir", "24_reproductor")
    }
}
