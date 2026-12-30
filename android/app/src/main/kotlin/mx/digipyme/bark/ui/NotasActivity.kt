package mx.digipyme.bark.ui

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.text.InputType
import android.text.format.DateFormat
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import mx.digipyme.bark.R
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.servicio.Avisos
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Lo que le has pedido guardar: notas, pendientes, recordatorios y recuerdos. Se ve, se agrega, se corrige y se borra sin hablar. */
class NotasActivity : Activity() {
    private lateinit var m: Memoria
    private var ver = "notas"
    /** Lo que va escribiendo en cada pestaña, para no perderlo al cambiar. */
    private val aMedias = HashMap<String, String>()
    private var hecho: Memoria.Fila? = null

    override fun onCreate(b: Bundle?) { super.onCreate(b); m = Memoria(this); ver = b?.getString("ver") ?: de(intent); }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); ver = de(i); hecho = null; armar() }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("ver", ver) }
    override fun onStart() { super.onStart(); Pantallas.entra() }
    override fun onResume() { super.onResume(); armar() } // pudo cambiar hablándole a Bark
    override fun onStop() { super.onStop(); Pantallas.sale() }
    override fun onDestroy() { m.close(); super.onDestroy() }
    private fun de(i: Intent) = i.getStringExtra("ver")?.takeIf { x -> PESTANAS.any { it.first == x } } ?: "notas"

    private fun armar() {
        val c = Hud.columna(this).apply { setPadding(dp(16), dp(12), dp(16), dp(32)) }
        when (ver) { "pendientes" -> pendientes(c); "avisos" -> avisos(c); "recuerdos" -> recuerdos(c); else -> notas(c) }
        val arriba = Hud.columna(this).apply {
            addView(Hud.encabezado(context, "Notas y recordatorios", "Todo se queda en tu teléfono", { finish() }, listOf(Hud.ayuda(context, if (ver == "avisos") "Alarmas y recordatorios" else "Notas y pendientes"))))
            addView(Hud.pestanas(context, PESTANAS, ver) { ver = it; hecho = null; armar() })
        }
        setContentView(Hud.pantalla(this, arriba, c))
    }

    // ------------------------------------------------------------ piezas
    /** Escribir uno nuevo. Con el teclado se guarda y queda listo para otro. */
    private fun nuevo(c: LinearLayout, pista: String, boton: String, guardar: (String) -> Unit) {
        val e = Hud.campo(this, pista, aMedias[ver].orEmpty()).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE; maxLines = 5; setHorizontallyScrolling(false); imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
        val de = ver; e.addTextChangedListener(object : android.text.TextWatcher { override fun afterTextChanged(s: android.text.Editable) { aMedias[de] = s.toString() }; override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit })
        c.addView(Hud.fila(this).apply { addView(e, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }); addView(Hud.boton(context, boton, Hud.VERDE) { val t = e.text.toString().trim(); if (t.isEmpty()) { e.requestFocus(); aviso("Primero escríbelo.") } else { aMedias.remove(de); guardar(t) } }) })
    }
    private fun vacio(c: LinearLayout, t: String) = c.agregar(Hud.texto(this, t, 15f, Hud.SUAVE).apply { gravity = Gravity.CENTER; setPadding(dp(16), dp(28), dp(16), dp(16)) }, 0)

    private fun tarjeta(texto: String, nota: String, izquierda: android.view.View?, alTocar: (() -> Unit)?, vararg acciones: android.view.View) = Hud.fila(this).apply {
        background = Hud.Bisel(Hud.PANEL, Hud.BORDE, dp(1f)); setPadding(dp(if (izquierda == null) 14 else 4), dp(6), dp(4), dp(6)); minimumHeight = dp(60)
        izquierda?.let { addView(it) }
        addView(Hud.columna(context).apply { addView(Hud.texto(context, texto, 16f)); if (nota.isNotEmpty()) addView(Hud.texto(context, nota, 13f, Hud.SUAVE)); if (alTocar != null) { isClickable = true; isFocusable = true; contentDescription = "$texto. Toca para corregir"; setOnClickListener { alTocar() } }; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        for (a in acciones) addView(a)
    }
    private fun basura(que: String, borrar: () -> Unit) = Hud.botonIcono(this, R.drawable.i_borrar, "Borrar $que", Hud.ROSA) { Hud.dialogo(this).setMessage("¿Borro «${que.take(120)}»?").setPositiveButton("Borrar") { _, _ -> borrar(); armar() }.setNegativeButton("No", null).show() }

    private fun corregir(t: String, guardar: (String) -> Unit) {
        val e = Hud.campo(this, "", t).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE; minLines = 2; maxLines = 10; gravity = Gravity.TOP; setSelection(text.length) }
        Hud.dialogo(this, "Corregir").setView(Hud.columna(this).apply { setPadding(dp(20), dp(12), dp(20), 0); addView(e, MATCH_PARENT, WRAP_CONTENT) }).setPositiveButton("Guardar") { _, _ -> e.text.toString().trim().let { if (it.isNotEmpty()) { guardar(it); armar() } } }.setNegativeButton("Cancelar", null).show()
    }
    private fun compartir(t: String) = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Compartir"))
    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    // ------------------------------------------------------------ las cuatro pestañas
    private fun notas(c: LinearLayout) {
        nuevo(c, "Escribe una nota", "Guardar") { m.anotar(it); armar() }
        val l = m.notas().asReversed(); if (l.isEmpty()) vacio(c, "Aquí van tus notas. Escríbela arriba o dime «anota comprar leche».")
        for (n in l) c.agregar(tarjeta(n.texto, dia(n.fecha), null, { corregir(n.texto) { t -> m.corregirNota(n.id, t) } }, Hud.botonIcono(this, R.drawable.i_enviar, "Compartir", Hud.SUAVE) { compartir(n.texto) }, basura(n.texto) { m.borrarNota(n.id) }), 10)
    }

    private fun pendientes(c: LinearLayout) {
        nuevo(c, "Escribe un pendiente", "Agregar") { m.agregarPendiente(it); armar() }
        hecho?.let { h -> c.agregar(Hud.fila(this).apply { addView(Hud.texto(context, "Hecho: ${h.texto}", 14f, Hud.VERDE), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.accion(context, "Deshacer") { m.agregarPendiente(h.texto); hecho = null; armar() }) }, 10) }
        val l = m.pendientes(); if (l.isEmpty()) vacio(c, if (hecho == null) "No tienes pendientes. Escríbelo arriba o dime «agrega pagar la luz a mis pendientes»." else "Ya no te queda ninguno.")
        for (n in l) c.agregar(tarjeta(n.texto, dia(n.fecha), Hud.botonIcono(this, R.drawable.i_vacio, "Ya hice ${n.texto}", Hud.LINEA) { m.completarPendiente(n.id); hecho = n; armar() }, { corregir(n.texto) { t -> m.corregirPendiente(n.id, t) } }, basura(n.texto) { m.completarPendiente(n.id) }), 10)
    }

    private fun recuerdos(c: LinearLayout) {
        nuevo(c, "Algo que deba saber de ti", "Guardar") { if (!m.recordar(it)) aviso("Eso ya me lo sabía."); armar() }
        val l = m.recuerdos().asReversed(); if (l.isEmpty()) vacio(c, "Lo que me pidas recordar de ti sale aquí. Dime, por ejemplo, «recuerda que soy alérgico a la nuez».")
        for (n in l) c.agregar(tarjeta(n.texto, dia(n.fecha), null, { corregir(n.texto) { t -> m.corregirRecuerdo(n.id, t) } }, basura(n.texto) { m.olvidar(n.id) }), 10)
        val k = m.contactos(); if (k.isEmpty()) return
        c.addView(Hud.grupo(this, "Números que me dictaste"))
        for ((n, t) in k.toSortedMap()) c.agregar(tarjeta(n.replaceFirstChar { it.uppercase() }, t, null, null, basura(n) { m.borrarContacto(n) }), 10)
    }

    private fun avisos(c: LinearLayout) {
        c.addView(Hud.boton(this, "Nuevo recordatorio", Hud.VERDE) { nuevoAviso() }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val l = m.avisos(); if (l.isEmpty()) vacio(c, "No tienes recordatorios. Ponlo arriba o dime «recuérdame mañana a las 5 llamar a mamá».")
        for (a in l) c.agregar(tarjeta(a.texto.ifBlank { if (a.tipo == "temporizador") "Temporizador" else "Alarma" }, cuando(a.cuando) + if (a.tipo == "temporizador") " · temporizador" else "", null, null,
            Hud.botonIcono(this, R.drawable.i_borrar, "Quitar ${a.texto}", Hud.ROSA) { Hud.dialogo(this).setMessage("¿Quito este aviso?\n\n${a.texto.ifBlank { a.tipo.replaceFirstChar { it.uppercase() } }}, ${cuando(a.cuando)}").setPositiveButton("Quitar") { _, _ -> Avisos.cancelar(this, m, a.id); armar() }.setNegativeButton("No", null).show() }), 10)
        c.addView(Hud.grupo(this, "Alarmas para despertar"))
        c.agregar(Hud.renglon(this, "Ver mis alarmas", "Viven en el reloj de tu teléfono", R.drawable.i_campana) { runCatching { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }.onFailure { aviso("No encontré el reloj de tu teléfono.") } })
    }

    // ------------------------------------------------------------ un recordatorio nuevo: qué, qué día y a qué hora
    private fun nuevoAviso() {
        var dia = LocalDate.now(); var hora = LocalTime.now().plusHours(1).truncatedTo(ChronoUnit.HOURS); if (hora.hour == 0) dia = dia.plusDays(1)
        val que = Hud.campo(this, "¿Qué te recuerdo?").apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        lateinit var bDia: TextView; lateinit var bHora: TextView
        fun pinta() { bDia.text = nombre(dia); bHora.text = reloj(hora) }
        bDia = Hud.boton(this, "") { DatePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, a, me, d -> dia = LocalDate.of(a, me + 1, d); pinta() }, dia.year, dia.monthValue - 1, dia.dayOfMonth).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show() }
        bHora = Hud.boton(this, "") { TimePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, mi -> hora = LocalTime.of(h, mi); pinta() }, hora.hour, hora.minute, DateFormat.is24HourFormat(this)).show() }; pinta()
        val d = Hud.dialogo(this, "Recordatorio").setView(Hud.columna(this).apply { setPadding(dp(20), dp(12), dp(20), 0); addView(que, MATCH_PARENT, WRAP_CONTENT); agregar(Hud.rejilla(context, listOf(bDia, bHora)), 12) }).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).show()
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val t = que.text.toString().trim(); val c = LocalDateTime.of(dia, hora)
            when { t.isEmpty() -> aviso("Falta qué te recuerdo."); !c.isAfter(LocalDateTime.now()) -> aviso("Esa hora ya pasó. Elige otra."); else -> { Avisos.programar(this, m, "recordatorio", c.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), t); d.dismiss(); armar() } }
        }
    }

    private fun reloj(h: LocalTime): String = if (DateFormat.is24HourFormat(this)) "%d:%02d".format(h.hour, h.minute) else "%d:%02d %s".format((h.hour + 11) % 12 + 1, h.minute, if (h.hour < 12) "a. m." else "p. m.")
    private fun nombre(d: LocalDate): String { val n = ChronoUnit.DAYS.between(LocalDate.now(), d); return when { n == 0L -> "Hoy"; n == 1L -> "Mañana"; n == -1L -> "Ayer"; else -> d.format(DateTimeFormatter.ofPattern(if (d.year == LocalDate.now().year) "EEEE d 'de' MMMM" else "d 'de' MMMM 'de' yyyy", ES)).replaceFirstChar { it.uppercase() } } }
    private fun de(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()
    private fun dia(ms: Long) = nombre(de(ms).toLocalDate())
    private fun cuando(ms: Long) = de(ms).let { "${nombre(it.toLocalDate())}, ${reloj(it.toLocalTime())}" }

    companion object { private val ES = Locale("es", "MX"); private val PESTANAS = listOf("notas" to "Notas", "pendientes" to "Pendientes", "avisos" to "Avisos", "recuerdos" to "Recuerdos") }
}
