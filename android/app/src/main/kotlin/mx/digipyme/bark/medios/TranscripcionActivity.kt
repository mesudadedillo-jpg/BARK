package mx.digipyme.bark.medios

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.dp
import java.io.File

/** Lo que se dijo, por párrafos: se oye desde donde toques, se corrige, se copia, se comparte y se guarda. */
class TranscripcionActivity : PantallaMedios() {
    private var p: Proyecto? = null; private var bloques: List<Bloque> = emptyList(); private var cuantas = -1; private var sonando = -1
    private lateinit var lista: ListView; private lateinit var estado: TextView; private lateinit var barra: ProgressBar; private lateinit var parar: View; private lateinit var acciones: View; private lateinit var audio: View; private lateinit var tocar: TextView; private lateinit var linea: SeekBar; private lateinit var titulo: TextView
    private var musica: MediaPlayer? = null; private val reloj = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) { super.onCreate(b); abrir() }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); soltar(); abrir() }
    override fun onStop() { musica?.takeIf { it.isPlaying }?.pause(); super.onStop() }
    override fun onDestroy() { soltar(); super.onDestroy() }
    private fun soltar() { reloj.removeCallbacksAndMessages(null); musica?.release(); musica = null }

    private fun abrir() {
        val x = Proyecto.abrir(this, intent.getStringExtra("id").orEmpty()); if (x == null) { aviso("Esa transcripción ya no está."); finish(); return }; p = x; cuantas = -1; bloques = emptyList()
        val c = raiz(); val e = encabezado(x.titulo, Hud.boton(this, "Listo") { finish() }); titulo = e.getChildAt(0) as TextView; titulo.setOnClickListener { renombrar() }; titulo.contentDescription = "${x.titulo}. Toca para cambiar el nombre"; c.addView(e)
        estado = Hud.texto(this, "", 14f, Hud.SUAVE).apply { setPadding(dp(16), 0, dp(16), dp(6)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }; c.addView(estado)
        barra = barra(); c.addView(barra, LinearLayout.LayoutParams(MATCH_PARENT, dp(10)).apply { setMargins(dp(16), 0, dp(16), dp(6)) })
        parar = Hud.boton(this, "Cancelar", Hud.ROSA) { val t = Tareas.de(x); if (t != null) Tareas.cancelar(t) else intentar { Tareas.transcribir(this, x) }; cuantas = -1; cambio() }; c.addView(parar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), 0, dp(16), dp(6)) })
        lista = ListView(this).apply { divider = null; adapter = adaptador; clipToPadding = false; setPadding(0, 0, 0, dp(12)); setOnItemClickListener { _, _, i, _ -> corregir(i) } }; c.addView(lista, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        tocar = Hud.boton(this, "▶") { sonar() }.apply { contentDescription = "Oír" }; linea = SeekBar(this).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(Hud.LINEA); thumbTintList = progressTintList; contentDescription = "Avance del audio"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) { if (u) reproductor()?.let { it.seekTo((it.duration.toLong() * v / 1000).toInt()); marcar() } }; override fun onStartTrackingTouch(s: SeekBar?) = Unit; override fun onStopTrackingTouch(s: SeekBar?) = Unit }) }
        audio = Hud.fila(this).apply { setPadding(dp(16), dp(4), dp(16), dp(4)); addView(tocar); addView(linea, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }; c.addView(audio)
        acciones = rejilla(listOf(Hud.boton(this, "Copiar") { copiar(x.texto) }, Hud.boton(this, "Compartir") { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, x.titulo).putExtra(Intent.EXTRA_TEXT, x.texto), null)) }, Hud.boton(this, "Guardar", Hud.VERDE) { guardar() }) + if (x.esVideo) listOf(Hud.boton(this, "Subtítulos") { startActivity(SubtitulosActivity.de(this, x)) }) else emptyList(), if (x.esVideo) 2 else 3).apply { setPadding(dp(16), dp(4), dp(16), dp(14)) }; c.addView(acciones)
        mostrar(c); cambio()
    }

    override fun cambio() {
        val x = p ?: return; val t = Tareas.de(x)
        if (x.palabras.size != cuantas || x.parrafos != null && bloques !== x.parrafos) { val abajo = cuantas > 0 && lista.lastVisiblePosition >= bloques.size - 2 && t != null; cuantas = x.palabras.size; bloques = x.leer(); adaptador.notifyDataSetChanged(); if (abajo) lista.setSelection(bloques.size - 1) }
        barra.visibility = if (t != null) View.VISIBLE else View.GONE; barra.isIndeterminate = t != null && t.avance == 0; barra.progress = t?.avance ?: 0
        parar.visibility = if (x.listo) View.GONE else View.VISIBLE; (parar as TextView).text = if (t != null) "Cancelar" else if (x.hechoMs > 0) "Seguir donde me quedé" else "Intentar otra vez"
        val hay = bloques.isNotEmpty(); acciones.visibility = if (hay) View.VISIBLE else View.GONE; audio.visibility = if (hay) View.VISIBLE else View.GONE
        estado.poner(when {
            t != null && t.avance == 0 -> "Preparando el audio…"
            t != null -> "${Subtitulos.minuto(x.hechoMs)} de ${Subtitulos.minuto(x.duracionMs)}" + ". " + t.falta + " Puedes salir, yo sigo."
            x.falla.isNotEmpty() -> x.falla
            !x.listo -> "Voy en ${Subtitulos.minuto(x.hechoMs)} de ${Subtitulos.minuto(x.duracionMs)}."
            !hay -> "No oí a nadie hablando en ese audio."
            else -> "Toca un párrafo para corregirlo, o su minuto para oírlo. Los nombres propios son lo que más se me escapa."
        })
    }

    private val adaptador = object : BaseAdapter() {
        override fun getCount() = bloques.size; override fun getItem(i: Int) = bloques[i]; override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, g: ViewGroup): View {
            val f = v as? LinearLayout ?: Hud.fila(this@TranscripcionActivity).apply { gravity = Gravity.TOP; setPadding(dp(8), dp(4), dp(16), dp(4)); addView(Hud.texto(context, "", 13f, Hud.LINEA, true).apply { minWidth = dp(64); minHeight = dp(48); gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(4), dp(10), dp(4), dp(8)) }); addView(Hud.texto(context, "", 17f).apply { setPadding(dp(4), dp(8), 0, dp(8)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS }
            val b = bloques[i]; (f.getChildAt(0) as TextView).apply { text = Subtitulos.minuto(b.desde); contentDescription = "Oír desde ${Subtitulos.minuto(b.desde)}"; setOnClickListener { sonar(b.desde) } }; (f.getChildAt(1) as TextView).apply { text = b.texto; setTextColor(if (i == sonando) Hud.ACENTO else Hud.TEXTO) }; return f
        }
    }

    private fun corregir(i: Int) {
        val x = p ?: return; if (!x.listo) { aviso("Cuando termine lo puedes corregir."); return }
        val e = campo(bloques[i].texto).apply { minLines = 4; gravity = Gravity.TOP; setSelection(text.length) }; val a = bloques[i]
        fun fijar(l: List<Bloque>) { x.parrafos = l; bloques = l; if (x.letreros != null) aviso("Los subtítulos de este video ya estaban hechos: corrígelos aparte."); x.guardar(); adaptador.notifyDataSetChanged() }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(Subtitulos.minuto(a.desde)).setView(android.widget.FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) })
            .setPositiveButton("Guardar") { _, _ -> val t = e.text.toString().trim(); if (t.isEmpty()) fijar(bloques.filterIndexed { k, _ -> k != i }) else if (t != a.texto) fijar(bloques.toMutableList().also { it[i] = a.copy(texto = t) }) }.setNegativeButton("Cancelar", null)
            .apply { if (i > 0) setNeutralButton("Unir al anterior") { _, _ -> val z = bloques[i - 1]; val t = e.text.toString().trim(); fijar(bloques.toMutableList().also { it.removeAt(i); it[i - 1] = Bloque(z.desde, a.hasta, "${z.texto} $t", if (t == a.texto && z.inicios.isNotEmpty() && a.inicios.isNotEmpty()) z.inicios + a.inicios else LongArray(0)) }) } }.show()
    }
    private fun renombrar() { val x = p ?: return; val e = campo(x.titulo); android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Nombre").setView(android.widget.FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) }).setPositiveButton("Guardar") { _, _ -> val t = e.text.toString().trim().replace('/', '-').take(80); if (t.isNotEmpty()) { x.titulo = t; x.guardar(); titulo.text = t.uppercase() } }.setNegativeButton("Cancelar", null).show() }

    private fun guardar() {
        val x = p ?: return; val propia = x.origen.scheme == "file" && x.origen.path!!.endsWith("grabacion.aac"); val o = listOf("Texto", "Texto con los minutos", "Subtítulos (SRT)") + if (propia) listOf("La grabación") else emptyList()
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("¿Qué guardo?").setItems(o.toTypedArray()) { _, k -> try {
            val g = when (k) {
                0 -> Archivos.guardar(this, "${x.titulo}.txt", "text/plain") { it.write(x.texto.toByteArray()) }
                1 -> Archivos.guardar(this, "${x.titulo} (con minutos).txt", "text/plain") { s -> s.write(x.leer().joinToString("\n\n") { "[${Subtitulos.minuto(it.desde)}] ${it.texto}" }.toByteArray()) }
                2 -> Archivos.guardar(this, "${x.titulo}.srt", "application/x-subrip") { it.write(Subtitulos.srt(x.subtitulos()).toByteArray()) }
                else -> Archivos.guardar(this, "${x.titulo}.aac", "audio/aac") { s -> File(x.origen.path!!).inputStream().use { it.copyTo(s) } }
            }
            aviso("Guardado en ${g.donde}: ${g.nombre}") } catch (e: Exception) { aviso((e as? NoSePuede)?.message ?: "No pude guardarlo.") } }.show()
    }

    // ------------------------------------------------------------ oír
    private fun reproductor(): MediaPlayer? = musica ?: try { MediaPlayer().apply { setDataSource(this@TranscripcionActivity, p!!.origen); prepare(); setOnCompletionListener { marcar() } }.also { musica = it } } catch (e: Exception) { aviso("Ya no puedo abrir el audio original, pero el texto sigue aquí."); null }
    private fun sonar(desde: Long = -1) { val m = reproductor() ?: return; if (desde >= 0) { m.seekTo(desde.toInt()); m.start() } else if (m.isPlaying) m.pause() else m.start(); marcar() }
    private fun marcar() {
        val m = musica ?: return; reloj.removeCallbacksAndMessages(null); val ms = m.currentPosition.toLong(); tocar.text = if (m.isPlaying) "❚❚" else "▶"; tocar.contentDescription = if (m.isPlaying) "Pausar" else "Oír"; if (m.duration > 0) linea.progress = (ms * 1000 / m.duration).toInt()
        val s = bloques.indexOfLast { it.desde <= ms + 50 }; if (s != sonando) { sonando = s; adaptador.notifyDataSetChanged(); if (m.isPlaying && s >= 0 && s !in lista.firstVisiblePosition..lista.lastVisiblePosition) lista.smoothScrollToPosition(s) }
        if (m.isPlaying) reloj.postDelayed({ marcar() }, 200)
    }

    companion object { fun de(ctx: Context, p: Proyecto): Intent = Intent(ctx, TranscripcionActivity::class.java).putExtra("id", p.id) }
}
