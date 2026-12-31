package mx.digipyme.bark.dia

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.text.InputType
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import mx.digipyme.bark.ui.deBark
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.R
import mx.digipyme.bark.conectores.Agenda
import mx.digipyme.bark.conectores.ConectoresActivity
import mx.digipyme.bark.conectores.Telefono
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.musica.Biblioteca
import mx.digipyme.bark.musica.Buscador
import mx.digipyme.bark.ui.Hud
import mx.digipyme.bark.ui.Hud.agregar
import mx.digipyme.bark.ui.Hud.dp
import mx.digipyme.bark.ui.NotasActivity
import mx.digipyme.bark.ui.Pantallas
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** «Tu día»: una tira de días, la línea de lo que hay hoy, el mes completo y tus alarmas con su sonido. */
class DiaActivity : Activity() {
    private lateinit var m: Memoria; private lateinit var a: Ajustes; private lateinit var d: Dia
    private var ver = "dia"; private var dia = LocalDate.now(); private var mes = YearMonth.now(); private var ed: Alarma? = null
    private var sentido = 0; private var oyendo: MediaPlayer? = null; private var cualOye = ""

    override fun onCreate(b: Bundle?) { super.onCreate(b); m = Memoria(this); a = Ajustes(this); d = Dia(this, m); de(intent); b?.getString("dia")?.let { dia = LocalDate.parse(it) }; b?.getString("ver")?.let { ver = it } }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); ed = null; de(i) }
    private fun de(i: Intent) { ver = i.getStringExtra("ver")?.takeIf { it in setOf("dia", "mes", "alarmas") } ?: "dia"; dia = runCatching { LocalDate.parse(i.getStringExtra("dia")) }.getOrNull() ?: LocalDate.now(); mes = YearMonth.from(dia); val n = i.getLongExtra("id", -1); if (n > 0) ed = m.alarmas().firstOrNull { it.id == n } }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("ver", ver); o.putString("dia", dia.toString()) }
    override fun onStart() { super.onStart(); Pantallas.entra() }
    override fun onResume() { super.onResume(); armar() }
    override fun onPause() { callar(); super.onPause() }
    override fun onStop() { super.onStop(); Pantallas.sale() }
    override fun onDestroy() { m.close(); super.onDestroy() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (ed != null) { ed = null; callar(); armar() } else @Suppress("DEPRECATION") super.onBackPressed() }
    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun armar() {
        val e = ed; val c = Hud.columna(this).apply { setPadding(dp(16), dp(12), dp(16), dp(40)) }
        when { e != null -> editar(c, e); ver == "mes" -> mes(c); ver == "alarmas" -> alarmas(c); else -> dia(c) }
        val arriba = Hud.columna(this).apply {
            addView(Hud.encabezado(context, if (e != null) (if (e.id == 0L) "Nueva alarma" else "Alarma") else "Tu día", "", { @Suppress("DEPRECATION") onBackPressed() }, listOf(Hud.ayuda(context, if (ver == "alarmas") "Alarmas con tu sonido" else "Organizar tu día"))))
            if (e == null) { addView(Hud.pestanas(context, listOf("dia" to "Día", "mes" to "Mes", "alarmas" to "Alarmas"), ver) { ver = it; callar(); armar() }); if (ver == "dia") addView(tira()) }
        }
        setContentView(Hud.pantalla(this, arriba, c))
        // El día entra desde el lado hacia el que te moviste.
        if (sentido != 0) { c.alpha = 0f; c.translationX = dp(56).toFloat() * sentido; c.animate().alpha(1f).translationX(0f).setDuration(190).setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)); sentido = 0 }
    }
    private fun irA(x: LocalDate) { if (x == dia && ver == "dia") return; sentido = if (x > dia) 1 else -1; dia = x; mes = YearMonth.from(x); ver = "dia"; armar() }

    // Deslizar hacia los lados pasa de día o de mes. En la tira de arriba, no: ahí se recorre la tira.
    private val dedo by lazy { android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
        override fun onFling(a: android.view.MotionEvent?, b: android.view.MotionEvent, vx: Float, vy: Float): Boolean {
            if (a == null || ed != null || ver == "alarmas" || a.y < dp(if (ver == "dia") 210 else 120)) return false; val dx = b.x - a.x; if (kotlin.math.abs(dx) < dp(70) || kotlin.math.abs(dx) < 2 * kotlin.math.abs(b.y - a.y)) return false
            val n = if (dx < 0) 1L else -1L; if (ver == "dia") irA(dia.plusDays(n)) else { mes = mes.plusMonths(n); sentido = n.toInt(); armar() }; return true
        } }) }
    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean { val si = dedo.onTouchEvent(e); if (si) e.action = android.view.MotionEvent.ACTION_CANCEL; return super.dispatchTouchEvent(e) || si }

    // ------------------------------------------------------------ la tira de días
    private fun tira(): View {
        val desde = minOf(dia, LocalDate.now()).minusDays(2); val n = 24; val hay = d.varios(desde, desde.plusDays(n - 1L))
        val f = Hud.fila(this).apply { setPadding(dp(10), dp(8), dp(10), dp(8)) }; var elegido: View? = null
        for (i in 0 until n) { val x = desde.plusDays(i.toLong()); val si = x == dia; val hoy = x == LocalDate.now(); val cosas = hay[x].orEmpty().filter { it.de != Dia.De.ALARMA && !it.hecho }
            val v = Hud.columna(this).apply {
                gravity = Gravity.CENTER; isClickable = true; isFocusable = true; isSelected = si; contentDescription = nombre(x) + (if (cosas.isEmpty()) "" else ", ${cosas.size} cosas") + if (si) ", elegido" else ""; setOnClickListener { irA(x) }
                background = Hud.Bisel(if (si) Hud.LINEA_SUAVE else Hud.PANEL, if (hoy) Hud.LINEA else if (si) Hud.LINEA else Hud.BORDE, dp(1f), if (si) Hud.LINEA else 0, 7f)
                addView(Hud.texto(context, if (hoy) "Hoy" else x.dayOfWeek.getDisplayName(TextStyle.SHORT, ES).take(3).trimEnd('.').replaceFirstChar { it.uppercase() }, 12f, if (si) Hud.TEXTO else Hud.SUAVE).apply { gravity = Gravity.CENTER })
                addView(Hud.texto(context, "${x.dayOfMonth}", 19f, if (hoy) Hud.LINEA else Hud.TEXTO).apply { gravity = Gravity.CENTER; typeface = Hud.FUERTE })
                addView(Puntos(context, cosas.map { color(it.de) }.distinct().take(3)), LinearLayout.LayoutParams(MATCH_PARENT, dp(8)))
            }
            if (si) elegido = v; f.addView(v, LinearLayout.LayoutParams(dp(54), dp(66)).apply { marginEnd = dp(6) }) }
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(Hud.PANEL); addView(f); post { elegido?.let { scrollTo(maxOf(0, it.left - (width - it.width) / 2), 0) } } }
    }
    private class Puntos(ctx: Context, private val l: List<Int>) : View(ctx) { private val p = Paint(Paint.ANTI_ALIAS_FLAG); init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) { val u = context.dp(1f); val an = 9 * u; for ((i, x) in l.withIndex()) { p.color = x; c.drawCircle(width / 2f + (i - (l.size - 1) / 2f) * an, height / 2f, 2.6f * u, p) } } }
    private fun color(x: Dia.De) = when (x) { Dia.De.CALENDARIO -> mx.digipyme.bark.ui.Estilo.REPOSO_2; Dia.De.PLAN -> Hud.LINEA; Dia.De.AVISO -> Hud.AMBAR; Dia.De.ALARMA -> Hud.ACENTO }

    // ------------------------------------------------------------ la línea del día
    private fun dia(c: LinearLayout) {
        val l = d.de(dia); val hoy = dia == LocalDate.now(); val ahora = LocalTime.now().let { it.hour * 60 + it.minute }; val hechas = l.count { it.hecho }; val plan = l.count { it.de == Dia.De.PLAN }
        c.addView(Hud.texto(this, nombre(dia), 20f).apply { typeface = Hud.FUERTE })
        c.agregar(Hud.texto(this, when { l.isEmpty() -> "Sin nada todavía"; plan > 0 -> "$hechas de $plan de tu plan ${if (hechas == 1) "hecha" else "hechas"}"; else -> if (l.size == 1) "1 cosa" else "${l.size} cosas" }, 14f, Hud.SUAVE), 2)
        if (plan > 0) c.agregar(Avance(this, hechas.toFloat() / plan), 8).layoutParams.height = dp(6)
        c.agregar(Hud.rejilla(this, listOf(Hud.boton(this, "Organizar mi día", Hud.VERDE) { organizar() }, Hud.boton(this, "Agregar") { agregarCosa(null) })), 12)
        if (l.isEmpty()) c.agregar(Hud.texto(this, "Dime «organiza mi día» o «hazme un plan: gimnasio, tarea y súper a las 5».", 15f, Hud.SUAVE).apply { gravity = Gravity.CENTER; setPadding(dp(12), dp(28), dp(12), dp(8)) }, 0)
        var puesto = !hoy
        for (x in l) { if (!puesto && x.desde > ahora) { c.agregar(ahora(ahora), 8); puesto = true }; c.agregar(renglon(x, hoy && x.desde >= 0 && maxOf(x.hasta, x.desde) < ahora), 8) }
        if (!puesto && l.isNotEmpty()) c.agregar(ahora(ahora), 8)
        if (!Telefono(this).veCalendario) c.agregar(Hud.renglon(this, "Ver también mi calendario", "Se activa en Conectores. Es opcional y no sale del teléfono", R.drawable.i_conector) { startActivity(Intent(this, ConectoresActivity::class.java)) }, 20)
    }
    private class Avance(ctx: Context, private val v: Float) : View(ctx) { private val p = Paint(Paint.ANTI_ALIAS_FLAG); init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) { val r = height / 2f; p.color = Hud.BORDE; c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p); p.color = Hud.LINEA; if (v > 0) c.drawRoundRect(0f, 0f, maxOf(height.toFloat(), width * v), height.toFloat(), r, r, p) } }
    private fun ahora(min: Int) = Hud.fila(this).apply { addView(Hud.texto(context, reloj(context, min), 12f, Hud.LINEA).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(74), WRAP_CONTENT)); addView(View(context).apply { setBackgroundColor(Hud.LINEA) }, LinearLayout.LayoutParams(0, dp(2), 1f).apply { marginStart = dp(12) }) }

    private fun renglon(x: Dia.Cosa, paso: Boolean) = Hud.fila(this).apply {
        val col = color(x.de); alpha = if (x.hecho || paso) 0.6f else 1f
        addView(Hud.columna(context).apply { gravity = Gravity.END; addView(Hud.texto(context, if (x.desde < 0) "" else reloj(context, x.desde), 13f).apply { gravity = Gravity.END }); if (x.desde >= 0 && x.hasta > x.desde && x.hasta < 1440) addView(Hud.texto(context, reloj(context, x.hasta), 12f, Hud.TENUE).apply { gravity = Gravity.END }) }, LinearLayout.LayoutParams(dp(74), WRAP_CONTENT))
        addView(Hud.fila(context).apply {
            background = Hud.Bisel(Hud.PANEL, Hud.mezclar(col, Hud.FONDO, 0.5f), dp(1f), col, 9f); setPadding(dp(4), dp(4), dp(4), dp(4)); minimumHeight = dp(58)
            if (x.de == Dia.De.PLAN) addView(Hud.botonIcono(context, if (x.hecho) R.drawable.i_palomita else R.drawable.i_vacio, if (x.hecho) "Todavía no hago ${x.texto}" else "Ya hice ${x.texto}", if (x.hecho) Hud.VERDE else col) { m.paso(x.id)?.let { d.cambiar(it.copy(hecho = !it.hecho)) }; armar() })
            else addView(Hud.icono(context, when (x.de) { Dia.De.CALENDARIO -> R.drawable.i_conector; Dia.De.AVISO -> R.drawable.i_campana; else -> R.drawable.i_campana }, 20, col), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(14); marginEnd = dp(14) })
            addView(Hud.columna(context).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48); isClickable = true; isFocusable = true; contentDescription = "${x.texto}. Toca para ver opciones"; setOnClickListener { opciones(x) }
                addView(Hud.texto(context, x.texto, 16f).apply { if (x.hecho) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG })
                addView(Hud.texto(context, listOf(when (x.de) { Dia.De.CALENDARIO -> if (x.desde < 0) "Calendario, todo el día" else "Calendario"; Dia.De.PLAN -> if (x.desde < 0) "Tu plan, sin hora" else "Tu plan"; Dia.De.AVISO -> "Recordatorio"; else -> "Alarma" }, x.nota).filter { it.isNotBlank() }.joinToString(" · "), 12f, Hud.SUAVE)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
    }

    private fun opciones(x: Dia.Cosa) { when (x.de) {
        Dia.De.CALENDARIO -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, x.id))) }.onFailure { aviso("No encontré tu app de calendario.") }
        Dia.De.AVISO -> startActivity(Intent(this, NotasActivity::class.java).putExtra("ver", "avisos"))
        Dia.De.ALARMA -> { ed = m.alarmas().firstOrNull { it.id == x.id }; ver = "alarmas"; armar() }
        Dia.De.PLAN -> { val p = m.paso(x.id) ?: return; val o = listOf("Cambiar" to { agregarCosa(p) }, "Pasarlo a mañana" to { val s = LocalDate.parse(p.dia).plusDays(1); d.cambiar(p.copy(dia = s.toString())); aviso("Listo, quedó para ${nombre(s).lowercase()}."); armar() }, "Quitar" to { d.quitar(p.id); armar() })
            Hud.dialogo(this, p.texto).setItems(o.map { it.first }.toTypedArray()) { _, i -> o[i].second() }.show() }
    } }

    /** Pone los pendientes en los ratos libres; antes de guardar los enseña. */
    private fun organizar() {
        val sueltos = m.pasos(dia.toString(), dia.toString()).filter { !it.hecho && it.desde < 0 }; val yo = m.pasos(dia.toString(), dia.toString()).map { it.texto }.toSet()
        val l = sueltos.map { Plan.Encargo(it.texto, it.dura) } + m.pendientes().filter { it.texto !in yo }.map { Plan.encargo(it.texto) }; if (l.isEmpty()) { escribirPlan(); return }
        ensenar(Plan.acomodar(l, d.ocupado(dia), d.desde(dia)), sueltos)
    }
    private fun ensenar(r: List<Plan.Encargo>, antes: List<Paso>) {
        val si = r.map { it.desde >= 0 }.toBooleanArray()
        Hud.dialogo(this, "Lo acomodé así").setMultiChoiceItems(r.map { if (it.desde < 0) "${it.texto} (ya no cabe)" else "${reloj(this, it.desde)}  ${it.texto}" }.toTypedArray(), si) { _, i, v -> si[i] = v }
            .setPositiveButton("Guardar") { _, _ -> val l = r.filterIndexed { i, _ -> si[i] }; antes.filter { p -> l.any { it.texto == p.texto } }.forEach { d.quitar(it.id) }; d.guardar(dia, l); armar() }.setNegativeButton("Cancelar", null).setNeutralButton("Escribir otras") { _, _ -> escribirPlan() }.show()
    }
    private fun escribirPlan() {
        val e = Hud.campo(this, "gimnasio una hora, tarea, súper a las 5").apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE; minLines = 2; maxLines = 6; gravity = Gravity.TOP }
        Hud.dialogo(this, "¿Qué quieres hacer?").setView(Hud.columna(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(Hud.texto(context, "Sepáralo con comas. Si no dices hora, yo busco el hueco.", 14f, Hud.SUAVE)); agregar(e, 10) })
            .setPositiveButton("Acomodar") { _, _ -> val l = Plan.encargos(e.text.toString()); if (l.isNotEmpty()) ensenar(Plan.acomodar(l, d.ocupado(dia), d.desde(dia)), emptyList()) }.setNegativeButton("Cancelar", null).show()
    }

    private fun agregarCosa(p: Paso?) {
        var h = p?.desde ?: -1; var dura = p?.dura ?: Plan.DURA; var cal = false; val puede = p == null && Telefono(this).veCalendario
        val que = Hud.campo(this, "¿Qué vas a hacer?", p?.texto.orEmpty()).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val cuerpo = Hud.columna(this).apply { setPadding(dp(20), dp(8), dp(20), 0) }; val abajo = Hud.columna(this); cuerpo.addView(que, MATCH_PARENT, WRAP_CONTENT); cuerpo.agregar(abajo, 0)
        fun pinta() { abajo.removeAllViews()
            abajo.agregar(Hud.rejilla(this, listOf(Hud.opcion(this, "Busca tú el hueco", h < 0) { h = -1; pinta() }, Hud.opcion(this, if (h < 0) "Elegir hora" else reloj(this, h), h >= 0) { pideHora(if (h < 0) d.desde(dia) else h) { h = it; pinta() } })), 12)
            abajo.agregar(Hud.texto(this, "Cuánto dura", 14f, Hud.SUAVE), 14); abajo.agregar(Hud.rejilla(this, listOf(15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "1 hora", 90 to "1 h 30", 120 to "2 horas").map { (v, t) -> Hud.opcion(this, t, dura == v) { dura = v; pinta() } }, 3), 6)
            if (puede) abajo.agregar(interruptor("También en mi calendario", "", cal) { cal = it }, 8) }
        pinta(); val v = Hud.dialogo(this, if (p == null) nombre(dia) else "Cambiar").setView(ScrollView(this).apply { addView(cuerpo) }).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).show()
        v.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val t = que.text.toString().trim(); if (t.isEmpty()) { aviso("Falta qué vas a hacer."); return@setOnClickListener }
            if (h < 0) h = Plan.acomodar(listOf(Plan.Encargo(t, dura)), d.ocupado(dia), d.desde(dia))[0].desde
            if (p == null) d.guardar(dia, listOf(Plan.Encargo(t, dura, h))) else d.cambiar(p.copy(texto = t, desde = h, dura = dura))
            if (cal && h >= 0) Telefono(this).agendar(Agenda.Cita(t, dia.atTime(h / 60, h % 60), false)); if (h < 0) aviso("Ya no cabía hoy: quedó sin hora."); v.dismiss(); armar()
        }
    }
    private fun pideHora(min: Int, listo: (Int) -> Unit) = TimePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, mi -> listo(h * 60 + mi) }, min / 60 % 24, min % 60, DateFormat.is24HourFormat(this)).show()

    // ------------------------------------------------------------ el mes
    private fun mes(c: LinearLayout) {
        val uno = mes.atDay(1); val ini = uno.minusDays(uno.dayOfWeek.value - 1L); val hay = d.varios(ini, ini.plusDays(41))
        c.addView(Hud.fila(this).apply { addView(Hud.botonIcono(context, R.drawable.i_atras, "Mes anterior", Hud.LINEA) { mes = mes.minusMonths(1); sentido = -1; armar() }); addView(Hud.texto(context, mes.format(DateTimeFormatter.ofPattern("MMMM yyyy", ES)).replaceFirstChar { it.uppercase() }, 18f).apply { gravity = Gravity.CENTER; typeface = Hud.FUERTE }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Hud.botonIcono(context, R.drawable.i_entrar, "Mes siguiente", Hud.LINEA) { mes = mes.plusMonths(1); sentido = 1; armar() }) })
        c.agregar(Hud.fila(this).apply { for (n in listOf("L", "M", "M", "J", "V", "S", "D")) addView(Hud.texto(context, n, 13f, Hud.TENUE).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }, 8)
        for (s in 0..5) { if (s > 3 && ini.plusDays(s * 7L) > mes.atEndOfMonth()) continue; c.agregar(Hud.fila(this).apply { for (k in 0..6) { val x = ini.plusDays(s * 7L + k); val hoy = x == LocalDate.now(); val cosas = hay[x].orEmpty().filter { it.de != Dia.De.ALARMA }
            addView(Hud.columna(context).apply { gravity = Gravity.CENTER; isClickable = true; isFocusable = true; contentDescription = nombre(x) + if (cosas.isEmpty()) "" else ", ${cosas.size} cosas"; alpha = if (YearMonth.from(x) == mes) 1f else 0.38f; setOnClickListener { sentido = 0; irA(x) }
                background = Hud.Bisel(if (x == dia) Hud.LINEA_SUAVE else Hud.PANEL, if (hoy) Hud.LINEA else Hud.BORDE, dp(1f), 0, 6f); addView(Hud.texto(context, "${x.dayOfMonth}", 16f, if (hoy) Hud.LINEA else Hud.TEXTO).apply { gravity = Gravity.CENTER }); addView(Puntos(context, cosas.map { color(it.de) }.distinct().take(3)), LinearLayout.LayoutParams(MATCH_PARENT, dp(8))) }, LinearLayout.LayoutParams(0, dp(54), 1f).apply { if (k > 0) marginStart = dp(4) }) } }, 4) }
        val l = hay.filterKeys { YearMonth.from(it) == mes && it >= LocalDate.now() }.flatMap { (f, x) -> x.filter { it.de != Dia.De.ALARMA && !it.hecho }.map { f to it } }.take(8)
        if (l.isNotEmpty()) { c.agregar(Hud.grupo(this, "Lo que viene"), 4); for ((f, x) in l) c.agregar(Hud.renglon(this, x.texto, nombre(f) + if (x.desde < 0) "" else ", ${reloj(this, x.desde)}", 0) { irA(f) }, 8) }
        c.agregar(Hud.boton(this, "Otra fecha") { DatePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, y, me, di -> irA(LocalDate.of(y, me + 1, di)) }, dia.year, dia.monthValue - 1, dia.dayOfMonth).show() }, 16)
    }

    // ------------------------------------------------------------ las alarmas
    private fun interruptor(t: String, nota: String, v: Boolean, cambia: (Boolean) -> Unit) = Hud.fila(this).apply { minimumHeight = dp(56); addView(Hud.columna(context).apply { addView(Hud.texto(context, t, 15f)); if (nota.isNotEmpty()) addView(Hud.texto(context, nota, 13f, Hud.SUAVE)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(Switch(context).deBark().apply { isChecked = v; contentDescription = t; setOnCheckedChangeListener { _, x -> cambia(x) } }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48))) }

    private fun alarmas(c: LinearLayout) {
        c.addView(Hud.boton(this, "Nueva alarma", Hud.VERDE) { val s = a.sonidoAlarma.split('|', limit = 2); ed = Alarma(0, 7 * 60, 0, "", s[0], s.getOrElse(1) { "" }, true); armar() }, MATCH_PARENT, WRAP_CONTENT)
        val l = m.alarmas(); val ahora = LocalDateTime.now()
        l.mapNotNull { x -> if (x.activa) x.proxima(ahora) else null }.minOrNull()?.let { c.agregar(Hud.texto(this, "Suena ${falta(ahora, it)}", 14f, Hud.VERDE), 10) }
        if (l.isEmpty()) c.agregar(Hud.texto(this, "Aquí van las alarmas con el sonido que tú elijas. También dime «pon una alarma a las 6 con» y tu canción.", 15f, Hud.SUAVE).apply { gravity = Gravity.CENTER; setPadding(dp(12), dp(24), dp(12), dp(8)) }, 0)
        for (x in l) c.agregar(Hud.fila(this).apply {
            background = Hud.Bisel(Hud.PANEL, Hud.BORDE, dp(1f), if (x.activa) Hud.LINEA else 0); setPadding(dp(14), dp(8), dp(6), dp(8)); alpha = if (x.activa) 1f else 0.65f
            addView(Hud.columna(context).apply { isClickable = true; isFocusable = true; contentDescription = "Alarma de ${reloj(context, x.minuto)}. Toca para cambiarla"; setOnClickListener { ed = x; armar() }
                addView(Hud.texto(context, reloj(context, x.minuto), 28f).apply { typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL) }); addView(Hud.texto(context, listOf(cuandoSuena(x, ahora), x.nombre, x.dicho).filter { it.isNotEmpty() }.joinToString(" · "), 13f, Hud.SUAVE)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Switch(context).deBark().apply { isChecked = x.activa; contentDescription = "Alarma de ${reloj(context, x.minuto)}"; setOnCheckedChangeListener { _, v -> val y = x.copy(activa = v, fecha = 0); m.guardarAlarma(y); Alarmas.poner(context, y); armar() } }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)))
        }, 10)

        c.agregar(Hud.grupo(this, "A tu gusto"), 8)
        c.agregar(interruptor("Que todas suenen en Bark", "Apagado, las sencillas van al reloj de tu teléfono", a.alarmasPropias) { a.alarmasPropias = it }, 4)
        c.agregar(interruptor("Decirme cómo viene el día", "Al apagar la de la mañana, si Bark está encendido", a.buenosDias) { a.buenosDias = it }, 4)
        c.agregar(interruptor("Avisarme lo de mi plan", "Una notificación cuando toca cada cosa", a.avisarPlan) { a.avisarPlan = it; if (it) Avisar.restaurar(this, m) else for (p in m.pasos(LocalDate.now().toString(), "9999")) Avisar.quitar(this, p.id) }, 4)
        if (Build.VERSION.SDK_INT >= 34 && !getSystemService(NotificationManager::class.java)!!.canUseFullScreenIntent()) c.agregar(Hud.renglon(this, "Falta un permiso", "Para que la alarma se vea con la pantalla bloqueada. Tócalo y actívalo", R.drawable.i_info, Hud.AMBAR) { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))) } }, 10)
        c.agregar(Hud.renglon(this, "Las del reloj", "Ver las alarmas de tu teléfono", R.drawable.i_campana) { runCatching { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }.onFailure { aviso("No encontré el reloj de tu teléfono.") } }, 10)
        c.agregar(Hud.texto(this, "Si reinicias el teléfono y no lo desbloqueas, las alarmas de Bark no suenan; las del reloj sí. En Xiaomi activa también «Inicio automático» en los permisos de Bark.", 13f, Hud.TENUE), 14)
    }
    private fun cuandoSuena(x: Alarma, ahora: LocalDateTime) = if (x.dias != 0 || !x.activa) x.cuando else x.proxima(ahora)?.let { nombre(it.toLocalDate()) } ?: x.cuando
    private fun falta(a: LocalDateTime, b: LocalDateTime): String { val n = java.time.Duration.between(a, b).toMinutes() + 1; return if (n < 60) "en $n min" else if (n < 1440) "en ${n / 60} h ${n % 60} min" else "el ${nombre(b.toLocalDate()).lowercase()} a ${Plan.hora(b.hour * 60 + b.minute)}".replace("el mañana", "mañana") }

    private fun editar(c: LinearLayout, x: Alarma) {
        c.addView(Hud.boton(this, reloj(this, x.minuto)) { pideHora(x.minuto) { ed = ed?.copy(minuto = it, fecha = 0); armar() } }.apply { textSize = 40f; typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL); minHeight = dp(92); contentDescription = "Hora: ${reloj(context, x.minuto)}. Toca para cambiarla" }, MATCH_PARENT, WRAP_CONTENT)
        c.agregar(Hud.texto(this, "Se repite: ${x.cuando.lowercase()}", 14f, Hud.SUAVE), 16)
        c.agregar(Hud.rejilla(this, listOf("L", "M", "M", "J", "V", "S", "D").mapIndexed { i, t -> Hud.opcion(this, t, x.dias shr i and 1 == 1) { ed = ed?.let { it.copy(dias = it.dias xor (1 shl i), fecha = 0) }; armar() }.apply { contentDescription = java.time.DayOfWeek.of(i + 1).getDisplayName(TextStyle.FULL, ES) + if (x.dias shr i and 1 == 1) ", elegido" else "" } }, 7, 5), 8)
        val que = Hud.campo(this, "Nombre, si quieres", x.nombre).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; isSingleLine = true; addTextChangedListener(object : android.text.TextWatcher { override fun afterTextChanged(s: android.text.Editable) { ed = ed?.copy(nombre = s.toString()) }; override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit }) }
        c.agregar(que, 16)

        c.agregar(Hud.grupo(this, "Sonido"), 4)
        fun sonido(s: String, t: String, nota: String) = c.agregar(Hud.fila(this).apply { val si = x.sonido == s; background = Hud.Bisel(if (si) Hud.mezclar(Hud.LINEA, Hud.PANEL, 0.84f) else Hud.PANEL, if (si) Hud.LINEA else Hud.BORDE, dp(1f), if (si) Hud.LINEA else mx.digipyme.bark.ui.Estilo.METAL); setPadding(dp(4), dp(2), dp(4), dp(2)); minimumHeight = dp(56)
            val suena = cualOye == "s$s"; addView(Hud.botonIcono(context, if (suena) R.drawable.i_pausa else R.drawable.i_tocar, if (suena) "Parar" else "Oír $t", Hud.LINEA) { if (suena) callar() else oir(s); armar() })
            addView(Hud.columna(context).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48); isClickable = true; isFocusable = true; contentDescription = t + if (si) ", elegido" else ""; setOnClickListener { ed = ed?.copy(sonido = s, dicho = if (s.isEmpty()) "" else t); oir(s); armar() }; addView(Hud.texto(context, t, 16f)); if (nota.isNotEmpty()) addView(Hud.texto(context, nota, 12f, Hud.SUAVE)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }, 8)
        if (x.sonido.isNotEmpty() && !x.sonido.startsWith("bark:")) sonido(x.sonido, x.dicho.ifBlank { "Tu sonido" }, "El que elegiste")
        for ((id, t, _) in Alarmas.MIOS) sonido("bark:$id", t, when (id) { "amanecer" -> "Suave, va subiendo"; "pulso" -> "Futurista"; "campana" -> "Tranquila"; else -> "Para el que no oye ninguna" })
        sonido("", "El del teléfono", "El que ya tienes de alarma")
        c.agregar(Hud.rejilla(this, listOf(Hud.boton(this, "Una canción") { canciones() }, Hud.boton(this, "Otro tono") { runCatching { startActivityForResult(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false), 1) }.onFailure { aviso("Tu teléfono no trae lista de tonos.") } }, Hud.boton(this, "Un archivo") { runCatching { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 2) } }), 3), 12)
        c.agregar(interruptor("Usar este sonido en las que siguen", "", false) { if (it) ed?.let { y -> a.sonidoAlarma = "${y.sonido}|${y.dicho}" } else a.sonidoAlarma = "" }, 10)

        c.agregar(Hud.boton(this, "Guardar", Hud.VERDE) { callar(); val y = ed!!.copy(activa = true, nombre = ed!!.nombre.trim()); val g = Alarmas.guardar(this, m, y); g.proxima(LocalDateTime.now())?.let { aviso("Suena ${falta(LocalDateTime.now(), it)}.") }; ed = null; ver = "alarmas"; armar() }, 16)
        if (x.id > 0) c.agregar(Hud.boton(this, "Borrar esta alarma", Hud.ROSA) { Hud.dialogo(this).setMessage("¿Borro la alarma de ${reloj(this, x.minuto)}?").setPositiveButton("Borrar") { _, _ -> callar(); Alarmas.quitar(this, m, x.id); ed = null; armar() }.setNegativeButton("No", null).show() }, 10)
    }

    private fun canciones() {
        val b = Biblioteca(this); if (!b.conPermiso) { requestPermissions(arrayOf(b.permiso), 3); return }
        val todas = b.canciones(); if (todas.isEmpty()) { aviso("No encontré canciones en tu teléfono."); return }
        var l = todas; val lista = android.widget.ListView(this).apply { divider = null }; val e = Hud.campo(this, "Buscar canción o artista").apply { isSingleLine = true }
        fun pon() { lista.adapter = object : android.widget.ArrayAdapter<String>(this, 0, l.map { it.nombre }) { override fun getView(i: Int, v: View?, g: android.view.ViewGroup) = ((v as? android.widget.TextView) ?: Hud.texto(context, "", 15f).apply { setPadding(dp(20), dp(13), dp(20), dp(13)) }).apply { text = l[i].nombre } } }; pon()
        e.addTextChangedListener(object : android.text.TextWatcher { override fun afterTextChanged(s: android.text.Editable) { val q = s.toString().trim(); l = if (q.length < 2) todas else (Buscador.ordenar(q, todas, 0.55).map { it.cancion } + todas.filter { q.lowercase() in it.nombre.lowercase() }).distinct(); pon() }; override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) = Unit })
        val v = Hud.dialogo(this, "Elige una canción").setView(Hud.columna(this).apply { addView(e, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(20), dp(8), dp(20), dp(8)) }); addView(lista, MATCH_PARENT, dp(360)) }).setNegativeButton("Cancelar", null).show()
        lista.setOnItemClickListener { _, _, i, _ -> v.dismiss(); elegido(l[i].uri.toString(), l[i].nombre) }
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { super.onRequestPermissionsResult(c, p, r); if (c == 3) { if (Biblioteca(this).conPermiso) canciones() else aviso("Sin ese permiso no veo tus canciones.") } }
    private fun elegido(s: String, t: String) { ed = ed?.copy(sonido = s, dicho = t); oir(s); armar() }
    @Deprecated("Deprecated in Java") override fun onActivityResult(c: Int, r: Int, i: Intent?) {
        if (r != RESULT_OK || i == null) return
        val u = if (c == 1) (if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)) else i.data; if (u == null) return
        if (c == 2) runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val t = if (c == 1) RingtoneManager.getRingtone(this, u)?.getTitle(this) else runCatching { contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null } }.getOrNull()
        ed = ed?.copy(sonido = u.toString(), dicho = t.orEmpty().ifBlank { "Tu sonido" }); oir(u.toString())
    }

    private fun oir(s: String) { callar(); val p = MediaPlayer(); runCatching { p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()); p.setDataSource(this, Alarmas.uri(this, s)); p.prepare(); p.setOnCompletionListener { cualOye = ""; if (ed != null) armar() }; p.start() }.onSuccess { oyendo = p; cualOye = "s$s" }.onFailure { p.release(); aviso("Ese sonido no se pudo tocar. Elige otro.") } }
    private fun callar() { oyendo?.let { runCatching { it.stop() }; it.release() }; oyendo = null; cualOye = "" }

    private fun nombre(x: LocalDate): String { val n = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), x); return when (n) { 0L -> "Hoy"; 1L -> "Mañana"; -1L -> "Ayer"; else -> x.format(DateTimeFormatter.ofPattern(if (x.year == LocalDate.now().year || kotlin.math.abs(n) < 60) "EEEE d 'de' MMMM" else "d 'de' MMMM 'de' yyyy", ES)).replaceFirstChar { it.uppercase() } } }

    companion object {
        private val ES = Locale("es", "MX")
        fun reloj(ctx: Context, min: Int): String { val h = min / 60 % 24; val m = min % 60; return if (DateFormat.is24HourFormat(ctx)) "%d:%02d".format(h, m) else "%d:%02d %s".format((h + 11) % 12 + 1, m, if (h < 12) "a. m." else "p. m.") }
    }
}
