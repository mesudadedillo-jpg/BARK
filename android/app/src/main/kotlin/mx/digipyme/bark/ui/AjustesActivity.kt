package mx.digipyme.bark.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import mx.digipyme.bark.sistema
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Tiempos
import mx.digipyme.bark.audio.Escucha
import mx.digipyme.bark.cerebro.Catalogo
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.encima.Nombres
import mx.digipyme.bark.ia.Claves
import mx.digipyme.bark.ia.ErrorIA
import mx.digipyme.bark.ia.IA
import mx.digipyme.bark.ia.Proveedor
import mx.digipyme.bark.encima.BarkPantalla
import mx.digipyme.bark.encima.Encima
import mx.digipyme.bark.servicio.BarkBotones
import mx.digipyme.bark.servicio.BarkInteraccion
import mx.digipyme.bark.servicio.BarkLimpiador
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.voz.Voz
import mx.digipyme.bark.version.Actualizador
import mx.digipyme.bark.version.AvisoVersion
import mx.digipyme.bark.version.ServicioVersion
import kotlin.concurrent.thread

class AjustesActivity : Activity() {
    private lateinit var a: Ajustes
    private val reloj = Handler(Looper.getMainLooper())

    /** La sección que se está viendo; null es el menú. */
    private var seccion: Seccion? = null
    private var desplazamiento: ScrollView? = null
    private var dondeIba = 0
    override fun onCreate(b: Bundle?) { super.onCreate(b); a = Ajustes(this); seccion = Seccion.de(if (b != null) b.getString("seccion") else intent.getStringExtra("ir")); }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("seccion", seccion?.id) }
    override fun onStart() { super.onStart(); visible = true; Actualizador.oir(cambioVersion) }
    override fun onStop() { super.onStop(); visible = false; Actualizador.dejar(cambioVersion) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); seccion = Seccion.de(i.getStringExtra("ir")); desplazamiento = null; armar() }
    override fun onResume() { super.onResume(); armar() }
    override fun onPause() { super.onPause(); reloj.removeCallbacksAndMessages(null); ServicioBark.actual?.escucha?.calibrando = null }
    /** Si otra pantalla abrió directo esta sección, se regresa a ella; si se entró por el menú, al menú. */
    private fun atras() { if (seccion != null && intent.getStringExtra("ir") != seccion?.id) ir(null) else finish() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() = atras()
    private fun ir(x: Seccion?) { if (seccion == null) dondeIba = desplazamiento?.scrollY ?: 0; seccion = x; desplazamiento = null; armar(); if (x == null) desplazamiento?.let { s -> s.post { s.scrollTo(0, dondeIba) } } }

    private fun armar() {
        reloj.removeCallbacksAndMessages(null)
        val y = desplazamiento?.scrollY ?: 0; val x = seccion
        val c = Hud.columna(this).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        when (x) {
            null -> menu(c); Seccion.ESCUCHA -> escucha(c); Seccion.VOZ -> voz(c); Seccion.ENCIMA -> encima(c); Seccion.VIVO -> c.addView(vivo()); Seccion.PERMISOS -> c.addView(permisos()); Seccion.DATOS -> datos(c); Seccion.IA -> c.addView(ia())
            Seccion.CEREBRO -> c.addView(cerebro()); Seccion.ENSENADO -> ensenado(c); Seccion.MEMORIA -> memoria(c); Seccion.VERSION -> version(c); Seccion.RAPIDEZ -> c.addView(rapidez()); Seccion.LIMITES -> c.addView(limites())
        }
        val s = ScrollView(this).apply { addView(c) }; desplazamiento = s
        val guia = when (x) { Seccion.IA -> "IA externa"; Seccion.ENCIMA -> "Bark encima de otras apps"; Seccion.ENSENADO -> "Enseñarme cosas"; Seccion.VIVO, Seccion.ESCUCHA -> "Que siempre esté atento"; Seccion.DATOS -> "Clima, dólar y noticias"; Seccion.VERSION -> "Actualizar Bark"; else -> null }
        setContentView(Hud.pantalla(this, Hud.encabezado(this, x?.titulo ?: "Ajustes", atras = { atras() }, acciones = listOfNotNull(guia?.let { Hud.ayuda(this, it) })), s))
        val cual = intent.getStringExtra("cual")?.takeIf { x != null }; intent.removeExtra("cual")
        s.post { if (desplazamiento === s) { if (cual == null) s.scrollTo(0, y) else Hud.senalar(s, cual) } }
    }

    // ------------------------------------------------------------ el menú, con cómo está cada cosa
    private fun menu(c: LinearLayout) {
        c.addView(Hud.fila(this).apply {
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Hud.LINEA_SUAVE), Hud.Bisel(Hud.PANEL2, Hud.BORDE, dp(1f)), null); minimumHeight = dp(50); setPadding(dp(14), 0, dp(14), 0); isClickable = true; isFocusable = true
            addView(Hud.icono(context, mx.digipyme.bark.R.drawable.i_buscar, 20, Hud.SUAVE)); addView(Hud.texto(context, "Buscar un ajuste", 16f, Hud.SUAVE).apply { setPadding(dp(12), 0, 0, 0) }); contentDescription = "Buscar un ajuste"
            setOnClickListener { startActivity(Intent(context, BuscarActivity::class.java).putExtra("teclado", true)) }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        for ((g, l) in Seccion.entries.groupBy { it.grupo }) {
            if (g == "Sobre Bark") { c.addView(Hud.grupo(this, "De las herramientas")); for (t in listOf("Reproductor preferido", "Avisos de limpieza", "Conectores")) Indice.HERRAMIENTAS.first { it.titulo == t }.let { o -> c.agregar(Hud.renglon(this, o.titulo, o.nota, o.icono) { startActivity(o.a.intent(this)) }, 8) } }
            c.addView(Hud.grupo(this, g))
            for (x in l) { val (t, bien) = como(x); c.agregar(Hud.renglon(this, x.titulo, t, x.icono, if (bien) Hud.SUAVE else Hud.AMBAR) { ir(x) }, 8) }
        }
        c.agregar(Hud.texto(this, "Bark ${runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()}", 13f, Hud.TENUE).apply { gravity = android.view.Gravity.CENTER }, 24)
    }

    /** Una línea con cómo está ahora, y si está bien o conviene mirarlo. */
    private fun como(x: Seccion): Pair<String, Boolean> = when (x) {
        Seccion.ESCUCHA -> (if (a.atento) "Siempre atento" else "Apagado: no te escucho") to a.atento
        Seccion.VOZ -> (if (!a.hablar) "Contesto solo por escrito" else if (a.motorVoz == "sistema") "Voz de Android" else "Voz ${Voz.VOCES[a.voz.coerceIn(0, 9)]}") to true
        Seccion.ENCIMA -> (if (Encima.puede()) listOfNotNull("botón de encendido".takeIf { BarkInteraccion.lista }, "botón flotante".takeIf { BarkPantalla.actual != null }).joinToString(" y ").replaceFirstChar { it.uppercase() } else "Sin activar: salir encima de otras apps") to Encima.puede()
        Seccion.VIVO -> pasosVivos().count { it == false }.let { n -> (when (n) { 0 -> "Todo listo"; 1 -> "Falta 1 paso"; else -> "Faltan $n pasos" }) to (n == 0) }
        Seccion.PERMISOS -> listOf(Settings.canDrawOverlays(this), BarkBotones.actual != null, BarkLimpiador.permitido(this), sistema<NotificationManager>().isNotificationPolicyAccessGranted, Settings.System.canWrite(this)).let { l -> "${l.count { it }} de ${l.size} activados" to true }
        Seccion.DATOS -> (if (a.datosEnVivo) "Encendidos" + (if (a.ciudad.isBlank()) "" else " · ${a.ciudad}") else "Apagados") to true
        Seccion.IA -> IA(this).let { (if (it.lista) "${it.proveedor.nombre} conectada" else "Sin conectar") to true }
        Seccion.CEREBRO -> (if (!a.usarModelo) "Apagado: solo lo que ya sé" else (Catalogo.porClave(a.modelo)?.takeIf { Catalogo.descargado(this, it) } ?: Catalogo.TODOS.firstOrNull { Catalogo.descargado(this, it) })?.nombre?.substringBefore(" ·") ?: "Sin modelo descargado") to true
        Seccion.ENSENADO -> Memoria(this).use { it.ensenadas().size + it.sitios().size }.let { n -> (when (n) { 0 -> "Todavía nada"; 1 -> "1 cosa"; else -> "$n cosas" }) to true }
        Seccion.MEMORIA -> (if (a.nombre.isBlank()) "Cómo te digo, copia de seguridad e historial" else "Te digo ${a.nombre}") to true
        Seccion.VERSION -> Actualizador.hay.let { n -> (if (n != null) "Hay una nueva: ${n.nombre}" else "Tienes la ${Actualizador.version(this)}") to (n == null) }
        Seccion.RAPIDEZ -> (Tiempos.ultimas().firstOrNull()?.let { "Última respuesta: %.1f s".format(it.total / 1000f) } ?: "Se mide cuando me pidas algo") to true
        Seccion.LIMITES -> "Y qué hacer en cada caso" to true
    }
    /** Lo que se puede revisar de «Que no me cierren»: asistente y batería. */
    private fun pasosVivos() = listOf(BarkInteraccion.esAsistente(this), sistema<PowerManager>().isIgnoringBatteryOptimizations(packageName))

    private fun interruptor(t: String, nota: String, valor: Boolean, cambia: (Boolean) -> Unit) = Hud.fila(this).apply {
        val s = Switch(context).apply { isChecked = valor; contentDescription = t; setOnCheckedChangeListener { _: CompoundButton, v -> cambia(v); ServicioBark.actual?.evaluar() } }
        addView(Hud.columna(context).apply { addView(Hud.texto(context, t)); if (nota.isNotEmpty()) addView(Hud.texto(context, nota, 13f, Hud.SUAVE)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
        addView(s); setOnClickListener { s.toggle() }; minimumHeight = dp(48)
    }

    private fun deslizador(valor: Int, maximo: Int, nombre: String, cambia: (Int) -> Unit) = SeekBar(this).apply {
        max = maximo; progress = valor; contentDescription = nombre; minimumHeight = dp(48)
        progressTintList = android.content.res.ColorStateList.valueOf(Hud.LINEA); thumbTintList = progressTintList
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) { if (u) cambia(v) }
            override fun onStartTrackingTouch(s: SeekBar?) = Unit
            override fun onStopTrackingTouch(s: SeekBar?) = Unit
        })
    }

    // ------------------------------------------------------------ actualizaciones
    private var faseVista: Pair<Actualizador.Fase, Long>? = null; private var progreso: android.widget.ProgressBar? = null; private var letrero: TextView? = null
    /** El avance solo mueve la barra; lo demás vuelve a armar la pantalla. */
    private val cambioVersion: () -> Unit = { if (seccion == Seccion.VERSION) { if (faseVista != Actualizador.fase to Actualizador.baja) armar() else pintarAvance() } }
    private fun pintarAvance() { progreso?.let { it.isIndeterminate = Actualizador.avance == 0; it.progress = Actualizador.avance }; letrero?.text = when (Actualizador.fase) { Actualizador.Fase.BAJANDO -> if (Actualizador.avance == 0) "Viendo qué cambió…" else "Bajando lo nuevo: ${Actualizador.avance} %"; Actualizador.Fase.ARMANDO -> "Preparando la instalación: ${Actualizador.avance} %"; else -> "Buscando…" } }
    private var buscada = false
    private fun hace(ms: Long) = (ms / 60_000).let { m -> when { m < 2 -> "hace un momento"; m < 60 -> "hace $m minutos"; m < 120 -> "hace una hora"; m < 1440 -> "hace ${m / 60} horas"; m < 2880 -> "ayer"; else -> "hace ${m / 1440} días" } }
    private fun megas(b: Long) = if (b < 1_000_000) "menos de 1 MB" else "${(b + 500_000) / 1_000_000} MB"

    private fun version(c: LinearLayout) {
        val v = Actualizador; val n = v.hay; faseVista = v.fase to v.baja; progreso = null; letrero = null
        c.addView(Hud.panel(this, "").apply {
            agregar(Hud.texto(context, if (n != null) "Hay una versión nueva: ${n.nombre}" else "Bark ${v.version(context)}", 20f, if (n != null) Hud.VERDE else Hud.TEXTO))
            val rev = a.datos.getLong("version_revisada", 0)
            agregar(Hud.texto(context, if (n != null) "Tienes la ${v.version(context)}. " + (if (v.baja >= 0) "Bajo ${megas(v.baja)} de ${megas(n.peso)}: solo lo que cambió." else "Viendo cuánto cambió…") else if (rev == 0L) "Todavía no busco si hay otra." else "Es la más nueva. Revisé ${hace(System.currentTimeMillis() - rev)}.", 14f, Hud.SUAVE), 4)
            if (n != null) for (x in n.novedades) agregar(Hud.texto(context, "•  $x", 14f), 6)
            if (v.falla.isNotEmpty() && !v.ocupado) agregar(Hud.texto(context, v.falla, 14f, Hud.AMBAR), 10)
            if (v.ocupado) {
                letrero = Hud.texto(context, "", 14f, Hud.LINEA); agregar(letrero!!, 14)
                progreso = android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progressTintList = android.content.res.ColorStateList.valueOf(Hud.LINEA); indeterminateTintList = progressTintList }; agregar(progreso!!, 6); pintarAvance()
                if (v.fase != Actualizador.Fase.BUSCANDO) agregar(Hud.boton(context, "Cancelar", Hud.LINEA_SUAVE) { v.cancelado = true }, 10)
            } else if (n != null) {
                if (v.fase == Actualizador.Fase.INSTALANDO) agregar(Hud.texto(context, "Android la está instalando. Bark se va a cerrar un momento.", 14f, Hud.LINEA), 12)
                if (!v.permitido(context)) { agregar(Hud.texto(context, "Una sola vez, Android te pide permitir que Bark instale su propia versión nueva.", 14f, Hud.SUAVE), 12); agregar(Hud.boton(context, "Dar permiso", Hud.VERDE) { abrir(v.pedirPermiso(context), detalles()) }, 10) }
                else agregar(Hud.boton(context, "Actualizar", Hud.VERDE) { actualizar(n) }, 14)
            } else agregar(Hud.boton(context, "Buscar versión nueva") { buscarVersion(true) }, 14)
        })
        c.agregar(Hud.panel(this, "").apply { agregar(interruptor("Avisarme si hay versión nueva", "Una vez al día. Solo aviso: instalar lo decides tú.", a.buscarVersion) { a.buscarVersion = it; AvisoVersion.programar(applicationContext) })
            agregar(Hud.texto(context, "Para buscar, pregunto en la página de Bark en GitHub qué versión hay. No mando nada tuyo. Tus notas y ajustes se quedan al actualizar, y Android solo acepta versiones firmadas por el mismo autor.", 13f, Hud.SUAVE), 10) }, 12)
        val l = v.novedades(this); if (l.isNotEmpty() && n == null) c.agregar(Hud.panel(this, "Qué trae la ${v.version(this)}").apply { for (x in l) agregar(Hud.texto(context, "•  $x", 14f), 6) }, 12)
        if (!buscada && !v.ocupado && System.currentTimeMillis() - a.datos.getLong("version_revisada", 0) > 3_600_000L) c.post { if (seccion == Seccion.VERSION) buscarVersion(false) }
        else if (n != null && v.baja < 0 && !v.ocupado) thread { runCatching { v.calcular(applicationContext, n) } }
    }
    /** Al entrar busca solo, sin quejarse si no hay internet. */
    private fun buscarVersion(pedido: Boolean) { buscada = true; val x = applicationContext
        thread { val r = runCatching { Actualizador.buscar(x) }; runOnUiThread { if (!isDestroyed) { if (pedido) r.fold({ if (it == null) aviso("Ya tienes la versión más nueva.") }) { aviso(it.message ?: "No pude buscar.") }; if (seccion == Seccion.VERSION) armar() } } } }
    private fun actualizar(n: mx.digipyme.bark.version.Nueva) {
        fun ya() { if (!ServicioVersion.empezar(this)) aviso("Android no me dejó empezar. Intenta otra vez.") }
        if (Actualizador.conDatos(this)) Hud.dialogo(this, "Estás usando datos móviles").setMessage(if (Actualizador.baja >= 0) "Voy a bajar ${megas(Actualizador.baja)}." else "Voy a bajar solo lo que cambió.").setPositiveButton("Bajar con datos") { _, _ -> ya() }.setNegativeButton("Esperar a Wi-Fi", null).show() else ya()
    }

    // ------------------------------------------------------------ rapidez
    private fun rapidez() = Hud.panel(this, "Medido en tu teléfono").apply {
        val l = Tiempos.ultimas()
        if (l.isEmpty()) agregar(Hud.texto(context, "Pídeme algo y aquí verás cuánto tardé, medido en tu teléfono.", 14f, Hud.SUAVE))
        else {
            val m = l.first(); fun s(v: Long) = "%.1f s".format(v / 1000f)
            agregar(Hud.texto(context, "Última respuesta: ${s(m.total)} desde que terminaste de hablar.", 16f, if (m.total < 2000) Hud.VERDE else Hud.AMBAR))
            agregar(Hud.texto(context, "Esperar a que acabaras ${s(m.esperar)}, entender ${s(m.entender)}, pensar ${s(m.pensar)}, empezar a hablar ${s(m.voz)}.", 13f, Hud.SUAVE), 4)
            if (l.size > 2) agregar(Hud.texto(context, "Mitad de tus últimas ${l.size}: ${s(l.map { it.total }.sorted()[l.size / 2])} o menos.", 13f, Hud.SUAVE), 2)
        }
    }

    // ------------------------------------------------------------ permisos opcionales
    private fun permisos() = Hud.panel(this, "Tú decides cuáles").apply {
        agregar(Hud.texto(context, "Sin estos sigo funcionando; cada uno me da algo más. Los quitas cuando quieras.", 14f, Hud.SUAVE))
        agregar(Hud.texto(context, "Si Android dice «Ajuste restringido»: abre la información de Bark, toca los tres puntos de arriba y elige «Permitir ajustes restringidos». Sale porque me instalaste desde un archivo y no desde una tienda.", 13f, Hud.AMBAR))
        agregar(Hud.boton(context, "Información de Bark") { abrir(detalles()) }, 6, WRAP_CONTENT)
        val encima = Settings.canDrawOverlays(context)
        paso("Mostrar sobre otras apps", "Para abrir apps y poner música directo cuando estoy atrás. No dibujo nada encima.", encima) { abrir(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        if (Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco")) paso("Ventanas emergentes en segundo plano", "Xiaomi lo pide aparte: en «Otros permisos» activa «Mostrar ventanas emergentes mientras se ejecuta en segundo plano». No puedo ver si ya lo hiciste.", null) {
            abrir(Intent("miui.intent.action.APP_PERM_EDITOR").setPackage("com.miui.securitycenter").putExtra("extra_pkgname", packageName), detalles())
        }
        paso("Botones del teléfono (accesibilidad)", "Para «cierra todas las apps», «ve al inicio», «atrás», «bloquea el teléfono» y «toma captura». Al cerrar todo busco solo el botón de cerrar en la pantalla de recientes. No leo ni guardo lo que hay en tu pantalla, ni recibo lo que escribes. Ponme el candado en recientes para que no me cierre a mí.", BarkBotones.actual != null) { abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        paso("Borrar notificaciones", "Android llama a esto «Acceso a notificaciones», y con él una app podría leerlas. Yo solo me conecto un momento cuando me pides borrarlas y nunca pido la lista ni su contenido.", BarkLimpiador.permitido(context)) { abrir(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        paso("No molestar", "Para «pon el teléfono en silencio» y «activa no molestar». Vibrador y volumen ya funcionan sin esto.", sistema<NotificationManager>().isNotificationPolicyAccessGranted) { abrir(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        paso("Brillo", "Para «sube el brillo». Android lo llama «Modificar los ajustes del sistema».", Settings.System.canWrite(context)) { abrir(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) }
    }

    // ------------------------------------------------------------ datos en vivo
    private fun datos(c: LinearLayout) {
        c.addView(Hud.panel(this, "").apply { agregar(interruptor("Usar internet para lo que cambia", "Clima, dólar, noticias, sismos y Wikipedia. Lo demás nunca sale del teléfono.", a.datosEnVivo) { a.datosEnVivo = it }, 0) })
        c.addView(Hud.panel(this, "Tu ciudad").apply {
            agregar(Hud.texto(context, if (a.ciudad.isBlank()) "Para darte el clima sin preguntarte. También puedes decirme «vivo en…»." else "Te doy el clima de ${a.ciudad}.", 14f, Hud.SUAVE))
            agregar(Hud.boton(context, if (a.ciudad.isBlank()) "Poner mi ciudad" else "Cambiar") { val e = Hud.campo(context, "Por ejemplo: Pachuca", a.ciudad).apply { isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS }
                Hud.dialogo(context, "Tu ciudad").setView(Hud.columna(context).apply { setPadding(dp(20), dp(12), dp(20), 0); addView(e) }).setPositiveButton("Guardar") { _, _ -> ponerCiudad(e.text.toString()) }.setNegativeButton("Cancelar", null).show() }, 10, WRAP_CONTENT)
        })
        c.addView(Hud.panel(this, "Qué sale de tu teléfono").apply {
        agregar(Hud.texto(context, "Sale solo el texto de la pregunta (una ciudad, un tema) y, como en cualquier página, tu dirección de internet. Nunca sale audio, ni tus notas, ni tu nombre. Todas son gratis y sin cuenta:", 13f, Hud.SUAVE))
        for (t in listOf("Clima y aire: Open-Meteo", "Dólar y monedas: ExchangeRate-API", "Bitcoin y otras: CoinGecko", "Noticias: Google Noticias", "Sismos: USGS", "¿Quién fue…? y ¿qué es…?: Wikipedia")) agregar(Hud.texto(context, "·  $t", 13f, Hud.SUAVE), 4)
        })
    }
    private fun ponerCiudad(t: String) { if (t.isBlank()) return; aviso("Buscando…"); thread { val r = runCatching { mx.digipyme.bark.cerebro.EnVivo(applicationContext, a).mudar(t.trim()) }; runOnUiThread { if (!isDestroyed) { aviso(r.getOrNull()?.let { "Listo, tu ciudad es ${it.nombre}." } ?: (r.exceptionOrNull() as? mx.digipyme.bark.cerebro.EnVivo.SinDatos)?.message ?: "No pude buscarla. Revisa tu internet."); armar() } } } }

    // ------------------------------------------------------------ cerebro
    private fun cerebro() = Hud.panel(this, "Para platicar sin internet").apply {
        val ram = Catalogo.ramGb(context); val rec = Catalogo.recomendado(context)
        agregar(Hud.texto(context, "Las órdenes, los saludos y las preguntas comunes ya funcionan sin esto. El modelo solo entra cuando no tengo la respuesta, y es lo más lento. Tu teléfono tiene $ram GB de RAM reales; te sugiero ${rec.nombre.substringBefore(" ·")}.", 14f, Hud.SUAVE))
        if (a.velocidadModelo > 0) agregar(Hud.texto(context, "Medido en tu teléfono: %.1f palabras por segundo, más o menos.".format(a.velocidadModelo * 0.7f), 13f, Hud.VERDE))
        agregar(interruptor("Usar el modelo", "Apagado contesto solo lo que ya sé, siempre rápido.", a.usarModelo) { a.usarModelo = it }, 8)
        val activo = Catalogo.porClave(a.modelo)?.takeIf { Catalogo.descargado(context, it) } ?: Catalogo.TODOS.firstOrNull { Catalogo.descargado(context, it) }
        for (m in Catalogo.TODOS) {
            val listo = Catalogo.descargado(context, m)
            val estado = Hud.texto(context, when { m == activo -> "En uso"; listo -> "Descargado"; else -> "%.1f GB".format(m.mb / 1000f) }, 13f, if (listo) Hud.VERDE else Hud.SUAVE)
            agregar(Hud.texto(context, m.nombre + if (m == rec) " (sugerido)" else "", 16f), 16)
            agregar(Hud.texto(context, m.descripcion, 13f, Hud.SUAVE), 2); agregar(estado, 2)
            val id = a.datos.getLong("bajando_${m.clave}", -1)
            agregar(Hud.fila(context).apply {
                when {
                    id >= 0 && !listo -> { addView(Hud.boton(context, "Cancelar descarga", Hud.ROSA) { sistema<DownloadManager>().remove(id); a.datos.edit().remove("bajando_${m.clave}").apply(); armar() }); seguir(m, id, estado) }
                    listo -> {
                        if (m != activo) addView(Hud.boton(context, "Usar") { a.modelo = m.clave; a.velocidadModelo = 0f; armar() })
                        addView(Hud.boton(context, "Borrar", Hud.ROSA) { preguntar("¿Borro ${m.nombre}? Tendrías que bajarlo otra vez.") { Catalogo.borrar(context, m); armar() } })
                    }
                    else -> addView(Hud.boton(context, "Bajar ${"%.1f".format(m.mb / 1000f)} GB") { bajar(m) })
                }
            }, 6, WRAP_CONTENT)
        }
    }

    // ------------------------------------------------------------ IA externa
    /** Lo que va escribiendo, para no perderlo si sale a copiar su clave. Nunca se guarda sin cifrar. */
    private var claveAMedias = ""

    private fun campo(valor: String, pista: String, tipo: Int, cambia: (String) -> Unit) = EditText(this).apply {
        setText(valor); hint = pista; contentDescription = pista; setHintTextColor(Hud.TENUE); setTextColor(Hud.TEXTO); textSize = 15f; isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or tipo
        importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO; imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        background = Hud.Bisel(Hud.PANEL2, Hud.BORDE, dp(1f)); setPadding(dp(12), dp(10), dp(12), dp(10))
        addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit; override fun afterTextChanged(s: android.text.Editable) = cambia(s.toString()) })
    }

    private fun ia() = Hud.panel(this, "Es opcional").apply {
        val claves = Claves(context); val ia = IA(context); val p = ia.proveedor
        agregar(Hud.texto(context, "Funciono igual sin esto. Si conectas una, me ayuda cuando no tengo la respuesta, cuando no te entiendo y con tus documentos.", 14f, Hud.SUAVE))
        agregar(Hud.texto(context, "Qué sale de tu teléfono: el texto que me pides, lo último que platicamos y los archivos que tú elijas. Nunca el audio, ni tus notas, ni tus contactos. Va directo a ${p.nombre}, con tu cuenta y tus límites.", 13f, Hud.AMBAR))
        agregar(Hud.rejilla(context, Proveedor.entries.map { x -> Hud.opcion(context, x.nombre, x == p) { a.iaProveedor = x.id; claveAMedias = ""; armar() } }, 3), 10)
        agregar(Hud.texto(context, when (p) {
            Proveedor.GEMINI -> "Google tiene un nivel gratis. En ese nivel puede usar lo que mandes para mejorar sus productos; en el de pago dice que no. No le mandes ahí nada delicado."
            Proveedor.OPENAI -> "OpenAI cobra por uso, aparte de ChatGPT. Pon un límite de gasto en su página."
            Proveedor.COMPATIBLE -> "Para servicios que hablan como OpenAI, por ejemplo Groq, OpenRouter o Mistral. Escribe su dirección y el modelo tal como los da su página."
        }, 13f, Hud.SUAVE), 6)
        if (p == Proveedor.COMPATIBLE) {
            // Cambiar de servidor borra la clave: así nunca se manda la de un servicio a otro.
            agregar(campo(a.iaUrl, "https://…/v1", InputType.TYPE_TEXT_VARIATION_URI) { if (it.trim().trimEnd('/') != a.iaUrl) { a.iaUrl = it; claves.borrar(p.id) } }, 8)
            agregar(campo(a.iaModelo(p), "Nombre del modelo", InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) { a.iaModelo(p, it) }, 8)
        }
        if (!claves.tiene(p.id)) {
            agregar(campo(claveAMedias, "Pega aquí tu clave", InputType.TYPE_TEXT_VARIATION_PASSWORD) { claveAMedias = it }, 10)
            agregar(Hud.texto(context, "Se guarda cifrada en este teléfono. No me la digas en voz alta ni la mandes por chat.", 13f, Hud.SUAVE), 4)
            agregar(Hud.fila(context).apply {
                addView(Hud.boton(context, "Guardar", Hud.VERDE) {
                    if (claveAMedias.isBlank()) aviso("Primero pega tu clave.") else try { claves.guardar(p.id, claveAMedias); claveAMedias = ""; a.iaActiva = true; armar(); probarIA() } catch (e: Exception) { aviso("Este teléfono no me dejó guardarla cifrada, así que no la guardé.") }
                }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
                if (p.paginaClave.isNotEmpty()) addView(Hud.boton(context, "Sacar mi clave") { abrir(Intent(Intent.ACTION_VIEW, Uri.parse(p.paginaClave))) })
            }, 8, WRAP_CONTENT)
        } else {
            agregar(interruptor("Usar ${p.nombre}", "Apagada, nada sale hacia allá.", a.iaActiva) { a.iaActiva = it }, 10)
            agregar(interruptor("Preguntarle cuando yo no sepa", "También cuando pidas algo con palabras que no reconozco.", a.iaPlatica) { a.iaPlatica = it })
            agregar(interruptor("Contarle tu nombre y tus recuerdos", "Para que conteste más a tu medida. Sin esto no los recibe.", a.iaRecuerdos) { a.iaRecuerdos = it })
            agregar(Hud.texto(context, "Modelo: ${a.iaModelo(p).ifBlank { p.modelo }}", 14f), 10)
            agregar(Hud.rejilla(context, listOf(Hud.boton(context, "Probar", Hud.VERDE) { probarIA() }, Hud.boton(context, "Elegir modelo") { elegirModelo(p) })), 8)
            agregar(Hud.columna(context).apply {
                fun mas(t: String, color: Int, f: () -> Unit) = addView(Hud.boton(context, t, color) { f() })
                mas("Borrar clave", Hud.ROSA) { preguntar("¿Borro tu clave de ${p.nombre} de este teléfono? Si ya no la vas a usar, bórrala también en su página.") { claves.borrar(p.id); a.iaActiva = false; armar() } }
            }, 8, WRAP_CONTENT)
        }
    }

    private fun probarIA() { aviso("Probando…"); fuera({ IA(this).probar() }) { aviso("Funciona: ${IA(this).proveedor.nombre} contestó.") } }
    private fun elegirModelo(p: Proveedor) = fuera({ IA(this).modelos() }) { l ->
        if (l.isEmpty()) aviso("Ese servicio no me dio su lista de modelos.")
        else Hud.dialogo(this, "Modelo de ${p.nombre}").setSingleChoiceItems(l.toTypedArray(), l.indexOf(a.iaModelo(p).ifBlank { p.modelo })) { d, i -> a.iaModelo(p, l[i]); d.dismiss(); armar() }.show()
    }
    private fun <T> fuera(hacer: () -> T, listo: (T) -> Unit) { thread { val r = runCatching(hacer); runOnUiThread { if (!isDestroyed) r.fold(listo) { aviso((it as? ErrorIA)?.message ?: "No pude hacerlo.") } } } }

    private fun bajar(m: Catalogo.Modelo) {
        val datos = sistema<ConnectivityManager>().isActiveNetworkMetered
        fun ya(soloWifi: Boolean) = try { a.datos.edit().putLong("bajando_${m.clave}", Catalogo.descargar(this, m, soloWifi)).apply(); armar() } catch (e: Exception) { aviso(e.message ?: "No pude empezar la descarga.") }
        if (datos) Hud.dialogo(this, "Son %.1f GB".format(m.mb / 1000f)).setMessage("Estás usando datos móviles.")
            .setPositiveButton("Esperar a Wi-Fi") { _, _ -> ya(true) }.setNeutralButton("Bajar con datos") { _, _ -> ya(false) }.setNegativeButton("Cancelar", null).show()
        else ya(true)
    }

    private fun seguir(m: Catalogo.Modelo, id: Long, estado: TextView) {
        val v = Catalogo.avance(this, id)
        fun olvidar() = a.datos.edit().remove("bajando_${m.clave}").apply()
        when {
            v == null -> { olvidar(); reloj.post { armar() } }
            v.estado == DownloadManager.STATUS_SUCCESSFUL -> {
                estado.text = "Comprobando el archivo…"
                thread { val bien = Catalogo.verificar(applicationContext, m); olvidar(); if (bien && a.modelo.isEmpty()) a.modelo = m.clave
                    runOnUiThread { if (!isDestroyed) { if (!bien) aviso("El archivo llegó dañado y lo borré. Intenta otra vez."); armar() } } }
            }
            v.estado == DownloadManager.STATUS_FAILED -> { olvidar(); Catalogo.borrar(this, m); aviso("La descarga falló (código ${v.motivo})."); reloj.post { armar() } }
            else -> { estado.text = if (v.estado == DownloadManager.STATUS_PAUSED) "En pausa: esperando red (${v.porcentaje} %)" else "Bajando ${v.porcentaje} %"; reloj.postDelayed({ seguir(m, id, estado) }, 1000) }
        }
    }

    // ------------------------------------------------------------ que no lo cierren
    private fun vivo() = Hud.panel(this, "Paso a paso").apply {
        val xiaomi = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco")
        agregar(Hud.texto(context, if (xiaomi) "Xiaomi cierra las apps que siguen trabajando atrás. Con estos pasos me dejas vivir:" else "Algunas marcas cierran las apps que trabajan atrás. Estos pasos ayudan:", 14f, Hud.SUAVE))
        val asistente = BarkInteraccion.esAsistente(context)
        paso("Asistente predeterminado", if (asistente) "Listo: puedo abrir apps desde atrás y volver solo al reiniciar." else "Elige Bark en «App de asistencia digital». Así abro apps desde atrás y vuelvo solo al reiniciar. Reemplaza a Gemini en ese puesto; lo puedes regresar cuando quieras.", asistente) {
            abrir(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"), Intent(Settings.ACTION_SETTINGS))
        }
        val sinLimite = sistema<PowerManager>().isIgnoringBatteryOptimizations(packageName)
        paso("Batería sin restricciones", if (sinLimite) "Listo." else if (xiaomi) "En la pantalla de Bark entra a «Ahorro de batería» y elige «Sin restricciones»." else "Entra a «Batería» y elige «Sin restricciones».", sinLimite) { abrir(detalles()) }
        if (xiaomi) paso("Inicio automático", "Activa el interruptor de Bark en la lista. Android no me deja ver si ya lo hiciste.", null) {
            abrir(Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")), detalles())
        }
        paso("Candado en recientes", "Abre las apps recientes, deja presionado Bark y toca el candado.", null, null)
    }

    private fun detalles() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    private fun abrir(vararg i: Intent) { for (x in i) { try { startActivity(x); return } catch (e: Exception) { continue } }; aviso("No encontré esa pantalla en este teléfono.") }

    private fun LinearLayout.paso(t: String, nota: String, hecho: Boolean?, accion: (() -> Unit)?) {
        agregar(Hud.texto(context, (if (hecho == true) "✓ " else "") + t, 16f, if (hecho == true) Hud.VERDE else Hud.TEXTO), 16); agregar(Hud.texto(context, nota, 13f, Hud.SUAVE), 2)
        if (accion != null && hecho != true) agregar(Hud.boton(context, "Abrir") { accion() }, 6, WRAP_CONTENT)
    }

    // ------------------------------------------------------------ encima de otras apps
    private fun encima(c: LinearLayout) {
        c.addView(Hud.panel(this, "").apply {
            agregar(Hud.texto(context, "Llámame en cualquier app: sale un contorno azul y te pregunto qué necesitas. Me hablas o me escribes, y puedo leer, copiar o sacar un código QR de lo que ves.", 14f, Hud.SUAVE), 0)
            agregar(Hud.boton(context, "Probar ahora", Hud.VERDE) { if (!Encima.abrir(context)) aviso("Primero actívame de una de estas dos formas.") }, 10, WRAP_CONTENT)
        })
        c.addView(Hud.panel(this, "Actívalo de una forma, o de las dos").apply {
            val si = BarkInteraccion.esAsistente(context)
            paso("Como asistente digital", if (si) "Listo: mantén oprimido el botón de encendido, o desliza desde una esquina de abajo si usas gestos." else "Toma el puesto de Gemini. En «Asistente digital» elige Bark y deja encendidos «Usar texto de la pantalla» y «Usar captura de pantalla». Luego mantén oprimido el botón de encendido. Lo regresas cuando quieras.", si) {
                abrir(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"), Intent(Settings.ACTION_SETTINGS))
            }
            val b = BarkPantalla.actual != null
            paso("Con el botón de accesibilidad", if (b) "Listo: toca el botón flotante, o las dos teclas de volumen a la vez, según lo que elegiste." else "En Accesibilidad busca «Bark: asistente en pantalla» y activa su acceso directo: botón flotante o teclas de volumen. Gemini se queda en su lugar. Si Android dice «Ajuste restringido», primero ábrele paso en «Permisos opcionales».", b) { abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        c.addView(Hud.panel(this, "A tu gusto").apply {
            agregar(interruptor("Salir al decir «Bark»", "Un recuadro chico mientras te atiendo en otra app. Se quita solo.", a.asomarse) { a.asomarse = it }, 4)
            agregar(interruptor("Preguntar «¿qué necesitas?»", "En voz alta al abrirme. Apagado, solo escucho.", a.saludar) { a.saludar = it })
            agregar(interruptor("Ver lo que hay en la pantalla", "Solo cuando me llamas. Se queda en la memoria mientras estoy abierto y se borra al cerrarme; no leo contraseñas.", a.verPantalla) { a.verPantalla = it })
            agregar(Hud.texto(context, "YouTube y parecidos", 16f), 14); agregar(Hud.texto(context, "Lo que tiene app y página: dónde lo abro.", 13f, Hud.SUAVE), 2)
            agregar(Hud.rejilla(context, listOf("Pregúntame" to "", "La app" to "app", "Navegador" to "web").map { (t, v) -> Hud.opcion(context, t, a.sitios == v) { a.sitios = v; armar() } }, 3), 8)
        })
        c.addView(Hud.panel(this, "Lo que no puedo").apply {
            for (t in listOf("Las apps de bancos y algunas de video no dejan ver su pantalla. Ahí te escucho igual, pero no leo ni copio.", "Un código QR nunca lo abro por mi cuenta: te digo a dónde lleva y tú decides.", "Para resumir o traducir con tu IA externa te pregunto cada vez antes de mandar el texto.")) agregar(Hud.texto(context, "·  $t", 13f, Hud.SUAVE), 6)
        })
    }

    // ------------------------------------------------------------ escucha
    private fun escucha(c: LinearLayout) {
        c.addView(Hud.panel(this, "Cuándo te escucho").apply {
            agregar(interruptor("Siempre atento", "Oigo cuando digas «Bark». Apagado, solo te escucho al tocar el orbe.", a.atento) { si -> a.atento = si; if (!si) ServicioBark.apagar(context) else if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) ServicioBark.encender(context) else startActivity(Intent(context, MainActivity::class.java).putExtra("encender", true)) }, 4)
            agregar(interruptor("Solo con la pantalla encendida", "Ahorra mucha batería.", a.soloPantalla) { a.soloPantalla = it })
            agregar(interruptor("Solo mientras se carga", "Como una bocina en tu buró.", a.soloCargando) { a.soloCargando = it })
            agregar(interruptor("Pausar con 15 % de batería", "", a.pausaBateriaBaja) { a.pausaBateriaBaja = it })
        })
        c.addView(Hud.panel(this, "Cuando dices «Bark»").apply {
            val n = Hud.texto(context, "", 13f, Hud.SUAVE); fun pinta() { n.text = when { a.sensibilidad < 35 -> "Estricto: pocas falsas alarmas, hay que decirlo claro."; a.sensibilidad > 70 -> "Muy atento: respondo más fácil, también por error."; else -> "Equilibrado." } }
            agregar(Hud.texto(context, "Qué tan fácil me despierto", 16f)); agregar(deslizador(a.sensibilidad, 100, "Sensibilidad") { a.sensibilidad = it; pinta() }, 0); pinta(); agregar(n, 0)
            val r = Hud.texto(context, "Di «Bark» cinco veces y me acomodo solo.", 13f, Hud.SUAVE)
            agregar(Hud.boton(context, "Ajustar a mi voz") { calibrar(r) }, 14, WRAP_CONTENT); agregar(r, 6)
            agregar(interruptor("Tono al escuchar", "Un sonido corto cuando te toca hablar.", a.tonos) { a.tonos = it }, 14)
            agregar(interruptor("Seguir platicando", "Después de contestarte escucho unos segundos sin que digas «Bark».", a.seguirPlatica) { a.seguirPlatica = it })
        })
        c.addView(Hud.panel(this, "Dictado").apply {
            agregar(Hud.texto(context, "Con qué entiendo lo que dices.", 14f, Hud.SUAVE))
            agregar(Hud.rejilla(context, listOf("Automático" to "auto", "El mío" to "bark", "El de Android" to "android").map { (t, v) -> Hud.opcion(context, t, a.motorOido == v) { a.motorOido = v; ServicioBark.actual?.recargarOido(); armar() } }, 3), 10)
            agregar(Hud.texto(context, "El mío no usa internet. El de Android no gasta memoria, pero según tu teléfono puede mandar el audio a quien lo hizo.", 13f, Hud.SUAVE), 8)
        })
        c.addView(Hud.panel(this, "Privacidad").apply { agregar(interruptor("Proteger lo privado", "Con el teléfono bloqueado no leo notas ni recuerdos, ni preparo llamadas o mensajes.", a.privadoBloqueado) { a.privadoBloqueado = it }) })
    }

    private fun calibrar(r: TextView) {
        val e = ServicioBark.actual?.escucha?.takeIf { it.encendida } ?: return aviso("Primero enciéndeme en la pantalla principal.")
        val muestras = ArrayList<Float>(); r.text = "Di «Bark»…"
        e.calibrando = { p -> runOnUiThread {
            if (e.calibrando != null) {
                if (p > -2.5f) muestras += p
                r.text = if (p > -2.5f) "Oído ${muestras.size} de 5. Otra vez…" else "Eso no me sonó a «Bark». Otra vez…"
                if (muestras.size >= 5) { e.calibrando = null; a.sensibilidad = Escucha.sensibilidadPara(muestras); aviso("Listo, me ajusté a tu voz."); armar() }
            }
        } }
        reloj.postDelayed({ if (e.calibrando != null) { e.calibrando = null; r.text = "Se acabó el tiempo. Inténtalo en un lugar más tranquilo." } }, 45_000)
    }

    // ------------------------------------------------------------ voz
    private fun voz(c: LinearLayout) {
        val propia = a.motorVoz != "sistema"
        c.addView(Hud.panel(this, "Cómo te contesto").apply {
            agregar(interruptor("Decir las respuestas en voz alta", "Apagado, te contesto solo por escrito y no cargo ninguna voz. Te sigo escuchando igual.", a.hablar) { si -> ServicioBark.actual?.cambiarVoz(si) ?: run { a.hablar = si }; reloj.postDelayed({ armar() }, 1500) }, 4)
            val uso = Hud.texto(context, "", 13f, Hud.SUAVE); agregar(uso, 4)
            Thread { val m = runCatching { mx.digipyme.bark.limpieza.Diagnostico(applicationContext).mio() }.getOrDefault(0L); runOnUiThread { uso.text = if (m > 0) "Ahora mismo ocupo ${mx.digipyme.bark.limpieza.Almacen.peso(m)} de memoria en total." else "" } }.start()
        })
        if (!a.hablar) return
        c.addView(Hud.panel(this, "Cuál voz").apply {
            agregar(Hud.texto(context, if (propia) "Uso mi voz: ${Voz.VOCES[a.voz.coerceIn(0, 9)]}." + (if (a.voz == Ajustes.VOZ_GRABADA) " Con esta tengo las respuestas ya grabadas, así que contesto al instante." else " Las respuestas grabadas son de la voz 8; con esta tardo más porque genero cada frase.") else "Uso la voz de Android. Es más ligera; cuál suena depende de tu teléfono.", 14f, Hud.SUAVE))
            agregar(Hud.rejilla(context, listOf(Hud.boton(context, "Elegir voz") {
                Hud.dialogo(context, "Voz de Bark").setSingleChoiceItems((Voz.VOCES + "Voz de Android (ligera)").toTypedArray(), if (propia) a.voz else Voz.VOCES.size) { d, i ->
                    if (i < Voz.VOCES.size) { a.motorVoz = "auto"; a.voz = i } else a.motorVoz = "sistema"
                    d.dismiss(); probar(); armar()
                }.show()
            }, Hud.boton(context, "Probar", Hud.VERDE) { probar() })), 10)
            agregar(Hud.texto(context, "Velocidad", 16f), 16); agregar(deslizador(((a.ritmo - 0.8f) * 100).toInt(), 60, "Velocidad de la voz") { a.ritmo = 0.8f + it / 100f }, 0)
            agregar(Hud.fila(context).apply { addView(Hud.texto(context, "Más lenta", 13f, Hud.TENUE), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.texto(context, "Más rápida", 13f, Hud.TENUE)) }, 0)
        })
        if (propia) c.addView(Hud.panel(this, "Que no te haga esperar").apply {
            agregar(interruptor("Voz de Android si la mía tarda", "Para frases nuevas y largas que me harían esperar más de un segundo.", a.motorVoz == "auto") { a.motorVoz = if (it) "auto" else "bark" }, 4)
            agregar(Hud.texto(context, "Calidad", 16f), 12)
            agregar(Hud.rejilla(context, listOf("Automática" to 0, "Rápida" to 3, "Alta" to 8).map { (t, v) -> Hud.opcion(context, t, a.pasosVoz == v) { a.pasosVoz = v; a.velocidadVoz = 0f; armar() } }, 3), 8)
            if (a.velocidadVoz > 0) agregar(Hud.texto(context, "Medido aquí: tardo %.2f s en preparar cada segundo de voz.%s".format(a.velocidadVoz, if (a.velocidadVoz > 1f) " Tu teléfono va justo; si oyes pausas, prueba «Rápida» o la voz de Android." else ""), 13f, if (a.velocidadVoz > 1f) Hud.AMBAR else Hud.SUAVE))
        })
    }

    private fun probar() { ServicioBark.actual?.anunciar("Hola, soy Bark. Así sueno en tu teléfono.") ?: aviso("Enciéndeme primero en la pantalla principal.") }

    // ------------------------------------------------------------ lo que le enseñaste
    private fun ensenado(c: LinearLayout) {
        c.agregar(Hud.texto(this, "Tus propias órdenes. Di «cuando te diga modo tarea, activa no molestar y pon lofi», o agrégalas aquí. Lo que borra o manda algo me lo sigues confirmando.", 14f, Hud.SUAVE), 0)
        c.agregar(Hud.boton(this, "Enseñarme algo", Hud.VERDE) { editarEnsenada(null) }, 12)
        val l = Memoria(this).use { it.ensenadas() }
        for (e in l) c.agregar(Hud.fila(this).apply {
            background = Hud.Bisel(Hud.PANEL, Hud.BORDE, dp(1f)); setPadding(dp(14), dp(10), dp(4), dp(10))
            addView(Hud.columna(context).apply { addView(Hud.texto(context, "«${e.frase}»", 16f, Hud.ACENTO)); agregar(Hud.texto(context, e.pasos.joinToString("\n") { "·  $it" }, 14f, Hud.SUAVE), 2) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Hud.botonIcono(context, mx.digipyme.bark.R.drawable.i_editar, "Cambiar ${e.frase}", Hud.SUAVE) { editarEnsenada(e) })
            addView(Hud.botonIcono(context, mx.digipyme.bark.R.drawable.i_borrar, "Borrar ${e.frase}", Hud.ROSA) { preguntar("¿Olvido lo que hago con «${e.frase}»?") { Memoria(context).use { it.olvidarEnsenada(e.id) }; armar() } })
        }, 10)
        if (l.isEmpty()) c.agregar(Hud.texto(this, "Todavía no me has enseñado ninguna orden.", 15f, Hud.SUAVE).apply { gravity = android.view.Gravity.CENTER }, 16)

        c.agregar(Hud.grupo(this, "Páginas y nombres"), 8)
        c.agregar(Hud.texto(this, "Cuando me pidas algo que no conozco, como «abre Melaleuca», te pregunto y se queda aquí.", 14f, Hud.SUAVE), 4)
        c.agregar(Hud.boton(this, "Agregar una página") { editarSitio(null) }, 10)
        val navegadores = Nombres.navegadores(this)
        for (x in Memoria(this).use { it.sitios() }) c.agregar(Hud.fila(this).apply {
            background = Hud.Bisel(Hud.PANEL, Hud.BORDE, dp(1f)); setPadding(dp(14), dp(10), dp(4), dp(10))
            val donde = if (x.url.startsWith(Nombres.APP)) "Abre la app " + x.url.removePrefix(Nombres.APP) else mx.digipyme.bark.encima.Codigos.sitio(x.url) + (navegadores.firstOrNull { it.paquete == x.navegador }?.let { " · ${it.nombre}" } ?: "")
            addView(Hud.columna(context).apply { addView(Hud.texto(context, x.dicho, 16f, Hud.ACENTO)); agregar(Hud.texto(context, donde, 14f, Hud.SUAVE), 2) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Hud.botonIcono(context, mx.digipyme.bark.R.drawable.i_editar, "Cambiar ${x.dicho}", Hud.SUAVE) { editarSitio(x) })
            addView(Hud.botonIcono(context, mx.digipyme.bark.R.drawable.i_borrar, "Borrar ${x.dicho}", Hud.ROSA) { preguntar("¿Olvido la página de ${x.dicho}?") { Memoria(context).use { it.olvidarSitio(x.clave) }; armar() } })
        }, 10)
        if (navegadores.size > 1) {
            c.agregar(Hud.texto(this, "Con cuál navegador abro lo que me enseñas", 15f), 18)
            val elegido = if (a.navegadorElegido) a.navegador else null
            val l2 = listOf("Preguntarme" to null, "El de siempre" to "") + navegadores.map { it.nombre to it.paquete }
            c.agregar(Hud.rejilla(this, l2.map { (t, v) -> Hud.opcion(this, t, elegido == v) { a.navegadorElegido = v != null; a.navegador = v.orEmpty(); armar() } }, 2), 8)
        }
    }

    private fun editarSitio(x: Memoria.Sitio?) {
        var dicho = x?.dicho.orEmpty(); var url = x?.url.orEmpty()
        val c = Hud.columna(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0); agregar(Hud.texto(context, "Cómo la vas a pedir", 14f, Hud.SUAVE)); agregar(campo(dicho, "Melaleuca", 0) { dicho = it }, 4)
            agregar(Hud.texto(context, "Su dirección", 14f, Hud.SUAVE), 12); agregar(campo(url, "ejemplo.com", InputType.TYPE_TEXT_VARIATION_URI) { url = it }, 4)
        }
        val d = Hud.dialogo(this, "Página").setView(c).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val u = if (url.startsWith(Nombres.APP)) url else Nombres.direccion(url); val k = Nombres.clave(dicho)
            when { k.length < 2 -> aviso("Falta el nombre."); u == null -> aviso("Eso no parece una dirección. Escríbela como ejemplo.com."); else -> { Memoria(this).use { m -> x?.let { m.olvidarSitio(it.clave) }; m.guardarSitio(Memoria.Sitio(k, dicho.trim(), u, x?.navegador.orEmpty())) }; d.dismiss(); armar() } }
        }
    }

    private fun editarEnsenada(e: Memoria.Ensenada?) {
        var frase = e?.frase.orEmpty(); var pasos = e?.pasos?.joinToString("\n").orEmpty()
        val c = Hud.columna(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0); agregar(Hud.texto(context, "Cuando yo diga", 14f, Hud.SUAVE)); agregar(campo(frase, "modo tarea", 0) { frase = it }, 4)
            agregar(Hud.texto(context, "Haz esto, una orden por renglón", 14f, Hud.SUAVE), 12)
            agregar(campo(pasos, "activa no molestar", InputType.TYPE_TEXT_FLAG_MULTI_LINE) { pasos = it }.apply { isSingleLine = false; minLines = 3; imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }, 4)
        }
        val d = Hud.dialogo(this, "Tu orden").setView(c).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val l = pasos.lines().map { it.trim() }.filter { it.isNotEmpty() }; val no = l.firstOrNull { mx.digipyme.bark.cerebro.Enrutador.interpretar(it).let { o -> o == null || o is mx.digipyme.bark.cerebro.Orden.Preguntar } }
            when { frase.isBlank() || l.isEmpty() -> aviso("Falta la frase o lo que hago."); no != null -> aviso("No entiendo «$no». Escríbelo como me lo dirías."); else -> { Memoria(this).use { m -> e?.let { m.olvidarEnsenada(it.id) }; m.ensenar(frase.trim(), l) }; d.dismiss(); armar() } }
        }
    }

    // ------------------------------------------------------------ memoria
    private fun memoria(c: LinearLayout) {
      c.addView(Hud.panel(this, "¿Cómo te digo?").apply {
        val campo = EditText(context).apply { setText(a.nombre); hint = "Tu nombre"; setHintTextColor(Hud.TENUE); setTextColor(Hud.TEXTO); isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            background = Hud.Bisel(Hud.PANEL2, Hud.BORDE, dp(1f)); setPadding(dp(12), dp(10), dp(12), dp(10)); setOnFocusChangeListener { _, f -> if (!f) a.nombre = text.toString() }
            setOnEditorActionListener { _, _, _ -> a.nombre = text.toString(); clearFocus(); false } }
        agregar(campo, 10)
      })
      c.addView(Hud.panel(this, "Lo que guardo de ti").apply {
        agregar(Hud.texto(context, "Notas, pendientes, recuerdos y números dictados. Todo vive solo en este teléfono.", 14f, Hud.SUAVE))
        agregar(Hud.renglon(context, "Verlo y corregirlo", "Notas, pendientes, avisos y recuerdos", mx.digipyme.bark.R.drawable.i_nota, relleno = Hud.PANEL2) { startActivity(Intent(context, NotasActivity::class.java)) }, 12)
      })
      c.addView(Hud.panel(this, "Copia de seguridad").apply {
        agregar(Hud.texto(context, "Un archivo con todo lo anterior y tus órdenes, para pasarlo a otro teléfono.", 14f, Hud.SUAVE))
        agregar(Hud.fila(context).apply {
            addView(Hud.boton(context, "Guardar copia") { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, "bark-memoria.json"), 1) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(Hud.boton(context, "Traer copia") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2) })
        }, 12, WRAP_CONTENT)
      })
      c.addView(Hud.panel(this, "Historial").apply {
        agregar(Hud.texto(context, "Recuerdo lo último que platicamos para entenderte mejor.", 14f, Hud.SUAVE))
        agregar(Hud.boton(context, "Borrar historial de plática", Hud.ROSA) { preguntar("¿Borro lo que hemos platicado? Tus notas y recuerdos se quedan.") { Memoria(context).use { it.borrarHistorial() }; aviso("Historial borrado.") } }, 10, WRAP_CONTENT)
      })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(q: Int, r: Int, d: Intent?) {
        super.onActivityResult(q, r, d)
        val u = d?.data ?: return
        try {
            Memoria(this).use { m ->
                if (q == 1) { contentResolver.openOutputStream(u)!!.use { it.write(m.exportar().toByteArray()) }; aviso("Copia guardada.") }
                else { val n = m.importar(contentResolver.openInputStream(u)!!.use { it.readBytes().decodeToString() }); aviso("Traje $n cosas.") }
            }
        } catch (e: Exception) { aviso("No pude usar ese archivo.") }
    }

    // ------------------------------------------------------------ límites
    private fun limites() = Hud.panel(this, "").apply {
        for (t in listOf("Después de reiniciar no puedo encender el micrófono solo, a menos que sea tu asistente predeterminado. Si no lo soy, te dejo una notificación.",
            "Si otra app usa el micrófono (llamadas, notas de voz, videos), yo oigo silencio hasta que lo suelta.",
            "Gasto más batería que «Ok Google», porque ellos usan un chip especial que Android no presta a otras apps.",
            "No puedo prender Wi-Fi, Bluetooth ni datos por ti, ni apagar el teléfono o mandar mensajes sin que tú lo confirmes.",
            "Una app no puede cerrar a otra por su nombre: «cierra Spotify» la pausa y te saca de ahí. Tampoco puedo cerrar las pestañas de Chrome; «cierra las pestañas» cierra tus apps abiertas.",
            "Con Spotify gratis, la canción puede no ser exactamente la que pides: así lo limita Spotify.",
            "Con música fuerte o de lejos me cuesta oírte: el teléfono no trae los micrófonos de una bocina.")) agregar(Hud.texto(context, "·  $t", 14f, Hud.SUAVE), 10)
    }

    private fun preguntar(t: String, si: () -> Unit) { Hud.dialogo(this).setMessage(t).setPositiveButton("Sí") { _, _ -> si() }.setNegativeButton("No", null).show() }
    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    companion object { @Volatile var visible = false; private set }
}
