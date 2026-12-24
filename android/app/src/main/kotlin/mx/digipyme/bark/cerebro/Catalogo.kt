package mx.digipyme.bark.cerebro

import mx.digipyme.bark.sistema
import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest

/** Modelos de lenguaje que se pueden bajar una sola vez. Después, Bark conversa sin internet. */
object Catalogo {
    data class Modelo(val clave: String, val nombre: String, val descripcion: String, val url: String, val sha256: String, val mb: Int, val ramMinimaGb: Int) {
        val archivo get() = "$clave.gguf"
    }

    private const val HF = "https://huggingface.co"
    val TODOS = listOf(
        Modelo("qwen3-1.7b", "Qwen3 1.7B · el mismo de la PC", "El que mejor salió en mis pruebas para un teléfono de 8 GB.",
            "$HF/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf", "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897", 1110, 5),
        Modelo("qwen3.5-0.8b", "Qwen3.5 0.8B · ligero", "El doble de rápido, pero casi no razona. Solo si te falta espacio o memoria.",
            "$HF/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf", "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517", 533, 3),
        Modelo("qwen3.5-2b", "Qwen3.5 2B · alternativa", "Explica con más detalle, pero confunde más las órdenes.",
            "$HF/unsloth/Qwen3.5-2B-GGUF/resolve/main/Qwen3.5-2B-Q4_K_M.gguf", "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223", 1280, 6),
    )

    fun ramGb(ctx: Context): Int {
        val i = ActivityManager.MemoryInfo(); ctx.sistema<ActivityManager>().getMemoryInfo(i)
        return Math.round(i.totalMem / 1e9 / 0.93).toInt() // el sistema reserva una parte; la RAM virtual no cuenta
    }

    fun recomendado(ctx: Context): Modelo = ramGb(ctx).let { r -> porClave(if (r >= 5) "qwen3-1.7b" else "qwen3.5-0.8b")!! }

    fun carpeta(ctx: Context): File? = ctx.getExternalFilesDir("modelos")
    fun archivo(ctx: Context, m: Modelo) = File(carpeta(ctx), m.archivo)
    fun descargado(ctx: Context, m: Modelo) = File(carpeta(ctx), m.archivo + ".ok").isFile && archivo(ctx, m).isFile
    fun porClave(k: String) = TODOS.firstOrNull { it.clave == k }

    /** Usa el gestor de descargas de Android: sigue si cierras la app y continúa si se corta la red. */
    fun descargar(ctx: Context, m: Modelo, soloWifi: Boolean): Long {
        borrar(ctx, m)
        val libre = (carpeta(ctx) ?: throw IllegalStateException("No hay almacenamiento disponible.")).usableSpace / 1_000_000
        check(libre > m.mb + 500) { "Falta espacio: se necesitan ${m.mb + 500} MB y hay $libre MB libres." }
        val p = DownloadManager.Request(Uri.parse(m.url)).setTitle("Cerebro de Bark: ${m.nombre}").setDescription("${m.mb} MB, una sola vez")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setAllowedOverMetered(!soloWifi).setDestinationInExternalFilesDir(ctx, "modelos", m.archivo + ".parte")
        return ctx.sistema<DownloadManager>().enqueue(p)
    }

    data class Avance(val estado: Int, val porcentaje: Int, val motivo: Int)

    fun avance(ctx: Context, id: Long): Avance? = ctx.sistema<DownloadManager>().query(DownloadManager.Query().setFilterById(id))?.use { c ->
        if (!c.moveToFirst()) return null
        fun n(k: String) = c.getLong(c.getColumnIndexOrThrow(k))
        val total = n(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        Avance(n(DownloadManager.COLUMN_STATUS).toInt(), if (total > 0) (n(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR) * 100 / total).toInt() else 0, n(DownloadManager.COLUMN_REASON).toInt())
    }

    /** Comprueba que el archivo sea exactamente el publicado antes de usarlo. */
    @Synchronized fun verificar(ctx: Context, m: Modelo): Boolean {
        val parte = File(carpeta(ctx), m.archivo + ".parte")
        if (!parte.isFile) return descargado(ctx, m)
        val h = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 20)
        parte.inputStream().use { e -> while (true) { val n = e.read(b); if (n < 0) break; h.update(b, 0, n) } }
        if (h.digest().joinToString("") { "%02x".format(it) } != m.sha256) { parte.delete(); return false }
        if (!parte.renameTo(archivo(ctx, m))) return false
        File(carpeta(ctx), m.archivo + ".ok").writeText(m.sha256)
        return true
    }

    fun borrar(ctx: Context, m: Modelo) { for (s in listOf("", ".ok", ".parte")) File(carpeta(ctx), m.archivo + s).delete() }
}
