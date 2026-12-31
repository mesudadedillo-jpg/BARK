package mx.digipyme.bark.version

import org.json.JSONObject
import java.io.InputStream
import java.security.MessageDigest
import java.util.Base64

/**
 * Corta un archivo en trozos según lo que trae dentro, no según la posición: el corte cae donde aparecen dos bytes fijos.
 * Así, si una versión nueva mete algo en medio, lo de antes y lo de después se vuelve a cortar igual y no hay que bajarlo otra vez.
 * `herramientas/publicar.py` corta con las mismas reglas: si cambian aquí, cambian allá.
 */
object Trozos {
    const val MINIMO = 16 * 1024; const val MAXIMO = 512 * 1024; const val HUELLA = 12
    private const val A = 0x5A.toByte(); private const val B = 0xC3.toByte()

    fun cortar(entrada: InputStream, trozo: (inicio: Long, datos: ByteArray, desde: Int, largo: Int) -> Unit) {
        val b = ByteArray(8 * MAXIMO); var ini = 0; var fin = 0; var pos = 0L; var acabo = false
        while (true) {
            if (!acabo && fin - ini < MAXIMO) {
                System.arraycopy(b, ini, b, 0, fin - ini); fin -= ini; ini = 0
                while (fin < b.size) { val n = entrada.read(b, fin, b.size - fin); if (n < 0) { acabo = true; break }; fin += n }
            }
            if (ini == fin) return
            val tope = minOf(fin, ini + MAXIMO); var corte = tope; var i = ini + MINIMO - 1
            while (i < tope) { if (b[i] == B && b[i - 1] == A) { corte = i + 1; break }; i++ }
            trozo(pos, b, ini, corte - ini); pos += corte - ini; ini = corte
        }
    }

    /** Dónde está cada trozo en un archivo. */
    fun mapa(entrada: InputStream): Map<Huella, Long> {
        val m = HashMap<Huella, Long>(); val d = MessageDigest.getInstance("SHA-256")
        cortar(entrada) { p, b, i, n -> d.update(b, i, n); m.putIfAbsent(Huella(d.digest().copyOf(HUELLA), n), p) }
        return m
    }

    class Huella(val h: ByteArray, val largo: Int) {
        override fun equals(other: Any?) = other is Huella && other.largo == largo && other.h.contentEquals(h)
        override fun hashCode() = ((h[0].toInt() and 255) or (h[1].toInt() and 255 shl 8) or (h[2].toInt() and 255 shl 16) or (h[3].toInt() shl 24)) xor largo
    }
}

/** Lo que dice `bark.json`: qué versión hay, qué trae y de qué trozos está hecha. */
class Nueva(val nombre: String, val codigo: Long, val minimo: Int, val peso: Long, val sha: String, val novedades: List<String>, val trozos: List<Trozos.Huella>) {
    companion object {
        private val NOMBRE = Regex("\\d{1,3}(?:\\.\\d{1,3}){1,3}")
        /** Lanza si algo no cuadra: es preferible no actualizar que instalar a medias. */
        fun leer(t: String): Nueva {
            val j = JSONObject(t); val n = j.getString("version"); require(NOMBRE.matches(n))
            val l = j.getJSONArray("largos"); val h = Base64.getDecoder().decode(j.getString("huellas")); require(h.size == l.length() * Trozos.HUELLA && l.length() in 1..200_000)
            val tr = List(l.length()) { i -> Trozos.Huella(h.copyOfRange(i * Trozos.HUELLA, (i + 1) * Trozos.HUELLA), l.getInt(i).also { require(it in 1..Trozos.MAXIMO) }) }
            val peso = j.getLong("peso"); require(tr.sumOf { it.largo.toLong() } == peso)
            val sha = j.getString("sha256").lowercase(); require(Regex("[0-9a-f]{64}").matches(sha))
            val nv = j.optJSONArray("novedades"); return Nueva(n, j.getLong("codigo"), j.optInt("minimo", 28), peso, sha, List(nv?.length() ?: 0) { nv!!.getString(it).take(300) }.take(12), tr)
        }
    }
}

/** De dónde sale cada parte de la versión nueva: de la que ya está instalada o de internet. */
class Plan(val pasos: List<Paso>) {
    /** [mio]: dónde está en mi APK, o -1 si hay que bajarlo. [nuevo]: dónde va en el nuevo. */
    class Paso(val mio: Long, val nuevo: Long, val largo: Long)
    val pedidos get() = pasos.filter { it.mio < 0 }
    val baja get() = pedidos.sumOf { it.largo }

    companion object {
        fun hacer(n: Nueva, tengo: Map<Trozos.Huella, Long>): Plan {
            val l = ArrayList<Paso>(); var p = 0L
            for (t in n.trozos) {
                val m = tengo[t] ?: -1L; val u = l.lastOrNull()
                if (u != null && (if (m < 0) u.mio < 0 else u.mio >= 0 && u.mio + u.largo == m)) l[l.size - 1] = Paso(u.mio, u.nuevo, u.largo + t.largo) else l += Paso(m, p, t.largo.toLong())
                p += t.largo
            }
            return Plan(l)
        }
    }
}
