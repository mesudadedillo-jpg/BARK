package mx.digipyme.bark.medios

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Bajar el peso, cambiar el formato y poner otro fondo. Siempre sale un archivo nuevo. */
object Fotos {
    enum class Formato(val mime: String, val ext: String, val nombre: String) { JPG("image/jpeg", "jpg", "JPG"), PNG("image/png", "png", "PNG"), WEBP("image/webp", "webp", "WebP");
        companion object { fun de(t: String) = when (t.lowercase()) { "jpg", "jpeg" -> JPG; "png" -> PNG; "webp" -> WEBP; else -> null } } }

    /**
     * Qué hacer con cada foto. [fondo]: null = no tocarlo, "" = transparente, "difuminado", o un color como «#FFFFFF».
     * [topeBytes]: que no pese más de esto. [lado]: el lado más largo, en puntos; 0 = igual que la original.
     */
    data class Pedido(val formato: Formato? = null, val fondo: String? = null, val bajar: Boolean = false, val topeBytes: Long = 0, val lado: Int = 0, val calidad: Int = 0, val sinUbicacion: Boolean = false)
    class Hecha(val bytes: ByteArray, val formato: Formato, val ancho: Int, val alto: Int, val antes: Long, val nota: String = "")

    /** Abre la foto ya derecha. Si es enorme para la memoria del teléfono, la abre más chica. */
    fun abrir(ctx: Context, u: Uri, lado: Int = 0): Bitmap {
        var tope = if (lado > 0) lado else 12000
        repeat(4) {
            try {
                val f = if (u.scheme == "file") ImageDecoder.createSource(File(u.path!!)) else ImageDecoder.createSource(ctx.contentResolver, u)
                return ImageDecoder.decodeBitmap(f) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB)); val m = max(i.size.width, i.size.height); if (m > tope) { val k = tope.toFloat() / m; d.setTargetSize(max(1, (i.size.width * k).roundToInt()), max(1, (i.size.height * k).roundToInt())) } }
                    .let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
            } catch (e: OutOfMemoryError) { tope = min(tope, 8000) / 2 } catch (e: SecurityException) { throw NoSePuede("Ya no tengo permiso para esa foto. Vuelve a elegirla.") } catch (e: java.io.IOException) { throw NoSePuede("No pude abrir esa foto. Puede estar dañada o en un formato que tu teléfono no lee.") }
        }
        throw NoSePuede("Esa foto es demasiado grande para la memoria de tu teléfono.")
    }

    fun hacer(ctx: Context, u: Uri, p: Pedido): Hecha {
        val (_, antes) = Archivos.nombre(ctx, u); var b = abrir(ctx, u); var nota = ""
        if (p.fondo != null) { val m = Fondo.mascara(ctx, b); if (!Fondo.hayAlgo(m)) throw NoSePuede("No encontré a nadie ni nada al frente en esa foto."); b = conFondo(Fondo.recortar(b, m), b, p.fondo) }
        val original = Formato.de(Archivos.mime(ctx, u).substringAfter('/'))
        val f = p.formato ?: when { p.fondo == "" -> Formato.PNG; p.fondo != null -> Formato.JPG
            p.bajar && original == Formato.PNG -> if (transparente(b)) Formato.WEBP.also { nota = "La pasé a WebP para conservar lo transparente." } else Formato.JPG.also { nota = "La pasé a JPG, que pesa menos que PNG." }
            else -> original ?: Formato.JPG }
        val r = comprimir(b, f, p); val con = etiquetas(ctx, u, r.first, f, p); return Hecha(con, f, r.second, r.third, antes, nota)
    }

    fun transparente(b: Bitmap): Boolean { if (!b.hasAlpha()) return false; val s = Bitmap.createScaledBitmap(b, min(b.width, 256), min(b.height, 256), false); val px = IntArray(s.width * s.height); s.getPixels(px, 0, s.width, 0, 0, s.width, s.height); return px.any { it ushr 24 < 250 } }

    /** Pone lo recortado sobre un color, sobre la misma foto difuminada, o lo deja transparente. */
    fun conFondo(recorte: Bitmap, original: Bitmap, fondo: String, otra: Bitmap? = null): Bitmap {
        if (fondo.isEmpty() && otra == null) return recorte
        val r = Bitmap.createBitmap(recorte.width, recorte.height, Bitmap.Config.ARGB_8888); val c = Canvas(r); val pincel = Paint(Paint.FILTER_BITMAP_FLAG)
        val detras = otra ?: if (fondo == "difuminado") difuminar(original) else null
        if (detras != null) { val k = max(r.width.toFloat() / detras.width, r.height.toFloat() / detras.height); val w = detras.width * k; val h = detras.height * k; c.drawBitmap(detras, null, android.graphics.RectF((r.width - w) / 2, (r.height - h) / 2, (r.width + w) / 2, (r.height + h) / 2), pincel) }
        else c.drawColor(Color.parseColor(fondo))
        c.drawBitmap(recorte, 0f, 0f, null); return r
    }
    private fun difuminar(b: Bitmap): Bitmap {
        val k = 256f / max(b.width, b.height); val w = max(8, (b.width * k).roundToInt()); val h = max(8, (b.height * k).roundToInt()); val s = Bitmap.createScaledBitmap(b, w, h, true); val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h)
        val q = Array(3) { c -> var x = FloatArray(px.size) { (px[it] shr (16 - 8 * c) and 255).toFloat() }; repeat(3) { x = Fondo.caja(x, w, h, 6) }; x }
        for (i in px.indices) px[i] = (255 shl 24) or (q[0][i].roundToInt() shl 16) or (q[1][i].roundToInt() shl 8) or q[2][i].roundToInt()
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    fun escalar(b: Bitmap, lado: Int): Bitmap {
        val m = max(b.width, b.height); if (lado <= 0 || m <= lado) return b
        var x = b; while (max(x.width, x.height) > lado * 2) x = Bitmap.createScaledBitmap(x, x.width / 2, x.height / 2, true) // de a mitades, para que no salga dentada
        val k = lado.toFloat() / max(x.width, x.height); return Bitmap.createScaledBitmap(x, max(1, (x.width * k).roundToInt()), max(1, (x.height * k).roundToInt()), true)
    }

    private fun bytes(b: Bitmap, f: Formato, calidad: Int): ByteArray {
        val x = if (f == Formato.JPG && b.hasAlpha()) Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(b, 0f, 0f, null) } } else b
        val tipo = when (f) { Formato.JPG -> Bitmap.CompressFormat.JPEG; Formato.PNG -> Bitmap.CompressFormat.PNG; Formato.WEBP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP }
        return ByteArrayOutputStream().also { if (!x.compress(tipo, calidad, it)) throw NoSePuede("No pude guardar la foto en ${f.nombre}.") }.toByteArray()
    }

    /** Con tope de peso: primero baja la calidad hasta donde casi no se nota; si no alcanza, también el tamaño. */
    private fun comprimir(b0: Bitmap, f: Formato, p: Pedido): Triple<ByteArray, Int, Int> {
        var b = escalar(b0, if (p.lado > 0) p.lado else if (p.bajar && p.topeBytes == 0L) 3000 else 0); val normal = if (p.calidad > 0) p.calidad else if (p.bajar) 80 else 92
        if (p.topeBytes <= 0) return Triple(bytes(b, f, normal), b.width, b.height)
        val tope = p.topeBytes * 98 / 100 // lugar para la fecha y demás datos
        repeat(12) {
            var x = bytes(b, f, 92); if (x.size <= tope) return Triple(x, b.width, b.height)
            if (f != Formato.PNG) { var a = 55; var z = 91; var mejor: ByteArray? = null; while (a <= z) { val m = (a + z) / 2; x = bytes(b, f, m); if (x.size <= tope) { mejor = x; a = m + 1 } else z = m - 1 }; mejor?.let { return Triple(it, b.width, b.height) } }
            b = escalar(b, (max(b.width, b.height) * sqrt(tope.toDouble() / x.size).coerceIn(0.4, 0.88)).toInt()); if (max(b.width, b.height) < 48) throw NoSePuede("No se puede dejar una foto tan ligera sin que se vea mal.")
        }
        throw NoSePuede("No pude dejarla de ese peso.")
    }

    private val DATOS = listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL)
    private val LUGAR = listOf(ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF)
    /** La fecha se conserva, para que la galería no la mande al final. La ubicación también, salvo que pidas quitarla. */
    private fun etiquetas(ctx: Context, u: Uri, x: ByteArray, f: Formato, p: Pedido): ByteArray {
        if (f != Formato.JPG && Build.VERSION.SDK_INT < 31) return x
        val t = File.createTempFile("foto", ".${f.ext}", ctx.cacheDir)
        return try {
            val de = Archivos.abrir(ctx, u).use { ExifInterface(it) }; val datos = (DATOS + if (p.sinUbicacion) emptyList() else LUGAR).mapNotNull { k -> de.getAttribute(k)?.let { k to it } }; if (datos.isEmpty()) return x
            t.writeBytes(x); ExifInterface(t.path).apply { datos.forEach { setAttribute(it.first, it.second) }; saveAttributes() }; t.readBytes()
        } catch (e: Exception) { x } finally { t.delete() }
    }
}
