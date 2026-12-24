package mx.digipyme.bark.musica

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.limpieza.Almacen
import mx.digipyme.bark.texto.Texto
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.Pantallas
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** Tu música, sin anuncios: buscar, reproducir, elegir varias, renombrar, borrar y armar listas. */
class MusicaActivity : Activity() {
    private lateinit var biblioteca: Biblioteca
    private var todas: List<Cancion> = emptyList()
    private var pestana = "canciones"          // canciones, artistas, listas
    private var dentro: Pair<String, String>? = null // («artista», nombre) o («lista», id)
    private var orden = "nombre"
    private var busca = ""
    private val elegidas = LinkedHashSet<Long>()
    private var eligiendo = false
    private var filas: List<Any> = emptyList()
    private var lista: ListView? = null
    private var vacio: TextView? = null
    private var abajo: LinearLayout? = null
    private var barra: SeekBar? = null
    private var relojes: TextView? = null
    private var pendiente: (() -> Unit)? = null
    private var alLlegar: (() -> Unit)? = null
    private val principal = Handler(Looper.getMainLooper())
    private val caratulas = Executors.newFixedThreadPool(2)
    private val guardadas = object : LruCache<Long, Bitmap>(16 * 1024 * 1024) { override fun sizeOf(k: Long, v: Bitmap) = v.byteCount }
    private val cambio: () -> Unit = { principal.post { if (!isDestroyed) { pie(); lista?.invalidateViews() } } }
    private val reloj = object : Runnable { override fun run() { avance(); principal.postDelayed(this, 500) } }

    override fun onCreate(b: Bundle?) { super.onCreate(b); biblioteca = Biblioteca(this); pestana = b?.getString("pestana") ?: "canciones"; if (b == null) recibir(intent); armar(); leer() }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); recibir(i); armar(); leer() }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("pestana", pestana) }
    override fun onStart() { super.onStart(); Pantallas.entra(); Reproductor.oir(cambio); principal.post(reloj); if (lista != null) { leer(); pie() } }
    override fun onStop() { super.onStop(); Pantallas.sale(); Reproductor.dejarDeOir(cambio); principal.removeCallbacks(reloj) }
    override fun onDestroy() { caratulas.shutdownNow(); super.onDestroy() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { when { eligiendo -> dejarDeElegir(); dentro != null -> { dentro = null; armar(); pintar() }; busca.isNotEmpty() -> { busca = ""; armar(); pintar() }; else -> @Suppress("DEPRECATION") super.onBackPressed() } }

    private fun recibir(i: Intent) {
        elegidas.clear(); eligiendo = false; busca = ""; dentro = null; val id = i.getStringExtra("cancion")?.toLongOrNull()
        when (i.getStringExtra("ver")) {
            "listas" -> pestana = "listas"; "recientes" -> { pestana = "canciones"; orden = "recientes" }
            "elegir" -> { pestana = "canciones"; alLlegar = { elegirReproductor() } }
            "renombrar" -> { pestana = "canciones"; alLlegar = { todas.firstOrNull { it.id == id }?.let { renombrar(it, i.getStringExtra("nuevo").orEmpty()) } } }
            "borrar" -> { pestana = "canciones"; alLlegar = { todas.firstOrNull { it.id == id }?.let { borrar(listOf(it)) } } }
            else -> pestana = "canciones"
        }
    }

    private fun leer() {
        if (!biblioteca.conPermiso) { val f = alLlegar; alLlegar = null; if (intent.getStringExtra("ver") == "elegir") f?.invoke(); return }
        thread { val l = runCatching { biblioteca.canciones() }.getOrDefault(emptyList()); runOnUiThread { if (!isDestroyed) { todas = l; elegidas.retainAll(l.map { it.id }.toSet()); pintar(); alLlegar?.let { alLlegar = null; it() } } } }
    }

    // ------------------------------------------------------------ pantalla
    private fun armar() {
        val c = Hud.columna(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true }
        c.addView(Hud.fila(this).apply { setPadding(dp(16), dp(12), dp(16), dp(8))
            addView(Hud.texto(context, tituloDe().uppercase(), 20f, Hud.LINEA, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            if (dentro != null) addView(Hud.boton(context, "Volver") { dentro = null; armar(); pintar() }) else addView(Hud.boton(context, "Reproductor") { elegirReproductor() })
        })
        if (!biblioteca.conPermiso) {
            c.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), 0, dp(16), 0); addView(Hud.panel(context, "Permiso").apply {
                agregar(Hud.texto(context, "Para enseñarte tu música necesito ver los audios del teléfono. Se quedan aquí: no los subo a ningún lado.", 15f, Hud.SUAVE))
                agregar(Hud.boton(context, "Dar permiso", Hud.VERDE) { requestPermissions(if (Build.VERSION.SDK_INT < 30) arrayOf(biblioteca.permiso, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) else arrayOf(biblioteca.permiso), 1) }, 10, WRAP_CONTENT) }) })
            lista = null; setContentView(c); return
        }
        if (dentro == null) c.addView(Hud.fila(this).apply { setPadding(dp(16), 0, dp(16), dp(8))
            for ((id, t) in listOf("canciones" to "Canciones", "artistas" to "Artistas", "listas" to "Listas")) addView(Hud.boton(context, t, if (id == pestana) Hud.VERDE else Hud.LINEA) { pestana = id; dejarDeElegir(false); armar(); pintar() }.apply { isSelected = id == pestana }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }) })
        if (pestana == "canciones" || dentro != null) c.addView(Hud.fila(this).apply { setPadding(dp(16), 0, dp(16), dp(6))
            addView(EditText(context).apply { hint = "Buscar canción o artista"; setHintTextColor(Hud.TENUE); setTextColor(Hud.TEXTO); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT; textSize = 15f; setText(busca); background = Hud.Bisel(Hud.PANEL, Hud.BORDE, dp(1f), false); setPadding(dp(14), dp(12), dp(14), dp(12))
                addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable) { busca = s.toString(); pintar() }; override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit }) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            if (dentro?.first != "lista") addView(Hud.boton(context, mapOf("nombre" to "A-Z", "recientes" to "Nuevas", "artista" to "Artista")[orden]!!) { orden = when (orden) { "nombre" -> "recientes"; "recientes" -> "artista"; else -> "nombre" }; armar(); pintar() }.apply { contentDescription = "Orden: $text. Toca para cambiarlo" })
        })
        vacio = Hud.texto(this, "", 15f, Hud.SUAVE).apply { setPadding(dp(16), dp(12), dp(16), dp(12)); visibility = View.GONE }; c.addView(vacio)
        lista = ListView(this).apply { divider = null; adapter = Adaptador(); isFastScrollEnabled = true; clipToPadding = false }
        c.addView(lista, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        abajo = Hud.columna(this).apply { setBackgroundColor(Hud.PANEL) }; c.addView(abajo)
        setContentView(c); pie()
    }
    private fun tituloDe() = dentro?.let { (q, n) -> if (q == "artista") n else Listas(this).use { l -> l.todas().firstOrNull { it.id == n.toLong() }?.nombre } ?: "Lista" } ?: "Música"

    private fun visibles(): List<Cancion> {
        val base = when (dentro?.first) { "artista" -> todas.filter { it.artista.ifBlank { SIN } == dentro!!.second }
            "lista" -> { val m = todas.associateBy { it.id }; Listas(this).use { it.de(dentro!!.second.toLong()) }.mapNotNull { m[it] } }
            else -> todas }
        val l = if (dentro?.first == "lista") base else when (orden) { "recientes" -> base.sortedByDescending { it.fecha }; "artista" -> base.sortedWith(compareBy({ it.artista.isBlank() }, { it.artista.lowercase() }, { it.titulo.lowercase() })); else -> base }
        val q = Texto.plano(busca); if (q.isEmpty()) return l
        val exactas = l.filter { q in Texto.plano(it.titulo) || q in Texto.plano(it.artista) }
        return exactas.ifEmpty { Buscador.ordenar(q, l, 0.6).map { it.cancion } }
    }

    private fun pintar() {
        if (lista == null) return
        filas = if (dentro == null && pestana == "artistas") todas.groupBy { it.artista.ifBlank { SIN } }.toList().sortedWith(compareBy({ it.first == SIN }, { it.first.lowercase() })).map { Grupo("artista", it.first, it.first, it.second.size) }
            else if (dentro == null && pestana == "listas") listOf<Any>(Nueva) + Listas(this).use { it.todas() }.map { Grupo("lista", it.id.toString(), it.nombre, it.cuantas) }
            else visibles()
        vacio?.apply { text = when { filas.isNotEmpty() -> ""; busca.isNotBlank() -> "No encontré nada con «$busca»."; dentro?.first == "lista" -> "Esta lista está vacía. Deja presionada una canción y elige «A una lista»."
            else -> "No hay canciones guardadas en este teléfono. Aquí sale la música que tengas descargada, no la de Spotify. Puedes sacar el audio de un video o pegarme un enlace directo." }; visibility = if (text.isEmpty()) View.GONE else View.VISIBLE }
        (lista!!.adapter as BaseAdapter).notifyDataSetChanged(); pie()
    }
    private class Grupo(val que: String, val id: String, val nombre: String, val n: Int)
    private object Nueva

    // ------------------------------------------------------------ abajo: lo que suena, o lo que elegiste
    private fun pie() {
        val p = abajo ?: return; p.removeAllViews(); barra = null; relojes = null
        if (eligiendo) {
            p.setPadding(dp(16), dp(10), dp(16), dp(12))
            p.addView(Hud.texto(this, if (elegidas.isEmpty()) "Toca las que quieras" else "${elegidas.size} ${if (elegidas.size == 1) "elegida" else "elegidas"} · ${Almacen.peso(sel().sumOf { it.tamano })}", 15f))
            p.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(Hud.fila(context).apply {
                fun mas(t: String, color: Int = Hud.LINEA, f: () -> Unit) = addView(Hud.boton(context, t, color, f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8); topMargin = dp(8) })
                mas("Tocar", Hud.VERDE) { conAlgo { Reproductor.tocar(context, it); dejarDeElegir() } }; mas("A una lista") { conAlgo { aLista(it) } }
                if (dentro?.first == "lista") mas("Quitar de la lista") { conAlgo { l -> Listas(context).use { it.quitar(dentro!!.second.toLong(), l.map { x -> x.id }) }; dejarDeElegir(); pintar() } }
                mas("Compartir") { conAlgo { compartir(it) } }; mas("Borrar", Hud.ROSA) { conAlgo { borrar(it) } }; mas("Todas") { filas.filterIsInstance<Cancion>().forEach { elegidas += it.id }; cambio() }; mas("Cancelar") { dejarDeElegir() }
            }) }); return
        }
        val c = Reproductor.cancion; val r = Reproductor.actual
        if (c == null || r == null) { p.setPadding(0, 0, 0, 0); return }
        p.setPadding(dp(16), dp(10), dp(16), dp(10))
        p.addView(Hud.fila(this).apply {
            addView(Hud.columna(context).apply { addView(linea(c.titulo, 16f, Hud.TEXTO)); addView(linea(c.artista.ifBlank { SIN }, 13f, Hud.SUAVE)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            relojes = Hud.texto(context, "", 13f, Hud.SUAVE); addView(relojes)
        })
        barra = SeekBar(this).apply { max = c.duracion.toInt().coerceAtLeast(1); contentDescription = "Avance de la canción"; progressTintList = ColorStateList.valueOf(Hud.LINEA); thumbTintList = ColorStateList.valueOf(Hud.ACENTO)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar, v: Int, mio: Boolean) = Unit; override fun onStartTrackingTouch(s: SeekBar) { s.tag = true }; override fun onStopTrackingTouch(s: SeekBar) { s.tag = null; Reproductor.actual?.irA(s.progress.toLong()) } }) }
        p.addView(barra, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
        p.addView(Hud.fila(this).apply { gravity = Gravity.CENTER
            fun b(icono: Int, dice: String, color: Int = Hud.TEXTO, f: () -> Unit) = addView(ImageButton(context).apply { setImageResource(icono); imageTintList = ColorStateList.valueOf(color); background = Hud.Bisel(Hud.PANEL2, Hud.BORDE, dp(1f), false); contentDescription = dice; setOnClickListener { f() } }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
            b(android.R.drawable.ic_media_previous, "Anterior") { r.anterior() }; b(if (r.sonando) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (r.sonando) "Pausa" else "Reproducir", Hud.VERDE) { if (r.sonando) r.pausar() else r.seguir() }; b(android.R.drawable.ic_media_next, "Siguiente") { r.siguiente() }
            addView(Hud.boton(context, listOf("No repetir", "Repite una", "Repite todo")[Reproductor.repetir], if (Reproductor.repetir > 0) Hud.VERDE else Hud.LINEA) { Reproductor.repetir = (Reproductor.repetir + 1) % 3; pie() }.apply { textSize = 13f; setPadding(dp(8), 0, dp(8), 0) }, LinearLayout.LayoutParams(0, dp(48), 1.5f))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) })
        avance()
    }
    private fun linea(t: String, tam: Float, color: Int) = Hud.texto(this, t, tam, color).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private fun avance() { val b = barra ?: return; val r = Reproductor.actual ?: return; if (b.tag == null) b.progress = r.posicion.toInt(); relojes?.text = "${AudioActivity.tiempo(r.posicion)} / ${AudioActivity.tiempo(Reproductor.cancion?.duracion ?: 0)}" }

    // ------------------------------------------------------------ elegir varias
    private fun sel() = todas.filter { it.id in elegidas }
    private fun conAlgo(f: (List<Cancion>) -> Unit) { val l = sel(); if (l.isEmpty()) aviso("Primero elige alguna.") else f(l) }
    private fun dejarDeElegir(pinta: Boolean = true) { eligiendo = false; elegidas.clear(); if (pinta) cambio() }
    private fun marcar(c: Cancion) { eligiendo = true; if (!elegidas.remove(c.id)) elegidas += c.id; cambio() }
    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private fun dialogo(t: String) = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(t)

    private fun opciones(c: Cancion) {
        val o = arrayListOf<Pair<String, () -> Unit>>("Tocar" to { tocar(c) }, "Agregar a una lista" to { aLista(listOf(c)) }, "Cambiar el nombre" to { renombrar(c, "") }, "Compartir" to { compartir(listOf(c)) }, "Elegir varias" to { marcar(c) }, "Borrar" to { borrar(listOf(c)) })
        if (dentro?.first == "lista") o.add(2, "Quitar de esta lista" to { Listas(this).use { it.quitar(dentro!!.second.toLong(), listOf(c.id)) }; pintar() })
        dialogo(c.nombre).setItems(o.map { it.first }.toTypedArray()) { _, i -> o[i].second() }.show()
    }
    private fun tocar(c: Cancion) { val l = filas.filterIsInstance<Cancion>(); Reproductor.tocar(this, l.ifEmpty { listOf(c) }, l.indexOf(c).coerceAtLeast(0)) }

    private fun campo(t: String, pista: String) = EditText(this).apply { setText(t); hint = pista; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; setSelection(text.length) }
    private fun preguntaNombre(titulo: String, t: String, pista: String, si: String, f: (String) -> Unit) {
        val e = campo(t, pista); dialogo(titulo).setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) }).setPositiveButton(si) { _, _ -> e.text.toString().trim().let { if (it.isNotEmpty()) f(it) } }.setNegativeButton("Cancelar", null).show()
    }
    private fun nuevaLista(con: List<Cancion>) = preguntaNombre("Lista nueva", "", "Nombre", "Crear") { n -> Listas(this).use { l -> l.agregar(l.crear(n), con.map { it.id }) }; if (con.isNotEmpty()) aviso("Listo, en la lista $n."); dejarDeElegir(); pintar() }
    private fun aLista(c: List<Cancion>) {
        val l = Listas(this).use { it.todas() }; if (l.isEmpty()) return nuevaLista(c)
        dialogo("¿A cuál lista?").setItems((l.map { "${it.nombre} · ${it.cuantas}" } + "Lista nueva…").toTypedArray()) { _, i -> if (i == l.size) nuevaLista(c) else { Listas(this).use { it.agregar(l[i].id, c.map { x -> x.id }) }; aviso("Listo, en ${l[i].nombre}."); dejarDeElegir(); pintar() } }.show()
    }

    private fun renombrar(c: Cancion, nuevo: String) = preguntaNombre("Cambiar el nombre", nuevo.replaceFirstChar { it.uppercase() }.ifBlank { c.titulo }, "Nombre", "Guardar") { n ->
        fun ya() { val r = runCatching { biblioteca.renombrar(c, n) }; r.onSuccess { p -> if (p == null) { Reproductor.olvidar(setOf(c.id)); aviso("Listo."); leer() } else { pendiente = { ya() }; @Suppress("DEPRECATION") startIntentSenderForResult(p, 3, null, 0, 0, 0) } }.onFailure { aviso("Android no me dejó cambiarle el nombre.") } }
        ya()
    }

    private fun borrar(l: List<Cancion>) {
        val a = Almacen(this); val papelera = a.hayPapelera
        val t = l.take(6).joinToString("\n") { "·  ${it.nombre}" } + (if (l.size > 6) "\n·  y ${l.size - 6} más" else "") + "\n\n" + if (papelera) "${if (l.size == 1) "Va a la papelera y la puedes" else "Van a la papelera y las puedes"} regresar durante 30 días, en Limpiar." else "Esto es definitivo: no se puede recuperar."
        dialogo(if (l.size == 1) "¿Borro esta canción?" else "¿Borro ${l.size} canciones?").setMessage(t).setPositiveButton(if (papelera) "A la papelera" else "Borrar") { _, _ ->
            val fin = { Reproductor.olvidar(l.map { it.id }.toSet()); aviso("Listo."); dejarDeElegir(); leer() }
            runCatching { a.tirar(l.map { it.comoCosa() }) }.onSuccess { r -> if (r.permiso == null) { if (r.hechas > 0) fin() else aviso("Android no me dejó borrarlas.") } else { pendiente = fin; @Suppress("DEPRECATION") startIntentSenderForResult(r.permiso, 3, null, 0, 0, 0) } }.onFailure { aviso("Android no me dejó borrarlas.") }
        }.setNegativeButton("Cancelar", null).show()
    }
    @Deprecated("Deprecated in Java") override fun onActivityResult(q: Int, r: Int, d: Intent?) { @Suppress("DEPRECATION") super.onActivityResult(q, r, d); if (q == 3) { val f = pendiente; pendiente = null; if (r == RESULT_OK) f?.invoke() else aviso("No cambié nada.") } }

    private fun compartir(l: List<Cancion>) {
        val i = if (l.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, l[0].uri) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(l.map { it.uri }))
        startActivity(Intent.createChooser(i.setType("audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartir"))
    }

    // ------------------------------------------------------------ con cuál app
    private fun elegirReproductor() {
        val t = Tocador(this) { _, _, l -> l }; val a = Ajustes(this); val apps = t.apps()
        val ids = listOf(Tocador.BARK) + apps.map { it.paquete }; val extra = if (t.elegido !in ids) listOf(t.elegido) else emptyList()
        val nombres = listOf("Bark · la música de este teléfono") + apps.map { it.nombre + if (it.busca) " · acepta «pon tal canción»" else "" } + extra.map { t.nombreElegido } + "Otra app…"
        dialogo("¿Con cuál pongo la música?").setSingleChoiceItems(nombres.toTypedArray(), (ids + extra).indexOf(t.elegido)) { d, i ->
            d.dismiss(); if (i == nombres.lastIndex) { val o = t.todas(); dialogo("Elige tu app").setItems(o.map { it.nombre }.toTypedArray()) { _, k -> a.reproductor = o[k].paquete; aviso("Listo, la música va en ${o[k].nombre}.") }.show() }
            else { a.reproductor = (ids + extra)[i]; aviso("Listo, la música va en ${t.nombreElegido}.") }
        }.setNegativeButton("Cerrar", null).show()
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(c, p, r)
        if (!biblioteca.conPermiso && r.isNotEmpty() && p.none { shouldShowRequestPermissionRationale(it) }) runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } else { armar(); leer() }
    }
    override fun onRestart() { super.onRestart(); if (biblioteca.conPermiso && lista == null) armar() }

    // ------------------------------------------------------------ filas
    private inner class Adaptador : BaseAdapter() {
        override fun getCount() = filas.size
        override fun getItem(i: Int) = filas[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, g: ViewGroup): View = (v as? Fila ?: Fila()).apply { pon(filas[i]) }
    }
    private inner class Fila : LinearLayout(this@MusicaActivity) {
        private val foto = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Hud.PANEL2) }
        private val letra = Hud.texto(context, "", 20f, Hud.LINEA_SUAVE, true).apply { gravity = Gravity.CENTER }
        private val nombre = linea("", 16f, Hud.TEXTO); private val nota = linea("", 13f, Hud.SUAVE)
        private val mas = Hud.texto(context, "⋮", 24f, Hud.SUAVE).apply { gravity = Gravity.CENTER; isClickable = true; isFocusable = true }
        private var cual = -1L
        init {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(6), dp(4), dp(6)); minimumHeight = dp(64)
            addView(FrameLayout(context).apply { addView(foto, MATCH_PARENT, MATCH_PARENT); addView(letra, MATCH_PARENT, MATCH_PARENT) }, LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(12) })
            addView(Hud.columna(context).apply { addView(nombre); addView(nota) }, LayoutParams(0, WRAP_CONTENT, 1f)); addView(mas, LayoutParams(dp(48), dp(48)))
        }
        fun pon(x: Any) {
            setOnLongClickListener(null); isLongClickable = false; setBackgroundColor(Hud.FONDO); nombre.setTextColor(Hud.TEXTO); contentDescription = null
            when (x) {
                is Cancion -> {
                    val si = x.id in elegidas; val suena = Reproductor.actual != null && Reproductor.cancion?.id == x.id
                    nombre.text = x.titulo; nota.text = "${x.artista.ifBlank { SIN }} · ${AudioActivity.tiempo(x.duracion)}"; if (suena) nombre.setTextColor(Hud.VERDE); if (si) setBackgroundColor(Hud.PANEL2)
                    mas.visibility = View.VISIBLE; mas.text = if (eligiendo) (if (si) "✓" else "○") else "⋮"; mas.contentDescription = "Opciones de ${x.titulo}"; mas.setOnClickListener { if (eligiendo) marcar(x) else opciones(x) }
                    setOnClickListener { if (eligiendo) marcar(x) else tocar(x) }; setOnLongClickListener { marcar(x); true }; contentDescription = "${x.nombre}${if (si) ", elegida" else ""}${if (suena) ", sonando" else ""}"
                    if (cual != x.id) { cual = x.id; foto.setImageDrawable(null); letra.text = x.titulo.take(1).uppercase(); val b = guardadas.get(x.id); if (b != null) { foto.setImageBitmap(b); letra.text = "" } else if (Build.VERSION.SDK_INT >= 29) runCatching { caratulas.execute {
                        val m = runCatching { contentResolver.loadThumbnail(x.uri, Size(dp(56), dp(56)), null) }.getOrNull() ?: return@execute; runOnUiThread { guardadas.put(x.id, m); if (cual == x.id) { foto.setImageBitmap(m); letra.text = "" } } } } }
                }
                is Grupo -> {
                    cual = -1; foto.setImageDrawable(null); letra.text = x.nombre.take(1).uppercase(); nombre.text = x.nombre; nota.text = if (x.n == 1) "1 canción" else "${x.n} canciones"; mas.text = "⋮"; mas.visibility = if (x.que == "lista") View.VISIBLE else View.INVISIBLE; mas.contentDescription = "Opciones de ${x.nombre}"
                    setOnClickListener { dentro = x.que to x.id; busca = ""; armar(); pintar() }; mas.setOnClickListener { opcionesDeLista(x) }
                }
                else -> { cual = -1; foto.setImageDrawable(null); letra.text = "+"; nombre.text = "Lista nueva"; nota.text = "Las listas se quedan en Bark"; mas.visibility = View.INVISIBLE; setOnClickListener { nuevaLista(emptyList()) } }
            }
        }
    }
    private fun opcionesDeLista(g: Grupo) {
        val id = g.id.toLong()
        dialogo(g.nombre).setItems(arrayOf("Tocar", "Tocar en aleatorio", "Cambiar el nombre", "Borrar la lista")) { _, i ->
            val m = todas.associateBy { it.id }; val l by lazy { Listas(this).use { it.de(id) }.mapNotNull { m[it] } }
            when (i) { 0, 1 -> if (l.isEmpty()) aviso("Esa lista está vacía.") else Reproductor.tocar(this, l, revuelto = i == 1); 2 -> preguntaNombre("Cambiar el nombre", g.nombre, "Nombre", "Guardar") { n -> Listas(this).use { it.renombrar(id, n) }; pintar() }
                else -> dialogo("¿Borro la lista ${g.nombre}?").setMessage("Las canciones se quedan en tu teléfono.").setPositiveButton("Borrar") { _, _ -> Listas(this).use { it.borrar(id) }; pintar() }.setNegativeButton("Cancelar", null).show() }
        }.show()
    }
    private companion object { const val SIN = "Sin artista" }
}
