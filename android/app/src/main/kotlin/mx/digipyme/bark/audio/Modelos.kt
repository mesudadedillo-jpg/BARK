package mx.digipyme.bark.audio

import android.content.Context
import java.io.File

/** Copia los modelos incluidos en el APK a la carpeta privada de la app (una sola vez por versión). */
object Modelos {
    private const val VERSION = "1"
    fun carpeta(ctx: Context) = File(ctx.noBackupFilesDir, "modelos")

    fun listos(ctx: Context) = File(carpeta(ctx), "listo").let { it.isFile && it.readText() == VERSION }

    @Synchronized
    fun preparar(ctx: Context, progreso: (Int) -> Unit = {}) {
        if (listos(ctx)) return
        val base = carpeta(ctx); base.mkdirs()
        val archivos = listOf("oido", "voz").flatMap { d -> (ctx.assets.list("modelos/$d") ?: emptyArray()).map { "$d/$it" } }
        check(archivos.size >= 9) { "A este APK le faltan los modelos de voz." }
        archivos.forEachIndexed { i, a ->
            val destino = File(base, a); destino.parentFile!!.mkdirs()
            val temporal = File(base, "$a.tmp")
            ctx.assets.open("modelos/$a").use { e -> temporal.outputStream().use { s -> e.copyTo(s, 1 shl 20) } }
            check(temporal.renameTo(destino)) { "No pude guardar $a." }
            progreso((i + 1) * 100 / archivos.size)
        }
        File(base, "listo").writeText(VERSION)
    }

    /** Núcleos rápidos del procesador: usar los lentos hace esperar a los rápidos. */
    val nucleosRapidos: Int by lazy {
        val f = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { n ->
            runCatching { File("/sys/devices/system/cpu/cpu$n/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull()
        }
        val tope = f.maxOrNull() ?: 0L
        val rapidos = if (tope == 0L) Runtime.getRuntime().availableProcessors() / 2 else f.count { it >= tope * 0.8 }
        rapidos.coerceIn(2, 4)
    }
}
