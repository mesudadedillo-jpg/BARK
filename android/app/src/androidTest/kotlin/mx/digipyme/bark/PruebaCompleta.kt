package mx.digipyme.bark

import android.app.DownloadManager
import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import mx.digipyme.bark.acciones.Acciones
import mx.digipyme.bark.audio.Escucha
import mx.digipyme.bark.audio.Modelos
import mx.digipyme.bark.audio.Oido
import mx.digipyme.bark.cerebro.Catalogo
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.servicio.BarkBotones
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.AjustesActivity
import mx.digipyme.bark.ui.MainActivity
import mx.digipyme.bark.voz.Voz
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Recorre Bark de punta a punta en un Android real o emulado, con grabaciones en lugar del micrófono. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PruebaCompleta {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = ins.targetContext
    private fun wav(n: String): ShortArray { val b = ins.context.assets.open(n).readBytes(); return ShortArray((b.size - 44) / 2) { ((b[45 + it * 2].toInt() shl 8) or (b[44 + it * 2].toInt() and 255)).toShort() } }

    // Sin esta bandera, la prueba apagaría los servicios de accesibilidad, y uno de ellos es el de Bark.
    private val ua get() = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private fun shell(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ua.executeShellCommand(c)).use { it.readBytes().decodeToString() }

    private fun foto(nombre: String) {
        SystemClock.sleep(700)
        val d = File(ctx.getExternalFilesDir(null), "fotos").apply { mkdirs() }
        ua.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false)?.let { b ->
            File(d, "$nombre.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
            File(d, "$nombre.jpg").outputStream().use { Bitmap.createScaledBitmap(b, b.width / 3, b.height / 3, true).compress(Bitmap.CompressFormat.JPEG, 60, it) }
        }
    }

    private fun esperar(ms: Long, que: String, c: () -> Boolean) { val t = SystemClock.uptimeMillis(); while (!c()) { if (SystemClock.uptimeMillis() - t > ms) throw AssertionError("No pasó: $que. Estado ${Centro.estado} (${Centro.detalle}), dijiste «${Centro.dijiste}», respuesta «${Centro.respuesta}»"); SystemClock.sleep(50) } }

    @Test fun a_modelosYOido() {
        Modelos.preparar(ctx); assertTrue(Modelos.listos(ctx))
        val o = Oido(ctx); val a = wav("bark_bateria.wav"); val f = FloatArray(a.size) { a[it] / 32768f }
        val t = SystemClock.elapsedRealtime(); val dicho = o.transcribir(f)
        Log.i("BarkPrueba", "oído «$dicho» en ${SystemClock.elapsedRealtime() - t} ms para ${f.size / 16} ms"); o.cerrar()
        assertTrue(dicho, "bater" in dicho.lowercase())
    }

    @Test fun b_vozPropia() {
        val aj = Ajustes(ctx); val pasos = aj.pasosMedidos; val v = Voz(ctx, aj); v.prepararPropia(); aj.motorVoz = "bark"; val t = SystemClock.elapsedRealtime(); val fin = CountDownLatch(1); var bien = false
        v.decir("Esta frase no está grabada, la genero yo.") { bien = it; fin.countDown() }
        assertTrue(fin.await(90, TimeUnit.SECONDS)); assertTrue(bien)
        // Al cambiar de calidad la medida empieza de nuevo, por eso también vale que hayan cambiado los pasos.
        assertTrue("no midió la voz", aj.velocidadVoz > 0 || aj.pasosMedidos != pasos)
        Log.i("BarkPrueba", "voz: ${SystemClock.elapsedRealtime() - t} ms en total, ${aj.velocidadVoz} s por segundo, de $pasos a ${aj.pasosMedidos} pasos"); v.cerrar(); aj.motorVoz = "auto"
    }

    @Test fun c_memoriaYAvisos() {
        Memoria(ctx).use { m -> m.borrarNotas(); m.anotar("Comprar leche"); assertEquals("Comprar leche", m.notas().single().texto)
            val copia = m.exportar(); m.borrarNotas(); assertTrue(m.importar(copia) >= 1); assertEquals(1, m.notas().size); m.borrarNotas() }
        assertTrue(Acciones(ctx).apps().isNotEmpty())
        assertTrue(Acciones(ctx).volumen("fijar", 50, "musica").startsWith("Volumen al"))
    }

    /** «Bark, ¿cuánta batería tengo?» → despierta, entiende, contesta y vuelve a esperar. La plática no lo despierta. */
    @Test fun d_dePuntaAPunta() {
        Ajustes(ctx).apply { bienvenida = true; pausaBateriaBaja = false; atento = false }
        val cola = ArrayDeque<Short>(); val azar = java.util.Random(1)
        Escucha.prueba = { b -> SystemClock.sleep(b.size / 16L); synchronized(cola) { for (i in b.indices) b[i] = ((cola.removeFirstOrNull()?.toInt() ?: 0) + azar.nextGaussian() * 25).toInt().toShort() }; b.size }
        fun decir(n: String) = synchronized(cola) { wav(n).forEach { cola.addLast(it) }; repeat(24000) { cola.addLast(0) } }
        ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("encender", true))
        esperar(90_000, "encender la escucha") { Centro.estado == Estado.ESPERA }
        foto("1_en_espera")
        SystemClock.sleep(1500); decir("sin_bark.wav"); SystemClock.sleep(6000)
        assertEquals("la plática no debe despertarlo", "", Centro.dijiste)
        decir("bark_bateria.wav")
        esperar(8000, "despertar") { Centro.estado == Estado.ESCUCHANDO }; foto("2_escuchando")
        esperar(30_000, "contestar") { "por ciento de batería" in Centro.respuesta }
        esperar(30_000, "hablar") { Centro.estado == Estado.HABLANDO }; foto("3_hablando")
        esperar(60_000, "volver a esperar") { Centro.estado == Estado.ESPERA }
        // Permiso antes de lo delicado, contestado en pantalla
        Memoria(ctx).use { it.anotar("Nota de prueba") }
        ServicioBark.actual!!.atender("borra todas mis notas", null)
        esperar(20_000, "pedir permiso") { Centro.pregunta != null }; foto("4_permiso")
        ServicioBark.actual!!.atender("sí", null)
        esperar(20_000, "borrar") { Memoria(ctx).use { it.notas().isEmpty() } }
        ServicioBark.actual!!.atender("pon un temporizador de 3 segundos", null)
        esperar(40_000, "avisar del temporizador") { "Terminó tu temporizador" in Centro.respuesta }
        ServicioBark.actual!!.atender("abre los ajustes", null); SystemClock.sleep(4000); foto("5_abrio_ajustes")
        ins.startActivitySync(Intent(ctx, AjustesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); foto("6_ajustes")
        ServicioBark.apagar(ctx); esperar(10_000, "apagarse") { ServicioBark.actual == null }
        assertEquals(Estado.APAGADO, Centro.estado)
        Escucha.prueba = null
        assertNotNull(ins)
    }

    private fun pedir(t: String, ms: Long = 20_000, contesta: Boolean = false): String {
        val s = ServicioBark.actual!!; if (!contesta) { s.atender("cállate", null); SystemClock.sleep(150) }; s.atender(t, null)
        esperar(ms, "contestar «$t»") { Centro.dijiste == t && Centro.respuesta.isNotBlank() }
        Log.i("BarkPrueba", "«$t» → «${Centro.respuesta.replace("\n", " / ")}» ${Centro.fuente}"); return Centro.respuesta
    }
    private fun prender() { Ajustes(ctx).apply { bienvenida = true; pausaBateriaBaja = false }
        Escucha.prueba = { b -> SystemClock.sleep(b.size / 16L); b.fill(0); b.size }
        ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("encender", true)); esperar(90_000, "encender") { Centro.estado == Estado.ESPERA } }

    /** Las fuentes de verdad, por internet. Una fuente caída no es un error de Bark: basta con que contesten casi todas. */
    @Test fun f_datosEnVivo() {
        prender(); Ajustes(ctx).ciudad = ""
        assertEquals("¿En qué ciudad estás?", pedir("cómo está el clima"))
        val clima = pedir("en Pachuca", contesta = true); assertEquals("Pachuca", Ajustes(ctx).ciudad.substringBefore(" de")); foto("7_clima")
        val r = listOf("va a llover mañana", "clima en Guadalajara", "calidad del aire", "a cómo está el dólar", "20 dólares en pesos", "precio del bitcoin", "noticias", "último sismo", "quién fue Albert Einstein", "qué es la fotosíntesis").map { pedir(it) } + clima
        foto("8_wikipedia"); assertTrue(r.toString(), r.count { "no respondió" !in it && "No encontré" !in it && "No hay internet" !in it } >= 8)
        Ajustes(ctx).datosEnVivo = false; assertEquals("Los datos en vivo están apagados en Ajustes.", pedir("clima en Mérida")); Ajustes(ctx).datosEnVivo = true
        for (t in listOf("hola", "cuéntame un chiste", "capital de Francia", "cuánto es 25 por 4", "5 kilómetros a millas", "cómo se dice perro en inglés", "repite", "me llamo Ana", "cómo me llamo")) pedir(t)
        assertEquals("Te llamas Ana.", Centro.respuesta); Ajustes(ctx).nombre = ""
    }

    /** Sin permisos dice qué falta; con ellos lo hace de verdad. */
    @Test fun g_botonesYNotificaciones() {
        prender(); val am = ctx.getSystemService(AudioManager::class.java)
        assertTrue("permiso de accesibilidad" in pedir("cierra todas las pestañas")); foto("9_permisos")
        assertTrue("permiso de notificaciones" in pedir("borra las notificaciones"))
        assertEquals("Volumen de la alarma al 100 por ciento.", pedir("pon el volumen de alarma a 100")); assertEquals(am.getStreamMaxVolume(AudioManager.STREAM_ALARM), am.getStreamVolume(AudioManager.STREAM_ALARM))
        assertTrue("20 por ciento" in pedir("baja el volumen de la alarma a 20"))
        pedir("pon el teléfono en vibrador"); assertEquals(AudioManager.RINGER_MODE_VIBRATE, am.ringerMode); pedir("quita el vibrador"); assertEquals(AudioManager.RINGER_MODE_NORMAL, am.ringerMode)

        val p = ctx.packageName; shell("cmd notification allow_listener $p/$p.servicio.BarkLimpiador"); shell("settings put secure enabled_accessibility_services $p/$p.servicio.BarkBotones"); shell("settings put secure accessibility_enabled 1")
        shell("appops set $p SYSTEM_ALERT_WINDOW allow"); shell("appops set $p WRITE_SETTINGS allow"); shell("cmd notification allow_dnd $p")
        esperar(15_000, "conectar los botones") { BarkBotones.actual != null }
        shell("cmd notification post -t Uno prueba1 hola"); shell("cmd notification post -t Dos prueba2 adios"); SystemClock.sleep(1500)
        fun deShell() = shell("cmd notification list").lines().count { "com.android.shell" in it }
        assertTrue("${deShell()}", deShell() >= 2); assertEquals("Listo, borré tus notificaciones.", pedir("bórrame las notificaciones")); SystemClock.sleep(1000); assertEquals(0, deShell())
        assertTrue("60 por ciento" in pedir("pon el brillo al 60")); assertEquals("No molestar encendido.", pedir("activa no molestar")); assertEquals("No molestar apagado.", pedir("quita no molestar"))

        // Desde atrás, con otra app enfrente
        shell("am start -W -a android.settings.SETTINGS"); shell("am start -W -a android.intent.action.DIAL"); SystemClock.sleep(1500)
        fun abiertas() = shell("dumpsys activity recents").lines().count { it.trim().startsWith("* Recent #") }
        fun enfrente() = shell("dumpsys activity activities").lines().firstOrNull { "topResumedActivity" in it || "mResumedActivity" in it }.orEmpty()
        Log.i("BarkPrueba", "enfrente: ${enfrente()} recientes: ${abiertas()}")
        assertEquals("Listo.", pedir("ve al inicio")); SystemClock.sleep(1500); assertTrue(enfrente(), "auncher" in enfrente())
        assertTrue(pedir("abre los ajustes").startsWith("Te abro")); SystemClock.sleep(2500); assertTrue(enfrente(), "settings" in enfrente())
        val antes = abiertas(); val r = pedir("ciérrame todas las pestañas", 30_000); SystemClock.sleep(2500); foto("10_todo_cerrado")
        Log.i("BarkPrueba", "recientes: de $antes a ${abiertas()}"); assertEquals("Listo, cerré tus apps abiertas.", r); assertTrue(abiertas() < antes)
        assertTrue("sigue viva", ServicioBark.actual != null)
        assertEquals("Cámara lista. Tú disparas.", pedir("toma una foto")); SystemClock.sleep(3000); foto("11_camara")
    }

    /** «Bark, deja de escucharme» se apaga solo, sin preguntar. */
    @Test fun h_dejaDeEscucharme() {
        val cola = ArrayDeque<Short>(); prender()
        Escucha.prueba = { b -> SystemClock.sleep(b.size / 16L); synchronized(cola) { for (i in b.indices) b[i] = cola.removeFirstOrNull() ?: 0 }; b.size }
        SystemClock.sleep(1000); synchronized(cola) { wav("bark_escucharme.wav").forEach { cola.addLast(it) } }
        esperar(30_000, "apagarse sin preguntar") { ServicioBark.actual == null }; assertTrue(!Ajustes(ctx).atento); Escucha.prueba = null
    }

    /** Un teléfono que no carga ningún modelo: ni dictado, ni voz generada, ni plática. Escribir contesta y suena. */
    @Test fun i_sinModelos() {
        val a = Ajustes(ctx); a.bienvenida = true; a.motorOido = "android"; a.usarModelo = false; a.atento = false
        Escucha.prueba = { b -> SystemClock.sleep(b.size / 16L); b.fill(0); b.size }
        try {
            ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("encender", true)); esperar(20_000, "arrancar") { ServicioBark.actual != null }
            Log.i("BarkPrueba", "sin modelos: hay dictado de Android ${mx.digipyme.bark.audio.OidoAndroid(ctx).disponible}, estado ${Centro.estado} ${Centro.detalle}")
            assertTrue(pedir("hola").isNotBlank()); esperar(8_000, "sonar") { Centro.estado == Estado.HABLANDO && Centro.nivel > 0.001f }
            assertTrue("por ciento de batería" in pedir("cuánta batería tengo")); assertEquals("Eso no lo sé. ¿Lo busco en Google?", pedir("por qué los gatos ronronean cuando duermen"))
            assertEquals("La capital de Japón es Tokio.", pedir("capital de Japón"))
        } finally { a.motorOido = "auto"; a.usarModelo = true; ServicioBark.apagar(ctx); Escucha.prueba = null; SystemClock.sleep(1500) }
    }

    /** Baja de verdad el modelo más chico y comprueba su huella. Solo si se pide: am instrument -e bajar si */
    @Test fun e_bajarModelo() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("bajar") == "si")
        val m = Catalogo.porClave("qwen3.5-0.8b")!!; val id = Catalogo.descargar(ctx, m, soloWifi = false)
        val t = SystemClock.uptimeMillis(); var a = Catalogo.avance(ctx, id)!!
        while (a.estado != DownloadManager.STATUS_SUCCESSFUL) {
            assertTrue("falló: ${a.motivo}", a.estado != DownloadManager.STATUS_FAILED); assertTrue("tardó: $a", SystemClock.uptimeMillis() - t < 400_000)
            SystemClock.sleep(1000); a = Catalogo.avance(ctx, id)!!
        }
        assertTrue(Catalogo.verificar(ctx, m)); assertTrue(Catalogo.descargado(ctx, m))
        Log.i("BarkPrueba", "modelo bajado y comprobado en ${(SystemClock.uptimeMillis() - t) / 1000} s")
        Catalogo.borrar(ctx, m); assertTrue(!Catalogo.descargado(ctx, m))
    }
}
