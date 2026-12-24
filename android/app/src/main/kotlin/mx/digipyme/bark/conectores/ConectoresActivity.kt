package mx.digipyme.bark.conectores

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import mx.digipyme.bark.ia.IA
import mx.digipyme.bark.ui.AjustesActivity
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.Pantallas
import kotlin.concurrent.thread

/** Lo que Bark puede usar de tu teléfono y de tus otras cuentas. Todo apagado hasta que tú lo conectes. */
class ConectoresActivity : Activity() {
    private lateinit var k: Conectores
    private var scroll: ScrollView? = null
    @Volatile private var intento = 0
    private var conectando: String? = null

    override fun onCreate(b: Bundle?) { super.onCreate(b); k = Conectores(this); armar() }
    override fun onStart() { super.onStart(); Pantallas.entra() }
    override fun onStop() { super.onStop(); Pantallas.sale() }
    override fun onRestart() { super.onRestart(); if (conectando == null) armar() }
    override fun onDestroy() { intento++; super.onDestroy() }
    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private fun abrir(u: String) = runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }.onFailure { aviso("No encontré un navegador para abrirlo.") }

    private fun armar() {
        val y = scroll?.scrollY ?: 0; val c = Hud.columna(this).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        c.addView(Hud.fila(this).apply { setPadding(0, 0, 0, dp(12)); addView(Hud.texto(context, "CONECTORES", 20f, Hud.LINEA, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.boton(context, "Listo") { finish() }) })
        val tel = Telefono(this)
        c.addView(Hud.panel(this, "De tu teléfono").apply {
            permiso("Calendario", "«Qué tengo mañana», «agenda dentista el viernes a las 5». También salen los de tu cuenta de Google.", tel.veCalendario, Telefono.CALENDARIO)
            permiso("Contactos", "«Llama a mamá», «cuál es el número de Juan». Para marcar o escribir, tú tocas el último botón.", tel.veContactos, Telefono.CONTACTOS)
            agregar(Hud.texto(context, "Los dos son opcionales, funcionan sin internet y no se los mando a la IA externa.", 13f, Hud.SUAVE), 10)
        })
        val ia = IA(this)
        c.addView(Hud.panel(this, "Tus servicios").apply {
            agregar(Hud.texto(context, "Los usa la IA externa cuando le pides algo, por ejemplo «busca en Notion mis ideas de videos». Lo que lea ahí pasa por esa IA. Antes de crear, cambiar o mandar algo te pregunto.", 14f, Hud.SUAVE))
            if (!ia.lista) { agregar(Hud.texto(context, "Todavía no tienes una IA externa conectada. Sin ella, estos servicios no hacen nada.", 14f, Hud.AMBAR), 8); agregar(Hud.boton(context, "Conectar una IA") { startActivity(Intent(context, AjustesActivity::class.java).putExtra("ir", "ia")) }, 8, WRAP_CONTENT) }
            val l = k.todos(); if (l.isEmpty()) agregar(Hud.texto(context, "Aún no hay ninguno.", 14f), 10)
            for (x in l) servicio(x)
        })
        val puestos = k.todos().map { it.url }
        c.addView(Hud.panel(this, "Agregar").apply {
            for (x in k.conocidos) if (x.url !in puestos) { agregar(Hud.texto(context, x.nombre, 16f), 12); agregar(Hud.texto(context, "${x.paraQue} ${x.nota}", 13f, Hud.SUAVE), 2)
                agregar(Hud.boton(context, if (conectando == x.nombre) "Cancelar" else "Conectar ${x.nombre}", if (conectando == x.nombre) Hud.AMBAR else Hud.VERDE) { if (conectando == x.nombre) { intento++; conectando = null; armar() } else if (x.paginaClave.isEmpty()) conectar(x.nombre, x.url, "") else pedirClave(x) }, 6, WRAP_CONTENT) }
            agregar(Hud.texto(context, "Otro servicio", 16f), 14); agregar(Hud.texto(context, "Cualquiera que hable MCP. Pega la dirección que da su página. Solo conecta servicios en los que confíes: ellos dicen qué hace cada herramienta.", 13f, Hud.SUAVE), 2)
            agregar(Hud.boton(context, "Agregar por dirección") { otro() }, 6, WRAP_CONTENT)
        })
        val s = ScrollView(this).apply { setBackgroundColor(Hud.FONDO); fitsSystemWindows = true; addView(c) }; scroll = s; setContentView(s); s.post { s.scrollTo(0, y) }
    }

    private fun LinearLayout.permiso(t: String, nota: String, tiene: Boolean, p: Array<String>) {
        agregar(Hud.texto(context, t, 16f), 10); agregar(Hud.texto(context, nota, 13f, Hud.SUAVE), 2)
        agregar(Hud.boton(context, if (tiene) "Conectado · quitar" else "Conectar", if (tiene) Hud.LINEA else Hud.VERDE) { if (tiene) ajustesDeAndroid() else requestPermissions(p, 1) }, 6, WRAP_CONTENT)
    }
    private fun ajustesDeAndroid() = startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { super.onRequestPermissionsResult(c, p, r); if (r.any { it != 0 } && p.none { shouldShowRequestPermissionRationale(it) }) ajustesDeAndroid() else armar() }

    private fun LinearLayout.servicio(x: Conectores.Conector) {
        agregar(Hud.fila(context).apply {
            addView(Hud.columna(context).apply { addView(Hud.texto(context, x.nombre, 16f)); addView(Hud.texto(context, "${x.usables.size} de ${x.utiles.size} herramientas" + if (x.confiado) " · no pregunta antes" else "", 13f, Hud.SUAVE)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Switch(context).apply { isChecked = x.activo; contentDescription = "Usar ${x.nombre}"; setOnCheckedChangeListener { _, v -> x.activo = v; k.guardar(x) } }); minimumHeight = dp(48)
        }, 12)
        agregar(Hud.fila(context).apply {
            fun mas(t: String, color: Int = Hud.LINEA, f: () -> Unit) = addView(Hud.boton(context, t, color, f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            mas("Herramientas") { herramientas(x) }; mas("Actualizar") { fuera({ k.actualizar(x) }) { aviso("Listo: ${it.utiles.size} herramientas."); armar() } }
            mas("Quitar", Hud.ROSA) { dialogo("¿Quito ${x.nombre}?").setMessage("Borro su permiso de este teléfono. Para cancelarlo del todo, quita a Bark también en la página de ${x.nombre}.").setPositiveButton("Quitar") { _, _ -> k.quitar(x); armar() }.setNegativeButton("Cancelar", null).show() }
        }, 6)
    }

    private fun herramientas(x: Conectores.Conector) {
        val u = x.utiles; val prende = BooleanArray(u.size) { u[it].nombre !in x.apagadas }
        dialogo(x.nombre).setMultiChoiceItems(u.map { it.titulo + if (it.soloLee) "" else " · cambia cosas" }.toTypedArray(), prende) { _, i, v -> prende[i] = v }
            .setPositiveButton("Guardar") { _, _ -> x.apagadas = u.filterIndexed { i, _ -> !prende[i] }.map { it.nombre }.toSet(); k.guardar(x); armar() }
            .setNeutralButton(if (x.confiado) "Volver a preguntar" else "No preguntar antes") { _, _ -> if (x.confiado) { x.confiado = false; k.guardar(x); armar() } else dialogo("¿Dejo que cambie cosas sin preguntarte?").setMessage("${x.nombre} podrá crear, cambiar, borrar o mandar cosas en cuanto se lo pidas, sin otra pregunta. Si antes leyó algo que escribió alguien más, sí te pregunto.").setPositiveButton("Sí, sin preguntar") { _, _ -> x.confiado = true; k.guardar(x); armar() }.setNegativeButton("Seguir preguntando", null).show() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun dialogo(t: String) = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(t)
    private fun campo(pista: String, tipo: Int) = EditText(this).apply { hint = pista; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or tipo; importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO }
    private fun caja(vararg v: android.view.View) = Hud.columna(this).apply { setPadding(dp(20), dp(8), dp(20), 0); v.forEach { addView(it, MATCH_PARENT, WRAP_CONTENT) } }

    private fun pedirClave(x: Conectores.Conocido) {
        val e = campo("Pega aquí tu clave", InputType.TYPE_TEXT_VARIATION_PASSWORD)
        dialogo("Conectar ${x.nombre}").setMessage("${x.nota} Se guarda cifrada en este teléfono y solo se manda a ${x.nombre}. No la mandes por chat.").setView(caja(e)).setPositiveButton("Conectar") { _, _ -> if (e.text.isBlank()) aviso("Primero pega tu clave.") else conectar(x.nombre, x.url, e.text.toString()) }
            .setNeutralButton("Crear mi clave") { _, _ -> abrir(x.paginaClave) }.setNegativeButton("Cancelar", null).show()
    }
    private fun otro() {
        val n = campo("Nombre", InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); val u = campo("https://…/mcp", InputType.TYPE_TEXT_VARIATION_URI); val e = campo("Clave, si te dio una", InputType.TYPE_TEXT_VARIATION_PASSWORD)
        dialogo("Otro servicio").setMessage("Si no te dio clave, déjala vacía: si hace falta, te abro su página para que entres con tu cuenta.").setView(caja(n, u, e)).setPositiveButton("Conectar") { _, _ -> val d = u.text.toString().trim(); if (!Mcp.segura(d)) aviso("La dirección debe empezar con https.") else conectar(n.text.toString().trim().ifEmpty { Uri.parse(d).host.orEmpty().removePrefix("mcp.").substringBefore('.').replaceFirstChar { it.uppercase() } }.take(30), d, e.text.toString()) }.setNegativeButton("Cancelar", null).show()
    }

    private fun conectar(nombre: String, url: String, clave: String) {
        val mio = ++intento; conectando = nombre; armar(); aviso("Conectando con $nombre…")
        thread {
            val r = runCatching { k.conectar(nombre, url, clave, { runOnUiThread { abrir(it) } }, { mio == intento }) }
            runOnUiThread { if (mio == intento && !isDestroyed) { conectando = null; armar(); r.onSuccess { c -> dialogo("$nombre quedó conectado").setMessage("Trae ${c.utiles.size} herramientas. ${if (IA(this).lista) "Pídelo normal: «busca en $nombre…»." else "Falta conectar una IA externa para usarlas."}").setPositiveButton("Listo", null).show() }.onFailure { aviso((it as? ErrorMcp)?.message ?: "No pude conectarlo.") } } }
        }
    }
    private fun <T> fuera(hacer: () -> T, listo: (T) -> Unit) { thread { val r = runCatching(hacer); runOnUiThread { if (!isDestroyed) r.fold(listo) { aviso((it as? ErrorMcp)?.message ?: "No pude hacerlo.") } } } }
}
