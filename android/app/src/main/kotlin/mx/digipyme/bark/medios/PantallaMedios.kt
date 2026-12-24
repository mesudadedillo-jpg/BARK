package mx.digipyme.bark.medios

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import mx.digipyme.bark.sistema
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.Pantallas

/** Lo que comparten las pantallas de audio, video y fotos: encabezado, elegir archivos, permisos y enterarse del avance. */
abstract class PantallaMedios : Activity(), Tareas.Oyente {
    private var alElegir: ((List<Uri>) -> Unit)? = null; private var alPermitir: ((Boolean) -> Unit)? = null

    override fun onStart() { super.onStart(); Pantallas.entra(); ServicioMedios.reponer(this); Tareas.agregar(this) }
    override fun onStop() { Tareas.quitar(this); Pantallas.sale(); super.onStop() }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i) }
    override fun cambio() = Unit

    protected fun encabezado(t: String, vararg botones: View) = Hud.fila(this).apply {
        setPadding(dp(16), dp(10), dp(12), dp(8)); addView(Hud.texto(context, t.uppercase(), 18f, Hud.LINEA, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }); botones.forEachIndexed { i, b -> addView(b, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { if (i > 0) marginStart = dp(8) }) }
    }
    protected fun raiz() = Hud.columna(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true }
    protected fun corredizo(c: View) = ScrollView(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true; isFillViewport = true; addView(c) }
    /** Botones parejos en renglones, para que en una pantalla angosta no se salgan. */
    protected fun rejilla(botones: List<View>, porFila: Int = 2) = Hud.columna(this).apply {
        botones.chunked(porFila).forEachIndexed { i, f -> addView(Hud.fila(context).apply { f.forEachIndexed { k, b -> addView(b, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { if (k > 0) marginStart = dp(8) }) }; repeat(porFila - f.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(8) }) } }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (i > 0) topMargin = dp(8) }) }
    }
    protected fun barra() = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progressTintList = android.content.res.ColorStateList.valueOf(Hud.LINEA); indeterminateTintList = progressTintList; minimumHeight = dp(8) }
    /** Un botón que se queda marcado: la opción elegida. */
    protected fun opcion(t: String, elegida: Boolean, alTocar: () -> Unit) = Hud.boton(this, t, if (elegida) Hud.VERDE else Hud.LINEA_SUAVE, alTocar).apply { isSelected = elegida; if (elegida) contentDescription = "$t, elegido"; setPadding(dp(8), dp(8), dp(8), dp(8)) }
    protected fun campo(t: String, pista: String = "") = android.widget.EditText(this).apply { setText(t); hint = pista; setHintTextColor(Hud.TENUE); setTextColor(Hud.TEXTO); textSize = 16f; background = Hud.Bisel(Hud.PANEL, Hud.BORDE, dp(1f), false); setPadding(dp(12), dp(10), dp(12), dp(10)) }

    fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    protected fun copiar(t: String) { sistema<ClipboardManager>().setPrimaryClip(ClipData.newPlainText("Bark", t)); if (Build.VERSION.SDK_INT < 33) aviso("Copiado") }
    protected fun sinTeclado() { currentFocus?.let { sistema<InputMethodManager>().hideSoftInputFromWindow(it.windowToken, 0); it.clearFocus() } }
    /** Corre algo que puede fallar con un mensaje para la persona. */
    protected inline fun intentar(f: () -> Unit) { try { f() } catch (e: NoSePuede) { aviso(e.message!!) } }

    /** El selector de Android: no necesita permiso para ver tus archivos, solo entrega lo que tocas. */
    protected fun elegir(mime: Array<String>, varias: Boolean = false, listo: (List<Uri>) -> Unit) {
        alElegir = listo
        val i = if (Build.VERSION.SDK_INT >= 33 && mime.all { it.startsWith("image/") || it.startsWith("video/") }) Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType(mime.singleOrNull() ?: "*/*").apply { if (varias) putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX, minOf(100, android.provider.MediaStore.getPickImagesMaxLimit())) }
        else Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime.singleOrNull() ?: "*/*").putExtra(Intent.EXTRA_MIME_TYPES, mime).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, varias)
        try { @Suppress("DEPRECATION") startActivityForResult(i, 1) } catch (e: android.content.ActivityNotFoundException) { aviso("Tu teléfono no tiene con qué elegir archivos.") }
    }
    @Deprecated("Deprecated in Java") override fun onActivityResult(q: Int, r: Int, d: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(q, r, d); if (q != 1 || r != RESULT_OK || d == null) return
        val l = d.clipData?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } } ?: listOfNotNull(d.data); l.forEach { Archivos.conservar(this, it) }
        if (l.isNotEmpty()) alElegir?.invoke(l)
    }

    protected fun conPermiso(t: Archivos.Tipo, listo: (Boolean) -> Unit) = conPermiso(Archivos.permisos(t), { Archivos.puede(this, t) }, listo)
    protected fun conPermiso(p: Array<String>, puede: () -> Boolean, listo: (Boolean) -> Unit) { if (puede()) listo(true) else { alPermitir = { listo(puede()) }; requestPermissions(p, 2) } }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { super.onRequestPermissionsResult(c, p, r); alPermitir?.also { alPermitir = null }?.invoke(true) }

    protected fun preguntar(t: String, si: String, hacer: () -> Unit) { android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setMessage(t).setPositiveButton(si) { _, _ -> hacer() }.setNegativeButton("No", null).show() }
    protected fun mostrar(v: View) { setContentView(v) }
    protected fun TextView.poner(t: String) { if (text.toString() != t) text = t; visibility = if (t.isEmpty()) View.GONE else View.VISIBLE }
}
