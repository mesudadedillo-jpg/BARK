package mx.digipyme.bark.medios

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import kotlin.math.max
import kotlin.math.min

/** Corregir los subtítulos viendo el video, elegir cómo se ven y sacar el SRT o el video con ellos puestos. */
class SubtitulosActivity : PantallaMedios(), TextureView.SurfaceTextureListener {
    private var p: Proyecto? = null; private var letreros: List<Bloque> = emptyList(); private var pintor: Pintor? = null; private var actual = -1; private var enEstilo = false; private var guardado: Archivos.Guardado? = null; private var viejo: Trabajo? = null
    private var video: MediaPlayer? = null; private var superficie: Surface? = null; private var tw = 16; private var th = 9; private val reloj = Handler(Looper.getMainLooper())
    private lateinit var pantalla: TextureView; private lateinit var letras: Letras; private lateinit var marco: FrameLayout; private lateinit var lista: ListView; private lateinit var panel: LinearLayout; private lateinit var estado: TextView; private lateinit var barra: ProgressBar; private lateinit var tocar: TextView; private lateinit var linea: SeekBar; private lateinit var abajo: LinearLayout; private lateinit var controles: View

    /** Los subtítulos sobre el video, con el mismo dibujo que llevará el archivo final. */
    private inner class Letras(c: Context) : View(c) { override fun onDraw(c: Canvas) { pintor?.pintar(c, width, height, ahora()) } }
    private fun ahora() = video?.let { runCatching { it.currentPosition.toLong() }.getOrNull() } ?: 0L

    override fun onCreate(b: Bundle?) { super.onCreate(b); abrir() }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); soltar(); abrir() }
    override fun onStop() { pausar(); super.onStop() }
    override fun onDestroy() { soltar(); super.onDestroy() }
    private fun soltar() { reloj.removeCallbacksAndMessages(null); video?.release(); video = null }

    private fun abrir() {
        val x = Proyecto.abrir(this, intent.getStringExtra("id").orEmpty()); if (x == null) { aviso("Ese video ya no está en Bark."); finish(); return }; p = x; letreros = emptyList(); pintor = null; actual = -1; guardado = null
        val c = raiz(); c.addView(encabezado(x.titulo, Hud.boton(this, "Listo") { finish() }))
        pantalla = TextureView(this).apply { surfaceTextureListener = this@SubtitulosActivity; setOnClickListener { sonar() }; contentDescription = "Video. Toca para reproducir o pausar" }; letras = Letras(this)
        marco = object : FrameLayout(this) { override fun onMeasure(a: Int, b: Int) { val w = MeasureSpec.getSize(a); val h = MeasureSpec.getSize(b); val k = min(w.toFloat() / tw, h.toFloat() / th); val e = MeasureSpec.makeMeasureSpec((tw * k).toInt(), MeasureSpec.EXACTLY); val f = MeasureSpec.makeMeasureSpec((th * k).toInt(), MeasureSpec.EXACTLY); for (i in 0 until childCount) getChildAt(i).measure(e, f); setMeasuredDimension(w, h) } }
        for (v in listOf(pantalla, letras)) marco.addView(v, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER)); marco.setBackgroundColor(0xFF000000.toInt()); c.addView(marco, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        tocar = Hud.boton(this, "▶") { sonar() }.apply { contentDescription = "Reproducir" }; linea = SeekBar(this).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(Hud.LINEA); thumbTintList = progressTintList; contentDescription = "Avance del video"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) { if (u) video?.let { ir(it.duration.toLong() * v / 1000) } }; override fun onStartTrackingTouch(s: SeekBar?) = Unit; override fun onStopTrackingTouch(s: SeekBar?) = Unit }) }
        controles = Hud.fila(this).apply { setPadding(dp(12), dp(4), dp(12), 0); addView(tocar); addView(linea, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }; c.addView(controles)
        estado = Hud.texto(this, "", 14f, Hud.SUAVE).apply { setPadding(dp(16), dp(4), dp(16), dp(4)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }; c.addView(estado); barra = barra(); c.addView(barra, LinearLayout.LayoutParams(MATCH_PARENT, dp(10)).apply { setMargins(dp(16), 0, dp(16), dp(6)) })
        lista = ListView(this).apply { divider = null; adapter = adaptador; setOnItemClickListener { _, _, i, _ -> pausar(); ir(letreros[i].desde + 1); corregir(i) } }; panel = Hud.columna(this).apply { setPadding(dp(16), 0, dp(16), dp(8)) }
        c.addView(FrameLayout(this).apply { addView(lista); addView(android.widget.ScrollView(context).apply { addView(panel) }) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        abajo = Hud.columna(this).apply { setPadding(dp(16), dp(6), dp(16), dp(14)) }; c.addView(abajo); mostrar(c); viejo = null; armarAbajo(); cambio()
    }

    override fun cambio() {
        val x = p ?: return; val t = Tareas.de(x) ?: Tareas.quemando(x)
        if (x.listo && letreros.isEmpty() && x.palabras.isNotEmpty()) { letreros = x.subtitulos(); if (x.letreros == null) { x.letreros = letreros; x.guardar() }; repintar() }
        (Tareas.ultimo as? Trabajo.Quemar)?.takeIf { it.p === x }?.let { guardado = it.hecho }
        if (viejo !== t) { viejo = t; armarAbajo() }
        barra.visibility = if (t != null) View.VISIBLE else View.GONE; barra.isIndeterminate = t != null && t.avance == 0; barra.progress = t?.avance ?: 0
        controles.visibility = if (x.listo) View.VISIBLE else View.GONE
        val falta = t?.falta?.ifEmpty { null }?.let { " $it" }.orEmpty(); val u = Tareas.ultimo
        estado.poner(when {
            t is Trabajo.Quemar -> "Haciendo el video: ${t.avance} %.$falta Puedes salir, yo sigo."
            t != null -> "Oyendo el video: ${t.avance} %.$falta Puedes salir, yo sigo."
            u is Trabajo.Quemar && u.p === x && u.falla != null -> u.falla!!
            guardado != null -> "Listo: ${guardado!!.nombre}, en la carpeta Bark de tus videos."
            x.falla.isNotEmpty() -> x.falla; !x.listo -> "Me quedé en ${Subtitulos.minuto(x.hechoMs)}."
            x.palabras.isEmpty() -> "No oí a nadie hablando en ese video. Puedes escribir los subtítulos tú."
            enEstilo -> ""; else -> "Toca un subtítulo para corregir el texto o el tiempo."
        })
    }

    private fun armarAbajo() {
        val x = p ?: return; abajo.removeAllViews(); val t = Tareas.de(x) ?: Tareas.quemando(x); lista.visibility = if (enEstilo) View.GONE else View.VISIBLE; (panel.parent as View).visibility = if (enEstilo) View.VISIBLE else View.GONE
        if (t != null) { abajo.addView(Hud.boton(this, "Cancelar", Hud.ROSA) { Tareas.cancelar(t); cambio() }); return }
        if (!x.listo) { abajo.addView(Hud.boton(this, if (x.hechoMs > 0) "Seguir donde me quedé" else "Intentar otra vez") { intentar { Tareas.transcribir(this, x, true) }; cambio() }); return }
        val g = guardado
        abajo.addView(rejilla(listOf(Hud.boton(this, if (enEstilo) "Ver el texto" else "Cómo se ven") { enEstilo = !enEstilo; if (enEstilo) armarEstilo(); armarAbajo(); cambio() }, Hud.boton(this, "Agregar uno") { agregarUno() }, Hud.boton(this, "Guardar SRT") { srt() },
            Hud.boton(this, if (g == null) "Hacer el video" else "Compartir video", Hud.VERDE) { if (g == null) quemar() else startActivity(Archivos.compartir(listOf(g.uri), "video/mp4")) })))
        if (g != null) abajo.agregar(rejilla(listOf(Hud.boton(this, "Ver el video") { runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(g.uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { aviso("Está en tu galería, en la carpeta Bark.") } }, Hud.boton(this, "Hacerlo otra vez") { quemar() })), 8)
    }

    private fun armarEstilo() {
        val x = p ?: return; panel.removeAllViews()
        fun fijar(e: Estilo) {
            val otraMedida = e.medida(x.parado) != x.estilo.medida(x.parado); x.estilo = e
            // Al cambiar entre frases y palabras sueltas se vuelven a partir, con lo que ya corregiste.
            if (otraMedida) { letreros = Subtitulos.partir(letreros.flatMap { it.palabras() }, e.medida(x.parado)); x.letreros = letreros }
            guardado = null; if (Tareas.ultimo is Trabajo.Quemar) Tareas.olvidarUltimo(); x.guardar(); repintar()
        }
        panel.addView(rejilla(Estilo.MODELOS.map { (k, n) -> opcion(n, x.estilo.modelo == k) { fijar(x.estilo.copy(modelo = k)); armarEstilo(); armarAbajo() } }, 2))
        fun barra(n: String, v: Int, tope: Int, cambia: (Int) -> Unit) { panel.agregar(Hud.texto(this, n, 14f, Hud.SUAVE), 14); panel.agregar(SeekBar(this).apply { max = tope; progress = v; contentDescription = n; minimumHeight = dp(48); progressTintList = android.content.res.ColorStateList.valueOf(Hud.LINEA); thumbTintList = progressTintList
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, k: Int, u: Boolean) { if (u) cambia(k) }; override fun onStartTrackingTouch(s: SeekBar?) = Unit; override fun onStopTrackingTouch(s: SeekBar?) = Unit }) }, 0) }
        barra("Tamaño", x.estilo.tamano - 60, 100) { fijar(x.estilo.copy(tamano = it + 60)) }; barra("Altura en la pantalla: de arriba hacia abajo", x.estilo.altura, 100) { fijar(x.estilo.copy(altura = it)) }
    }

    private fun repintar() { pintor = Pintor(p!!.estilo, letreros); adaptador.notifyDataSetChanged(); letras.invalidate(); if (letreros.isNotEmpty() && ahora() == 0L) ir(letreros[0].desde + 1) }
    private fun fijar(l: List<Bloque>) { letreros = l.sortedBy { it.desde }; p!!.letreros = letreros; p!!.guardar(); guardado = null; Tareas.olvidarUltimo(); repintar(); armarAbajo(); cambio() }

    private val adaptador = object : BaseAdapter() {
        override fun getCount() = letreros.size; override fun getItem(i: Int) = letreros[i]; override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, g: ViewGroup): View {
            val f = v as? LinearLayout ?: Hud.fila(this@SubtitulosActivity).apply { minimumHeight = dp(48); setPadding(dp(16), dp(4), dp(16), dp(4)); addView(Hud.texto(context, "", 12f, Hud.LINEA, true).apply { minWidth = dp(56) }); addView(Hud.texto(context, "", 16f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
            val b = letreros[i]; (f.getChildAt(0) as TextView).text = Subtitulos.minuto(b.desde); (f.getChildAt(1) as TextView).apply { text = b.texto; setTextColor(if (i == actual) Hud.ACENTO else Hud.TEXTO) }; return f
        }
    }

    /** El texto y los tiempos de un subtítulo, con el video a la vista para acomodarlo. */
    private fun corregir(i: Int) {
        val b = letreros[i]; var a = b.desde; var z = b.hasta; val e = campo(b.texto).apply { minLines = 2; gravity = Gravity.TOP }; val cuando = Hud.texto(this, "", 15f, Hud.LINEA, true).apply { gravity = Gravity.CENTER }
        fun ver() { cuando.text = "%s,%d  a  %s,%d".format(Subtitulos.minuto(a), a % 1000 / 100, Subtitulos.minuto(z), z % 1000 / 100) }; ver()
        fun mover(t: String, f: () -> Unit) = Hud.boton(this, t) { f(); a = max(0, a); z = max(a + 200, z); ver() }.apply { minWidth = 0; setPadding(dp(4), dp(8), dp(4), dp(8)); textSize = 13f }
        val d = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setView(android.widget.ScrollView(this).apply { addView(Hud.columna(context).apply { setPadding(dp(18), dp(16), dp(18), 0); addView(e); agregar(cuando, 10)
            agregar(rejilla(listOf(mover("Entra antes") { a -= 200 }, mover("Entra después") { a += 200 }, mover("Sale antes") { z -= 200 }, mover("Sale después") { z += 200 }), 2), 8)
            agregar(rejilla(listOf(Hud.boton(context, "Partir en dos") { dialogo?.dismiss(); val w = b.copy(texto = e.text.toString().trim()).palabras(); if (w.size > 1) { val m = w.size / 2; fijar(letreros.toMutableList().also { it[i] = Bloque.de(w.take(m)).copy(hasta = w[m].desde); it.add(i + 1, Bloque.de(w.drop(m)).copy(hasta = z)) }) } }, Hud.boton(context, "Borrar", Hud.ROSA) { dialogo?.dismiss(); fijar(letreros.filterIndexed { k, _ -> k != i }) }), 2), 8) }) })
            .setPositiveButton("Guardar") { _, _ -> val t = e.text.toString().trim()
                // Al alargar uno, el de junto cede: nunca quedan dos encimados.
                val l = letreros.toMutableList(); if (t.isEmpty()) l.removeAt(i) else { l[i] = Bloque(a, z, t, if (t == b.texto && a == b.desde) b.inicios else LongArray(0)); if (i > 0 && l[i - 1].hasta > a) l[i - 1] = l[i - 1].copy(hasta = max(l[i - 1].desde + 100, a)); if (i + 1 < l.size && l[i + 1].desde < z) l[i + 1] = l[i + 1].copy(desde = min(z, l[i + 1].hasta - 100), inicios = LongArray(0)) }; fijar(l) }
            .setNegativeButton("Cancelar", null).create(); dialogo = d; d.show()
    }
    private var dialogo: android.app.Dialog? = null
    private fun agregarUno() { pausar(); val a = ahora(); val z = min(a + 2000, letreros.firstOrNull { it.desde > a }?.desde ?: (a + 2000)); if (letreros.any { a in it.desde until it.hasta }) { aviso("Ahí ya hay uno. Mueve el video a un momento sin subtítulo."); return }; if (z - a < 300) { aviso("Ahí no cabe otro. Mueve un poco el video."); return }; val n = Bloque(a, z, "Texto"); fijar(letreros + n); corregir(letreros.indexOf(n)) }

    private fun srt() { val x = p ?: return; if (letreros.isEmpty()) { aviso("Todavía no hay subtítulos."); return }; try { val g = Archivos.guardar(this, "${x.titulo}.srt", "application/x-subrip") { it.write(Subtitulos.srt(letreros).toByteArray()) }; aviso("Guardado en ${g.donde}: ${g.nombre}") } catch (e: Exception) { aviso((e as? NoSePuede)?.message ?: "No pude guardarlo.") } }
    private fun quemar() { val x = p ?: return; if (letreros.isEmpty()) { aviso("Todavía no hay subtítulos."); return }; pausar(); Tareas.olvidarUltimo(); guardado = null; intentar { Tareas.poner(this, Trabajo.Quemar(x)) }; cambio() }

    // ------------------------------------------------------------ el video
    private fun preparar(u: Uri) { val s = superficie ?: return; soltar()
        try { video = MediaPlayer().apply { setDataSource(this@SubtitulosActivity, u); setSurface(s); setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) { tw = w; th = h; marco.requestLayout() } }; setOnPreparedListener { ir(letreros.firstOrNull()?.desde?.plus(1) ?: 0) }; setOnCompletionListener { marcar() }; setOnErrorListener { _, _, _ -> estado.poner("No pude abrir el video original."); true }; prepareAsync() } } catch (e: Exception) { estado.poner("Ya no puedo abrir el video original. ¿Lo moviste o lo borraste?") } }
    private fun ir(ms: Long) { video?.let { runCatching { it.seekTo(ms, MediaPlayer.SEEK_CLOSEST) } }; reloj.postDelayed({ marcar() }, 60) }
    private fun sonar() { val v = video ?: return; runCatching { if (v.isPlaying) v.pause() else v.start() }; marcar() }
    private fun pausar() { runCatching { video?.takeIf { it.isPlaying }?.pause() }; marcar() }
    private fun marcar() {
        val v = video ?: return; reloj.removeCallbacksAndMessages(null); val suena = runCatching { v.isPlaying }.getOrDefault(false); val ms = ahora(); tocar.text = if (suena) "❚❚" else "▶"; tocar.contentDescription = if (suena) "Pausar" else "Reproducir"; runCatching { if (v.duration > 0) linea.progress = (ms * 1000 / v.duration).toInt() }; letras.invalidate()
        val s = letreros.indexOfLast { it.desde <= ms }; if (s != actual) { actual = s; adaptador.notifyDataSetChanged(); if (s >= 0 && suena) lista.smoothScrollToPositionFromTop(s, dp(24)) else if (s >= 0) lista.setSelectionFromTop(s, dp(24)) }
        if (suena) reloj.postDelayed({ marcar() }, 33)
    }
    override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) { superficie = Surface(s); p?.let { preparar(it.origen) } }
    override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) = Unit
    override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { soltar(); superficie?.release(); superficie = null; return true }
    override fun onSurfaceTextureUpdated(s: SurfaceTexture) = Unit

    companion object { fun de(ctx: Context, p: Proyecto): Intent = Intent(ctx, SubtitulosActivity::class.java).putExtra("id", p.id) }
}
