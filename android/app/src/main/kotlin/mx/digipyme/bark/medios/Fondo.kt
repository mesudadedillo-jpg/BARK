package mx.digipyme.bark.medios

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Separa a la persona, animal u objeto principal del fondo con U²-Netp (4.6 MB, Apache 2.0), dentro del teléfono. */
object Fondo {
    private const val L = 320

    /** Qué tan «al frente» está cada punto, de 0 a 1, a la medida pequeña con la que trabaja el modelo. */
    fun mascara(ctx: Context, foto: Bitmap): FloatArray {
        val chica = Bitmap.createScaledBitmap(foto, L, L, true); val px = IntArray(L * L); chica.getPixels(px, 0, L, 0, 0, L, L); if (chica !== foto) chica.recycle()
        var tope = 1; for (c in px) tope = max(tope, max(c shr 16 and 255, max(c shr 8 and 255, c and 255)))
        val x = FloatArray(3 * L * L); val media = floatArrayOf(0.485f, 0.456f, 0.406f); val desvio = floatArrayOf(0.229f, 0.224f, 0.225f)
        for (i in px.indices) for (k in 0..2) x[k * L * L + i] = ((px[i] shr (16 - 8 * k) and 255) / tope.toFloat() - media[k]) / desvio[k]
        val env = OrtEnvironment.getEnvironment()
        return OrtSession.SessionOptions().use { o ->
            o.setIntraOpNumThreads(mx.digipyme.bark.audio.Modelos.nucleosRapidos); o.setCPUArenaAllocator(false)
            env.createSession(ctx.assets.open("fondo.onnx").use { it.readBytes() }, o).use { s ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(1, 3, L.toLong(), L.toLong())).use { t ->
                    s.run(mapOf(s.inputNames.first() to t), setOf(s.outputNames.first())).use { r ->
                        val b = (r[0] as OnnxTensor).floatBuffer; val m = FloatArray(L * L) { b.get(it) }; var a = Float.MAX_VALUE; var z = -Float.MAX_VALUE; for (v in m) { a = min(a, v); z = max(z, v) }
                        if (z - a < 0.05f || z < 0.3f) FloatArray(L * L) else FloatArray(L * L) { ((m[it] - a) / (z - a)) }
                    }
                }
            }
        }
    }

    /** ¿Encontró algo al frente? Con una foto lisa o un paisaje puede no haber nada que recortar. */
    fun hayAlgo(m: FloatArray) = m.count { it > 0.5f } > m.size / 200

    /**
     * La foto recortada, del tamaño original. El borde se afina con la propia foto (filtro guiado) y se le quita el color del fondo
     * que se queda pegado en el pelo y las orillas.
     */
    fun recortar(foto: Bitmap, mascara: FloatArray, lado: Int = L): Bitmap {
        val w = foto.width; val h = foto.height; val k = min(1f, 1024f / max(w, h)); val cw = max(1, (w * k).roundToInt()); val ch = max(1, (h * k).roundToInt()); val n = cw * ch
        val chica = Bitmap.createScaledBitmap(foto, cw, ch, true); val px = IntArray(n); chica.getPixels(px, 0, cw, 0, 0, cw, ch); if (chica !== foto) chica.recycle()
        val rgb = Array(3) { c -> FloatArray(n) { (px[it] shr (16 - 8 * c) and 255) / 255f } }; val g = FloatArray(n) { 0.299f * rgb[0][it] + 0.587f * rgb[1][it] + 0.114f * rgb[2][it] }
        val p = FloatArray(n) { i -> ((leer(mascara, lado, lado, (i % cw + 0.5f) * lado / cw - 0.5f, (i / cw + 0.5f) * lado / ch - 0.5f) - 0.08f) / 0.84f).coerceIn(0f, 1f) }
        val r = max(1, (max(cw, ch) / 320f).roundToInt()); fun b(x: FloatArray) = caja(x, cw, ch, r)
        val mg = b(g); val mp = b(p); val gp = b(FloatArray(n) { g[it] * p[it] }); val gg = b(FloatArray(n) { g[it] * g[it] })
        var a = FloatArray(n) { (gp[it] - mg[it] * mp[it]) / (gg[it] - mg[it] * mg[it] + 1e-4f) }; var c = FloatArray(n) { mp[it] - a[it] * mg[it] }; a = b(a); c = b(c)
        // Color del frente y del fondo cerca de cada punto del borde.
        val al = FloatArray(n) { orilla(a[it] * g[it] + c[it]) }; val pesoF = caja(al, cw, ch, 7); val pesoB = caja(FloatArray(n) { 1 - al[it] }, cw, ch, 7)
        val fr = Array(3) { q -> caja(FloatArray(n) { rgb[q][it] * al[it] }, cw, ch, 7).also { x -> for (i in x.indices) x[i] /= pesoF[i] + 1e-4f } }
        val fo = Array(3) { q -> caja(FloatArray(n) { rgb[q][it] * (1 - al[it]) }, cw, ch, 7).also { x -> for (i in x.indices) x[i] /= pesoB[i] + 1e-4f } }

        val sal = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); sal.setHasAlpha(true); val fila = IntArray(w)
        for (y in 0 until h) {
            foto.getPixels(fila, 0, w, 0, y, w, 1); val fy = (y + 0.5f) * ch / h - 0.5f
            for (x in 0 until w) {
                val z = fila[x]; val fx = (x + 0.5f) * cw / w - 0.5f; val R = (z shr 16 and 255) / 255f; val G = (z shr 8 and 255) / 255f; val B = (z and 255) / 255f
                val A = orilla(leer(a, cw, ch, fx, fy) * (0.299f * R + 0.587f * G + 0.114f * B) + leer(c, cw, ch, fx, fy))
                fila[x] = if (A <= 0.004f) 0 else if (A >= 0.98f) z or (255 shl 24) else {
                    var o = (A * 255).roundToInt() shl 24; for (q in 0..2) { val v = if (q == 0) R else if (q == 1) G else B; val F = leer(fr[q], cw, ch, fx, fy); o = o or (((F + A * (v - A * F - (1 - A) * leer(fo[q], cw, ch, fx, fy))).coerceIn(0f, 1f) * 255).roundToInt() shl (16 - 8 * q)) }; o }
            }
            sal.setPixels(fila, 0, w, 0, y, w, 1)
        }
        return sal
    }
    private fun orilla(v: Float) = ((v - 0.1f) / 0.8f).coerceIn(0f, 1f)

    /** Valor entre cuatro puntos vecinos. */
    private fun leer(m: FloatArray, w: Int, h: Int, x: Float, y: Float): Float {
        val fx = x.coerceIn(0f, w - 1f); val fy = y.coerceIn(0f, h - 1f); val a = fx.toInt(); val b = fy.toInt(); val a1 = min(a + 1, w - 1); val b1 = min(b + 1, h - 1); val u = fx - a; val v = fy - b
        return (m[b * w + a] * (1 - u) + m[b * w + a1] * u) * (1 - v) + (m[b1 * w + a] * (1 - u) + m[b1 * w + a1] * u) * v
    }

    /** Promedio de los vecinos en un cuadro de lado 2r+1, con sumas corridas: cuesta lo mismo para cualquier r. */
    fun caja(x: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val t = FloatArray(x.size); val s = FloatArray(x.size); val k = 1f / (2 * r + 1)
        for (y in 0 until h) { val o = y * w; var a = 0f; for (i in -r..r) a += x[o + i.coerceIn(0, w - 1)]; for (i in 0 until w) { t[o + i] = a * k; a += x[o + min(w - 1, i + r + 1)] - x[o + max(0, i - r)] } }
        for (i in 0 until w) { var a = 0f; for (y in -r..r) a += t[y.coerceIn(0, h - 1) * w + i]; for (y in 0 until h) { s[y * w + i] = a * k; a += t[min(h - 1, y + r + 1) * w + i] - t[max(0, y - r) * w + i] } }
        return s
    }
}
