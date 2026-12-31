package mx.digipyme.bark.medios

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import java.io.File
import kotlin.concurrent.thread

/** La entrada a las herramientas de audio, video y fotos. También recibe lo que se comparte con Bark desde otra app. */
class MediosActivity : PantallaMedios() {
    private lateinit var enCurso: LinearLayout; private lateinit var lista: LinearLayout; private var pintado = ""

    override fun onCreate(b: Bundle?) { super.onCreate(b); armar(); if (b == null) recibir(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); armar(); cambio(); recibir(i) }
    override fun onResume() { super.onResume(); pintado = ""; cambio() }

    /** «audio», «video» o todo: la misma pantalla enseña solo lo que se vino a hacer. */
    private var ver = ""
    private fun armar() {
        ver = intent.getStringExtra("ver").orEmpty(); pintado = ""
        val c = Hud.columna(this).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        enCurso = Hud.columna(this); c.addView(enCurso)
        if (ver != "video") c.addView(Hud.panel(this, "Pasar audio a texto").apply {
            agregar(Hud.texto(context, "Clases, juntas y notas de voz, en español y sin internet.", 14f, Hud.SUAVE)); agregar(rejilla(listOf(Hud.boton(context, "Elegir audio") { elegirAudio() }, Hud.boton(context, "Grabar", Hud.ROSA) { grabar() })), 12)
            agregar(Hud.texto(context, "Desde WhatsApp: mantén oprimida la nota de voz, toca compartir y elige Bark.", 13f, Hud.TENUE), 10)
        })
        if (ver != "audio") c.addView(Hud.panel(this, "Subtítulos para un video").apply { agregar(Hud.texto(context, "Los escribo, los corriges y te hago el video con ellos puestos.", 14f, Hud.SUAVE)); agregar(Hud.boton(context, "Elegir video") { elegirVideo() }, 12) })
        if (ver.isEmpty()) c.addView(Hud.panel(this, "Fotos").apply { agregar(Hud.texto(context, "Quitar el fondo, bajar el peso o cambiar el formato, una o muchas a la vez.", 14f, Hud.SUAVE)); agregar(Hud.boton(context, "Elegir fotos") { startActivity(Intent(context, FotosActivity::class.java).putExtra("menu", true)) }, 12) })
        lista = Hud.columna(this); c.addView(lista)
        c.agregar(Hud.texto(this, "Todo se hace dentro de tu teléfono. Lo que guardo es una copia: tus archivos originales no se tocan.", 13f, Hud.TENUE), 4)
        mostrar(Hud.pantalla(this, encabezado(when (ver) { "audio" -> "Audio a texto"; "video" -> "Subtítulos"; else -> "Audio, video y fotos" }, if (ver == "video") "Subtítulos para tus videos" else "Pasar audio a texto"), c))
    }

    override fun cambio() {
        val t: Trabajo? = Tareas.actual ?: Tareas.cola.peek(); val clave = "${t.hashCode()} ${Tareas.grabando > 0} ${Tareas.ultimo.hashCode()} ${Tareas.cola.size}"
        if (clave != pintado) {
            pintado = clave; enCurso.removeAllViews()
            if (Tareas.grabando > 0) enCurso.addView(Hud.panel(this, "Grabando").apply { agregar(Hud.texto(context, "", 30f, Hud.LINEA, true).apply { tag = "reloj" }); agregar(Hud.boton(context, "Terminar y pasar a texto", Hud.ROSA) { ServicioMedios.terminar(context) }, 10) })
            if (t != null) enCurso.addView(Hud.panel(this, when (t) { is Trabajo.Transcribir -> "Pasando a texto"; is Trabajo.Quemar -> "Poniendo subtítulos"; is Trabajo.Imagenes -> "Trabajando en tus fotos" }).apply {
                agregar(Hud.texto(context, t.titulo, 16f)); agregar(barra().apply { tag = "barra" }, 10); agregar(Hud.texto(context, "", 13f, Hud.SUAVE).apply { tag = "falta" }, 6)
                agregar(rejilla(listOf(Hud.boton(context, "Ver") { ver(t) }, Hud.boton(context, "Cancelar", Hud.ROSA) { Tareas.cancelar(t) })), 10) })
            recientes()
        }
        enCurso.findViewWithTag<TextView>("reloj")?.text = "${Subtitulos.minuto(System.currentTimeMillis() - Tareas.grabando)}  ${"▮".repeat((Tareas.nivel * 24).toInt().coerceIn(0, 12))}"
        enCurso.findViewWithTag<android.widget.ProgressBar>("barra")?.let { it.isIndeterminate = t?.avance == 0; it.progress = t?.avance ?: 0 }
        enCurso.findViewWithTag<TextView>("falta")?.text = "${t?.avance ?: 0} %" + (t?.falta?.ifEmpty { null }?.let { " · ${it.trimEnd('.')}" } ?: "") + if (Tareas.cola.size > 0 && Tareas.actual != null) " · ${Tareas.cola.size} en espera" else ""
    }
    private fun ver(t: Trabajo) = startActivity(when (t) { is Trabajo.Transcribir -> TranscripcionActivity.de(this, t.p); is Trabajo.Quemar -> SubtitulosActivity.de(this, t.p); is Trabajo.Imagenes -> Intent(this, FotosActivity::class.java).putExtra("resultado", true) })

    private fun recientes() {
        val l = Proyecto.todos(this).filter { when (ver) { "video" -> it.esVideo; "audio" -> it.letreros == null; else -> true } }; lista.removeAllViews(); if (l.isEmpty()) return
        lista.addView(Hud.panel(this, if (ver == "video") "Tus videos" else "Lo que ya pasé a texto").apply {
            for (p in l.take(40)) agregar(Hud.fila(context).apply {
                minimumHeight = dp(56); isClickable = true; isFocusable = true; setOnClickListener { startActivity(if (p.letreros != null) SubtitulosActivity.de(context, p) else TranscripcionActivity.de(context, p)) }
                addView(Hud.columna(context).apply { addView(Hud.texto(context, p.titulo, 15f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                    addView(Hud.texto(context, listOf(if (p.esVideo) "Video" else "Audio", Subtitulos.minuto(p.duracionMs), if (p.listo) p.palabras.size.let { if (it == 0) "sin voz" else "$it palabras" } else if (Tareas.de(p) != null) "en proceso" else "va al ${p.porcentaje} %").joinToString(" · "), 13f, Hud.SUAVE)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(Hud.botonIcono(context, mx.digipyme.bark.R.drawable.i_borrar, "Borrar ${p.titulo}", Hud.ROSA) { preguntar("¿Borro «${p.titulo}» de Bark? ${if (p.origen.scheme == "file") "También se borra la grabación." else "Tu archivo original se queda."}", "Borrar") { Tareas.de(p)?.let { Tareas.cancelar(it) }; Proyecto.olvidar(p); recientes() } })
            }, 10)
        })
    }

    private fun elegirAudio() = elegir(arrayOf("audio/*", "video/*", "application/ogg")) { empezar(it[0], subtitulos = false) }
    private fun elegirVideo() = elegir(arrayOf("video/*")) { empezar(it[0], subtitulos = true) }

    private fun grabar() {
        val p = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.RECORD_AUDIO)
        conPermiso(p, { checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }) { si ->
            if (!si) { aviso("Sin el micrófono no puedo grabar."); return@conPermiso }
            if (getPreferences(MODE_PRIVATE).getBoolean("aviso_grabar", false)) ServicioMedios.grabar(this)
            else Hud.dialogo(this).setMessage("Pide permiso a las personas antes de grabarlas.\n\nMientras grabo, no escucho mi nombre. La grabación se queda en tu teléfono.").setPositiveButton("Entendido, grabar") { _, _ -> getPreferences(MODE_PRIVATE).edit().putBoolean("aviso_grabar", true).apply(); ServicioMedios.grabar(this) }.setNegativeButton("Ahora no", null).show()
        }
    }

    private fun empezar(u: Uri, subtitulos: Boolean) {
        val (n, _) = Archivos.nombre(this, u); val v = subtitulos || Archivos.mime(this, u).startsWith("video/"); val p = Proyecto.nuevo(this, n.substringBeforeLast('.').ifBlank { "Audio" }, u, v); lanzar(p, subtitulos)
    }
    private fun lanzar(p: Proyecto, subtitulos: Boolean) { intentar { Tareas.transcribir(this, p, subtitulos) }; startActivity(if (subtitulos) SubtitulosActivity.de(this, p) else TranscripcionActivity.de(this, p)) }

    // ------------------------------------------------------------ lo que llega de otras apps o de una orden
    @Suppress("DEPRECATION")
    private fun recibir(i: Intent) {
        val l = when (i.action) { Intent.ACTION_SEND -> listOfNotNull(i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)); Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty(); else -> emptyList() }
        // Solo se aceptan archivos de otras apps: una ruta «file» podría apuntar a la carpeta privada de Bark.
        val u = l.filter { it.scheme == "content" && it.authority?.startsWith(packageName) != true }; i.action = Intent.ACTION_MAIN
        if (u.isNotEmpty()) {
            val m = Archivos.mime(this, u[0]).ifEmpty { i.type.orEmpty() }
            when {
                m.startsWith("image/") -> { startActivity(Intent(this, FotosActivity::class.java).putParcelableArrayListExtra("fotos", ArrayList(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); finish() }
                m.startsWith("video/") -> Hud.dialogo(this).setTitle("¿Qué hago con el video?").setItems(arrayOf("Ponerle subtítulos", "Pasarlo a texto")) { _, k -> traer(u[0], k == 0) }.show()
                m.startsWith("audio/") || m == "application/ogg" -> traer(u[0], false)
                else -> aviso("Ese tipo de archivo no lo sé abrir aquí.")
            }
        }
        if (i.component?.className?.endsWith(".Compartir") == true) return // las órdenes solo valen si vienen de Bark
        when (i.getStringExtra("hacer")) { "audio" -> elegirAudio(); "video" -> elegirVideo(); "grabar" -> grabar(); "buscar" -> buscar(i.getStringExtra("tipo")!!, i.getStringExtra("cual").orEmpty(), i.getBooleanExtra("subtitulos", false)) }; i.removeExtra("hacer")
    }

    /** Lo compartido solo se puede leer mientras esta pantalla vive, así que se copia antes de empezar. */
    private fun traer(u: Uri, subtitulos: Boolean) {
        val (n, peso) = Archivos.nombre(this, u); if (filesDir.usableSpace < peso * 2 + 50_000_000) { aviso("No hay espacio para abrirlo. Elígelo desde aquí con «Elegir»."); return }
        val p = Proyecto.nuevo(this, n.substringBeforeLast('.').ifBlank { "Audio" }, u, subtitulos || Archivos.mime(this, u).startsWith("video/")); aviso("Un momento, estoy abriendo el archivo."); val t = SystemClock.elapsedRealtime()
        thread {
            val f = File(p.carpeta, "original." + n.substringAfterLast('.', "bin").filter { it.isLetterOrDigit() }.take(5)); val bien = runCatching { Archivos.abrir(this, u).use { e -> f.outputStream().use { e.copyTo(it, 1 shl 20) } } }.isSuccess
            android.util.Log.i("Bark", "compartido: ${f.length()} bytes en ${SystemClock.elapsedRealtime() - t} ms")
            runOnUiThread { if (bien) { p.origen = Uri.fromFile(f); p.guardar(); lanzar(p, subtitulos) } else { Proyecto.olvidar(p); aviso("La otra app no me dejó leer ese archivo.") } }
        }
    }

    /** «Transcribe el último audio», cuando todavía faltaba el permiso o había varios parecidos. */
    private fun buscar(tipo: String, cual: String, subtitulos: Boolean) {
        val t = Archivos.Tipo.valueOf(tipo)
        conPermiso(t) { si ->
            if (!si) { aviso("Sin ese permiso no veo tus ${t.varios}. Elígelo tú."); if (t == Archivos.Tipo.VIDEO) elegirVideo() else elegirAudio(); return@conPermiso }
            val l = Archivos.recientes(this, t).let { r -> if (cual.isEmpty()) r.take(1) else Archivos.parecidos(r, cual) }
            when (l.size) { 0 -> aviso("No encontré ese ${t.uno}. Elígelo tú.").also { if (t == Archivos.Tipo.VIDEO) elegirVideo() else elegirAudio() }; 1 -> empezar(l[0].uri, subtitulos); else -> cualDe(l) { empezar(it.uri, subtitulos) } }
        }
    }
    private fun cualDe(l: List<Archivos.Hallado>, f: (Archivos.Hallado) -> Unit) { Hud.dialogo(this).setTitle("Encontré ${l.size}. ¿Cuál es?").setItems(l.map { "${it.nombre}\n${Archivos.cuando(it)}" + if (it.duracionMs > 0) " · ${Subtitulos.minuto(it.duracionMs)}" else "" }.toTypedArray()) { _, k -> f(l[k]) }.show() }
}
