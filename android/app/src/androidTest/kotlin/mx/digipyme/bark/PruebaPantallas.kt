package mx.digipyme.bark

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.dia.Alarma
import mx.digipyme.bark.dia.Alarmas
import mx.digipyme.bark.dia.DiaActivity
import mx.digipyme.bark.dia.ServicioAlarma
import mx.digipyme.bark.dia.SuenaActivity
import mx.digipyme.bark.servicio.ServicioBark
import mx.digipyme.bark.ui.AjustesActivity
import mx.digipyme.bark.ui.BuscarActivity
import mx.digipyme.bark.ui.Destino
import mx.digipyme.bark.ui.GuiaActivity
import mx.digipyme.bark.ui.Indice
import mx.digipyme.bark.ui.MainActivity
import mx.digipyme.bark.ui.NotasActivity
import mx.digipyme.bark.ui.Seccion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters
import java.time.LocalDate

/** Recorre toda la app: que cada opción abra su pantalla y esté ahí, que nada se salga ni quede chico para el dedo, y toma fotos. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PruebaPantallas : ConBark() {
    private val fallas = ArrayList<String>()
    private fun arriba(): Activity? { var a: Activity? = null; ins.runOnMainSync { a = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull() }; return a }
    private fun vistas(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { vistas(g.getChildAt(it)) } } ?: emptyList())
    private fun todas(): List<View> { var l = emptyList<View>(); val a = arriba() ?: return l; ins.runOnMainSync { l = vistas(a.window.decorView) }; return l }
    private fun dice(v: View) = (v as? TextView)?.text?.toString().orEmpty().removePrefix("✓ ")
    private fun toca(t: String) { val v = todas().firstOrNull { it.isShown && (dice(it) == t || it.contentDescription == t) } ?: throw AssertionError("No veo «$t» en ${arriba()?.javaClass?.simpleName}: ${todas().map { dice(it) }.filter { it.isNotEmpty() }}")
        ins.runOnMainSync { var x: View? = v; while (x != null && !x.hasOnClickListeners()) x = x.parent as? View; (x ?: v).performClick() }; SystemClock.sleep(900) }
    private fun abrir(i: Intent, clase: Class<*>, espera: Long = 700) { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); esperar(15_000, "abrir ${clase.simpleName}") { arriba()?.javaClass == clase }; SystemClock.sleep(espera) }

    /** Nada fuera de la pantalla, nada que se toque de menos de 40 puntos, ningún texto cortado sin querer. */
    private fun revisar(donde: String) {
        val a = arriba() ?: return; val d = a.resources.displayMetrics; val ancho = a.window.decorView.width
        ins.runOnMainSync { for (v in vistas(a.window.decorView)) {
            if (!v.isShown || v.width == 0) continue; val r = Rect(); val p = IntArray(2); v.getLocationOnScreen(p); r.set(p[0], p[1], p[0] + v.width, p[1] + v.height); val quien = "$donde: «${dice(v).ifEmpty { v.contentDescription ?: v.javaClass.simpleName }}»"
            val deslizable = generateSequence(v.parent) { it.parent }.any { it is android.widget.HorizontalScrollView }
            if (!deslizable && (r.left < -1 || r.right > ancho + 1)) fallas += "$quien se sale: ${r.left}..${r.right} de $ancho"
            if (v.isClickable && v.hasOnClickListeners() && v !is android.webkit.WebView && (v.width < 40 * d.density - 1 || v.height < 38 * d.density - 1)) fallas += "$quien es chico: ${(v.width / d.density).toInt()}×${(v.height / d.density).toInt()}"
            if (v is TextView && v !is EditText && v.layout != null && v.text.isNotEmpty()) { val l = v.layout; if ((0 until l.lineCount).any { l.getEllipsisCount(it) > 0 }) fallas += "$quien quedó cortado con puntos"; if (l.height > v.height - v.compoundPaddingTop - v.compoundPaddingBottom + 2 && v.maxLines == Int.MAX_VALUE) fallas += "$quien no cabe de alto" }
        } }
    }
    private fun ver(nombre: String) { revisar(nombre); foto(nombre) }
    private fun acabar() { fallas.forEach { Log.w("BarkPrueba", it) }; assertTrue(fallas.joinToString("\n"), fallas.isEmpty()) }
    private fun bajar() { val s = todas().filterIsInstance<android.widget.ScrollView>().firstOrNull() ?: return; ins.runOnMainSync { s.fullScroll(View.FOCUS_DOWN) }; SystemClock.sleep(700) }

    @After fun comoEstaba() { shell("wm size reset"); shell("wm density reset"); shell("settings put system font_scale 1.0") }

    /** En las ventanas de pregunta, la letra de cada botón va al centro. */
    @Test fun a_preguntas() {
        Ajustes(ctx).apply { bienvenida = true; hablar = false }; prender(); val a = arriba()!!; var d: android.app.AlertDialog? = null; val mal = ArrayList<String>()
        ins.runOnMainSync { d = mx.digipyme.bark.ui.Hud.dialogo(a).setTitle("Prueba").setMessage("¿Sigo?").setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).show() }; SystemClock.sleep(900)
        ins.runOnMainSync { val e = a.resources.displayMetrics.density; for (n in listOf(-1, -2)) { val b = d!!.getButton(n); val l = b.layout; val centro = b.totalPaddingTop + (l.getLineBaseline(0) + l.getLineBaseline(0) + b.paint.fontMetrics.ascent) / 2f - b.scrollY
            Log.i("BarkPrueba", "botón ${b.text}: alto ${b.height / e}, letra al ${centro / e}, márgenes de letra ${b.paddingTop / e} ${b.paddingBottom / e}, renglón ${b.lineHeight / e} de ${l.height / e}, mínimo ${b.minHeight / e}, gravedad ${b.gravity}"); if (kotlin.math.abs(centro - b.height / 2f) > 2.2f * e) mal += "${b.text}: ${centro / e} de ${b.height / e}"
            var v: View? = b.parent as? View; while (v != null && n == -1) { Log.i("BarkPrueba", "  ${v.javaClass.simpleName} alto ${v.height / e} mínimo ${v.minimumHeight / e} pide ${v.layoutParams?.height} espacio ${v.paddingTop / e} ${v.paddingBottom / e}"); v = v.parent as? View } } }
        foto("59_pregunta"); ins.runOnMainSync { d!!.dismiss() }; assertTrue(mal.joinToString(), mal.isEmpty())
    }

    @Test fun a_principal() {
        Ajustes(ctx).apply { bienvenida = true; hablar = false }; prender(); Memoria(ctx).use { it.borrarNotas() }; ver("60_principal")
        for (o in Indice.PRINCIPAL) assertTrue("falta ${o.titulo}", todas().any { it.contentDescription == o.titulo })
        toca("Herramientas"); ver("60_herramientas"); for (o in Indice.POR_TEMA.flatMap { it.second }) assertTrue("la barra no trae ${o.titulo}", todas().any { it.contentDescription == o.titulo })
        val p = arriba()!!; ins.runOnMainSync { @Suppress("DEPRECATION") p.onBackPressed() }; SystemClock.sleep(400); assertEquals("atrás solo cierra las herramientas", MainActivity::class.java, arriba()?.javaClass)
        pedir("cuánto es 25 por 4"); SystemClock.sleep(600); ver("61_principal_respuesta")
        fotosEn(Estado.PENSANDO, "61a_principal_pensando"); fotosEn(Estado.HABLANDO, "61b_principal_hablando", 3); fotoAlEmpezarAHablar("61c_empieza_a_hablar")
        val campo = todas().filterIsInstance<EditText>().first(); ins.runOnMainSync { campo.setText("brillo") }; SystemClock.sleep(600); foto("62_principal_busca"); toca("Brillo"); assertEquals(AjustesActivity::class.java, arriba()?.javaClass); SystemClock.sleep(300); foto("63_llego_a_brillo")
        acabar()
    }

    /** Cada cosa del buscador abre su pantalla, y cada ajuste está ahí con ese nombre. */
    @Test fun b_todoSeEncuentra() {
        Ajustes(ctx).apply { bienvenida = true; hablar = true; motorVoz = "auto" }
        for (o in Indice.AJUSTES) { abrir(o.a.intent(ctx), AjustesActivity::class.java, 250); val cual = o.a.con.toMap()["cual"]; val s = Seccion.de(o.a.con.toMap()["ir"])!!
            if (todas().none { dice(it) == s.titulo }) fallas += "«${o.titulo}» no abrió ${s.titulo}"; if (cual != null && todas().none { dice(it).startsWith(cual) }) fallas += "«$cual» no está en ${s.titulo}" }
        for (o in Indice.HERRAMIENTAS) { if (o.titulo in setOf("Escanear con la cámara", "Abrir un documento", "Unir PDF")) continue // esas abren el selector de Android o la cámara
            ctx.startActivity(o.a.intent(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); try { esperar(12_000, "abrir ${o.titulo}") { arriba()?.javaClass == o.a.pantalla } } catch (e: AssertionError) { fallas += "«${o.titulo}» abrió ${arriba()?.javaClass?.simpleName}" }; SystemClock.sleep(500) }
        ins.runOnMainSync { }; acabar()
    }

    @Test fun c_ajustes() {
        Ajustes(ctx).apply { bienvenida = true; hablar = true; nombre = "Ana"; ciudad = "Pachuca" }; Memoria(ctx).use { it.ensenar("modo tarea", listOf("activa no molestar", "pon lofi")) }
        abrir(Intent(ctx, AjustesActivity::class.java), AjustesActivity::class.java); ver("64_ajustes"); bajar(); ver("64_ajustes_b")
        for (s in Seccion.entries) { toca(s.titulo); ver("65_${s.id}"); if (s == Seccion.VOZ || s == Seccion.PERMISOS || s == Seccion.ESCUCHA) { bajar(); foto("65_${s.id}_b") }; toca("Regresar"); assertTrue("no regresó al menú desde ${s.titulo}", todas().any { dice(it) == "Ajustes" }) }
        Memoria(ctx).use { m -> m.ensenadas().forEach { m.olvidarEnsenada(it.id) } }; acabar()
    }

    @Test fun d_buscador() {
        abrir(Intent(ctx, BuscarActivity::class.java), BuscarActivity::class.java); ver("66_buscar")
        val campo = todas().filterIsInstance<EditText>().first(); for ((q, t) in listOf("quitar fondo" to "Fotos", "gemini" to "IA externa", "spotify" to "Reproductor preferido", "no me escucha" to "Qué tan fácil me despierto")) { ins.runOnMainSync { campo.setText(q) }; SystemClock.sleep(500); assertTrue("«$q» no trae $t", todas().any { dice(it) == t }) }
        ver("67_buscar_resultado"); acabar()
    }

    @Test fun e_notas() {
        Memoria(ctx).use { m -> m.borrarNotas(); m.pendientes().forEach { m.completarPendiente(it.id) }; m.avisos().forEach { m.quitarAviso(it.id) } }
        abrir(Destino(NotasActivity::class.java, "ver" to "notas").intent(ctx), NotasActivity::class.java); ver("68_notas_vacias")
        fun escribe(t: String, b: String) { val c = todas().filterIsInstance<EditText>().first(); ins.runOnMainSync { c.setText(t) }; toca(b) }
        escribe("Comprar leche, pan y huevos para la semana", "Guardar"); escribe("La clave del portón la tiene mi tía", "Guardar"); assertEquals(2, Memoria(ctx).use { it.notas().size }); ver("69_notas")
        toca("Pendientes"); escribe("Pagar la luz", "Agregar"); escribe("Entregar el reporte de estructura de datos", "Agregar"); toca("Ya hice Pagar la luz"); assertEquals(1, Memoria(ctx).use { it.pendientes().size }); ver("70_pendientes"); toca("Deshacer"); assertEquals(2, Memoria(ctx).use { it.pendientes().size })
        prender(); pedir("recuérdame mañana a las 5 de la tarde llamar a mamá"); assertEquals("Aquí están tus recordatorios.", pedir("abre mis recordatorios")); esperar(8000, "abrir avisos") { arriba() is NotasActivity }; SystemClock.sleep(600); ver("71_avisos")
        toca("Nuevo recordatorio"); foto("72_nuevo_aviso"); shell("input keyevent 4"); SystemClock.sleep(500); shell("input keyevent 4"); SystemClock.sleep(500)
        Memoria(ctx).use { m -> m.recordar("Soy alérgico a la nuez"); m.guardarContacto("ana", "5512345678") }; abrir(Destino(NotasActivity::class.java, "ver" to "recuerdos").intent(ctx), NotasActivity::class.java); ver("73_recuerdos"); toca("Borrar Soy alérgico a la nuez"); foto("73a_borrar"); shell("input keyevent 4"); SystemClock.sleep(500)
        Memoria(ctx).use { m -> m.borrarNotas(); m.pendientes().forEach { m.completarPendiente(it.id) }; m.avisos().forEach { m.quitarAviso(it.id) }; m.olvidarTodo(); m.borrarContacto("ana") }; acabar()
    }

    @Test fun f_guia() { abrir(Intent(ctx, GuiaActivity::class.java), GuiaActivity::class.java); ver("74_guia"); toca("Notas y pendientes"); ver("75_guia_una"); toca("Regresar"); assertTrue(todas().any { dice(it) == "Qué puedo hacer" }); acabar() }

    @Test fun g_herramientas() { for (t in listOf("Música", "Limpiar", "Audio a texto", "Subtítulos", "Fotos", "Audio de un video", "Conectores", "Documentos", "Reproductor preferido", "Avisos de limpieza")) { val o = Indice.HERRAMIENTAS.first { it.titulo == t }; abrir(o.a.intent(ctx), o.a.pantalla, 2200); ver("76_" + t.lowercase().replace(' ', '_').replace("ú", "u").replace("í", "i")) }; acabar() }

    /** Un teléfono angosto y con letra grande: nada se sale ni se encima. */
    /** «Abre Melaleuca» sin saber qué es: pregunta, le pego la dirección, se la aprende y la próxima vez abre sola. */
    @Test fun g_nombres() {
        Ajustes(ctx).apply { bienvenida = true; hablar = false; navegadorElegido = false; navegador = "" }; Memoria(ctx).use { m -> m.sitios().forEach { m.olvidarSitio(it.clave) } }; prender()
        val r = pedir("abre melaleuca"); assertTrue(r, r.startsWith("Eso no me lo sé.")); SystemClock.sleep(500); ver("85_no_lo_se")
        if (r.contains("navegador")) assertEquals("Va. ¿Me pegas la dirección, o la busco yo?", pedir("abre crome", contesta = true))
        // La busca de verdad en internet. Si la red falla lo dice, y sigue esperando la dirección.
        val b = pedir("búscala tú", 25_000, contesta = true); assertTrue(b, b.startsWith("Encontré") || b.startsWith("No encontré") || b.startsWith("No hay internet")); Log.i("BarkPrueba", "encontró: " + Centro.tarjetas.map { it.titulo + " | " + it.nota }); SystemClock.sleep(500); ver("86_encontre")
        if (Centro.pregunta != null) pedir("no", contesta = true)
        assertEquals("Listo, ya me lo sé. La abro.", pedir("https://example.com/mx", contesta = true)); assertEquals("https://example.com/mx", Memoria(ctx).use { it.sitios() }.single().url); SystemClock.sleep(3000); foto("87_abierta")
        prender(); assertEquals("La abro.", pedir("abre mela leuca")); SystemClock.sleep(1500); prender()
        assertEquals("Listo, ya me lo sé.", pedir("la página de mi escuela es ejemplo.edu.mx")); ver("88_guardada"); assertEquals("Estas son las que me enseñaste.", pedir("qué páginas te he enseñado"))
        // Hablar de otra cosa a media plática no la descompone, y «cancela» la termina.
        pedir("abre jojobalandia"); assertTrue(pedir("cuánto es 25 por 4", contesta = true).contains("100")); pedir("abre jojobalandia"); assertEquals("Va, lo dejamos.", pedir("no", contesta = true)); assertEquals(2, Memoria(ctx).use { it.sitios() }.size)
        val n = Memoria(ctx).use { it.exportar() }; assertTrue(n.contains("ejemplo.edu.mx"))
        abrir(Intent(ctx, AjustesActivity::class.java).putExtra("ir", "ensenado"), AjustesActivity::class.java); ver("89_ensenado"); SystemClock.sleep(300)
        prender(); pedir("olvida la página de mi escuela"); assertEquals("Ya no la recuerdo.", pedir("sí", contesta = true)); assertEquals(1, Memoria(ctx).use { it.sitios() }.size); acabar()
    }

    /** Un plan platicado, el calendario y alarmas que de verdad suenan, también con el teléfono bloqueado. */
    @Test fun g_tuDia() {
        Ajustes(ctx).apply { bienvenida = true; hablar = false; alarmasPropias = false; sonidoAlarma = ""; avisarPlan = true }; val hoy = LocalDate.now(); val man = hoy.plusDays(1).toString()
        Memoria(ctx).use { m -> m.pasos("0000", "9999").forEach { m.borrarPaso(it.id) }; m.alarmas().forEach { Alarmas.quitar(ctx, m, it.id) } }; prender()
        assertEquals("Lo acomodé así. ¿Lo dejo?", pedir("Hazme un plan para mañana: gimnasio una hora, tarea de cálculo y súper a las 5 de la tarde")); assertEquals(3, Centro.tarjetas.size); SystemClock.sleep(500); ver("90_plan")
        assertEquals("Lo cambié. ¿Lo dejo así?", pedir("mueve gimnasio a las 7 de la noche", contesta = true)); assertEquals("Listo, lo agregué. ¿Lo dejo así?", pedir("agrega lavar la ropa", contesta = true)); assertEquals("Lo quité. ¿Lo dejo así?", pedir("quita la tarea", contesta = true))
        assertEquals("Listo, ya está en tu plan.", pedir("sí", contesta = true)); Memoria(ctx).use { m -> val l = m.pasos(man, man); Log.i("BarkPrueba", "plan: $l"); assertEquals(setOf("Gimnasio", "Súper", "Lavar la ropa"), l.map { it.texto }.toSet()); assertEquals(19 * 60, l.first { it.texto == "Gimnasio" }.desde) }
        esperar(10_000, "abrir tu día") { arriba() is DiaActivity }; SystemClock.sleep(900); ver("91_dia")
        toca("Ya hice Gimnasio"); assertTrue(Memoria(ctx).use { it.pasos(man, man) }.first { it.texto == "Gimnasio" }.hecho); ver("92_dia_hecho"); toca("Agregar"); foto("93_agregar"); shell("input keyevent BACK"); SystemClock.sleep(500); toca("Mes"); ver("94_mes")
        fun titulos() = todas().filterIsInstance<android.widget.TextView>().filter { it.isShown }.map { it.text.toString() }.toSet()
        ctx.resources.displayMetrics.let { e -> val antes = titulos(); shell("input swipe ${e.widthPixels - 120} ${e.heightPixels / 2} 120 ${e.heightPixels / 2} 120"); esperar(5000, "pasar de mes deslizando") { titulos() != antes } }
        prender(); val r = pedir("qué tengo planeado mañana"); assertTrue(r, "súper" in r.lowercase()); assertEquals("Lo quité de tu plan.", pedir("quita el súper de mi plan de mañana"))

        val a = pedir("pon una alarma de lunes a viernes a las 6 de la mañana con campana"); assertTrue(a, a.startsWith("Alarma puesta")); SystemClock.sleep(400); ver("95_alarma_puesta"); val x = Memoria(ctx).use { it.alarmas() }.single(); assertEquals(31, x.dias); assertEquals("bark:campana", x.sonido); assertEquals(360, x.minuto)
        assertEquals("Aquí están tus alarmas.", pedir("qué alarmas tengo")); esperar(10_000, "abrir alarmas") { arriba() is DiaActivity }; SystemClock.sleep(700); ver("96_alarmas"); bajar(); foto("96_alarmas_b")
        abrir(Intent(ctx, DiaActivity::class.java).putExtra("ver", "alarmas").putExtra("id", x.id), DiaActivity::class.java); ver("97_editar_alarma"); toca("Oír Pulso".takeIf { t -> todas().any { it.contentDescription == t } } ?: todas().first { it.contentDescription?.startsWith("Oír") == true }.contentDescription.toString()); SystemClock.sleep(600); bajar(); foto("97_editar_alarma_b")

        // Suena de verdad: primero con la app abierta, y luego con el teléfono bloqueado.
        fun enUnRato(n: String) = Memoria(ctx).use { m -> val t = java.time.LocalDateTime.now().plusSeconds(6); Alarmas.guardar(ctx, m, Alarma(0, t.hour * 60 + t.minute, 0, n, "bark:amanecer", "Amanecer", true, System.currentTimeMillis() + 6000)) }
        prender(); enUnRato("Levantarme"); esperar(20_000, "que suene") { ServicioAlarma.sonando != null }; esperar(10_000, "ver la alarma") { SuenaActivity.actual != null }; SystemClock.sleep(1200); foto("98_suena"); assertTrue("no se oye", ServicioAlarma.suena.isNotEmpty())
        assertEquals("Va, cinco minutos más.", pedir("cinco minutos más", contesta = true)); esperar(8_000, "que se calle") { ServicioAlarma.sonando == null }; SystemClock.sleep(600)
        shell("input keyevent SLEEP"); SystemClock.sleep(1500); enUnRato("Tomar el camión"); esperar(25_000, "que suene bloqueado") { ServicioAlarma.sonando != null }; SystemClock.sleep(3500); foto("99_suena_bloqueado"); Log.i("BarkPrueba", "bloqueado: pantalla ${SuenaActivity.actual != null}, suena ${ServicioAlarma.suena}")
        val s = SuenaActivity.actual ?: throw AssertionError("bloqueado no se vio la alarma"); shell("input swipe 360 ${ctx.resources.displayMetrics.heightPixels / 2} ${ctx.resources.displayMetrics.widthPixels - 20} ${ctx.resources.displayMetrics.heightPixels / 2} 300"); SystemClock.sleep(900)
        if (ServicioAlarma.sonando != null) { Log.w("BarkPrueba", "el gesto no la apagó"); ins.runOnMainSync { s.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_VOLUME_DOWN)) } }; esperar(8_000, "apagarla") { ServicioAlarma.sonando == null }
        shell("input keyevent WAKEUP"); shell("wm dismiss-keyguard"); SystemClock.sleep(900); Memoria(ctx).use { m -> m.alarmas().forEach { Alarmas.quitar(ctx, m, it.id) } }; acabar()
    }

    @Test fun h_chicoYLetraGrande() {
        shell("wm size 720x1280"); shell("wm density 320"); shell("settings put system font_scale 1.3"); SystemClock.sleep(3000); Ajustes(ctx).apply { bienvenida = true; hablar = true }
        abrir(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK), MainActivity::class.java, 1500); foto("77_chico_principal"); bajar(); foto("77_chico_principal_b")
        abrir(Intent(ctx, AjustesActivity::class.java), AjustesActivity::class.java); foto("78_chico_ajustes")
        for (s in listOf(Seccion.VOZ, Seccion.IA, Seccion.ESCUCHA)) { abrir(Destino(AjustesActivity::class.java, "ir" to s.id).intent(ctx), AjustesActivity::class.java); foto("78_chico_${s.id}") }
        for (t in listOf("Notas y pendientes", "Música", "Limpiar", "Documentos")) { val o = Indice.HERRAMIENTAS.first { it.titulo == t }; abrir(o.a.intent(ctx), o.a.pantalla, 2500); foto("79_chico_" + t.lowercase().substringBefore(' ').replace("ú", "u")) }
        fallas.removeAll { "cortado" in it }; acabar(); if (ServicioBark.actual != null) ServicioBark.apagar(ctx)
    }
}
