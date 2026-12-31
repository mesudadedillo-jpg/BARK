package android.print

import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Guarda en un PDF lo que un [PrintDocumentAdapter] mandaría a la impresora, sin abrir el diálogo de imprimir.
 * Está en este paquete porque Android solo deja crear estas respuestas desde aquí.
 */
class HojasAPdf(private val hojas: PrintDocumentAdapter, private val papel: PrintAttributes) {
    /** Llamar en el hilo de la pantalla. [listo] recibe null si todo salió bien, o el motivo. */
    fun guardar(destino: File, listo: (String?) -> Unit) {
        hojas.onStart()
        hojas.onLayout(null, papel, CancellationSignal(), object : PrintDocumentAdapter.LayoutResultCallback() {
            override fun onLayoutFinished(info: PrintDocumentInfo?, cambio: Boolean) {
                val f = ParcelFileDescriptor.open(destino, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE)
                fun fin(e: String?) { runCatching { f.close() }; runCatching { hojas.onFinish() }; listo(e) }
                hojas.onWrite(arrayOf(PageRange.ALL_PAGES), f, CancellationSignal(), object : PrintDocumentAdapter.WriteResultCallback() {
                    override fun onWriteFinished(p: Array<out PageRange>?) = fin(null)
                    override fun onWriteFailed(e: CharSequence?) = fin(e?.toString() ?: "No pude hacer el PDF.")
                    override fun onWriteCancelled() = fin("Se canceló.")
                })
            }
            override fun onLayoutFailed(e: CharSequence?) = listo(e?.toString() ?: "No pude acomodar las hojas.")
            override fun onLayoutCancelled() = listo("Se canceló.")
        }, Bundle())
    }
}
