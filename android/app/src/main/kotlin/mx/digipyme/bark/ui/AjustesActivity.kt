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
import mx.digipyme.bark.ia.Claves
import mx.digipyme.bark.ia.ErrorIA
import mx.digipyme.bark.ia.IA
import mx.digipyme.bark.ia.Proveedor
import mx.digipyme.bark.servicio.BarkBotones
import mx.digipyme.bark.servicio.BarkInteraccion
import mx.digipyme.bark.servicio.BarkLimpiador
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.voz.Voz
import kotlin.concurrent.thread

class AjustesActivity : Activity() {
    private lateinit var a: Ajustes
    private val reloj = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) { super.onCreate(b); a = Ajustes(this); armar() }
    override fun onStart() { super.onStart(); visible = true }
    override fun onStop() { super.onStop(); visible = false }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i) }
    override fun onResume() { super.onResume(); armar() } // al volver de los ajustes de Android se actualizan las palomitas
    override fun onPause() { super.onPause(); reloj.removeCallbacksAndMessages(null); ServicioBark.actual?.escucha?.calibrando = null }

    private var desplazamiento: ScrollView? = null

    private fun armar() {
        reloj.removeCallbacksAndMessages(null)
        val y = desplazamiento?.scrollY ?: 0
        val c = Hud.columna(this).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        c.addView(Hud.fila(this).apply {
            setPadding(0, 0, 0, dp(12))
            addView(Hud.texto(context, "AJUSTES", 20f, Hud.LINEA, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.boton(context, "Listo") { finish() })
        })
        val p = permisos(); val i = ia()
        c.addView(rapidez()); c.addView(vivo()); c.addView(p); c.addView(datos()); c.addView(escucha()); c.addView(voz()); c.addView(cerebro()); c.addView(i); c.addView(herramientas()); c.addView(ensenado()); c.addView(memoria()); c.addView(limites())
        val s = ScrollView(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true; addView(c) }
        desplazamiento = s
        setContentView(s); val ir = when (intent.getStringExtra("ir")) { "permisos" -> p; "ia" -> i; else -> null }; s.post { if (desplazamiento === s) { s.scrollTo(0, ir?.top ?: y); intent.removeExtra("ir") } }
    }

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

    // ------------------------------------------------------------ rapidez
    private fun rapidez() = Hud.panel(this, "Qué tan rápido soy").apply {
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
    private fun permisos() = Hud.panel(this, "Permisos opcionales").apply {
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
    private fun datos() = Hud.panel(this, "Datos en vivo").apply {
        agregar(interruptor("Usar internet para lo que cambia", "Clima, dólar, noticias, sismos y Wikipedia. Lo demás nunca sale del teléfono.", a.datosEnVivo) { a.datosEnVivo = it })
        agregar(Hud.texto(context, "Sale solo el texto de la pregunta (una ciudad, un tema) y, como en cualquier página, tu dirección de internet. Nunca sale audio, ni tus notas, ni tu nombre. Todas son gratis y sin cuenta:", 13f, Hud.SUAVE))
        for (t in listOf("Clima y aire: Open-Meteo", "Dólar y monedas: ExchangeRate-API", "Bitcoin y otras: CoinGecko", "Noticias: Google Noticias", "Sismos: USGS", "¿Quién fue…? y ¿qué es…?: Wikipedia")) agregar(Hud.texto(context, "·  $t", 13f, Hud.SUAVE), 4)
        agregar(Hud.texto(context, if (a.ciudad.isBlank()) "Tu ciudad: todavía no me la dices. Dime «vivo en…» y listo." else "Tu ciudad: ${a.ciudad}. Para cambiarla di «vivo en…».", 14f), 10)
    }

    // ------------------------------------------------------------ cerebro
    private fun cerebro() = Hud.panel(this, "Cerebro sin internet").apply {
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
        background = Hud.Bisel(Hud.PANEL2, Hud.BORDE, dp(1f), false); setPadding(dp(12), dp(10), dp(12), dp(10))
        addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit; override fun afterTextChanged(s: android.text.Editable) = cambia(s.toString()) })
    }

    private fun ia() = Hud.panel(this, "IA externa (opcional)").apply {
        val claves = Claves(context); val ia = IA(context); val p = ia.proveedor
        agregar(Hud.texto(context, "Funciono igual sin esto. Si conectas una, me ayuda cuando no tengo la respuesta, cuando no te entiendo y con tus documentos.", 14f, Hud.SUAVE))
        agregar(Hud.texto(context, "Qué sale de tu teléfono: el texto que me pides, lo último que platicamos y los archivos que tú elijas. Nunca el audio, ni tus notas, ni tus contactos. Va directo a ${p.nombre}, con tu cuenta y tus límites.", 13f, Hud.AMBAR))
        agregar(Hud.fila(context).apply { for (x in Proveedor.entries) addView(Hud.boton(context, x.nombre, if (x == p) Hud.VERDE else Hud.LINEA) { a.iaProveedor = x.id; claveAMedias = ""; armar() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) }) }, 10, WRAP_CONTENT)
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
            agregar(Hud.fila(context).apply {
                fun mas(t: String, color: Int = Hud.LINEA, f: () -> Unit) = addView(Hud.boton(context, t, color) { f() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
                mas("Probar") { probarIA() }; mas("Elegir modelo") { elegirModelo(p) }
                mas("Borrar clave", Hud.ROSA) { preguntar("¿Borro tu clave de ${p.nombre} de este teléfono? Si ya no la vas a usar, bórrala también en su página.") { claves.borrar(p.id); a.iaActiva = false; armar() } }
            }, 8, WRAP_CONTENT)
        }
    }

    private fun probarIA() { aviso("Probando…"); fuera({ IA(this).probar() }) { aviso("Funciona: ${IA(this).proveedor.nombre} contestó.") } }
    private fun elegirModelo(p: Proveedor) = fuera({ IA(this).modelos() }) { l ->
        if (l.isEmpty()) aviso("Ese servicio no me dio su lista de modelos.")
        else AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Modelo de ${p.nombre}").setSingleChoiceItems(l.toTypedArray(), l.indexOf(a.iaModelo(p).ifBlank { p.modelo })) { d, i -> a.iaModelo(p, l[i]); d.dismiss(); armar() }.show()
    }
    private fun <T> fuera(hacer: () -> T, listo: (T) -> Unit) { thread { val r = runCatching(hacer); runOnUiThread { if (!isDestroyed) r.fold(listo) { aviso((it as? ErrorIA)?.message ?: "No pude hacerlo.") } } } }

    private fun bajar(m: Catalogo.Modelo) {
        val datos = sistema<ConnectivityManager>().isActiveNetworkMetered
        fun ya(soloWifi: Boolean) = try { a.datos.edit().putLong("bajando_${m.clave}", Catalogo.descargar(this, m, soloWifi)).apply(); armar() } catch (e: Exception) { aviso(e.message ?: "No pude empezar la descarga.") }
        if (datos) AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Son %.1f GB".format(m.mb / 1000f)).setMessage("Estás usando datos móviles.")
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
    private fun vivo() = Hud.panel(this, "Que no me cierren").apply {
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

    // ------------------------------------------------------------ escucha
    private fun escucha() = Hud.panel(this, "Escucha").apply {
        val n = Hud.texto(context, "", 13f, Hud.SUAVE); fun pinta() { n.text = when { a.sensibilidad < 35 -> "Estricto: pocas falsas alarmas, hay que decirlo claro."; a.sensibilidad > 70 -> "Muy atento: responde más fácil, también por error."; else -> "Equilibrado." } }
        agregar(Hud.texto(context, "Qué tan fácil me despierto")); agregar(deslizador(a.sensibilidad, 100, "Sensibilidad") { a.sensibilidad = it; pinta() }, 0); pinta(); agregar(n, 0)
        val r = Hud.texto(context, "Di «Bark» cinco veces y me ajusto a tu voz.", 13f, Hud.SUAVE)
        agregar(Hud.boton(context, "Ajustar a mi voz") { calibrar(r) }, 10, WRAP_CONTENT); agregar(r, 6)
        agregar(Hud.texto(context, "Dictado"), 14)
        agregar(Hud.fila(context).apply { for ((t, v) in listOf("Automático" to "auto", "El mío" to "bark", "El de Android" to "android")) addView(Hud.boton(context, t, if (a.motorOido == v) Hud.VERDE else Hud.LINEA) { a.motorOido = v; ServicioBark.actual?.recargarOido(); armar() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) }) }, 4, WRAP_CONTENT)
        agregar(Hud.texto(context, "El mío no usa internet. El de Android no gasta memoria, pero según tu teléfono puede mandar el audio a quien lo hizo.", 13f, Hud.SUAVE), 4)
        agregar(interruptor("Seguir platicando", "Después de contestarte escucho unos segundos sin que digas «Bark».", a.seguirPlatica) { a.seguirPlatica = it }, 14)
        agregar(interruptor("Tono al escuchar", "", a.tonos) { a.tonos = it })
        agregar(interruptor("Solo con la pantalla encendida", "Ahorra mucha batería.", a.soloPantalla) { a.soloPantalla = it })
        agregar(interruptor("Solo mientras se carga", "Como una bocina en tu buró.", a.soloCargando) { a.soloCargando = it })
        agregar(interruptor("Pausar con 15 % de batería", "", a.pausaBateriaBaja) { a.pausaBateriaBaja = it })
        agregar(interruptor("Proteger lo privado", "Con el teléfono bloqueado no leo notas ni recuerdos, ni preparo llamadas o mensajes.", a.privadoBloqueado) { a.privadoBloqueado = it })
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
    private fun voz() = Hud.panel(this, "Voz").apply {
        val propia = a.motorVoz != "sistema"
        agregar(interruptor("Decir las respuestas en voz alta", "Apagado, te contesto solo por escrito y no cargo ninguna voz. Te sigo escuchando igual.", a.hablar) { si -> ServicioBark.actual?.cambiarVoz(si) ?: run { a.hablar = si }; reloj.postDelayed({ armar() }, 1500) }, 4)
        val uso = Hud.texto(context, "", 13f, Hud.SUAVE); agregar(uso, 4)
        Thread { val m = runCatching { mx.digipyme.bark.limpieza.Diagnostico(applicationContext).mio() }.getOrDefault(0L); runOnUiThread { uso.text = if (m > 0) "Ahora mismo ocupo ${mx.digipyme.bark.limpieza.Almacen.peso(m)} de memoria en total." else "" } }.start()
        if (!a.hablar) return@apply
        agregar(Hud.texto(context, if (propia) "Uso mi voz: ${Voz.VOCES[a.voz.coerceIn(0, 9)]}." + (if (a.voz == Ajustes.VOZ_GRABADA) " Con esta tengo las respuestas ya grabadas, así que contesto al instante." else " Las respuestas grabadas son de la voz 8; con esta tardo más porque genero cada frase.") else "Uso la voz de Android. Es más ligera; cuál suena depende de tu teléfono.", 14f, Hud.SUAVE))
        agregar(Hud.fila(context).apply {
            addView(Hud.boton(context, "Elegir voz") {
                AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Voz de Bark").setSingleChoiceItems((Voz.VOCES + "Voz de Android (ligera)").toTypedArray(), if (propia) a.voz else Voz.VOCES.size) { d, i ->
                    if (i < Voz.VOCES.size) { a.motorVoz = "auto"; a.voz = i } else a.motorVoz = "sistema"
                    d.dismiss(); probar(); armar()
                }.show()
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(Hud.boton(context, "Probar") { probar() })
        }, 8, WRAP_CONTENT)
        agregar(Hud.texto(context, "Velocidad"), 14); agregar(deslizador(((a.ritmo - 0.8f) * 100).toInt(), 60, "Velocidad de la voz") { a.ritmo = 0.8f + it / 100f }, 0)
        if (propia) {
            agregar(interruptor("Voz de Android si la mía tarda", "Para frases nuevas y largas que me harían esperar más de un segundo.", a.motorVoz == "auto") { a.motorVoz = if (it) "auto" else "bark" }, 6)
            agregar(Hud.texto(context, "Calidad"), 6)
            val op = listOf("Automática" to 0, "Rápida" to 3, "Alta" to 8)
            agregar(Hud.fila(context).apply { for ((t, v) in op) addView(Hud.boton(context, t, if (a.pasosVoz == v) Hud.VERDE else Hud.LINEA) { a.pasosVoz = v; a.velocidadVoz = 0f; armar() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) }) }, 4, WRAP_CONTENT)
            if (a.velocidadVoz > 0) agregar(Hud.texto(context, "Medido aquí: tarda %.2f s en preparar cada segundo de voz.%s".format(a.velocidadVoz, if (a.velocidadVoz > 1f) " Tu teléfono va justo; si oyes pausas, prueba «Rápida» o la voz de Android." else ""), 13f, if (a.velocidadVoz > 1f) Hud.AMBAR else Hud.SUAVE))
        }
    }

    private fun probar() { ServicioBark.actual?.anunciar("Hola, soy Bark. Así sueno en tu teléfono.") ?: aviso("Enciéndeme primero en la pantalla principal.") }

    // ------------------------------------------------------------ lo que le enseñaste
    private fun herramientas() = Hud.panel(this, "Herramientas").apply {
        agregar(Hud.boton(context, "Mi música y mi reproductor") { startActivity(Intent(context, mx.digipyme.bark.musica.MusicaActivity::class.java)) }, 10)
        agregar(Hud.boton(context, "Conectores: calendario, contactos y servicios") { startActivity(Intent(context, mx.digipyme.bark.conectores.ConectoresActivity::class.java)) }, 10)
        agregar(Hud.boton(context, "Limpiar y acelerar el teléfono") { startActivity(Intent(context, mx.digipyme.bark.limpieza.LimpiarActivity::class.java)) }, 10)
        agregar(Hud.boton(context, "Sacar el audio de un video") { startActivity(Intent(context, mx.digipyme.bark.musica.AudioActivity::class.java)) }, 10)
    }

    private fun ensenado() = Hud.panel(this, "Lo que me enseñaste").apply {
        agregar(Hud.texto(context, "Tus propias órdenes. Di «cuando te diga modo estudio, activa no molestar y pon lofi», o agrégalas aquí. Lo que borra o manda algo me lo sigues confirmando.", 14f, Hud.SUAVE))
        for (e in Memoria(context).use { it.ensenadas() }) {
            agregar(Hud.texto(context, "«${e.frase}»", 16f, Hud.ACENTO), 14); agregar(Hud.texto(context, e.pasos.joinToString("\n") { "·  $it" }, 14f, Hud.SUAVE), 2)
            agregar(Hud.fila(context).apply {
                addView(Hud.boton(context, "Cambiar") { editarEnsenada(e) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
                addView(Hud.boton(context, "Borrar", Hud.ROSA) { preguntar("¿Olvido lo que hago con «${e.frase}»?") { Memoria(context).use { it.olvidarEnsenada(e.id) }; armar() } })
            }, 6, WRAP_CONTENT)
        }
        agregar(Hud.boton(context, "Enseñarme algo") { editarEnsenada(null) }, 14, WRAP_CONTENT)
    }

    private fun editarEnsenada(e: Memoria.Ensenada?) {
        var frase = e?.frase.orEmpty(); var pasos = e?.pasos?.joinToString("\n").orEmpty()
        val c = Hud.columna(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0); agregar(Hud.texto(context, "Cuando yo diga", 14f, Hud.SUAVE)); agregar(campo(frase, "modo estudio", 0) { frase = it }, 4)
            agregar(Hud.texto(context, "Haz esto, una orden por renglón", 14f, Hud.SUAVE), 12)
            agregar(campo(pasos, "activa no molestar", InputType.TYPE_TEXT_FLAG_MULTI_LINE) { pasos = it }.apply { isSingleLine = false; minLines = 3; imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }, 4)
        }
        val d = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Tu orden").setView(c).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val l = pasos.lines().map { it.trim() }.filter { it.isNotEmpty() }; val no = l.firstOrNull { mx.digipyme.bark.cerebro.Enrutador.interpretar(it).let { o -> o == null || o is mx.digipyme.bark.cerebro.Orden.Preguntar } }
            when { frase.isBlank() || l.isEmpty() -> aviso("Falta la frase o lo que hago."); no != null -> aviso("No entiendo «$no». Escríbelo como me lo dirías."); else -> { Memoria(this).use { m -> e?.let { m.olvidarEnsenada(it.id) }; m.ensenar(frase.trim(), l) }; d.dismiss(); armar() } }
        }
    }

    // ------------------------------------------------------------ memoria
    private fun memoria() = Hud.panel(this, "Memoria").apply {
        agregar(Hud.texto(context, "Notas, pendientes, recuerdos y contactos dictados. Todo vive solo en este teléfono.", 14f, Hud.SUAVE))
        agregar(Hud.texto(context, "¿Cómo te digo?"), 10)
        val campo = EditText(context).apply { setText(a.nombre); hint = "Tu nombre"; setHintTextColor(Hud.TENUE); setTextColor(Hud.TEXTO); isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            background = Hud.Bisel(Hud.PANEL2, Hud.BORDE, dp(1f), false); setPadding(dp(12), dp(10), dp(12), dp(10)); setOnFocusChangeListener { _, f -> if (!f) a.nombre = text.toString() }
            setOnEditorActionListener { _, _, _ -> a.nombre = text.toString(); clearFocus(); false } }
        agregar(campo, 4)
        agregar(Hud.fila(context).apply {
            addView(Hud.boton(context, "Guardar copia") { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, "bark-memoria.json"), 1) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(Hud.boton(context, "Traer copia") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2) })
        }, 12, WRAP_CONTENT)
        agregar(Hud.boton(context, "Borrar historial de plática", Hud.ROSA) { preguntar("¿Borro lo que hemos platicado? Tus notas y recuerdos se quedan.") { Memoria(context).use { it.borrarHistorial() }; aviso("Historial borrado.") } }, 8, WRAP_CONTENT)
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
    private fun limites() = Hud.panel(this, "Lo que Android no me deja").apply {
        for (t in listOf("Después de reiniciar no puedo encender el micrófono solo, a menos que sea tu asistente predeterminado. Si no lo soy, te dejo una notificación.",
            "Si otra app usa el micrófono (llamadas, notas de voz, videos), yo oigo silencio hasta que lo suelta.",
            "Gasto más batería que «Ok Google», porque ellos usan un chip especial que Android no presta a otras apps.",
            "No puedo prender Wi-Fi, Bluetooth ni datos por ti, ni apagar el teléfono o mandar mensajes sin que tú lo confirmes.",
            "Una app no puede cerrar a otra por su nombre: «cierra Spotify» la pausa y te saca de ahí. Tampoco puedo cerrar las pestañas de Chrome; «cierra las pestañas» cierra tus apps abiertas.",
            "Con Spotify gratis, la canción puede no ser exactamente la que pides: así lo limita Spotify.",
            "Con música fuerte o de lejos me cuesta oírte: el teléfono no trae los micrófonos de una bocina.")) agregar(Hud.texto(context, "·  $t", 14f, Hud.SUAVE), 10)
    }

    private fun preguntar(t: String, si: () -> Unit) { AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setMessage(t).setPositiveButton("Sí") { _, _ -> si() }.setNegativeButton("No", null).show() }
    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    companion object { @Volatile var visible = false; private set }
}
