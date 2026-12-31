package mx.digipyme.bark

import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import mx.digipyme.bark.limpieza.Almacen
import mx.digipyme.bark.limpieza.Criba
import mx.digipyme.bark.limpieza.LimpiarActivity
import mx.digipyme.bark.limpieza.RevisionApps
import mx.digipyme.bark.limpieza.Tipo
import mx.digipyme.bark.servicio.ServicioBark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Archivos de verdad en el almacenamiento del emulador: encontrar repetidos, mandar a la papelera, regresar y borrar. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class PruebaLimpieza : ConBark() {
    private val raiz = "/sdcard/Pictures/barkprueba"; private val bajadas = "/sdcard/Download/barkprueba"
    private fun indexar(vararg f: String) { val l = CountDownLatch(f.size); MediaScannerConnection.scanFile(ctx, f.map { it.replace("/sdcard", Environment.getExternalStorageDirectory().path) }.toTypedArray(), null) { _, _ -> l.countDown() }; assertTrue(l.await(30, TimeUnit.SECONDS)) }
    private fun ver(que: String, nombre: String) { ins.startActivitySync(Intent(ctx, LimpiarActivity::class.java).putExtra("ver", que).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); SystemClock.sleep(3500); foto(nombre) }

    private fun mias() = Almacen(ctx).todo().filter { "barkprueba" in it.ruta }
    private fun preparar() {
        shell("rm -rf $raiz $bajadas"); shell("mkdir -p $raiz $bajadas"); shell("screencap -p $raiz/foto.png"); shell("cp $raiz/foto.png $bajadas/foto(1).png"); shell("cp $raiz/foto.png $raiz/otra.png")
        shell("cp /system/fonts/Roboto-Regular.ttf $bajadas/tarea.pdf"); shell("cp /system/fonts/Roboto-Regular.ttf $bajadas/instalador.apk")
        indexar("$raiz/foto.png", "$raiz/otra.png", "$bajadas/foto(1).png", "$bajadas/tarea.pdf", "$bajadas/instalador.apk")
    }

    @Test fun a_sinPermisoAmplio() {
        val a = Almacen(ctx); assumeFalse(a.veTodo); preparar(); assertTrue(a.veMedios)
        Log.i("BarkPrueba", "sin acceso total: ${mias().map { it.nombre }}"); assertEquals(3, mias().size); assertNotNull("Android debe confirmar", a.tirar(mias().take(1)).permiso)
        ver("inicio", "15_limpiar_sin_permiso")

        val r = RevisionApps.revisar(ctx); Log.i("BarkPrueba", "apps: ${r.map { "${it.nombre} ${it.puntos} ${it.motivos}" }}"); ver("apps", "19_apps")
        prender(); assertEquals("Busco los repetidos comparando su contenido.", pedir("busca archivos repetidos")); ServicioBark.apagar(ctx)
        shell("rm -rf $raiz $bajadas")
    }

    /** Dar «Acceso a todos los archivos» reinicia la app: por eso probar_emulador.sh lo da aparte y corre esto en una segunda vuelta. */
    @Test fun b_conPermisoAmplio() {
        val a = Almacen(ctx); assumeTrue(a.veTodo); preparar()
        val l = a.todo(); assertTrue("una carpeta se coló", l.none { File(it.ruta).isDirectory }); assertEquals(5, mias().size)
        assertEquals(Tipo.DOCUMENTO, mias().first { it.nombre == "tarea.pdf" }.tipo); assertEquals(listOf("instalador.apk"), Criba.lista(Criba.Lista.SOBRAS, mias()).map { it.nombre })
        val g = Criba.repetidos(mias(), { ctx.contentResolver.openInputStream(it.uri) }).first { it.size == 3 }
        assertEquals("foto(1).png", g.last().nombre)
        ver("inicio", "16_limpiar"); ver("repetidos", "17_repetidos")

        val copias = g.drop(1) + mias().first { it.nombre == "tarea.pdf" }
        assertEquals(3, a.tirar(copias).hechas); assertEquals(2, mias().size)
        val tirados = a.papelera().filter { "barkprueba" in it.ruta }; Log.i("BarkPrueba", "papelera: ${tirados.map { it.nombre to it.ruta }}"); assertEquals(3, tirados.size); ver("papelera", "18_papelera")
        assertEquals(1, a.restaurar(tirados.filter { "tarea" in it.nombre }).hechas); assertTrue(File("$bajadas/tarea.pdf".replace("/sdcard", Environment.getExternalStorageDirectory().path)).exists())
        assertEquals(2, a.borrar(a.papelera().filter { "barkprueba" in it.ruta }).hechas); assertEquals(0, a.papelera().count { "barkprueba" in it.ruta }); assertEquals(3, mias().size)

        // Basura que Android no tiene en su índice: una caché oculta y una carpeta vacía.
        shell("mkdir -p $raiz/.cache $raiz/hueca"); shell("dd if=/dev/zero of=$raiz/.cache/viejo.bin bs=1024 count=300"); shell("touch -t 202601010000 $raiz/.cache/viejo.bin"); shell("touch -t 202601010000 $raiz/hueca")
        val t0 = System.nanoTime(); val r = a.recorrer({ _, _ -> }, { true }); Log.i("BarkPrueba", "recorrido: ${r.archivos.size} archivos en ${(System.nanoTime() - t0) / 1_000_000} ms; ${r.basura.map { (c, l) -> "$c ${l.size}" }}")
        val cache = r.basura[mx.digipyme.bark.limpieza.Rastreo.Clase.CACHE].orEmpty().filter { "barkprueba" in it.ruta }; assertEquals(listOf("viejo.bin"), cache.map { it.ruta.substringAfterLast('/') }); assertTrue(r.basura[mx.digipyme.bark.limpieza.Rastreo.Clase.VACIOS].orEmpty().any { it.carpeta && it.ruta.endsWith("/hueca") })
        ver("faciles", "16_basura"); val c = a.comoCosas(cache, emptyMap(), 0); assertTrue(c[0].suelto); assertEquals(1, a.tirar(c).hechas); assertTrue(!File(cache[0].ruta).exists())
        shell("rm -rf $raiz $bajadas")
    }
}
