package mx.digipyme.bark.voz

import java.nio.ByteBuffer

/** IMA ADPCM: cuatro bits por muestra. Se descomprime al instante y no depende de ningún códec del teléfono. */
object Adpcm {
    private val PASOS = intArrayOf(7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767)
    private val INDICES = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8)

    fun abrir(datos: ByteBuffer, desde: Int, muestras: Int): FloatArray {
        val s = FloatArray(muestras); var v = 0; var k = 0
        for (i in 0 until muestras) {
            val b = datos.get(desde + (i shr 1)).toInt()
            val c = if (i and 1 == 0) b and 15 else (b shr 4) and 15
            v = siguiente(v, k, c); k = (k + INDICES[c and 7]).coerceIn(0, 88)
            s[i] = v / 32768f
        }
        return s
    }

    fun cerrar(s: FloatArray): ByteArray {
        val r = ByteArray((s.size + 1) / 2); var v = 0; var k = 0
        for (i in s.indices) {
            var d = (s[i] * 32767f).toInt().coerceIn(-32768, 32767) - v
            var c = 0; val p = PASOS[k]
            if (d < 0) { c = 8; d = -d }
            if (d >= p) { c = c or 4; d -= p }
            if (d >= p shr 1) { c = c or 2; d -= p shr 1 }
            if (d >= p shr 2) c = c or 1
            v = siguiente(v, k, c); k = (k + INDICES[c and 7]).coerceIn(0, 88)
            r[i shr 1] = (r[i shr 1].toInt() or (if (i and 1 == 0) c else c shl 4)).toByte()
        }
        return r
    }

    private fun siguiente(v: Int, k: Int, c: Int): Int {
        val p = PASOS[k]; var d = p shr 3
        if (c and 4 != 0) d += p
        if (c and 2 != 0) d += p shr 1
        if (c and 1 != 0) d += p shr 2
        return (if (c and 8 != 0) v - d else v + d).coerceIn(-32768, 32767)
    }

    /** De 22 050 a 44 100 Hz, con un filtro corto. */
    fun doble(s: FloatArray): FloatArray {
        fun x(i: Int) = if (i < 0 || i >= s.size) 0f else s[i]
        return FloatArray(s.size * 2) { val i = it shr 1; if (it and 1 == 0) s[i] else (9f * (x(i) + x(i + 1)) - x(i - 1) - x(i + 2)) / 16f }
    }

    /** De 44 100 a 22 050 Hz. */
    fun mitad(s: FloatArray): FloatArray {
        fun x(i: Int) = if (i < 0 || i >= s.size) 0f else s[i]
        return FloatArray(s.size / 2) { val i = it * 2; 0.5f * x(i) + 0.28125f * (x(i - 1) + x(i + 1)) - 0.03125f * (x(i - 3) + x(i + 3)) }
    }

    fun aCuarentaYCuatro(s: FloatArray, hz: Int): FloatArray = when (hz) {
        44100 -> s
        22050 -> doble(s)
        else -> { val r = hz / 44100.0; FloatArray((s.size / r).toInt()) { val p = it * r; val i = p.toInt(); val f = (p - i).toFloat(); val a = s[i.coerceAtMost(s.size - 1)]; a + (s[(i + 1).coerceAtMost(s.size - 1)] - a) * f } }
    }
}
