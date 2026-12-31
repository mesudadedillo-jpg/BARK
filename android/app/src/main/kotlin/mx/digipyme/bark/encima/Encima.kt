package mx.digipyme.bark.encima

import android.Manifest
import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.voice.VoiceInteractionSession
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.FrameLayout
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Centro
import mx.digipyme.bark.servicio.BarkBotones
import mx.digipyme.bark.servicio.BarkInteraccion
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.sistema
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.MainActivity
import mx.digipyme.bark.ui.Pantallas
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Bark encima de la app que esté abierta. Hay dos formas de salir ahí, y la persona activa la que quiera:
 * como «asistente digital» de Android (el mismo puesto de Gemini: mantener oprimido el botón de encendido) o con el permiso
 * de accesibilidad (su botón flotante o las dos teclas de volumen). Las dos se ven y se usan igual.
 */
object Encima {
    /** Quien sostiene la capa: la sesión del asistente o la ventana de accesibilidad. */
    interface Casa {
        val completo: Boolean
        /** En la sesión del asistente se puede seleccionar texto; en la ventana de accesibilidad el menú de copiar no sale bien. */
        val seleccionable: Boolean
        fun crecer(); fun cerrar()
        /** Lo que hay debajo. Espera hasta que lo tenga: nunca en el hilo de la pantalla. */
        fun mirada(): Mirada?
    }

    @Volatile var casa: Casa? = null
    @Volatile private var pedida = 0L
    /** Ya está encima, o viene saliendo: la respuesta se lee ahí y no hace falta la notificación. */
    val presente get() = casa != null || System.currentTimeMillis() - pedida < 1500
    private val principal = Handler(Looper.getMainLooper())

    fun puede() = BarkInteraccion.lista || BarkPantalla.actual != null

    private fun aLaVista(ctx: Context) = ctx.sistema<PowerManager>().isInteractive && !ctx.sistema<KeyguardManager>().isKeyguardLocked

    /** Sale completo, pregunta qué necesitas y escucha. */
    fun abrir(ctx: Context): Boolean {
        if (!puede()) return false
        casa?.let { c -> principal.post { c.crecer() }; saludar(ctx); return true }
        // Primero el puesto de asistente: el teclado y el texto de la pantalla funcionan mejor ahí.
        if (BarkInteraccion.lista) BarkInteraccion.mostrar(false) else BarkPantalla.actual!!.abrir(true)
        return true
    }

    /** Chico, mientras atiende algo que dijiste con «Bark» en otra app. */
    fun asomar(ctx: Context) {
        if (casa != null || mx.digipyme.bark.documentos.Mesa.presentando || !puede() || !Ajustes(ctx).asomarse || MainActivity.visible || Pantallas.visible || !aLaVista(ctx)) return
        pedida = System.currentTimeMillis(); principal.post { if (casa == null) if (BarkInteraccion.lista) BarkInteraccion.mostrar(true) else BarkPantalla.actual?.abrir(false) }
    }

    /** Bark abrió otra cosa: se quita para que se vea. */
    fun hacerseAUnLado() { casa?.let { c -> principal.postDelayed({ if (casa === c) c.cerrar() }, 250) } }

    /** Lo que hay en la pantalla. null = no hay permiso para verla. */
    fun mirar(): Mirada? = casa?.mirada()?.takeIf { !it.vacia } ?: BarkPantalla.actual?.mirada() ?: run {
        // Llamado por voz y sin nada encima: se abre un momento para que Android me la preste.
        if (BarkInteraccion.lista && casa == null) { principal.post { BarkInteraccion.mostrar(true) }; val fin = System.currentTimeMillis() + 2000; while (casa == null && System.currentTimeMillis() < fin) Thread.sleep(40); casa?.mirada() } else casa?.mirada()
    }

    fun saludar(ctx: Context) { if (conMicrofono(ctx)) runCatching { ctx.startForegroundService(Intent(ctx, ServicioBark::class.java).setAction(ServicioBark.SALUDAR)) }.onFailure { Log.w("Bark", "saludar", it) } else Centro.fijar(mx.digipyme.bark.Estado.APAGADO) }
    /** false = no hay permiso de micrófono, o Android no dejó. */
    fun escuchar(ctx: Context): Boolean = conMicrofono(ctx) && runCatching { ServicioBark.actual?.tocarOrbe() ?: ServicioBark.escuchar(ctx) }.isSuccess
    private fun conMicrofono(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
}

/** La capa dentro de la sesión del asistente digital: la misma puerta que usa Gemini. Android presta el texto y una captura de lo que había debajo. */
class SesionBark(ctx: Context) : VoiceInteractionSession(ctx), Encima.Casa {
    override var completo = true; private set
    override val seleccionable = true
    private lateinit var capa: Capa; private lateinit var marco: FrameLayout
    private val ajustes = Ajustes(ctx)
    @Volatile private var falta = CountDownLatch(2); @Volatile private var foto: Bitmap? = null; @Volatile private var estructura: AssistStructure? = null; @Volatile private var pagina = ""; @Volatile private var lista: Mirada? = null
    private val aqui = IntArray(2)

    override fun onCreate() { super.onCreate(); setTheme(mx.digipyme.bark.R.style.BarkEncima) }

    override fun onCreateContentView(): View {
        capa = Capa(context, this)
        window?.window?.let { w ->
            w.setFormat(PixelFormat.TRANSLUCENT); w.setBackgroundDrawableResource(android.R.color.transparent); w.attributes = w.attributes.apply { if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
            if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false) else @Suppress("DEPRECATION") run { w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION }
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        marco = FrameLayout(context).apply {
            addView(capa.contorno, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(capa.panel, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply { setMargins(context.dp(12), 0, context.dp(12), context.dp(14)) })
            setOnApplyWindowInsetsListener { _, i ->
                val abajo = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()).bottom else @Suppress("DEPRECATION") i.systemWindowInsetBottom
                capa.panel.layoutParams = (capa.panel.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin = abajo + context.dp(14) }; i
            }
            // Tocar fuera lo cierra, como en Gemini.
            setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_DOWN && completo) cerrar(); false }
        }
        return marco
    }

    override fun onPrepareShow(args: Bundle?, flags: Int) {
        super.onPrepareShow(args, flags); completo = args?.getBoolean(CHICO) != true
        falta = CountDownLatch(2); foto = null; estructura = null; pagina = ""; lista = null
        // Para la próxima: si apagó «ver la pantalla», Android ya no me la da.
        setDisabledShowContext(if (ajustes.verPantalla) 0 else SHOW_WITH_ASSIST or SHOW_WITH_SCREENSHOT)
    }

    override fun onShow(args: Bundle?, flags: Int) {
        super.onShow(args, flags)
        if (!ajustes.bienvenida) { startAssistantActivity(Intent(context, MainActivity::class.java)); hide(); return }
        Encima.casa = this; foco(completo); capa.contorno.marcas = emptyList(); capa.fichar(null); capa.acomodar()
        if (completo) { Centro.limpiar(); Encima.saludar(context); revisar() }
    }

    /** Mira si hay algo útil para ofrecerlo en los botones. */
    private fun revisar() { thread(name = "bark-mirar") { val m = runCatching { mirada()?.also { it.codigos } }.getOrNull() ?: return@thread; capa.panel.post { if (Encima.casa === this) capa.fichar(m) } } }

    override fun onHide() { super.onHide(); if (Encima.casa === this) Encima.casa = null; if (completo) { Centro.limpiar() }; lista = null; foto = null; estructura = null; capa.contorno.marcas = emptyList() }

    @Deprecated("Deprecated in Java") override fun onHandleAssist(datos: Bundle?, e: AssistStructure?, c: AssistContent?) { estructura = e; pagina = c?.webUri?.toString().orEmpty(); falta.countDown() }
    override fun onHandleScreenshot(b: Bitmap?) { foto = b; falta.countDown() }

    override fun mirada(): Mirada? {
        lista?.let { return it }
        if (!ajustes.verPantalla) return null
        falta.await(2500, TimeUnit.MILLISECONDS)
        // La captura llega en la memoria de video: se copia para poder leerla.
        val b = foto?.let { runCatching { it.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() }
        return Mirada.deEstructura(estructura, b, pagina).also { lista = it }
    }

    override fun onComputeInsets(o: Insets) {
        super.onComputeInsets(o)
        // Chico: solo se toca el recuadro; lo demás sigue siendo de la app de abajo.
        o.contentInsets.set(0, 0, 0, 0)
        if (completo) o.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
        else { capa.panel.getLocationInWindow(aqui); o.touchableInsets = Insets.TOUCHABLE_INSETS_REGION; o.touchableRegion.set(Rect(aqui[0], aqui[1], aqui[0] + capa.panel.width, aqui[1] + capa.panel.height)) }
    }
    private fun foco(si: Boolean) { window?.window?.let { if (si) it.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) else it.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) } }

    override fun crecer() { if (completo) return; completo = true; foco(true); capa.acomodar(); marco.requestLayout(); revisar() }
    override fun cerrar() { hide() }
    override fun onBackPressed() { hide() }

    companion object { const val CHICO = "chico" }
}

/**
 * Permiso opcional de accesibilidad para salir encima de cualquier app: con el botón flotante de Android o las dos teclas de volumen.
 * También hace lo de [BarkBotones]. No recibe eventos: mira la pantalla solo cuando lo llamas, y lo que ve no se guarda ni sale del teléfono.
 */
class BarkPantalla : BarkBotones() {
    private var boton: AccessibilityButtonController.AccessibilityButtonCallback? = null
    private var ventana: Ventana? = null

    override fun onServiceConnected() {
        super.onServiceConnected(); actual = this
        boton = object : AccessibilityButtonController.AccessibilityButtonCallback() { override fun onClicked(c: AccessibilityButtonController) { if (ventana != null) ventana?.cerrar() else if (!Encima.abrir(this@BarkPantalla)) abrir(true) } }
        accessibilityButtonController.registerAccessibilityButtonCallback(boton!!)
    }
    // ------------------------------------------------------------ presentar por encima de todo
    private var tapa: Pair<View, () -> Unit>? = null
    /** Pone [v] a pantalla completa por encima de todo, con el teclado y el gesto de atrás. false si Android no deja. */
    fun poner(v: View, siSeVa: () -> Unit): Boolean = try {
        val W = WindowManager.LayoutParams(MATCH_PARENT, MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, PixelFormat.OPAQUE)
        W.title = "Bark presenta"; W.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) { W.setFitInsetsTypes(0); W.setFitInsetsSides(0) }
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(v, W); tapa = v to siSeVa
        if (Build.VERSION.SDK_INT >= 30) v.windowInsetsController?.let { it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; it.hide(android.view.WindowInsets.Type.systemBars()) }; true
    } catch (e: Exception) { Log.w("Bark", "presentar encima", e); false }
    fun quitar(v: View) { if (tapa?.first === v) tapa = null; runCatching { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeViewImmediate(v) } }

    override fun onUnbind(i: Intent?): Boolean { tapa?.second?.invoke(); ventana?.cerrar(); boton?.let { accessibilityButtonController.unregisterAccessibilityButtonCallback(it) }; if (actual === this) actual = null; return super.onUnbind(i) }
    override fun onDestroy() { if (actual === this) actual = null; super.onDestroy() }

    fun abrir(completo: Boolean) {
        if (ventana != null) return
        if (!Ajustes(this).bienvenida) { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return }
        ventana = Ventana(completo).also { Encima.casa = it; it.poner() }
    }

    /** El texto y la imagen de la app de abajo, sin lo que Bark puso encima. */
    fun mirada(): Mirada? {
        if (!Ajustes(this).verPantalla) return null
        val v = ventana; val principal = Handler(Looper.getMainLooper())
        val raiz = runCatching { windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.let { l -> l.firstOrNull { it.isActive } ?: l.maxByOrNull { it.layer } }?.root }.getOrNull() ?: runCatching { rootInActiveWindow }.getOrNull()?.takeIf { it.packageName != packageName }
        v?.let { principal.post { it.verse(false) }; Thread.sleep(140) }
        val foto = try { fotografiar() ?: run { Thread.sleep(400); fotografiar() } } finally { v?.let { principal.post { it.verse(true) } } }
        return Mirada.deNodos(raiz, foto)
    }

    private fun fotografiar(): Bitmap? {
        if (Build.VERSION.SDK_INT < 30) return null
        val listo = CountDownLatch(1); var b: Bitmap? = null
        runCatching { takeScreenshot(Display.DEFAULT_DISPLAY, { it.run() }, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) { b = r.hardwareBuffer.use { h -> Bitmap.wrapHardwareBuffer(h, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false) }; listo.countDown() }
            override fun onFailure(c: Int) { Log.i("Bark", "captura: $c"); listo.countDown() }
        }) }.onFailure { listo.countDown() }
        listo.await(2500, TimeUnit.MILLISECONDS); return b
    }

    // ------------------------------------------------------------ lo que se puede hacer en la app de abajo, solo si lo pides
    private fun app() = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.maxByOrNull { it.layer }?.root
    private fun todos(n: android.view.accessibility.AccessibilityNodeInfo?, l: MutableList<android.view.accessibility.AccessibilityNodeInfo> = ArrayList(), hondo: Int = 0): List<android.view.accessibility.AccessibilityNodeInfo> { if (n == null || hondo > 60 || l.size > 2000) return l; if (n.isVisibleToUser) l += n; for (i in 0 until n.childCount) todos(n.getChild(i), l, hondo + 1); return l }
    fun deslizar(abajo: Boolean): Boolean = todos(app()).filter { it.isScrollable }.maxByOrNull { val r = Rect(); it.getBoundsInScreen(r); r.width() * r.height() }?.performAction(if (abajo) android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) == true
    private fun dice(n: android.view.accessibility.AccessibilityNodeInfo) = (n.text ?: n.contentDescription)?.toString().orEmpty()
    fun encontrar(que: String): String? = Hallazgos.parecido(que, todos(app()).filter { dice(it).isNotBlank() }, ::dice)?.let(::dice)?.take(60)
    fun tocar(que: String): Boolean { var n = Hallazgos.parecido(que, todos(app()).filter { dice(it).isNotBlank() }, ::dice); while (n != null && !n.isClickable) n = n.parent; return n?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true }

    /** Dos ventanas: el contorno, que deja pasar los toques, y el recuadro de abajo. */
    private inner class Ventana(override var completo: Boolean) : Encima.Casa {
        override val seleccionable = false
        private val ctx: Context = android.view.ContextThemeWrapper(this@BarkPantalla, android.R.style.Theme_DeviceDefault)
        private val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        private val capa = Capa(ctx, this); @Volatile private var lista: Mirada? = null; private var puesta = false
        private fun forma(w: Int, h: Int, banderas: Int) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, banderas or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply { if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        private fun delPanel() = forma(MATCH_PARENT, WRAP_CONTENT, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or if (completo) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).apply {
            gravity = Gravity.BOTTOM; horizontalMargin = 0f; y = dp(14); width = resources.displayMetrics.widthPixels - dp(24); softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        fun poner() {
            try {
                wm.addView(capa.contorno, forma(MATCH_PARENT, MATCH_PARENT, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS))
                capa.panel.setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE && completo) { cerrar(); true } else false }
                wm.addView(capa.panel, delPanel()); puesta = true
            } catch (e: Exception) { Log.w("Bark", "encima", e); cerrar(); return }
            capa.acomodar()
            if (completo) { Centro.limpiar(); Encima.saludar(ctx); revisar() }
        }
        private fun revisar() { thread(name = "bark-mirar") { val m = runCatching { mirada()?.also { it.codigos } }.getOrNull() ?: return@thread; capa.panel.post { if (Encima.casa === this) capa.fichar(m) } } }
        fun verse(si: Boolean) { capa.contorno.alpha = if (si) 1f else 0f; capa.panel.alpha = if (si) 1f else 0f }
        override fun mirada(): Mirada? = lista ?: this@BarkPantalla.mirada()?.also { lista = it }
        override fun crecer() { if (completo) return; completo = true; wm.updateViewLayout(capa.panel, delPanel()); capa.acomodar(); revisar() }
        override fun cerrar() {
            if (Encima.casa === this) Encima.casa = null; if (ventana === this) ventana = null; lista = null
            if (completo) Centro.limpiar()
            for (v in listOf(capa.panel, capa.contorno)) runCatching { wm.removeViewImmediate(v) }
        }
    }

    companion object {
        @Volatile var actual: BarkPantalla? = null; private set
        /** Mientras presentas, tampoco sale el botón flotante de Bark. */
        fun sinBoton(si: Boolean) { val s = actual ?: return; runCatching { if (si) s.ventana?.cerrar(); val b = android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_ACCESSIBILITY_BUTTON; s.serviceInfo = s.serviceInfo.apply { flags = if (si) flags and b.inv() else flags or b } } }
    }
}
