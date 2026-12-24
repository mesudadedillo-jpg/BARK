package mx.digipyme.bark

import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import mx.digipyme.bark.medios.Archivos
import mx.digipyme.bark.medios.Estilo
import mx.digipyme.bark.medios.FotosActivity
import mx.digipyme.bark.medios.MediosActivity
import mx.digipyme.bark.medios.Proyecto
import mx.digipyme.bark.medios.ServicioMedios
import mx.digipyme.bark.medios.SubtitulosActivity
import mx.digipyme.bark.medios.Subtitulos
import mx.digipyme.bark.medios.Tareas
import mx.digipyme.bark.medios.Trabajo
import mx.digipyme.bark.medios.TranscripcionActivity
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.texto.Texto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import kotlin.math.abs

/**
 * Audio a texto, subtítulos y fotos, de principio a fin y pedidos con palabras. Las voces son de Supertonic (hechas para esta prueba);
 * las fotos son de la NASA (dominio público) y de skimage (CC0). El video viene acostado con la marca de «girar», como los de un teléfono.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PruebaMedios : ConBark() {
    private val clase = "Buenos días, jóvenes. Hoy vamos a ver estructuras de datos, en particular los árboles binarios de búsqueda. Un árbol es una colección de nodos donde cada nodo tiene, a lo mucho, dos hijos: el izquierdo y el derecho. La regla es sencilla: todo lo que está a la izquierda es menor que la raíz, y todo lo que está a la derecha es mayor. ¿Alguien me puede decir para qué sirve esto? Exacto, para buscar rápido. Si el árbol está balanceado, buscar entre mil elementos toma alrededor de diez comparaciones, en lugar de mil. Ahora, el problema aparece cuando insertamos los datos ya ordenados, porque el árbol se convierte en una lista. Para eso existen los árboles que se balancean solos, como los rojo y negro. La tarea es para el próximo jueves: implementen la inserción, la búsqueda y el recorrido en orden, y súbanlo a la plataforma en un archivo de texto. No quiero capturas de pantalla, quiero el código comentado y una explicación de media página."
    private val bd get() = ctx.contentResolver
    private val tablas = listOf(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Files.getContentUri("external"))
    private fun borrar() { for (t in tablas) runCatching { bd.delete(t, "relative_path LIKE ? OR relative_path LIKE ?", arrayOf("%/Bark/%", "%/PruebaBark/%")) }; Proyecto.todos(ctx).forEach { Proyecto.olvidar(it) } }

    /** Deja un archivo en el teléfono como si lo hubiera guardado otra app. */
    private fun poner(tabla: Uri, carpeta: String, nombre: String, mime: String, datos: ByteArray): Uri {
        val u = bd.insert(tabla, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, nombre); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, "$carpeta/PruebaBark/"); put(MediaStore.MediaColumns.IS_PENDING, 1) })!!
        bd.openOutputStream(u)!!.use { it.write(datos) }; bd.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); SystemClock.sleep(1100); return u
    }
    private fun dato(n: String) = ins.context.assets.open(n).use { it.readBytes() }
    private fun ponerClase() = poner(tablas[0], "Music", "Clase de árboles.ogg", "audio/ogg", dato("m_clase.ogg"))
    private fun ponerVideo() = poner(tablas[1], "Movies", "Junta del cliente.mp4", "video/mp4", dato("m_video.mp4"))
    private fun ponerFoto(n: String, de: String) = poner(tablas[2], "Pictures", n, "image/jpeg", dato(de))

    private fun plano(t: String) = Texto.plano(t.replace(Regex("[^\\p{L}\\p{N} ]"), " ")).split(' ').filter { it.isNotEmpty() }
    /** Palabras mal de cada cien. */
    private fun errores(bien: String, oido: String): Double { val a = plano(bien); val b = plano(oido); var d = IntArray(b.size + 1) { it }; for (i in 1..a.size) { val q = IntArray(b.size + 1); q[0] = i; for (j in 1..b.size) q[j] = minOf(d[j] + 1, q[j - 1] + 1, d[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); d = q }; return 100.0 * d[b.size] / a.size }
    private fun terminar(que: String, ms: Long = 240_000): Trabajo { SystemClock.sleep(300); esperar(ms, que) { Tareas.actual == null && Tareas.cola.isEmpty() && Tareas.ultimo != null }; return Tareas.ultimo!! }
    private fun nota(t: String) { Log.i("BarkPrueba", t) }
    private fun ver(i: Intent, nombre: String, espera: Long = 1500) { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(espera); foto(nombre) } // sin startActivitySync: si la pantalla ya está arriba no se crea otra y se quedaría esperando
    private fun guardarMuestra(nombre: String, b: Bitmap) { val d = File(ctx.getExternalFilesDir(null), "fotos").apply { mkdirs() }; File(d, "$nombre.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }

    @Before fun limpio() { borrar(); Tareas.olvidarUltimo() }
    @After fun quitar() { Tareas.actual?.let { Tareas.cancelar(it) }; ServicioBark.apagar(ctx); borrar() }

    @Test fun a_audioATexto() {
        ponerClase(); prender()
        val r = pedir("transcribe el último audio"); assertTrue(r, r.startsWith("Voy con «Clase de árboles», de hoy a las")); esperar(60_000, "empezar") { Tareas.actual != null }; esperar(120_000, "que avance") { (Tareas.actual?.avance ?: 100) > 0 }; foto("40_pasando_a_texto")
        // Salirse no lo detiene.
        ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); nota("a medias: " + pedir("cómo va la transcripción"))
        val t = terminar("la transcripción") as Trabajo.Transcribir; assertEquals(null, t.falla); val p = t.p; assertTrue(p.listo); val e = errores(clase, p.texto); nota("clase: %.1f %% mal\n%s".format(e, p.texto)); assertTrue("$e % mal: ${p.texto}", e < 8)
        assertTrue("sale en párrafos", p.leer().size in 2..12); assertTrue("los tiempos crecen", p.palabras.zipWithNext().all { (a, b) -> a.desde <= b.desde }); assertTrue(abs(p.palabras.last().hasta - 76_000) < 6000)
        ver(TranscripcionActivity.de(ctx, p), "41_transcripcion"); esperar(20_000, "callarse") { Centro.estado == Estado.ESPERA }; assertTrue(pedir("lee la última transcripción").startsWith("Buenos días", ignoreCase = true)); assertEquals("Copié la transcripción de «Clase de árboles».", pedir("copia la última transcripción"))
        ver(Intent(ctx, MediosActivity::class.java), "42_inicio")
        val otra = pedir("transcribe el audio clase de arboles"); assertTrue(otra, otra.startsWith("Voy con «Clase de árboles»")); pedir("cancela la transcripción"); esperar(20_000, "cancelar") { Tareas.actual == null }
        assertEquals("¿Cuál audio: el último, o lo eliges tú?", pedir("transcribe el audio")); assertEquals("No encontré ese audio. Elígelo tú.", pedir("transcribe el audio vacaciones en la playa")); SystemClock.sleep(4000); foto("43_elegir_audio"); ua.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
    }

    @Test fun b_seguirDondeSeQuedo() {
        val u = ponerClase(); val p = Proyecto.nuevo(ctx, "Clase", u, false); ins.startActivitySync(TranscripcionActivity.de(ctx, p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Tareas.transcribir(ctx, p)
        esperar(120_000, "media clase") { p.hechoMs > 25_000 }; Tareas.cancelar(Tareas.actual!!); esperar(20_000, "parar") { Tareas.actual == null }; assertFalse(p.listo); val a = p.hechoMs; val n = p.palabras.size; nota("cancelado en $a ms con $n palabras"); assertTrue(n > 20); foto("44_a_medias")
        val leido = org.json.JSONObject(File(p.carpeta, "datos.json").readText()); assertEquals("quedó guardado", a, leido.getLong("hecho"))
        Tareas.transcribir(ctx, p); terminar("terminar lo que faltaba"); assertTrue(p.listo); val e = errores(clase, p.texto); nota("en dos partes: %.1f %% mal".format(e)); assertTrue("$e % mal: ${p.texto}", e < 8)
        // Un audio sin voz no inventa palabras.
        val s = Proyecto.nuevo(ctx, "Silencio", Uri.fromFile(File(ctx.cacheDir, "silencio.wav").apply { writeBytes(silencio(12)) }), false); Tareas.transcribir(ctx, s); terminar("oír el silencio"); assertEquals("", s.texto)
        val m = Proyecto.nuevo(ctx, "Mudo", Uri.fromFile(File(ctx.cacheDir, "mudo.mp4").apply { writeBytes(dato("v_mudo.mp4")) }), true); Tareas.transcribir(ctx, m); assertEquals("Ese archivo no tiene sonido.", terminar("un video mudo").falla)
        val x = Proyecto.nuevo(ctx, "Roto", Uri.fromFile(File(ctx.cacheDir, "roto.mp3").apply { writeBytes(ByteArray(5000) { 7 }) }), false); Tareas.transcribir(ctx, x); assertNotNull(terminar("un archivo roto").falla); nota("roto: ${x.falla}")
        // Pedir otro justo cuando acaba el anterior: antes, a veces, Android cerraba la app.
        val seguidos = List(40) { n -> Proyecto.nuevo(ctx, "Seguido $n", x.origen, false).also { y -> Tareas.transcribir(ctx, y); val t = Tareas.de(y); val fin = SystemClock.elapsedRealtime() + 15_000
            while (t != null && !t.acabo && SystemClock.elapsedRealtime() < fin) Thread.yield(); assertTrue("el $n acaba", t == null || t.acabo); SystemClock.sleep(n % 4L) } }
        SystemClock.sleep(11_000) // lo que Android espera antes de cerrar una app que no cumplió
        esperar(10_000, "acabar") { Tareas.actual == null && Tareas.cola.isEmpty() }; seguidos.forEach { assertTrue(it.falla.isNotEmpty()); Proyecto.olvidar(it) }
        ctx.getSystemService(android.app.NotificationManager::class.java).cancelAll() // Android deja 50 avisos por app, y las pruebas que siguen usan los suyos
    }
    private fun silencio(s: Int): ByteArray { val n = s * 16000; return java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2).array() }

    @Test fun c_subtitulos() {
        val u = ponerVideo(); prender(); val r = pedir("ponle subtítulos al último video"); assertTrue(r, r.startsWith("Voy con «Junta del cliente»")); val p = (terminar("oír el video") as Trabajo.Transcribir).p; assertTrue(p.listo); assertTrue(p.palabras.size > 40)
        SystemClock.sleep(2500); foto("45_subtitulos"); val l = p.subtitulos(); nota("letreros:\n" + Subtitulos.srt(l)); assertTrue("es un video parado", p.parado); assertTrue(l.size in 5..30); assertTrue("sin encimarse", l.zipWithNext().all { (a, b) -> a.hasta <= b.desde }); assertTrue(l.all { it.hasta > it.desde && it.hasta <= 24_100 })
        for (m in listOf("resaltado", "amarillo", "caja")) {
            p.estilo = Estilo(m, 78, 100); p.letreros = Subtitulos.partir(p.leer().flatMap { it.palabras() }, p.estilo.medida(p.parado)); Tareas.poner(ctx, Trabajo.Quemar(p)); val t = terminar("hacer el video") as Trabajo.Quemar; assertEquals(null, t.falla); val g = t.hecho!!
            val x = MediaExtractor(); x.setDataSource(ctx, g.uri, null); val f = (0 until x.trackCount).map { x.getTrackFormat(it) }; val v = f.first { it.getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }; x.release(); nota("$m → ${g.nombre} ${g.donde} ${Archivos.peso(g.peso)}: ${f.map { it.getString(MediaFormat.KEY_MIME) }} ${v.getInteger(MediaFormat.KEY_WIDTH)}x${v.getInteger(MediaFormat.KEY_HEIGHT)}")
            assertEquals("lleva imagen y sonido", 2, f.size); assertEquals(540, v.getInteger(MediaFormat.KEY_WIDTH)); assertEquals("quedó parado", 960, v.getInteger(MediaFormat.KEY_HEIGHT))
            val a = MediaMetadataRetriever().apply { setDataSource(ctx, u) }; val b = MediaMetadataRetriever().apply { setDataSource(ctx, g.uri) }; fun dura(q: MediaMetadataRetriever) = q.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            assertTrue("dura lo mismo", abs(dura(a) - dura(b)) < 200)
            val z = p.letreros!!.let { it[it.size / 3] }; val ms = (z.desde + z.hasta) / 2; fun cuadro(q: MediaMetadataRetriever) = q.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST)!!.let { Bitmap.createScaledBitmap(it, 270, 480, true) }
            val o = cuadro(a); val n = cuadro(b); guardarMuestra("46_video_$m", b.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST)!!)
            fun cambio(y0: Int, y1: Int): Double { var s = 0.0; for (y in y0 until y1 step 3) for (w in 0 until 270 step 3) { val i = o.getPixel(w, y); val j = n.getPixel(w, y); s += abs(Color.red(i) - Color.red(j)) + abs(Color.green(i) - Color.green(j)) + abs(Color.blue(i) - Color.blue(j)) }; return s / ((y1 - y0) / 3.0 * 90 * 3) }
            val arriba = cambio(10, 240); val abajo = cambio(330, 430); nota("cambio arriba %.1f, donde van las letras %.1f".format(arriba, abajo)); assertTrue("la imagen sigue igual: $arriba", arriba < 8); assertTrue("se ven las letras: $abajo", abajo > arriba + 4); a.release(); b.release()
        }
        ver(SubtitulosActivity.de(ctx, p), "47_video_listo", 2500)
        Tareas.poner(ctx, Trabajo.Quemar(p)); SystemClock.sleep(400); Tareas.actual?.let { Tareas.cancelar(it) }; esperar(20_000, "cancelar el video") { Tareas.actual == null }; assertFalse(ctx.cacheDir.list()!!.any { it.startsWith("video-") }); assertTrue(pedir("cómo van los subtítulos").isNotEmpty())
    }

    @Test fun d_fotos() {
        ponerFoto("Gato.jpg", "m_gato.jpg"); val antes = bd.query(ponerFoto("Persona.jpg", "m_persona.jpg"), arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)!!.use { it.moveToFirst(); it.getLong(0) }; prender()
        fun abrir(g: Archivos.Guardado) = bd.openInputStream(g.uri)!!.use { BitmapFactory.decodeStream(it) }
        fun hecha(t: String, dice: String): List<Archivos.Guardado> { val r = pedir(t); assertTrue(r, r.startsWith(dice)); val k = terminar(t) as Trabajo.Imagenes; assertEquals(null, k.falla); nota("$t → ${ServicioMedios.resumen(k)} en ${SystemClock.elapsedRealtime() - k.empezo} ms: ${k.hechas.map { it.nombre }}"); return k.hechas }
        val s = hecha("quítale el fondo a la última foto", "Voy con tu última foto")[0]; assertEquals("Persona sin fondo.png", s.nombre); val b = abrir(s); assertTrue(b.hasAlpha()); assertTrue("la esquina quedó transparente", Color.alpha(b.getPixel(12, 60)) < 30); assertEquals("la cara se quedó", 255, Color.alpha(b.getPixel(b.width * 45 / 100, b.height / 4)))
        guardarMuestra("48_sin_fondo", Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).apply { drawColor(0xFF00C853.toInt()); drawBitmap(b, 0f, 0f, null) } }); SystemClock.sleep(1500); foto("49_foto_lista")
        val w = abrir(hecha("ponle fondo blanco a la última foto", "Voy con tu última foto")[0]); assertTrue(Color.red(w.getPixel(12, 60)) > 245)
        val c = hecha("comprime las últimas 2 fotos a menos de 40 kb", "Voy con tus últimas 2 fotos"); assertEquals(2, c.size); assertTrue(c.all { it.peso <= 40_000 }); assertEquals("Gato ligera.jpg", c.first { it.nombre.startsWith("Gato") }.nombre)
        assertEquals("image/png", Archivos.mime(ctx, hecha("convierte la foto gato a png", "Voy con «Gato»")[0].uri)); assertEquals("image/webp", Archivos.mime(ctx, hecha("pasa la última foto a webp", "Voy con tu última foto")[0].uri))
        assertEquals("la original quedó igual", antes, Archivos.recientes(ctx, Archivos.Tipo.FOTO).first { it.nombre == "Persona.jpg" }.peso)
        poner(tablas[2], "Pictures", "Lisa.png", "image/png", java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFDDDDDD.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
        pedir("quítale el fondo a la última foto"); assertEquals("No encontré a nadie ni nada al frente en esa foto.", terminar("una foto lisa").falla)
        val fotos = Archivos.recientes(ctx, Archivos.Tipo.FOTO); fun lista(vararg n: String) = ArrayList(n.map { x -> fotos.first { it.nombre == x }.uri })
            esperar(20_000, "callarse") { Centro.estado == Estado.ESPERA }
        ver(Intent(ctx, FotosActivity::class.java).putExtra("que", "FONDO").putParcelableArrayListExtra("fotos", lista("Gato.jpg")), "50_quitar_fondo", 7000)
        ver(Intent(ctx, FotosActivity::class.java).putExtra("que", "FONDO").putExtra("fondo", "difuminado").putParcelableArrayListExtra("fotos", lista("Persona.jpg")), "51_fondo_difuminado", 7000)
        ver(Intent(ctx, FotosActivity::class.java).putExtra("que", "PESO").putParcelableArrayListExtra("fotos", lista("Persona.jpg", "Gato.jpg")), "52_bajar_peso", 2500)
    }

    @Test fun e_grabar() {
        prender(); val a = Ajustes(ctx).pausaHasta; val m = ins.startActivitySync(Intent(ctx, MediosActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); ServicioMedios.grabar(ctx); esperar(10_000, "grabar") { Tareas.grabando > 0 }; SystemClock.sleep(3500); foto("53_grabando")
        assertTrue("Bark suelta el micrófono", Ajustes(ctx).pausaHasta > System.currentTimeMillis()); ServicioMedios.terminar(ctx); esperar(10_000, "dejar de grabar") { Tareas.grabando == 0L }; assertEquals("y lo recupera", a, Ajustes(ctx).pausaHasta)
        val p = (terminar("pasar la grabación") as Trabajo.Transcribir).p; nota("grabación: ${p.titulo}, ${p.duracionMs} ms, ${File(p.origen.path!!).length()} bytes, «${p.texto}» ${p.falla}"); assertTrue(p.duracionMs > 2500); assertTrue(File(p.origen.path!!).length() > 3000); assertTrue(p.listo); ins.runOnMainSync { m.finish() }
        // Otra app no puede mandar a grabar.
        ins.startActivitySync(Intent().setComponent(ComponentName(ctx, "mx.digipyme.bark.medios.Compartir")).putExtra("hacer", "grabar").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(2000); assertEquals(0L, Tareas.grabando)
    }

    @Test fun f_compartidoDesdeOtraApp() {
        val u = ponerClase(); ctx.startActivity(Intent(Intent.ACTION_SEND).setComponent(ComponentName(ctx, "mx.digipyme.bark.medios.Compartir")).setType("audio/ogg").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        val t = terminar("lo compartido") as Trabajo.Transcribir; assertEquals("Clase de árboles", t.p.titulo); assertEquals("file", t.p.origen.scheme); assertTrue(errores(clase, t.p.texto) < 8)
    }
}
