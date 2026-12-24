package mx.digipyme.bark.musica

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.Pantallas
import kotlin.concurrent.thread

/** Elegir un video (o recibirlo con «Compartir») y guardar su audio en Música/Bark. */
class AudioActivity : Activity() {
    private var video: Uri? = null
    @Volatile private var vuelta = 0

    override fun onCreate(b: Bundle?) { super.onCreate(b); recibir(intent, b == null) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); recibir(i, true) }
    override fun onStart() { super.onStart(); Pantallas.entra() }
    override fun onStop() { super.onStop(); Pantallas.sale() }
    override fun onDestroy() { vuelta++; super.onDestroy() }

    @Suppress("DEPRECATION") private fun recibir(i: Intent, nuevo: Boolean) {
        video = if (i.action == Intent.ACTION_SEND) i.getParcelableExtra(Intent.EXTRA_STREAM) else i.data; armar()
        if (video == null && nuevo && i.getBooleanExtra("elegir", false)) elegir()
    }
    @Suppress("DEPRECATION") private fun elegir() { runCatching { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE), 1) } }
    @Deprecated("Deprecated in Java") override fun onActivityResult(q: Int, r: Int, d: Intent?) { @Suppress("DEPRECATION") super.onActivityResult(q, r, d); if (q == 1 && r == RESULT_OK && d?.data != null) { video = d.data; armar() } }

    private fun armar() {
        val mia = ++vuelta
        val c = Hud.columna(this).apply { setPadding(dp(16), dp(4), dp(16), dp(32)) }
        setContentView(Hud.columna(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true
            addView(Hud.fila(context).apply { setPadding(dp(16), dp(12), dp(16), dp(8)); addView(Hud.texto(context, "AUDIO DE UN VIDEO", 20f, Hud.LINEA, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.boton(context, "Listo") { finish() }) })
            addView(ScrollView(context).apply { addView(c) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)) })
        val v = video
        if (v == null) { c.addView(Hud.panel(this, "Elige un video").apply {
            agregar(Hud.texto(context, "Saco el audio de un video que ya esté en tu teléfono y lo guardo en Música, carpeta Bark. El video no se toca y nada sale de aquí.", 14f, Hud.SUAVE)); agregar(Hud.boton(context, "Elegir video", Hud.VERDE) { elegir() }, 10, WRAP_CONTENT) }); return }
        val p = Hud.panel(this, "Tu video"); c.addView(p); val info = Hud.texto(this, "Revisando…", 14f, Hud.SUAVE); p.agregar(info)
        thread {
            val i = runCatching { AudioDeVideo(this).info(v) }
            runOnUiThread { if (mia == vuelta && !isDestroyed) i.onSuccess { listo(p, info, v, it, mia) }.onFailure { info.text = "No pude abrir ese video."; p.agregar(Hud.boton(this, "Elegir otro") { elegir() }, 10, WRAP_CONTENT) } }
        }
    }

    private fun listo(p: LinearLayout, info: TextView, v: Uri, i: AudioDeVideo.Info, mia: Int) {
        info.text = if (i.conAudio) "${i.nombre} · ${tiempo(i.duracion)}" else "Ese video no tiene audio."
        if (!i.conAudio) { p.agregar(Hud.boton(this, "Elegir otro") { elegir() }, 10, WRAP_CONTENT); return }
        val n = EditText(this).apply { setText(i.nombre); setTextColor(Hud.TEXTO); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; hint = "Nombre"; setHintTextColor(Hud.TENUE); contentDescription = "Nombre del audio" }
        p.agregar(n, 8)
        val barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = android.view.View.GONE }; p.agregar(barra, 8)
        val dice = Hud.texto(this, "Lo guardo como M4A, que es el formato que ya trae el video: suena igual y lo abre casi todo. A MP3 habría que convertirlo y perdería calidad.", 13f, Hud.SUAVE); p.agregar(dice, 8)
        lateinit var b: android.widget.Button
        b = Hud.boton(this, "Guardar el audio", Hud.VERDE) {
            if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 2); return@boton }
            b.isEnabled = false; b.alpha = 0.4f; barra.visibility = android.view.View.VISIBLE; val nombre = n.text.toString()
            thread {
                val r = runCatching { AudioDeVideo(this).sacar(v, nombre, { mia == vuelta }) { a -> runOnUiThread { barra.progress = a } } }
                runOnUiThread { if (mia == vuelta && !isDestroyed) {
                    barra.visibility = android.view.View.GONE
                    r.onSuccess { x -> dice.setTextColor(Hud.VERDE); dice.text = "Listo: ${x.nombre}.${x.ext} está en Música, carpeta Bark."; b.visibility = android.view.View.GONE
                        p.agregar(Hud.boton(this, "Verlo en mi música", Hud.VERDE) { startActivity(Intent(this, MusicaActivity::class.java).putExtra("ver", "recientes")) }, 10, WRAP_CONTENT); p.agregar(Hud.boton(this, "Sacar otro") { elegir() }, 8, WRAP_CONTENT) }
                        .onFailure { b.isEnabled = true; b.alpha = 1f; dice.setTextColor(Hud.AMBAR); dice.text = if (it is AudioDeVideo.SinAudio) it.message else "No pude sacar el audio de ese video. Puede que el teléfono no reconozca su formato o que falte espacio." }
                } }
            }
        }
        p.agregar(b, 10, WRAP_CONTENT)
    }
    companion object { fun tiempo(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) } }
}
