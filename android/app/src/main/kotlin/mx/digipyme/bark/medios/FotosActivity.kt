package mx.digipyme.bark.medios

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import java.util.concurrent.Executors

/** Quitar el fondo, bajar el peso y cambiar el formato. Con una foto se ve y se corrige; con varias se hace todo de corrido. */
class FotosActivity : PantallaMedios() {
    private enum class Que(val nombre: String) { FONDO("Quitar fondo"), PESO("Bajar peso"), FORMATO("Cambiar formato") }
    private var fotos: List<Uri> = emptyList(); private var que = Que.FONDO; private var fondo = ""; private var tope = 0L; private var lado = 0; private var sinLugar = false; private var formato = Fotos.Formato.JPG; private var otra: Bitmap? = null
    private var original: Bitmap? = null; private var recorte: Bitmap? = null; private var trabajando = ""; private var trabajo: Trabajo.Imagenes? = null; private var vista = 0
    private lateinit var foto: VistaRecorte; private lateinit var estado: TextView; private lateinit var barra: ProgressBar; private lateinit var opciones: LinearLayout; private lateinit var pie: LinearLayout
    private val hilo = Executors.newSingleThreadExecutor()

    override fun onCreate(b: Bundle?) { super.onCreate(b); armar(); recibir(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); recibir(i) }
    override fun onDestroy() { hilo.shutdown(); super.onDestroy() }

    @Suppress("DEPRECATION")
    private fun recibir(i: Intent) {
        if (i.getBooleanExtra("menu", false)) { conMenu = true; fotos = emptyList(); trabajo = null; menu(); return }
        if (enMenu) armar()
        i.getStringExtra("que")?.let { que = Que.valueOf(it) }; fondo = i.getStringExtra("fondo") ?: fondo; tope = i.getLongExtra("tope", tope); i.getStringExtra("formato")?.let { f -> formato = Fotos.Formato.valueOf(f) }; sinLugar = i.getBooleanExtra("sinLugar", sinLugar)
        if (i.getBooleanExtra("resultado", false)) { trabajo = (Tareas.actual ?: Tareas.ultimo) as? Trabajo.Imagenes; trabajo?.let { fotos = it.fotos }; if (trabajo == null) { finish(); return } }
        i.getParcelableArrayListExtra<Uri>("fotos")?.let { poner(it) }
        val cuantas = i.getIntExtra("ultimas", 0); val cual = i.getStringExtra("cual")
        if (cuantas > 0 || cual != null) conPermiso(Archivos.Tipo.FOTO) { si -> val l = if (!si) emptyList() else Archivos.recientes(this, Archivos.Tipo.FOTO).let { r -> if (cual != null) Archivos.parecidos(r, cual) else r.take(cuantas) }
            if (l.isEmpty()) { aviso(if (si) "No encontré esa foto. Elígela tú." else "Sin ese permiso no veo tus fotos. Elígelas tú."); pedirFotos() } else if (cual != null && l.size > 1) Hud.dialogo(this).setTitle("Encontré ${l.size}. ¿Cuál es?").setItems(l.map { "${it.nombre}\n${Archivos.cuando(it)}" }.toTypedArray()) { _, k -> poner(listOf(l[k].uri)) }.show() else poner(l.map { it.uri }) }
        else if (i.getBooleanExtra("elegir", false) || fotos.isEmpty()) pedirFotos()
        for (k in listOf("resultado", "fotos", "ultimas", "cual", "elegir")) i.removeExtra(k); pintar()
    }
    private fun pedirFotos() = elegir(arrayOf("image/*"), varias = true) { poner(it) }

    private fun poner(l: List<Uri>) {
        fotos = l; trabajo = null; recorte = null; original = null; val v = ++vista; trabajando = "Abriendo la foto…"; pintar()
        hilo.execute { val r = runCatching { Fotos.abrir(this, l[0], 4096) }; runOnUiThread { if (v == vista && !isDestroyed) { trabajando = ""; original = r.getOrNull(); original?.let { foto.poner(it, null) } ?: aviso(r.exceptionOrNull()?.message ?: "No pude abrir esa foto."); pintar(); if (que == Que.FONDO && fotos.size == 1) separar() } } }
    }
    private fun separar() {
        val b = original ?: return; if (recorte != null) return; val v = vista; trabajando = "Buscando qué está al frente…"; pintar()
        hilo.execute { val r = runCatching { val m = Fondo.mascara(this, b); if (!Fondo.hayAlgo(m)) null else Fondo.recortar(b, m) }; r.exceptionOrNull()?.let { android.util.Log.e("Bark", "fondo", it) }
            runOnUiThread { if (v != vista || isDestroyed) return@runOnUiThread; trabajando = ""; val x = r.getOrNull(); if (x == null) aviso(if (r.isFailure) "No pude quitar el fondo de esa foto." else "No encontré a nadie ni nada al frente en esa foto.") else { recorte = x; foto.poner(b, x) }; pintar() } }
    }

    // ------------------------------------------------------------ pantalla
    /** Al entrar sin fotos: primero qué quieres hacer, y luego cuáles. */
    private fun menu() {
        val c = Hud.columna(this).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        c.agregar(Hud.texto(this, "¿Qué le hago a tus fotos? Puedes elegir una o varias.", 15f, Hud.SUAVE), 0)
        for ((q, nota) in listOf(Que.FONDO to "Deja solo a la persona o el objeto, y cámbialo por un color u otra foto", Que.PESO to "Para mandarlas o subirlas más rápido", Que.FORMATO to "A JPG, PNG o WebP"))
            c.agregar(Hud.renglon(this, q.nombre, nota, mx.digipyme.bark.R.drawable.i_foto) { que = q; armar(); pintar(); pedirFotos() }, 10)
        c.agregar(Hud.texto(this, "Guardo una copia: tus fotos originales no se tocan, y nada sale de tu teléfono.", 13f, Hud.TENUE), 16)
        mostrar(Hud.pantalla(this, encabezado("Fotos", "Quitar el fondo y aligerar fotos"), c)); enMenu = true
    }
    private var enMenu = false
    /** Sin fotos elegidas todavía, regresar lleva a las opciones y no fuera de la pantalla. */
    override fun atras() { if (!enMenu && fotos.isEmpty() && conMenu) menu() else finish() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() = atras()
    private var conMenu = false

    private fun armar() {
        enMenu = false
        val c = raiz(); c.addView(encabezado("Fotos", "Quitar el fondo y aligerar fotos", Hud.accion(this, "Otras") { pedirFotos() }))
        foto = VistaRecorte(this).apply { contentDescription = "Tu foto"; alCambiar = { pintarOpciones() } }; c.addView(foto, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        estado = Hud.texto(this, "", 14f, Hud.SUAVE).apply { setPadding(dp(16), dp(6), dp(16), dp(4)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }; c.addView(estado); barra = barra(); c.addView(barra, LinearLayout.LayoutParams(MATCH_PARENT, dp(10)).apply { setMargins(dp(16), 0, dp(16), dp(6)) })
        opciones = Hud.columna(this).apply { setPadding(dp(16), 0, dp(16), dp(4)) }; c.addView(android.widget.ScrollView(this).apply { addView(opciones) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 0f)); pie = Hud.columna(this).apply { setPadding(dp(16), dp(6), dp(16), dp(14)) }; c.addView(pie); mostrar(c)
    }

    override fun cambio() { val t = trabajo ?: return; pintarEstado(); if (t.acabo && pie.tag != "hecho") { pintar(); t.hechas.firstOrNull()?.let { ensenar(it) } } }
    /** Al terminar se ve la copia, no la original. */
    private fun ensenar(g: Archivos.Guardado) { val v = vista; if (!hilo.isShutdown) hilo.execute { val b = runCatching { Fotos.abrir(this, g.uri, 2048) }.getOrNull() ?: return@execute; val t = Fotos.transparente(b); runOnUiThread { if (v == vista && !isDestroyed && trabajo?.acabo == true) { foto.color = null; foto.detras = null; foto.poner(b, if (t) b else null) } } } }
    private fun pintar() { pintarEstado(); pintarOpciones(); pintarPie() }

    private fun pintarEstado() {
        val t = trabajo; val n = fotos.size; val ocupado = trabajando.isNotEmpty() || t != null && !t.acabo; barra.visibility = if (ocupado) View.VISIBLE else View.GONE; barra.isIndeterminate = t == null || t.avance == 0; barra.progress = t?.avance ?: 0
        estado.poner(when { trabajando.isNotEmpty() -> trabajando; t != null && !t.acabo -> if (n == 1) "Trabajando…" else "Voy en ${t.hechas.size + t.ligeras + t.fallas} de $n. Puedes salir, yo sigo."; t != null -> t.falla ?: if (t.cancelado) "Cancelado." else ServicioMedios.resumen(t)
            n == 0 -> "Elige una foto, o varias a la vez."; n > 1 -> "$n fotos. Se ve la primera."; recorte != null && que == Que.FONDO -> if (foto.pincel == VistaRecorte.Pincel.NADA) "Si algo quedó mal, repásalo con el dedo." else "Un dedo repasa; dos dedos acercan."; else -> original?.let { "${it.width} × ${it.height}, ${Archivos.peso(Archivos.nombre(this, fotos[0]).second)}" }.orEmpty() })
    }

    private fun pintarOpciones() {
        opciones.removeAllViews(); if (fotos.isEmpty() || trabajo != null || trabajando.isNotEmpty()) return
        opciones.addView(rejilla(Que.values().map { q -> opcion(q.nombre, que == q) { que = q; foto.pincel = VistaRecorte.Pincel.NADA; original?.let { foto.poner(it, if (q == Que.FONDO) recorte else null) }; if (q == Que.FONDO && fotos.size == 1) separar(); pintar() } }, 3))
        fun fila(vararg v: View, n: Int = v.size) = opciones.agregar(rejilla(v.toList(), n), 8)
        when (que) {
            Que.FONDO -> {
                val f = listOf("" to "Transparente", "#FFFFFF" to "Blanco", "#000000" to "Negro", "difuminado" to "Difuminado", "color" to "Otro color", "foto" to "Otra foto")
                fila(*f.map { (k, t) -> val si = when (k) { "color" -> otra == null && fondo.startsWith("#") && fondo != "#FFFFFF" && fondo != "#000000"; "foto" -> otra != null; else -> otra == null && fondo == k }; opcion(t, si) { when (k) { "color" -> elegirColor(); "foto" -> elegir(arrayOf("image/*")) { u -> ponerOtra(u[0]) }; else -> { otra = null; fondo = k; pintar() } } } }.toTypedArray(), n = 3)
                foto.color = if (fondo.startsWith("#")) Color.parseColor(fondo) else null; foto.detras = otra ?: if (fondo == "difuminado") original?.let { difusa(it) } else null
                if (recorte != null && fotos.size == 1) fila(*listOf(VistaRecorte.Pincel.BORRAR to "Borrar", VistaRecorte.Pincel.REGRESAR to "Recuperar").map { (k, t) -> opcion(t, foto.pincel == k) { foto.pincel = if (foto.pincel == k) VistaRecorte.Pincel.NADA else k; foto.invalidate(); pintar() } }.toTypedArray(),
                    Hud.boton(this, when (foto.grosor) { 12f -> "Fino"; 28f -> "Medio"; else -> "Grueso" }) { foto.grosor = when (foto.grosor) { 12f -> 28f; 28f -> 56f; else -> 12f }; pintarOpciones() }.apply { contentDescription = "Grueso del dedo: $text" }, Hud.boton(this, "Deshacer") { foto.deshacer() }.apply { isEnabled = foto.editada; alpha = if (isEnabled) 1f else 0.4f }, n = 4)
            }
            Que.PESO -> {
                fila(*listOf(0L to "Automático", 1_000_000L to "Menos de 1 MB", 500_000L to "Menos de 500 KB", 200_000L to "Menos de 200 KB").map { (k, t) -> opcion(t, tope == k) { tope = k; pintarOpciones() } }.toTypedArray(), n = 2)
                fila(*listOf(0 to "Mismo tamaño", 2048 to "2048 puntos", 1080 to "1080 puntos").map { (k, t) -> opcion(t, lado == k) { lado = k; pintarOpciones() } }.toTypedArray()); fila(opcion(if (sinLugar) "Sin la ubicación" else "Quitar la ubicación", sinLugar) { sinLugar = !sinLugar; pintarOpciones() })
            }
            Que.FORMATO -> { fila(*Fotos.Formato.values().map { f -> opcion(f.nombre, formato == f) { formato = f; pintarOpciones() } }.toTypedArray()); opciones.agregar(Hud.texto(this, when (formato) { Fotos.Formato.JPG -> "JPG se abre en todos lados. Lo transparente queda en blanco."; Fotos.Formato.PNG -> "PNG no pierde calidad y guarda lo transparente, pero pesa más."; Fotos.Formato.WEBP -> "WebP pesa menos y guarda lo transparente. Algunos programas viejos no lo abren." }, 13f, Hud.SUAVE), 8) }
        }
    }
    private var suave: Pair<Bitmap, Bitmap>? = null
    private fun difusa(b: Bitmap) = suave?.takeIf { it.first === b }?.second ?: Fotos.escalar(b, 256).let { c -> Fotos.conFondo(Bitmap.createBitmap(c.width, c.height, Bitmap.Config.ARGB_8888), c, "difuminado") }.also { suave = b to it }
    private fun elegirColor() { val l = listOf("Rojo" to "#E53935", "Naranja" to "#FB8C00", "Amarillo" to "#FDD835", "Verde" to "#43A047", "Azul" to "#1E88E5", "Azul marino" to "#0D2B52", "Morado" to "#8E24AA", "Rosa" to "#EC407A", "Gris" to "#9E9E9E", "Beige" to "#EFE3CF"); Hud.dialogo(this).setTitle("Color del fondo").setItems(l.map { it.first }.toTypedArray()) { _, k -> otra = null; fondo = l[k].second; pintar() }.show() }
    private fun ponerOtra(u: Uri) { hilo.execute { val b = runCatching { Fotos.abrir(this, u, 4096) }.getOrNull(); runOnUiThread { if (b == null) aviso("No pude abrir esa foto.") else { otra = b; pintar() } } } }

    private fun pintarPie() {
        pie.removeAllViews(); pie.tag = null; val t = trabajo
        if (fotos.isEmpty()) { pie.addView(Hud.boton(this, "Elegir fotos", Hud.VERDE) { pedirFotos() }); return }
        if (t != null && !t.acabo) { pie.addView(Hud.boton(this, "Cancelar", Hud.ROSA) { Tareas.cancelar(t) }); return }
        if (t != null) { pie.tag = "hecho"; pie.addView(rejilla(listOfNotNull(if (t.hechas.isNotEmpty()) Hud.boton(this, "Compartir", Hud.VERDE) { startActivity(Archivos.compartir(t.hechas.map { it.uri }, "image/*")) } else null, if (t.hechas.isNotEmpty()) Hud.boton(this, "Ver") { ver(t.hechas[0]) } else null, Hud.boton(this, "Hacerle otra cosa") { trabajo = null; val o = original; if (o == null) poner(fotos) else { foto.poner(o, if (que == Que.FONDO) recorte else null); pintar() } }), 3)); return }
        if (trabajando.isNotEmpty()) return
        if (que == Que.FONDO && fotos.size == 1 && recorte == null) { pie.addView(Hud.boton(this, "Elegir otra foto") { pedirFotos() }); return }
        pie.addView(Hud.boton(this, if (fotos.size == 1) "Guardar copia" else "Hacer ${fotos.size} copias", Hud.VERDE) { guardar() })
    }
    private fun ver(g: Archivos.Guardado) { runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(g.uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { aviso("Está en tu galería, en la carpeta Bark.") } }

    private fun guardar() {
        if (que == Que.FONDO && fotos.size == 1) { guardarRecorte(); return }
        if (que == Que.FONDO && otra != null) { aviso("Con varias fotos usa un color, transparente o difuminado."); return }
        val t = Trabajo.Imagenes(fotos, when (que) { Que.FONDO -> Fotos.Pedido(fondo = fondo); Que.PESO -> Fotos.Pedido(bajar = true, topeBytes = tope, lado = lado, sinUbicacion = sinLugar); Que.FORMATO -> Fotos.Pedido(formato = formato) })
        intentar { Tareas.poner(this, t); trabajo = t }; pintar()
    }
    /** La que se corrigió a mano se guarda aquí mismo, tal como se ve. */
    private fun guardarRecorte() {
        val r = foto.resultado() ?: return; val b = original ?: return; val u = fotos[0]; val f = fondo; val o = otra; trabajando = "Guardando la copia…"; pintar()
        hilo.execute {
            val t = Trabajo.Imagenes(listOf(u), Fotos.Pedido(fondo = f)); val e = runCatching {
                val x = Fotos.conFondo(r, b, f, o); val limpio = o == null && f.isEmpty(); val (n, peso) = Archivos.nombre(this, u); val g = Archivos.guardar(this, "${n.substringBeforeLast('.')} sin fondo.${if (limpio) "png" else "jpg"}", if (limpio) "image/png" else "image/jpeg") { s -> x.compress(if (limpio) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 94, s) }; t.hechas += g; t.antes = peso; t.despues = g.peso }
            runOnUiThread { trabajando = ""; t.acabo = true; t.avance = 100; e.exceptionOrNull()?.let { t.falla = (it as? NoSePuede)?.message ?: "No pude guardarla." }; trabajo = t; if (!isDestroyed) pintar() }
        }
    }
}
