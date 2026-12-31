package mx.digipyme.bark.musica

import android.app.Activity
import android.content.Intent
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import mx.digipyme.bark.ui.deBark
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
    private var cabeza: LinearLayout? = null
    private var mini: Mini? = null
    private lateinit var marco: FrameLayout
    private val grande by lazy { Sonando(this, { cerrarGrande() }, { aLista(listOf(it)) }, { opciones(it) }).also { it.visibility = View.GONE; marco.addView(it, MATCH_PARENT, MATCH_PARENT) } }
    private var abierta = false
    private var pendiente: (() -> Unit)? = null
    private var alLlegar: (() -> Unit)? = null
    private val principal = Handler(Looper.getMainLooper())
    private val caratulas = Executors.newFixedThreadPool(2)
    private val guardadas = object : LruCache<Long, Bitmap>(16 * 1024 * 1024) { override fun sizeOf(k: Long, v: Bitmap) = v.byteCount }
    private val cambio: () -> Unit = { principal.post { if (!isDestroyed) { pie(); if (sonaba != Reproductor.cancion?.id || eligiendo != elegia || eligiendo) { sonaba = Reproductor.cancion?.id; elegia = eligiendo; lista?.invalidateViews() } } } }
    private var sonaba: Long? = null; private var elegia = false
    private val reloj = object : Runnable { override fun run() { if (abierta) grande.avance() else mini?.avance(); principal.postDelayed(this, if (abierta) 250 else 500) } }

    override fun onCreate(b: Bundle?) { super.onCreate(b); biblioteca = Biblioteca(this); pestana = b?.getString("pestana") ?: "canciones"; if (b == null) recibir(intent); armar(); leer() }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); recibir(i); armar(); leer() }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("pestana", pestana) }
    override fun onStart() { super.onStart(); Pantallas.entra(); Reproductor.oir(cambio); principal.post(reloj); if (lista != null) { leer(); pie() } }
    override fun onStop() { super.onStop(); Pantallas.sale(); Reproductor.dejarDeOir(cambio); if (abierta) grande.parar(); principal.removeCallbacks(reloj) }
    override fun onDestroy() { caratulas.shutdownNow(); super.onDestroy() }
        @Deprecated("Deprecated in Java") override fun onBackPressed() = atras()
    private fun atras() { when { abierta -> cerrarGrande(); eligiendo -> dejarDeElegir(); dentro != null -> { dentro = null; armar(); pintar() }; busca.isNotEmpty() -> { busca = ""; armar(); pintar() }; else -> finish() } }
    private fun abrirGrande() { if (abierta || Reproductor.actual == null || Reproductor.cancion == null) return; abierta = true; grande.abrir(); grande.requestApplyInsets() }
    private fun cerrarGrande() { if (!abierta) return; abierta = false; grande.esconder(); pie() }
    /** Lo que antes solo se conseguía hablando. */
    private fun mas() { Hud.dialogo(this).setItems(arrayOf("Elegir varias", "Sacar el audio de un video", "Descargar un enlace de audio", "Cómo se usa")) { _, i -> when (i) {
        0 -> { if (pestana != "canciones") { pestana = "canciones"; armar(); pintar() }; eligiendo = true; cambio() }
        1 -> startActivity(Intent(this, AudioActivity::class.java)); 2 -> startActivity(Intent(this, mx.digipyme.bark.ui.GuiaActivity::class.java).putExtra("tema", "Descargar un enlace"))
        else -> startActivity(Intent(this, mx.digipyme.bark.ui.GuiaActivity::class.java).putExtra("tema", "Música del teléfono")) } }.show() }

    private fun recibir(i: Intent) {
        elegidas.clear(); eligiendo = false; busca = ""; dentro = null; val id = i.getStringExtra("cancion")?.toLongOrNull()
        if (i.getStringExtra("ver") != "sonando") cerrarGrande()
        when (i.getStringExtra("ver")) {
            "sonando" -> alLlegar = { abrirGrande() }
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
    /** La lista y lo de abajo se hacen una sola vez; al cambiar de pestaña solo cambia lo de arriba, y por eso no parpadea. */
    private fun armar() {
        if (!::marco.isInitialized) { marco = FrameLayout(this).apply { setBackgroundColor(Hud.FONDO) }; setContentView(marco) }
        if (!biblioteca.conPermiso) {
            val c = Hud.columna(this).apply { fitsSystemWindows = true }; c.addView(encabezado())
            c.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), 0); addView(Hud.panel(context, "Permiso").apply {
                agregar(Hud.texto(context, "Para enseñarte tu música necesito ver los audios del teléfono. Se quedan aquí: no los subo a ningún lado.", 15f, Hud.SUAVE))
                agregar(Hud.boton(context, "Dar permiso", Hud.VERDE) { requestPermissions(if (Build.VERSION.SDK_INT < 30) arrayOf(biblioteca.permiso, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) else arrayOf(biblioteca.permiso), 1) }, 10, WRAP_CONTENT) }) })
            lista = null; marco.removeAllViews(); marco.addView(c, MATCH_PARENT, MATCH_PARENT); marco.requestApplyInsets(); return
        }
        if (lista == null) {
            val c = Hud.columna(this).apply { fitsSystemWindows = true }; cabeza = Hud.columna(this); c.addView(cabeza)
            vacio = Hud.texto(this, "", 15f, Hud.SUAVE).apply { setPadding(dp(16), dp(12), dp(16), dp(12)); visibility = View.GONE }; c.addView(vacio)
            lista = ListView(this).apply { divider = null; adapter = Adaptador(); isFastScrollEnabled = true; clipToPadding = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(16)) }
            c.addView(lista, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            mini = Mini().also { it.visibility = View.GONE; c.addView(it) }; abajo = Hud.columna(this).apply { setBackgroundColor(Hud.PANEL); visibility = View.GONE }; c.addView(abajo)
            marco.removeAllViews(); marco.addView(c, MATCH_PARENT, MATCH_PARENT); marco.requestApplyInsets()
        } else lista!!.apply { alpha = 0.25f; animate().alpha(1f).setDuration(180); setSelection(0) }
        cabeza!!.apply { removeAllViews(); addView(encabezado())
            if (dentro == null) addView(Hud.pestanas(context, listOf("canciones" to "Canciones", "artistas" to "Artistas", "listas" to "Listas"), pestana) { pestana = it; dejarDeElegir(false); armar(); pintar() })
            if (pestana == "canciones" || dentro != null) {
                addView(Hud.fila(context).apply { setPadding(dp(16), dp(12), dp(16), dp(4))
                    addView(Hud.campo(context, "Buscar canción o artista", busca).apply { setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT
                        addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable) { busca = s.toString(); pintar() }; override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit }) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
                    if (dentro?.first != "lista") addView(Hud.boton(context, mapOf("nombre" to "A-Z", "recientes" to "Nuevas", "artista" to "Artista")[orden]!!) { orden = when (orden) { "nombre" -> "recientes"; "recientes" -> "artista"; else -> "nombre" }; armar(); pintar() }.apply { contentDescription = "Orden: $text. Toca para cambiarlo" })
                })
                addView(Hud.fila(context).apply { setPadding(dp(16), dp(4), dp(16), dp(6)); fun b(t: String, i: Int, color: Int, alAzar: Boolean) = addView(Hud.boton(context, t, color) { val l = filas.filterIsInstance<Cancion>(); if (l.isEmpty()) aviso("Aquí no hay canciones.") else Reproductor.tocar(context, l, revuelto = alAzar) }.apply { ctxIcono(this, i, color) }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (!alAzar) marginEnd = dp(8) })
                    b("Tocar todo", mx.digipyme.bark.R.drawable.i_tocar, Hud.VERDE, false); b("Al azar", mx.digipyme.bark.R.drawable.i_aleatorio, Hud.LINEA, true) })
            }
        }
        pie()
    }
    private fun ctxIcono(b: TextView, i: Int, color: Int) { val d = getDrawable(i)!!.mutate(); d.setTint(if (color == Hud.VERDE) mx.digipyme.bark.ui.Estilo.TINTA else color); d.setBounds(0, 0, dp(18), dp(18)); b.setCompoundDrawables(d, null, null, null); b.compoundDrawablePadding = dp(8); b.setPadding(dp(16), 0, dp(16), 0) }
    private fun encabezado() = Hud.encabezado(this, tituloDe(), atras = { atras() }, acciones = if (dentro != null) emptyList() else listOf(Hud.accion(this, "Reproductor") { elegirReproductor() }, Hud.botonIcono(this, mx.digipyme.bark.R.drawable.i_mas, "Más opciones") { mas() }))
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
        if (abierta) grande.pon()
        val p = abajo ?: return
        if (eligiendo) {
            mini?.visibility = View.GONE; p.visibility = View.VISIBLE; p.removeAllViews(); p.setPadding(dp(16), dp(10), dp(16), dp(12))
            p.addView(Hud.texto(this, if (elegidas.isEmpty()) "Toca las que quieras" else "${elegidas.size} ${if (elegidas.size == 1) "elegida" else "elegidas"} · ${Almacen.peso(sel().sumOf { it.tamano })}", 15f))
            p.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(Hud.fila(context).apply {
                fun mas(t: String, color: Int = Hud.LINEA, f: () -> Unit) = addView(Hud.boton(context, t, color, f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8); topMargin = dp(8) })
                mas("Tocar", Hud.VERDE) { conAlgo { Reproductor.tocar(context, it); dejarDeElegir() } }; mas("A una lista") { conAlgo { aLista(it) } }
                if (dentro?.first == "lista") mas("Quitar de la lista") { conAlgo { l -> Listas(context).use { it.quitar(dentro!!.second.toLong(), l.map { x -> x.id }) }; dejarDeElegir(); pintar() } }
                mas("Compartir") { conAlgo { compartir(it) } }; mas("Borrar", Hud.ROSA) { conAlgo { borrar(it) } }; mas("Todas") { filas.filterIsInstance<Cancion>().forEach { elegidas += it.id }; cambio() }; mas("Cancelar") { dejarDeElegir() }
            }) }); return
        }
        p.visibility = View.GONE; mini?.pon()
    }

    /** Las portadas, con los dos cortes de Bark. */
    private fun ImageView.cortada() { clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) {
        val w = v.width.toFloat(); val h = v.height.toFloat(); val c = dp(6).toFloat(); if (w <= 0) return; val f = android.graphics.Path().apply { moveTo(0f, c); lineTo(c, 0f); lineTo(w, 0f); lineTo(w, h - c); lineTo(w - c, h); lineTo(0f, h); close() }
        @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT >= 30) o.setPath(f) else o.setConvexPath(f) } } }
    /** El renglón de lo que suena. Se toca o se desliza hacia arriba para verlo en grande. */
    private inner class Mini : LinearLayout(this@MusicaActivity) {
        private val raya = View(context).apply { setBackgroundColor(Hud.LINEA); pivotX = 0f; scaleX = 0f }
        private val foto = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Hud.PANEL2); cortada() }; private val letra = Hud.texto(context, "", 20f, Hud.LINEA, true).apply { gravity = Gravity.CENTER }
        private val nombre = linea("", 16f, Hud.TEXTO); private val nota = linea("", 13f, Hud.SUAVE)
        private val play = Hud.botonIcono(context, mx.digipyme.bark.R.drawable.i_tocar, "Reproducir", Hud.LINEA) { Reproductor.actual?.let { if (it.sonando) it.pausar() else it.seguir() } }
        private var cual = -1L; private var y0 = 0f
        init {
            orientation = VERTICAL; setBackgroundColor(Hud.PANEL); isClickable = true; isFocusable = true; setOnClickListener { abrirGrande() }
            addView(raya, LayoutParams(MATCH_PARENT, dp(2)))
            addView(Hud.fila(context).apply { setPadding(dp(16), dp(6), dp(6), dp(6)); addView(FrameLayout(context).apply { addView(foto, MATCH_PARENT, MATCH_PARENT); addView(letra, MATCH_PARENT, MATCH_PARENT) }, LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(12) })
                addView(Hud.columna(context).apply { addView(nombre); addView(nota) }, LayoutParams(0, WRAP_CONTENT, 1f)); addView(play); addView(Hud.botonIcono(context, mx.digipyme.bark.R.drawable.i_sigue, "Siguiente") { Reproductor.actual?.siguiente() }) })
        }
        override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean { if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) y0 = e.rawY; return e.actionMasked == android.view.MotionEvent.ACTION_MOVE && y0 - e.rawY > dp(18) }
        @android.annotation.SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(e: android.view.MotionEvent): Boolean { if (e.actionMasked == android.view.MotionEvent.ACTION_MOVE && y0 - e.rawY > dp(18)) { isPressed = false; cancelPendingInputEvents(); abrirGrande(); return true }; return super.onTouchEvent(e) }
        fun pon() {
            val c = Reproductor.cancion; val r = Reproductor.actual
            if (c == null || r == null) { visibility = View.GONE; cual = -1; return }
            if (visibility != View.VISIBLE) { visibility = View.VISIBLE; translationY = dp(40f); animate().translationY(0f).setDuration(200) }
            if (cual != c.id) { cual = c.id; nombre.text = c.titulo; nota.text = c.artista.ifBlank { SIN }; contentDescription = "Sonando: ${c.nombre}. Toca para verla en grande"; avance() }
            val b = r.caratula; foto.setImageBitmap(b); letra.text = if (b == null) c.titulo.take(1).uppercase() else ""; raya.setBackgroundColor(Hud.LINEA)
            val s = r.sonando; play.setImageResource(if (s) mx.digipyme.bark.R.drawable.i_pausa else mx.digipyme.bark.R.drawable.i_tocar); play.contentDescription = if (s) "Pausa" else "Reproducir"
        }
        fun avance() { val r = Reproductor.actual ?: return; val d = Reproductor.cancion?.duracion ?: 0; if (visibility == View.VISIBLE && d > 0) raya.scaleX = (r.posicion.toFloat() / d).coerceIn(0f, 1f) }
    }
    private fun linea(t: String, tam: Float, color: Int) = Hud.texto(this, t, tam, color).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    // ------------------------------------------------------------ elegir varias
    private fun sel() = todas.filter { it.id in elegidas }
    private fun conAlgo(f: (List<Cancion>) -> Unit) { val l = sel(); if (l.isEmpty()) aviso("Primero elige alguna.") else f(l) }
    private fun dejarDeElegir(pinta: Boolean = true) { eligiendo = false; elegidas.clear(); if (pinta) cambio() }
    private fun marcar(c: Cancion) { eligiendo = true; if (!elegidas.remove(c.id)) elegidas += c.id; cambio() }
    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private fun dialogo(t: String) = Hud.dialogo(this, t)

    private fun opciones(c: Cancion) {
        val o = arrayListOf<Pair<String, () -> Unit>>("Tocar" to { tocar(c) }, "Agregar a una lista" to { aLista(listOf(c)) }, "Cambiar el nombre" to { renombrar(c, "") }, "Compartir" to { compartir(listOf(c)) }, "Elegir varias" to { marcar(c) }, "Borrar" to { borrar(listOf(c)) })
        if (dentro?.first == "lista") o.add(2, "Quitar de esta lista" to { Listas(this).use { it.quitar(dentro!!.second.toLong(), listOf(c.id)) }; pintar() })
        dialogo(c.nombre).setItems(o.map { it.first }.toTypedArray()) { _, i -> o[i].second() }.show()
    }
    private fun tocar(c: Cancion) { val l = filas.filterIsInstance<Cancion>(); Reproductor.tocar(this, l.ifEmpty { listOf(c) }, l.indexOf(c).coerceAtLeast(0)) }

    private fun campo(t: String, pista: String) = EditText(this).deBark().apply { setText(t); hint = pista; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; setSelection(text.length) }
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
        private val foto = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Hud.PANEL2); cortada() }
        private val letra = Hud.texto(context, "", 20f, Hud.LINEA, true).apply { gravity = Gravity.CENTER }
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
                    nombre.text = x.titulo; nota.text = "${x.artista.ifBlank { SIN }} · ${AudioActivity.tiempo(x.duracion)}"; if (suena) nombre.setTextColor(Hud.LINEA); if (si) setBackgroundColor(Hud.PANEL2)
                    mas.visibility = View.VISIBLE; mas.text = if (eligiendo) "" else "⋮"; mas.background = if (eligiendo) android.graphics.drawable.InsetDrawable(mx.digipyme.bark.ui.casilla(context, si), dp(10)) else null; mas.contentDescription = "Opciones de ${x.titulo}"; mas.setOnClickListener { if (eligiendo) marcar(x) else opciones(x) }
                    setOnClickListener { if (eligiendo) marcar(x) else tocar(x) }; setOnLongClickListener { marcar(x); true }; contentDescription = "${x.nombre}${if (si) ", elegida" else ""}${if (suena) ", sonando" else ""}"
                    if (cual != x.id) { cual = x.id; foto.setImageDrawable(null); letra.text = x.titulo.take(1).uppercase(); val b = guardadas.get(x.id); if (b != null) { foto.setImageBitmap(b); letra.text = "" } else if (Build.VERSION.SDK_INT >= 29) runCatching { caratulas.execute {
                        if (cual != x.id) return@execute; val m = runCatching { contentResolver.loadThumbnail(x.uri, Size(dp(56), dp(56)), null) }.getOrNull() ?: return@execute; runOnUiThread { guardadas.put(x.id, m); if (cual == x.id) { foto.setImageBitmap(m); letra.text = "" } } } } }
                }
                is Grupo -> {
                    mas.background = null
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
