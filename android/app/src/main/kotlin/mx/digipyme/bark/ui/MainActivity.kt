package mx.digipyme.bark.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import mx.digipyme.bark.sistema
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Centro
import mx.digipyme.bark.Estado
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp

class MainActivity : Activity(), Centro.Oyente {
    private lateinit var ajustes: Ajustes
    private var orbe: OrbeView? = null
    private lateinit var etiqueta: TextView
    private lateinit var pista: TextView
    private lateinit var dijiste: TextView
    private lateinit var respuesta: TextView
    private lateinit var fuente: TextView
    private lateinit var permiso: LinearLayout
    private lateinit var interruptor: TextView
    private lateinit var sonido: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ajustes = Ajustes(this)
        if (ajustes.bienvenida) armar() else bienvenida()
        atenderIntento(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); atenderIntento(i) }

    private fun atenderIntento(i: Intent?) {
        if (!ajustes.bienvenida || i == null) return
        if (i.getBooleanExtra("encender", false)) { i.removeExtra("encender"); encender() }
        if (i.getBooleanExtra("escuchar", false) || i.action == Intent.ACTION_ASSIST) {
            i.removeExtra("escuchar"); if (i.action == Intent.ACTION_ASSIST) i.action = Intent.ACTION_MAIN
            if (conMicrofono()) ServicioBark.escuchar(this)
        }
    }

    // ------------------------------------------------------------ primera vez
    private fun bienvenida() {
        val c = Hud.columna(this).apply { setPadding(dp(24), dp(24), dp(24), dp(32)) }
        c.addView(OrbeView(this).apply { isClickable = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(MATCH_PARENT, dp(240)))
        c.agregar(Hud.texto(this, "Soy Bark", 28f, Hud.TEXTO, true), 0)
        c.agregar(Hud.texto(this, "Vivo en tu teléfono y funciono sin internet. Di «Bark» y lo que necesitas.", 17f))
        for (t in listOf("Uso el micrófono todo el tiempo mientras esté encendido, para oír mi nombre. Android te lo muestra con un punto verde.",
            "No guardo ni mando audio. Lo que oigo se queda en la memoria unos segundos y se borra.",
            "Me apagas cuando quieras: aquí, en la notificación o en los ajustes rápidos.",
            "Solo te pido permiso de micrófono y de notificaciones.")) c.agregar(Hud.texto(this, "·  $t", 15f, Hud.SUAVE), 12)
        c.agregar(Hud.boton(this, "Empezar") { ajustes.bienvenida = true; armar(); encender() }, 24)
        setContentView(ScrollView(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true; isFillViewport = true; addView(c) })
    }

    // ------------------------------------------------------------ pantalla principal
    private fun armar() {
        val raiz = Hud.columna(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true }
        raiz.addView(Hud.fila(this).apply {
            setPadding(dp(20), dp(8), dp(12), dp(4))
            addView(Hud.texto(context, "BARK", 20f, Hud.LINEA, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            sonido = Hud.boton(context, "") { val si = !ajustes.hablar; ServicioBark.actual?.cambiarVoz(si) ?: run { ajustes.hablar = si }; cambio(); android.widget.Toast.makeText(context, if (si) "Contesto en voz alta." else "Contesto solo por escrito. Te sigo escuchando.", android.widget.Toast.LENGTH_SHORT).show() }
            addView(sonido, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(Hud.boton(context, "Guía") { startActivity(Intent(context, GuiaActivity::class.java)) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(Hud.boton(context, "Ajustes") { startActivity(Intent(context, AjustesActivity::class.java)) })
        })
        val o = OrbeView(this).apply { contentDescription = "Orbe de Bark. Toca para hablar o para interrumpir."; setOnClickListener { tocar() } }
        orbe = o
        raiz.addView(o, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1.25f))
        etiqueta = Hud.texto(this, "", 17f, Hud.LINEA, true).apply { gravity = Gravity.CENTER; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        pista = Hud.texto(this, "", 13f, Hud.TENUE).apply { gravity = Gravity.CENTER; setPadding(dp(24), 0, dp(24), 0) }
        raiz.agregar(etiqueta, 0); raiz.agregar(pista, 2)
        dijiste = Hud.texto(this, "", 15f, Hud.SUAVE).apply { gravity = Gravity.CENTER }
        fuente = Hud.texto(this, "", 12f, Hud.TENUE).apply { gravity = Gravity.CENTER }
        respuesta = Hud.texto(this, "", 18f).apply { gravity = Gravity.CENTER; setTextIsSelectable(true) }
        raiz.addView(ScrollView(this).apply { isFillViewport = true; addView(Hud.columna(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(24), dp(8), dp(24), dp(8)); agregar(dijiste, 0); agregar(respuesta, 8); agregar(fuente, 6) }) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        permiso = Hud.fila(this).apply {
            gravity = Gravity.CENTER; setPadding(dp(20), dp(4), dp(20), dp(8)); visibility = View.GONE
            addView(Hud.boton(context, "Sí", Hud.VERDE) { contestar("sí") }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
            addView(Hud.boton(context, "No", Hud.ROSA) { contestar("no") }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        raiz.addView(permiso)
        interruptor = Hud.boton(this, "") { if (ajustes.atento) ServicioBark.apagar(this).also { ajustes.atento = false; cambio() } else encender() }
        raiz.addView(Hud.fila(this).apply {
            setPadding(dp(20), dp(4), dp(20), dp(8)); addView(interruptor, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.6f).apply { marginEnd = dp(8) })
            addView(Hud.boton(context, "Documentos") { startActivity(Intent(context, mx.digipyme.bark.documentos.DocumentosActivity::class.java)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        })
        val campo = EditText(this).apply {
            hint = "O escríbele a Bark"; setHintTextColor(Hud.TENUE); setTextColor(Hud.TEXTO); textSize = 16f; isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_SEND
            background = Hud.Bisel(Hud.PANEL, Hud.BORDE, dp(1f), false); setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val enviar = { val t = campo.text.toString().trim(); if (t.isNotEmpty()) { campo.text.clear(); sistema<InputMethodManager>().hideSoftInputFromWindow(campo.windowToken, 0); contestar(t) } }
        campo.setOnEditorActionListener { _, a, _ -> if (a == EditorInfo.IME_ACTION_SEND) { enviar(); true } else false }
        raiz.addView(Hud.fila(this).apply { setPadding(dp(20), 0, dp(20), dp(16)); addView(campo, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }); addView(Hud.boton(context, "Enviar") { enviar() }) })
        setContentView(raiz)
        cambio()
    }

    override fun cambio() {
        if (orbe == null) return
        val e = Centro.estado
        etiqueta.text = e.etiqueta
        etiqueta.setTextColor(when (e) { Estado.PAUSADO, Estado.OCUPADO -> Hud.AMBAR; Estado.PENSANDO, Estado.CARGANDO -> Hud.ACENTO2; Estado.APAGADO -> Hud.SUAVE; else -> Hud.LINEA })
        pista.text = Centro.detalle.ifBlank { e.pista }
        dijiste.text = if (Centro.dijiste.isBlank()) "" else "«${Centro.dijiste}»"
        fuente.text = Centro.fuente.let { if (it.isBlank()) "" else "Fuente: $it" }
        respuesta.text = Centro.respuesta.ifBlank { if (Centro.dijiste.isBlank() && e == Estado.ESPERA) "«Bark, pon un temporizador de diez minutos»" else "" }
        permiso.visibility = if (Centro.pregunta != null) View.VISIBLE else View.GONE
        sonido.text = if (ajustes.hablar) "Voz: sí" else "Voz: no"; sonido.contentDescription = if (ajustes.hablar) "Contesto en voz alta. Toca para que solo escriba." else "Contesto por escrito. Toca para que hable."
        interruptor.text = if (ajustes.atento) "Siempre atento: encendido · toca para apagar" else "Siempre atento: apagado · toca para encender"
        orbe?.invalidate()
    }

    private fun contestar(t: String) { ServicioBark.actual?.atender(t, null) ?: ServicioBark.texto(this, t) }

    private fun tocar() {
        if (!conMicrofono()) return
        ServicioBark.actual?.tocarOrbe() ?: ServicioBark.escuchar(this)
    }

    private fun encender() { ajustes.atento = true; if (conMicrofono()) ServicioBark.encender(this); if (orbe != null) cambio() }

    /** Pide el micrófono solo cuando hace falta, y las notificaciones para que se vea que Bark escucha. */
    private fun conMicrofono(): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return true
        requestPermissions(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        return false
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(c, p, r)
        val si = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (si) { if (ajustes.atento) ServicioBark.encender(this) else ServicioBark.escuchar(this) }
        else {
            ajustes.atento = false; Centro.fijar(Estado.APAGADO, "Sin el micrófono puedo leer lo que escribas, pero no oírte."); cambio()
            // Si ya lo negó para siempre, Android no vuelve a preguntar: se abre el ajuste.
            if (r.isNotEmpty() && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    override fun onStart() { super.onStart(); visible = true; Centro.agregar(this) }
    override fun onStop() { visible = false; Centro.quitar(this); super.onStop() }

    companion object { @Volatile var visible = false; private set }
}
