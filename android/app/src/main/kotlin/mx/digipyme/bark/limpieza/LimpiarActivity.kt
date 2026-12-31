package mx.digipyme.bark.limpieza

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.storage.StorageManager
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.limpieza.Almacen.Companion.peso
import mx.digipyme.bark.servicio.BarkBotones
import mx.digipyme.bark.limpieza.Criba.Lista
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.Pantallas
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** Limpiar el teléfono: primero se ve, luego se elige, luego se confirma y al final va a la papelera. */
class LimpiarActivity : Activity() {
    private lateinit var almacen: Almacen
    private var todo: List<Cosa>? = null
    private var reporte: Rastreo.Reporte? = null
    private var viendo = "inicio"
    private var orden: Lista? = null
    private var grupos: List<List<Cosa>> = emptyList()
    private val elegidas = LinkedHashMap<Long, Cosa>()
    private var filas: List<Any> = emptyList() // Cosa, o el título de un grupo
    private var lista: ListView? = null
    private var pie: TextView? = null
    private var botonBorrar: View? = null
    @Volatile private var vuelta = 0
    private var alConfirmar: (() -> Unit)? = null
    private var pidiendo = false
    @Volatile private var ocupado = false
    private val fotos = Executors.newFixedThreadPool(3)
    private val guardadas = object : LruCache<Long, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(k: Long, v: Bitmap) = v.byteCount }

    override fun onCreate(b: Bundle?) { super.onCreate(b); almacen = Almacen(this); ir(b?.getString("ver") ?: intent.getStringExtra("ver") ?: "inicio") }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); todo = null; reporte = null; ir(i.getStringExtra("ver") ?: "inicio") }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("ver", viendo) }
    override fun onStart() { super.onStart(); Pantallas.entra() }
    override fun onStop() { super.onStop(); Pantallas.sale() }
    override fun onRestart() { super.onRestart(); if (pidiendo) { pidiendo = false; todo = null; reporte = null; ir(viendo) } else if (viendo == "apps" || viendo == "sin_usar" || viendo == "inicio") ir(viendo) } // volvió de dar un permiso o de desinstalar
    override fun onDestroy() { vuelta++; fotos.shutdownNow(); super.onDestroy() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (viendo == "inicio" || intent.getStringExtra("ver") == viendo) @Suppress("DEPRECATION") super.onBackPressed() else ir("inicio") }

    private fun ir(a: String) {
        viendo = a; vuelta++; elegidas.clear(); grupos = emptyList(); lista = null
        when { a == "apps" -> apps(); a == "sin_usar" -> sinUsar(); a == "optimizar" -> { viendo = "inicio"; intent.putExtra("ver", "inicio"); inicio(true) }; a == "cache" -> { cache(); viendo = "inicio"; inicio() }; else -> OrdenesLimpieza.lista(a)?.let { orden = it; elegir(it) } ?: inicio() }
    }

    private fun marco(titulo: String, atras: Boolean, dentro: LinearLayout.() -> Unit) {
        val guia = when (viendo) { "apps", "sin_usar" -> "Revisar tus apps"; "repetidos" -> "Archivos repetidos"; else -> "Limpiar el teléfono" }
        val c = Hud.columna(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true; addView(Hud.encabezado(context, titulo, atras = { if (atras) ir("inicio") else finish() }, acciones = listOf(Hud.ayuda(context, guia)))) }
        c.dentro(); setContentView(c)
    }

    /** Lee el índice una vez y lo guarda mientras la pantalla está abierta. */
    private fun conTodo(f: (List<Cosa>) -> Unit) {
        todo?.let { return f(it) }; val v = vuelta
        thread { val l = runCatching { almacen.todo() }.getOrDefault(emptyList()); runOnUiThread { if (v == vuelta && !isDestroyed) { todo = l; f(l) } } }
    }

    /** Con el permiso amplio recorre carpeta por carpeta, también lo oculto; sin él, solo lo que Android tiene en su índice. */
    private fun conCarpetas(dice: (String) -> Unit, f: (List<Cosa>, Rastreo.Reporte?) -> Unit) = conTodo { t ->
        val ya = reporte; if (!almacen.veTodo || ya != null) return@conTodo f(t, ya)
        val v = vuelta; var antes = 0L
        thread { val r = runCatching { almacen.recorrer({ n, b -> val x = android.os.SystemClock.uptimeMillis(); if (x - antes > 120) { antes = x; runOnUiThread { if (v == vuelta) dice("Llevo ${"%,d".format(n)} archivos revisados · ${peso(b)} de basura") } } }, { v == vuelta }) }.getOrNull()
            runOnUiThread { if (v == vuelta && !isDestroyed) { reporte = r; f(t, r) } } }
    }

    // ------------------------------------------------------------ inicio
    /** Arriba, cómo está el teléfono en una frase y un botón. Luego, qué lo frena, qué se puede borrar y qué lo haría sentirse más rápido. */
    private fun inicio(optimizar: Boolean = false) = marco("Limpiar y acelerar", false) {
        val c = Hud.columna(context).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        val rollo = ScrollView(context).apply { addView(c) }; addView(rollo, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)); intent.getStringExtra("cual")?.let { x -> intent.removeExtra("cual"); rollo.postDelayed({ Hud.senalar(rollo, x) }, 1200) }
        val e = almacen.espacio(); val mia = vuelta; val d = Diagnostico(this@LimpiarActivity)

        val como = Hud.panel(context, "Cómo está tu teléfono"); c.addView(como)
        val frase = Hud.texto(context, "Revisando…", 22f); como.agregar(frase)
        val hecho = Hud.texto(context, intent.getStringExtra("hecho").orEmpty(), 15f, Hud.VERDE).apply { visibility = if (text.isBlank()) View.GONE else View.VISIBLE }; intent.removeExtra("hecho"); como.agregar(hecho, 6)
        como.addView(medidor("Espacio", "${peso(e.libre)} libres de ${peso(e.total)}", e.porciento, e.lleno))
        val resto = Hud.columna(context); como.addView(resto)
        val boton = Hud.boton(context, "Optimizar", Hud.VERDE) {}; como.agregar(boton, 14)
        val nota = Hud.texto(context, "", 13f, Hud.SUAVE); como.agregar(nota, 6)
        val frenos = Hud.panel(context, "Qué lo frena").apply { visibility = View.GONE }; c.addView(frenos)

        if (!almacen.veMedios) c.addView(Hud.panel(context, "Permiso").apply {
            agregar(Hud.texto(context, "Para enseñarte qué ocupa espacio necesito ver tus fotos, videos y audios. Se quedan en el teléfono: no los subo ni los mando a ningún lado.", 14f, Hud.SUAVE))
            agregar(Hud.boton(context, "Dar permiso", Hud.VERDE) { pidiendo = false; requestPermissions(almacen.permisosDeMedios(), 1) }, 10, WRAP_CONTENT)
        })
        val p = Hud.panel(context, "Qué puedes borrar"); c.addView(p)
        val listas = Hud.columna(context); p.addView(listas)
        fun poner(t: List<Cosa>?) {
            listas.removeAllViews()
            val l = Lista.entries.filter { it != Lista.FACILES && (it != Lista.PAPELERA || almacen.hayPapelera) }.map { x -> x to if (t == null || x == Lista.REPETIDOS || x == Lista.PAPELERA) null else Criba.lista(x, t).let { y -> y.size to y.sumOf { it.tamano } } }
            listas.agregar(Hud.boton(context, "Buscar basura en todo el teléfono", Hud.VERDE) { ir(Lista.FACILES.id) }, 4)
            val orden = listOf(Lista.REPETIDOS, Lista.PESADOS)
            for ((x, n) in l.sortedWith(compareBy({ orden.indexOf(it.first).let { i -> if (i < 0) 9 else i } }, { if (it.first == Lista.PAPELERA) 1 else 0 }, { -(it.second?.second ?: 0) }))) if (n == null || n.first > 0)
                listas.agregar(renglon(x.titulo, when { n != null -> "${peso(n.second)} · ${n.first} ${if (n.first == 1) "archivo" else "archivos"}"; x == Lista.REPETIDOS -> "Copias idénticas; siempre se queda una"; x == Lista.PAPELERA -> "Lo borrado se guarda aquí 30 días"; else -> "" }) { ir(x.id) }, 8)
        }
        poner(null); if (almacen.veMedios) conTodo { poner(it) }
        if (!almacen.veTodo && Build.VERSION.SDK_INT >= 30) p.addView(Hud.columna(context).apply {
            agregar(Hud.texto(context, "Para ver también documentos, descargas e instaladores hace falta «Acceso a todos los archivos». Es opcional y es un permiso amplio: lo uso solo para esto y lo quitas ahí mismo. Sin él, solo fotos, videos y audios.", 13f, Hud.SUAVE), 14)
            agregar(Hud.boton(context, "Abrir el permiso") { pedirTodo() }, 8, WRAP_CONTENT)
        })
        val rapido = Hud.panel(context, "Para que se sienta más rápido").apply { visibility = View.GONE }; c.addView(rapido)
        c.addView(Hud.panel(context, "Apps").apply {
            agregar(renglon("Revisar mis apps", "Las que tienen permisos fuertes o llegaron por fuera de una tienda") { ir("apps") }, 8)
            agregar(renglon("Apps que no uso", if (d.veUso) "Las que no abres hace más de un mes" else "Necesita un permiso opcional; te lo explico ahí") { ir("sin_usar") }, 8)
            agregar(renglon("Cuánto ocupa cada app", "Lo abre Android") { abrir(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)) }, 8)
            if (almacen.veTodo && Build.VERSION.SDK_INT >= 30) agregar(renglon("Borrar la caché de las apps", "Android te pide confirmarlo") { cache() }, 8)
        })
        c.addView(Hud.panel(context, "Avisarme").apply {
            val a = Ajustes(context); val b = Hud.boton(context, "") {}
            fun pinta() { b.text = AvisoLimpieza.CADA.firstOrNull { it.second == a.avisoLimpieza }?.first ?: "Cada ${a.avisoLimpieza} días" }; pinta()
            agregar(Hud.texto(context, "Reviso el teléfono y te dejo una notificación solo si encuentro algo que valga la pena.", 14f, Hud.SUAVE))
            b.setOnClickListener { Hud.dialogo(context).setTitle("¿Cada cuánto te aviso?").setItems(AvisoLimpieza.CADA.map { it.first }.toTypedArray()) { _, i -> a.avisoLimpieza = AvisoLimpieza.CADA[i].second; AvisoLimpieza.programar(context); pinta() }.show() }
            agregar(b, 10, WRAP_CONTENT)
        })

        fun mostrar(m: Medidas) {
            val l = Diagnostico.revisar(m); val f = Diagnostico.frenos(l)
            frase.text = when (f.size) { 0 -> "Va bien. No encontré nada que lo frene."; 1 -> "Encontré una cosa que lo frena."; else -> "Encontré ${f.size} cosas que lo frenan." }; frase.setTextColor(if (f.isEmpty()) Hud.VERDE else Hud.AMBAR)
            resto.removeAllViews()
            resto.addView(medidor("Memoria", "${peso(m.ramLibre)} libres de ${peso(m.ramTotal)}", ((m.ramTotal - m.ramLibre) * 100 / m.ramTotal.coerceAtLeast(1)).toInt(), m.ramApretada))
            resto.addView(medidor("Temperatura", "${"%.0f".format(m.grados)} °C", (m.grados * 2).toInt(), m.termico >= 2 || m.grados >= 42f))
            val puedo = buildList { if (m.platica) add("suelto mi modelo de plática (${peso(m.bark)})"); if (m.ramApretada && BarkBotones.actual != null) add("cierro tus apps abiertas") }
            nota.text = if (puedo.isEmpty()) "Ahora no hay nada que yo pueda arreglar solo." + (if (l.isNotEmpty()) " Abajo está lo que puedes cambiar tú." else "") else "No borro nada: ${puedo.joinToString(" y ")}."
            boton.visibility = if (puedo.isEmpty()) View.GONE else View.VISIBLE
            for ((panel, x) in listOf(frenos to f, rapido to l.filter { it.que.consejo })) {
                while (panel.childCount > 1) panel.removeViewAt(1); panel.visibility = if (x.isEmpty()) View.GONE else View.VISIBLE
                for (h in x) {
                    panel.agregar(Hud.texto(context, h.que.titulo, 17f, if (h.que.consejo) Hud.TEXTO else Hud.AMBAR), 14); panel.agregar(Hud.texto(context, h.detalle + if (h.que == Freno.REINICIO && BarkBotones.actual == null) " Deja apretado el botón de encendido." else "", 14f, Hud.SUAVE), 4)
                    h.que.boton?.takeIf { h.que != Freno.REINICIO || BarkBotones.actual != null }?.let { t -> panel.agregar(Hud.boton(context, t, if (h.que.solo) Hud.VERDE else Hud.LINEA) { arreglar(h.que) }, 8, WRAP_CONTENT) }
                }
            }
        }
        boton.setOnClickListener { optimizar() }
        thread { val m = runCatching { d.medir() }.getOrNull(); runOnUiThread { if (mia == vuelta && !isDestroyed && m != null) { mostrar(m); if (optimizar) { if (boton.visibility == View.VISIBLE) optimizar() else { hecho.text = "Ya está: no había nada que yo pudiera arreglar solo."; hecho.visibility = View.VISIBLE } } } } }
    }

    private fun medidor(que: String, valor: String, lleno: Int, mal: Boolean) = Hud.columna(this).apply {
        setPadding(0, dp(10), 0, 0); val color = if (mal) Hud.AMBAR else Hud.LINEA
        addView(Hud.fila(context).apply { addView(Hud.texto(context, que, 14f, Hud.SUAVE), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.texto(context, valor, 14f, if (mal) Hud.AMBAR else Hud.TEXTO)) })
        agregar(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = lleno.coerceIn(0, 100); progressTintList = android.content.res.ColorStateList.valueOf(color); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, 2)
    }

    private fun renglon(titulo: String, nota: String, f: () -> Unit) = Hud.renglon(this, titulo, nota, relleno = Hud.PANEL2, alTocar = f)

    private fun arreglar(q: Freno) { when (q) {
        Freno.ESPACIO -> ir(if (almacen.veMedios) "pesados" else "inicio")
        Freno.MEMORIA -> if (BarkBotones.actual != null) optimizar() else { aviso("Para eso necesito el permiso de accesibilidad. Es opcional y está explicado aquí."); startActivity(Intent(this, mx.digipyme.bark.ui.AjustesActivity::class.java).putExtra("ir", "permisos")) }
        Freno.BARK -> optimizar(false)
        Freno.AHORRO -> abrir(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
        Freno.REINICIO -> BarkBotones.actual?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
        Freno.LECTORES -> abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        Freno.ANIMACIONES -> if (Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1) abrir(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) else abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        Freno.ARRANQUE -> abrir(Intent().setComponent(android.content.ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")), Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
        Freno.SIN_USAR -> ir("sin_usar")
        Freno.CACHE -> cache()
        Freno.FONDO -> abrir(Intent(Intent.ACTION_SET_WALLPAPER))
        Freno.CALOR -> Unit
    } }

    /** Cerrar las apps recientes también quita esta pantalla: al terminar se vuelve a abrir con lo que cambió. */
    private fun optimizar(cerrar: Boolean = true) {
        if (ocupado) return; ocupado = true; val ctx = applicationContext; aviso("Optimizando…")
        thread { val r = Diagnostico(ctx).optimizar(cerrar); ocupado = false
            val i = Intent(ctx, LimpiarActivity::class.java).putExtra("ver", "inicio").putExtra("hecho", r.texto).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { ctx.startActivity(i) }; mx.digipyme.bark.servicio.ServicioBark.actual?.anunciar(r.texto) }
    }

    // ------------------------------------------------------------ apps que no usa
    private fun sinUsar() = marco("Apps que no uso", intent.getStringExtra("ver") != "sin_usar") {
        val c = Hud.columna(context).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        addView(ScrollView(context).apply { addView(c) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)); val d = Diagnostico(this@LimpiarActivity)
        if (!d.veUso) {
            c.agregar(Hud.texto(context, "Para saber cuáles no abres, Android pide un permiso que se llama «Acceso al uso». Deja ver qué apps abres y cuándo, y cuánto pesa cada una. Es opcional, no sale del teléfono y lo quitas ahí mismo.", 15f, Hud.SUAVE), 0)
            c.agregar(Hud.boton(context, "Abrir el permiso", Hud.VERDE) { pidiendo = true; abrir(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName")), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, 12, WRAP_CONTENT); return@marco
        }
        val espera = Hud.texto(context, "Revisando…", 15f); c.agregar(espera, 0); val mia = vuelta
        thread { val l = d.sinUsar(); runOnUiThread { if (mia == vuelta && !isDestroyed) {
            espera.text = if (l.isEmpty()) "No encontré apps que lleves más de un mes sin abrir." else "Sin abrir hace más de un mes, las más pesadas primero. Android te pregunta antes de quitar cada una, y se borra lo que tengas guardado en ella."
            for (a in l) c.addView(Hud.panel(context, a.nombre).apply {
                agregar(Hud.texto(context, "${a.dias} días sin abrir" + if (a.peso > 0) " · ${peso(a.peso)}" else "", 14f, Hud.SUAVE), 6)
                agregar(Hud.boton(context, "Desinstalar", Hud.ROSA) { abrir(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.paquete}"))) }, 10, WRAP_CONTENT)
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) })
        } } }
    }

    private fun cache() { if (almacen.veTodo && Build.VERSION.SDK_INT >= 30) runCatching { @Suppress("DEPRECATION") startActivityForResult(Intent(StorageManager.ACTION_CLEAR_APP_CACHE), 3) }.onFailure { abrir(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) } else abrir(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }

    // ------------------------------------------------------------ elegir y borrar
    private fun elegir(l: Lista) = marco(l.titulo, intent.getStringExtra("ver") != l.id || l == Lista.PAPELERA) {
        val aviso = Hud.texto(context, "Buscando…", 14f, Hud.SUAVE).apply { setPadding(dp(16), dp(10), dp(16), dp(8)) }; addView(aviso)
        if (!almacen.veMedios) { aviso.text = "Primero necesito tu permiso para ver los archivos."; agregar(Hud.boton(context, "Dar permiso", Hud.VERDE) { requestPermissions(almacen.permisosDeMedios(), 1) }, 8, WRAP_CONTENT); return@marco }
        val necesitaTodo = !almacen.veTodo && l in setOf(Lista.DOCUMENTOS, Lista.SOBRAS, Lista.DESCARGAS, Lista.FACILES)
        if (necesitaTodo && Build.VERSION.SDK_INT >= 30) addView(Hud.panel(context, "Ver todo el teléfono").apply {
            agregar(Hud.texto(context, "Para entrar a todas las carpetas, también las ocultas, Android pide «Acceso a todos los archivos». Es opcional, lo uso solo para esto y lo quitas ahí mismo.", 14f, Hud.SUAVE))
            agregar(Hud.boton(context, "Abrir el permiso", Hud.VERDE) { pedirTodo() }, 10, WRAP_CONTENT)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(4), dp(16), dp(8)) })
        val v = ListView(context).apply { divider = null; adapter = Adaptador(); isFastScrollEnabled = true }; lista = v
        addView(v, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        pie = Hud.texto(context, "", 15f)
        addView(Hud.columna(context).apply {
            setBackgroundColor(Hud.PANEL); setPadding(dp(16), dp(10), dp(16), dp(12)); addView(pie)
            addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(Hud.fila(context).apply {
                fun mas(t: String, color: Int = Hud.LINEA, f: () -> Unit) = Hud.boton(context, t, color, f).also { addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8); topMargin = dp(8) }) }
                if (l == Lista.PAPELERA) { botonBorrar = mas("Restaurar", Hud.VERDE) { restaurar() }; mas("Borrar para siempre", Hud.ROSA) { confirmar(true) } } else botonBorrar = mas("Borrar", Hud.ROSA) { confirmar(false) }
                if (l == Lista.FACILES) mas("Limpiar lo marcado", Hud.VERDE) { confirmar(false) }.also { botonBorrar?.visibility = View.GONE; botonBorrar = it }
                mas(if (l == Lista.REPETIDOS) "Marcar copias" else "Todo") { marcarTodo() }; mas("Nada") { elegidas.clear(); refrescar() }
            }) })
        })
        fun llenar(x: List<Any>, nota: String) {
            filas = x; (v.adapter as BaseAdapter).notifyDataSetChanged(); refrescar()
            aviso.text = when { necesitaTodo && x.isEmpty() -> "Para ver estos archivos hace falta «Acceso a todos los archivos». Está explicado en la pantalla de Limpiar."; x.isEmpty() -> "No hay nada aquí."; else -> nota + if (necesitaTodo) " Sin «Acceso a todos los archivos» solo veo una parte." else "" }
            aviso.visibility = if (aviso.text.isBlank()) View.GONE else View.VISIBLE
        }
        val mia = vuelta
        when (l) {
            Lista.PAPELERA -> thread { val x = runCatching { almacen.papelera() }.getOrDefault(emptyList()).sortedByDescending { it.fecha }; runOnUiThread { if (mia == vuelta) llenar(x, l.nota) } }
            Lista.FACILES -> conCarpetas({ aviso.text = it }) { t, r ->
                val f = ArrayList<Any>(); val porRuta = t.associateBy { it.ruta }; var n = 0L
                if (r == null) { val x = Criba.lista(l, t); f.addAll(x) } else for ((c, x) in r.basura) { val y = almacen.comoCosas(x, porRuta, n); n -= x.size; f.add("${c.titulo} · ${if (c == Rastreo.Clase.VACIOS) "%,d".format(x.size) else peso(x.sumOf { it.tamano })}"); f.addAll(y); if (c.marcado) y.forEach { elegidas[it.id] = it } }
                llenar(f, if (r == null) "Capturas de hace más de dos meses, instaladores y descargas a medias." else "Revisé ${"%,d".format(r.archivos.size)} archivos y encontré ${peso(r.bytes)}. ${l.nota}")
            }
            Lista.REPETIDOS -> conCarpetas({ aviso.text = it }) { idx, r -> thread {
                val porRuta = idx.associateBy { it.ruta }; val t = if (r == null) idx else idx + almacen.comoCosas(r.archivos.filter { it.ruta !in porRuta }, porRuta, -1_000_000)
                var antes = -1
                val g = Criba.repetidos(t, { contentResolver.openInputStream(it.uri) }, { n -> if (n != antes) { antes = n; runOnUiThread { if (mia == vuelta) aviso.text = "Comparando contenido… $n %" } } }, { mia == vuelta })
                runOnUiThread { if (mia == vuelta && !isDestroyed) { grupos = g; marcarCopias(); val f = ArrayList<Any>(); g.forEachIndexed { i, x -> f.add("${i + 1}.  ${x.size} iguales de ${peso(x[0].tamano)}"); f.addAll(x) }; llenar(f, l.nota) } }
            } }
            Lista.PESADOS -> conCarpetas({ aviso.text = it }) { idx, r -> val porRuta = idx.associateBy { it.ruta }; llenar(Criba.lista(l, if (r == null) idx else idx + almacen.comoCosas(r.archivos.filter { it.tamano >= 20_000_000 && it.ruta !in porRuta }, porRuta, -5_000_000)), l.nota) }
            else -> conTodo { t -> llenar(Criba.lista(l, t), l.nota) }
        }
    }

    private fun marcarCopias() { elegidas.clear(); grupos.forEach { g -> g.drop(1).forEach { elegidas[it.id] = it } } }
    private fun marcarTodo() { if (grupos.isNotEmpty()) marcarCopias() else filas.filterIsInstance<Cosa>().forEach { elegidas[it.id] = it }; refrescar() }
    private fun refrescar() {
        val n = elegidas.size
        pie?.text = if (n == 0) "Toca los que quieras. Toca la imagen para verla." else "$n ${if (n == 1) "elegido" else "elegidos"} · ${peso(elegidas.values.sumOf { it.tamano })}"
        botonBorrar?.alpha = if (n == 0) 0.4f else 1f; (lista?.adapter as? BaseAdapter)?.notifyDataSetChanged()
    }

    private fun confirmar(siempre: Boolean) {
        val l = elegidas.values.toList(); if (l.isEmpty()) return aviso("Primero elige qué borrar.")
        val sinCopia = grupos.count { g -> g.all { it.id in elegidas } }
        val definitivo = siempre || !almacen.hayPapelera || l.all { it.suelto }; val sueltos = l.count { it.suelto }
        val texto = buildString {
            for (c in l.take(6)) append("·  ${c.nombre} (${peso(c.tamano)})\n"); if (l.size > 6) append("·  y ${l.size - 6} más\n")
            append("\nEn total ${peso(l.sumOf { it.tamano })}. ")
            append(if (definitivo) "Esto es definitivo: no se pueden recuperar." else "Van a la papelera y los puedes regresar durante 30 días. El espacio se libera al vaciarla.")
            if (!definitivo && sueltos > 0) append(" ${if (sueltos == 1) "Uno se borra" else "$sueltos se borran"} de una vez, porque Android no los tiene en su papelera.")
            if (l.any { "whatsapp" in it.ruta.lowercase() }) append(" Los de WhatsApp también dejarán de verse en el chat.")
            if (sinCopia > 0) append("\n\nOjo: en $sinCopia ${if (sinCopia == 1) "grupo marcaste" else "grupos marcaste"} todas las copias, así que no quedará ninguna.")
        }
        Hud.dialogo(this).setTitle(if (definitivo) "¿Borro ${cuantos(l)} para siempre?" else "¿Mando ${cuantos(l)} a la papelera?").setMessage(texto)
            .setPositiveButton(if (definitivo) "Borrar" else "A la papelera") { _, _ -> correr(l, { if (siempre) almacen.borrar(l) else almacen.tirar(l) }, if (definitivo) "Listo, borrado." else "Listo, a la papelera.") }.setNegativeButton("Cancelar", null).show()
    }
    private fun pedirTodo() { pidiendo = true; if (Build.VERSION.SDK_INT >= 30) abrir(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")), Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    private fun cuantos(l: List<Cosa>) = if (l.size == 1) "un archivo" else "${l.size} archivos"
    private fun restaurar() { val l = elegidas.values.toList(); if (l.isEmpty()) aviso("Primero elige qué regresar.") else correr(l, { almacen.restaurar(l) }, "Listo, regresó a su lugar.") }

    private fun correr(l: List<Cosa>, hacer: () -> Almacen.Resultado, listo: String) {
        fun fin(n: Int) { aviso(if (n == l.size) listo else if (n == 0) "Android no me dejó con ${if (l.size == 1) "ese archivo" else "esos archivos"}." else "$listo Android no me dejó con ${l.size - n}."); todo = null; reporte = null; ir(viendo) }
        thread {
            val r = runCatching(hacer)
            runOnUiThread { if (!isDestroyed) r.onSuccess { x ->
                if (x.permiso == null) fin(x.hechas) else { alConfirmar = { fin(l.size) }; @Suppress("DEPRECATION") startIntentSenderForResult(x.permiso, 2, null, 0, 0, 0) }
            }.onFailure { aviso("No pude hacerlo: ${it.message ?: "Android no me dejó"}.") } }
        }
    }

    @Deprecated("Deprecated in Java") override fun onActivityResult(q: Int, r: Int, d: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(q, r, d)
        if (q == 2) { val f = alConfirmar; alConfirmar = null; if (r == RESULT_OK) f?.invoke() else aviso("No cambié nada.") }
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(c, p, r); todo = null
        if (!almacen.veMedios && r.isNotEmpty() && p.none { shouldShowRequestPermissionRationale(it) }) { pidiendo = true; abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } else ir(viendo)
    }

    private inner class Adaptador : BaseAdapter() {
        override fun getCount() = filas.size
        override fun getItem(i: Int) = filas[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(i: Int) = if (filas[i] is Cosa) 0 else 1
        override fun isEnabled(i: Int) = false
        override fun getView(i: Int, v: View?, g: ViewGroup): View {
            val x = filas[i]
            if (x !is Cosa) return (v as? TextView ?: Hud.texto(g.context, "", 15f, Hud.LINEA, true).apply { setPadding(dp(16), dp(16), dp(16), dp(4)) }).apply { text = x.toString() }
            val f = v as? Fila ?: Fila()
            return f.apply { pon(x) }
        }
    }

    private inner class Fila : LinearLayout(this@LimpiarActivity) {
        private val foto = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Hud.PANEL2) }
        private val letra = Hud.texto(context, "", 13f, Hud.SUAVE, true).apply { gravity = Gravity.CENTER }
        private val nombre = Hud.texto(context, "", 15f).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }
        private val nota = Hud.texto(context, "", 13f, Hud.SUAVE).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        private val caja = CheckBox(context).apply { isClickable = false; isFocusable = false; buttonTintList = android.content.res.ColorStateList.valueOf(Hud.LINEA); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        private var senal: CancellationSignal? = null; private var cual = 0L
        init {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(6), dp(16), dp(6)); minimumHeight = dp(68)
            addView(android.widget.FrameLayout(context).apply { addView(foto, MATCH_PARENT, MATCH_PARENT); addView(letra, MATCH_PARENT, MATCH_PARENT) }, LayoutParams(dp(56), dp(56)).apply { marginEnd = dp(12) })
            addView(Hud.columna(context).apply { addView(nombre); addView(nota) }, LayoutParams(0, WRAP_CONTENT, 1f)); addView(caja)
        }
        fun pon(c: Cosa) {
            nombre.text = c.nombre; val si = c.id in elegidas; caja.isChecked = si; setBackgroundColor(if (si) Hud.PANEL2 else Hud.FONDO)
            val queda = grupos.isNotEmpty() && grupos.any { it[0].id == c.id } && !si
            nota.text = "${if (c.mime == Almacen.CARPETA) "Carpeta vacía" else peso(c.tamano)} · ${c.carpeta} · ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(c.fecha))}"; nota.setTextColor(if (queda) Hud.VERDE else Hud.SUAVE); if (queda) nota.text = "Se queda · ${nota.text}"
            contentDescription = "${c.nombre}, ${nota.text}, ${if (si) "elegido" else "sin elegir"}"
            setOnClickListener { if (elegidas.remove(c.id) == null) elegidas[c.id] = c; refrescar() }
            foto.contentDescription = "Ver ${c.nombre}"; foto.setOnClickListener { ver(c) }
            if (cual == c.id) return
            cual = c.id; senal?.cancel(); foto.setImageDrawable(null); letra.text = c.ruta.substringAfterLast('.', "").take(4).uppercase()
            guardadas.get(c.id)?.let { foto.setImageBitmap(it); letra.text = ""; return }
            if (c.suelto || c.tipo != Tipo.FOTO && c.tipo != Tipo.VIDEO || Build.VERSION.SDK_INT < 29) return
            val s = CancellationSignal(); senal = s
            runCatching { fotos.execute { val b = runCatching { contentResolver.loadThumbnail(c.uri, Size(dp(72), dp(72)), s) }.getOrNull() ?: return@execute
                runOnUiThread { guardadas.put(c.id, b); if (cual == c.id) { foto.setImageBitmap(b); letra.text = "" } } } }
        }
    }

    /** Las fotos se ven aquí; lo demás, con la app que tengas para eso. */
    private fun ver(c: Cosa) {
        if (c.suelto && c.tipo != Tipo.FOTO) { Hud.dialogo(this).setTitle(c.nombre).setMessage("${if (c.mime == Almacen.CARPETA) "Carpeta vacía" else peso(c.tamano)}\n\n${c.ruta.substringAfter("/storage/emulated/0/")}").setPositiveButton("Cerrar", null).show(); return }
        if (c.tipo != Tipo.FOTO) return abrir(Intent(Intent.ACTION_VIEW).setDataAndType(c.uri, c.mime.ifBlank { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        val v = ImageView(this).apply { adjustViewBounds = true; setBackgroundColor(Hud.FONDO); contentDescription = c.nombre }
        thread {
            val b = runCatching { val m = BitmapFactory.Options().apply { inJustDecodeBounds = true }; contentResolver.openInputStream(c.uri)!!.use { BitmapFactory.decodeStream(it, null, m) }
                var n = 1; while (maxOf(m.outWidth, m.outHeight) / n > 1600) n *= 2; contentResolver.openInputStream(c.uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = n }) } }.getOrNull()
            runOnUiThread { if (!isDestroyed) if (b == null) aviso("No pude abrir esa foto.") else { v.setImageBitmap(b); Hud.dialogo(this).setTitle(c.nombre).setMessage("${peso(c.tamano)} · ${c.ruta.substringAfter("/storage/emulated/0/").substringBeforeLast('/')}").setView(v)
                .setPositiveButton(if (c.id in elegidas) "Quitar marca" else "Marcar") { _, _ -> if (elegidas.remove(c.id) == null) elegidas[c.id] = c; refrescar() }.setNegativeButton("Cerrar", null).show() } }
        }
    }

    // ------------------------------------------------------------ apps
    private fun apps() = marco("Revisar mis apps", intent.getStringExtra("ver") != "apps") {
        val c = Hud.columna(context).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        addView(ScrollView(context).apply { addView(c) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        c.agregar(Hud.texto(context, "No soy un antivirus. Estas apps no son virus por salir aquí: tienen permisos fuertes o llegaron por fuera de una tienda, y vale la pena que reconozcas cada una. Play Protect sí las analiza.", 14f, Hud.SUAVE), 0)
        c.agregar(Hud.boton(context, "Abrir Play Protect") { abrir(RevisionApps.playProtect(), Intent(Settings.ACTION_SECURITY_SETTINGS)) }, 10, WRAP_CONTENT)
        val espera = Hud.texto(context, "Revisando…", 15f); c.agregar(espera, 14); val mia = vuelta
        thread {
            val l = runCatching { RevisionApps.revisar(this@LimpiarActivity) }.getOrDefault(emptyList())
            runOnUiThread { if (mia == vuelta && !isDestroyed) {
                espera.text = if (l.isEmpty()) "No encontré ninguna que llame la atención." else if (l.size == 1) "Una app para mirar:" else "${l.size} apps para mirar, las de más permisos primero:"
                for (a in l) c.addView(Hud.panel(context, a.nombre).apply {
                    for (m in a.motivos) agregar(Hud.texto(context, "·  $m", 14f), 6)
                    agregar(Hud.texto(context, a.paquete, 12f, Hud.TENUE), 6)
                    agregar(Hud.fila(context).apply {
                        addView(Hud.boton(context, "Ver o detener") { abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.paquete}"))) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
                        addView(Hud.boton(context, "Desinstalar", Hud.ROSA) { abrir(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.paquete}"))) })
                    }, 10, WRAP_CONTENT)
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) })
            } }
        }
    }

    private fun abrir(vararg i: Intent) { for (x in i) { try { startActivity(x); return } catch (e: Exception) { continue } }; aviso("No encontré con qué abrirlo en este teléfono.") }
    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}
