package mx.digipyme.bark.dia

import android.content.Context
import android.content.Intent
import mx.digipyme.bark.Centro
import mx.digipyme.bark.R
import mx.digipyme.bark.cerebro.Cerebro
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Fechas
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Taller
import mx.digipyme.bark.conectores.Agenda
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.musica.Biblioteca
import mx.digipyme.bark.musica.Buscador
import mx.digipyme.bark.texto.Numeros
import mx.digipyme.bark.texto.Texto
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** «Organiza mi día», «hazme un plan para mañana: gimnasio, tarea y súper», «pon una alarma a las 6 con La Bikina». */
object OrdenesDia : Modulo {
    override val nombre = "dia"
    override val tema = "Tu día"
    private val CU = Agenda.CUANDO
    private const val ORGANIZA = "(?:organiza(?:me)?|planea(?:me)?|acomoda(?:me)?|arma(?:me)?|ordena(?:me)?|planifica(?:me)?|programa(?:me)?|ayudame (?:a|con) (?:organizar|planear|acomodar|armar)|(?:me )?ayudas (?:a|con) (?:organizar|planear|acomodar|armar)|ayudame con|(?:quiero |necesito |hay que )?(?:(?:que )?me )?(?:organizar|planear|acomodar|organices|planees|acomodes))"
    private const val HAZ = "(?:hazme|haz|dame|crea|creame|quiero|necesito|ponme|preparame|$ORGANIZA)"
    private val PLANEAR = Regex("$ORGANIZA (?:mi|el|la|mis|tu) (?:dia|tarde|mañana|noche|tiempo|pendientes|cosas)(?: (?:de |para |del )?(?:dia de )?($CU))?|$HAZ (?:un |mi |el |una )?(?:plan|agenda|horario|itinerario)(?: (?:del|de|para (?:mi|el)|de mi) dia)?(?: (?:de |para |del )?(?:el dia de |dia de )?($CU))?|que hago hoy(?: primero)?")
    /** Con la lista en la misma frase. Se lee tal cual porque al limpiarla se pierden las comas. */
    private val CON_LISTA = Regex("^(?:(?:oye |hey |ey )?bark,? )?(?:$HAZ (?:un |mi |el )?(?:plan|agenda|horario)(?: (?:del|de|para (?:mi|el)|de mi) dia)?|$ORGANIZA (?:mi|el|la) (?:dia|tarde|mañana))(?: (?:de |para |del )?(?:el dia de )?($CU))?(?: ?[:,] ?(?:que |y |es que )?(?:(?:tengo que|quiero|necesito|debo|hay que) )?| (?:con|que incluya|donde (?:haga|pueda)|y tengo que|tengo que|quiero|necesito|debo|hay que) )(.{4,400})$")
    private const val PLAN = "(?:mi |el |al )?(?:plan(?: del dia)?|mi dia)"
    private val AGREGAR = listOf(Regex("(?:agrega|agregame|añade|pon|ponme|mete|anota|apunta|suma) (?:a |en )?$PLAN(?: (?:de |para )?($CU))? (?:que )?(.+)"), Regex("(?:agrega|agregame|añade|pon|ponme|mete|anota|apunta|suma) ()(.+) (?:a|en) $PLAN(?: (?:de |para )?($CU))?(?: (a las? .+|al medio ?dia))?"), Regex("(?:planea|planeame|programa en mi dia) ()(.+)"))
    private val LEER = Regex("(?:(?:cual es|que (?:dice|trae|hay en|sigue en|tiene)|leeme|lee|dime|como va|como esta) )(?:mi |el )?plan(?: del dia)?(?: (?:de |para )?($CU))?|(?:mi )?plan (?:de |para )($CU)|que tengo planeado(?: (?:para )?($CU))?|como va mi dia|(?:(?:que )?me )?falta (?:hoy|por hacer(?: hoy)?)|que sigue(?: en mi plan| hoy| en mi dia)?")
    private val ABRIR = Regex("(?:abre|abreme|muestrame|ver|enseñame|ve a) (?:mi (?:dia|plan|plan del dia)|la pantalla de mi dia|tu dia|el plan(?: del dia)?)|mi dia")
    private val MES = Regex("(?:abre|abreme|muestrame|ver|enseñame|ve a) (?:el|mi) (?:mes|semana)(?: completo| completa)?|(?:mi|el) mes|mi semana|(?:organiza|planea|planeame|organizame) (?:mi|la) semana")
    private val PASAR = Regex("(?:pasa|mueve|cambia|deja|recorre) (?:lo de )?(.+?)(?: (?:de|en) $PLAN)? (?:a|para) (mañana|pasado mañana|(?:el )?(?:lunes|martes|miercoles|jueves|viernes|sabado|domingo))")
    private val HECHO = Regex("(?:ya (?:hice|termine|acabe)|marca|tacha|palomea) (?:lo de )?(.+?) (?:de|en) $PLAN(?: como hech[oa])?")
    private val QUITAR = Regex("(?:quita|borra|elimina|saca|cancela) (?:lo de )?(.+?) (?:de|del) $PLAN(?: (?:de |para )?($CU))?")
    private val VACIAR = Regex("(?:borra|vacia|limpia|elimina|quita)(?: todo)? $PLAN(?: (?:de |para )?($CU))?")
    private val MOVER = Regex("(?:mueve|cambia|pasa|recorre) (?:lo de )?(.+?)( (?:de|en) $PLAN)? (?:a|para) (las \\d{1,2}(?::\\d\\d)?(?: (?:de la (?:mañana|tarde|noche)|am|pm|en punto|y media|y cuarto))*|la 1(?::\\d\\d)?(?: (?:de la tarde|pm|am|y media|y cuarto))|medio ?dia)")

    /** Lo que se mueve o se cambia pero no es del plan. */
    private const val NO_MIO = "\\d|\\b(?:alarma|cancion|volumen|paginas?|diapositivas?|laminas?|hojas?|fotos?|imagen|brillo|cita|junta|reunion|recordatorio|aviso)\\b"

    // ------------------------------------------------------------ alarmas
    private const val PON = "(?:pon|ponme|pone|poner|programa|crea|agrega|haz|hazme|quiero|necesito|activa|despiertame|levantame|una|otra)"
    private val DIAS_N = listOf("lunes", "martes", "miercoles", "jueves", "viernes", "sabados?", "domingos?")
    private val CADA = Regex("\\b(?:(todos los dias|diario|diari[ao]s?|diariamente|cada dia|todas las mañanas)|(de lunes a viernes|entre semana|los dias (?:habiles|de escuela|de trabajo|de clases)|de lunes a jueves|de lunes a sabado)|(los fines de semana|cada fin de semana|(?:los )?sabados y domingos)|(?:(?:todos )?los|cada) ((?:${DIAS_N.joinToString("|")})(?:(?: y (?:los )?| )(?:${DIAS_N.joinToString("|")}))*))\\b")
    private val CON = Regex(" (?:y )?(?:con|que suene|que toque|sonando|y ponle|ponle|y pon)(?: con| a)?(?: (?:(?:el|la|de|un|una) )?(?:cancion|rola|sonido|tono|musica|tema)(?: (?:de|del|llamad[oa]|que se llama))?)? (.{2,60})$")
    private const val ALARMA = "(?:la |el |mi |mis |las |una |esa |esta )?(?:alarmas?|despertador)"
    private val SONIDO = Regex("(?:cambia(?:le)?|cambiale|pon(?:le)?|elige|escoge|quiero (?:cambiar|elegir|ponerle)|personaliza|configura) (?:el |la |un |una |otro |otra |los )?(?:sonidos?|tonos?|cancion|musica)(?: (?:de|a|para) $ALARMA)?(?: (?:de |a )?(las? \\d.*?))?(?: (?:a|por|con) (.{2,60}))?")
    private val SUENE = listOf(Regex("(?:quiero |haz )?(?:que )?(?:la|mi) alarma (?:(?:de |para )?(las? \\d\\S*(?: \\d\\d)?) )?(?:suene|toque|sea|tenga) (?:con |a )?(.{2,60})"), Regex("(?:pon|ponme|usa|quiero) ()(.{2,60}) (?:de|como) (?:sonido de |tono de |mi )?(?:la |mi )?alarma"))
    private val QUITA_A = Regex("(?:quita|cancela|borra|elimina|desactiva|apaga|deten) (todas )?$ALARMA(?: (?:de |para )?(las? \\d.*|todas))?")
    private val CUALES = Regex("(?:que|cuales|cuantas) alarmas (?:tengo|hay|son)(?: puestas| activas| mañana)?|(?:abre|abreme|muestrame|ver|enseñame|dime) (?:mis |las )alarmas|mis alarmas|a que hora (?:suena|es|tengo) (?:mi |la )alarma")
    private val LUEGO = Regex("(?:dame |otros |unos )*5 min(?:utos|utitos|utito)? mas(?: por ?favor| porfa)?|dame (?:otros |unos )?5 min(?:utos|utitos|utito)|snooze|pospon(?:la|er)?(?: la alarma)?|(?:otro|un) ratito mas|dejame dormir(?: (?:otro|un) (?:rato|ratito|poco)| 5 minutos)?(?: mas)?")
    /** Al final puede faltar «Bark»: su nombre se quita antes de entender. */
    private val PROPIAS = Regex("(?:que )?(?:las |mis |todas |tus )+alarmas (?:las )?(?:suenen?|toquen?|ponga|haga)(?: (?:en|con)| (?:en |con )?(bark|tu|el reloj|el telefono|mi telefono))|(?:pon|usa) (?:las |tus )alarmas (?:de|en) (bark|el reloj|el telefono)")

    private val CALLA = Regex("(?:oye |hey )?(?:bark )?(?:ya )?(?:callate|calla|callala|basta|ya|para|parale|apagala|apagate|silencio|detente|detenla|alto|ya voy|estoy despiert[oa]|(?:me )?(?:levante|desperte|estoy despiert[oa]))(?: ya)?(?: (?:la )?alarma)?(?: bark)?")
    /** Las que llevan lista: necesitan la frase como se dijo. */
    fun crudo(dicho: String): Orden? {
        // Mientras suena, casi cualquier forma de decir «ya» la apaga.
        if (ServicioAlarma.sonando != null && CALLA.matches(Texto.plano(dicho).trim('.', ' '))) return Orden.Propia(nombre, "quitaralarma", mapOf("hora" to ""))
        if (dicho.length > 460) return null; val t = Texto.sinAcentos(dicho.lowercase()).replace(Regex("\\s+"), " ").trim().trimEnd('.', '?', '!'); val m = CON_LISTA.find(t) ?: return null
        val lista = if (t.length == dicho.trim().trimEnd('.', '?', '!').length) dicho.trim().trimEnd('.', '?', '!').takeLast(m.groupValues[2].length) else m.groupValues[2]
        return Orden.Propia(nombre, "planear", mapOf("cuando" to m.groupValues[1], "lista" to lista))
    }

    fun dias(t: String): Pair<Int, String>? { val m = CADA.find(t) ?: return null; val g = m.groupValues
        val d = when { g[1].isNotEmpty() -> Alarma.DIARIO; g[2].contains("jueves") -> 15; g[2].contains("sabado") -> 63; g[2].isNotEmpty() -> Alarma.HABILES; g[3].isNotEmpty() -> Alarma.FINDE; else -> DIAS_N.foldIndexed(0) { i, s, n -> if (Regex("\\b$n\\b").containsMatchIn(g[4])) s or (1 shl i) else s } }
        return d to t.removeRange(m.range).replace(Regex("\\s+"), " ").trim() }

    override fun entender(t: String): Orden? {
        if (t.length > 160) return null
        if (t.contains("alarma") || t.contains("despertador") || t.startsWith("despiertame") || t.startsWith("levantame") || t.contains("minut") || t.contains("ratito") || t.startsWith("pospon") || t.startsWith("snooze") || t.startsWith("dejame dormir")) alarmas(t)?.let { return it }
        PLANEAR.matchEntire(t)?.let { return Orden.Propia(nombre, "planear", mapOf("cuando" to (it.groupValues[1] + it.groupValues[2]), "lista" to ""), privada = true) }
        if (!t.contains("plan") && !t.contains("dia") && !MES.matches(t) && !t.startsWith("mueve") && !t.startsWith("pasa") && !t.startsWith("recorre") && !t.startsWith("cambia") && !t.startsWith("deja") && !Regex("(?:(?:que )?me )?falta .*|que sigue.*").matches(t)) return null
        VACIAR.matchEntire(t)?.let { return Orden.Propia(nombre, "vaciar", mapOf("cuando" to it.groupValues[1]), pide = true) }
        LEER.matchEntire(t)?.let { m -> return Orden.Propia(nombre, "leer", mapOf("cuando" to m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty()), mira = true, ajena = true, privada = true) }
        if (MES.matches(t)) return Orden.Propia(nombre, "mes")
        if (ABRIR.matches(t)) return Orden.Propia(nombre, "abrir")
        HECHO.matchEntire(t)?.let { return Orden.Propia(nombre, "hecho", mapOf("que" to it.groupValues[1])) }
        QUITAR.matchEntire(t)?.let { return Orden.Propia(nombre, "quitar", mapOf("que" to it.groupValues[1], "cuando" to it.groupValues[2])) }
        for (r in AGREGAR) r.matchEntire(t)?.let { m -> val cu = m.groupValues[1] + m.groupValues.getOrElse(3) { "" }; val que = (m.groupValues[2] + " " + m.groupValues.getOrElse(4) { "" }).trim(); if (que.length < 2 || r === AGREGAR[2] && !Regex("\\b(?:a|para) las? \\d").containsMatchIn(que)) return@let; return Orden.Propia(nombre, "agregar", mapOf("texto" to que, "cuando" to cu)) }
        PASAR.matchEntire(t)?.let { if (!Regex(NO_MIO).containsMatchIn(it.groupValues[1])) return Orden.Propia(nombre, "pasar", mapOf("que" to it.groupValues[1], "cuando" to it.groupValues[2])) }
        MOVER.matchEntire(t)?.let { if (it.groupValues[2].isNotEmpty() || !Regex(NO_MIO).containsMatchIn(it.groupValues[1])) return Orden.Propia(nombre, "mover", mapOf("que" to it.groupValues[1], "hora" to it.groupValues[3])) }
        return null
    }

    private fun alarmas(t: String): Orden? {
        if (LUEGO.matches(t)) return Orden.Propia(nombre, "luego")
        if (CUALES.matches(t)) return Orden.Propia(nombre, "alarmas")
        PROPIAS.matchEntire(t)?.let { m -> return Orden.Propia(nombre, "propias", mapOf("si" to if (Regex("bark|tu|").matches(m.groupValues[1] + m.groupValues[2])) "si" else "")) }
        QUITA_A.matchEntire(t)?.let { return Orden.Propia(nombre, "quitaralarma", mapOf("hora" to (it.groupValues[1] + it.groupValues[2]).trim())) }
        if (t.contains("alarma") || t.contains("despertador")) SONIDO.matchEntire(t)?.let { return Orden.Propia(nombre, "sonido", mapOf("hora" to it.groupValues[1], "sonido" to it.groupValues[2])) }
        for (s in SUENE) s.matchEntire(t)?.let { m -> if (!Regex("\\b(?:volumen|silencio|brillo)\\b|\\d{2,3}$").containsMatchIn(m.groupValues[2])) return Orden.Propia(nombre, "sonido", mapOf("hora" to m.groupValues[1], "sonido" to m.groupValues[2])) }
        if (Regex("que (?:sonido|tono|cancion) (?:tiene|suena en|trae) (?:la|mi) alarma").matches(t)) return Orden.Propia(nombre, "alarmas")
        if (!Regex("$PON\\b.*").matches(t) || t.contains("volumen") || t.contains("silencio") || Regex("^(?:pon|activa) (?:la|el|mi) (?:alarma|despertador)$").matches(t)) return null
        val cada = dias(t); var x = cada?.second ?: t; Regex(" ((?:con|que suene) .+?)( a las? \\d.*)$").find(x)?.let { x = x.removeRange(it.range) + it.groupValues[2] + " " + it.groupValues[1] } // «con La Chona a las 7»: primero la hora
        val s = CON.find(x)?.takeIf { !Regex("^(?:nombre|el nombre|volumen)\\b").containsMatchIn(it.groupValues[1]) && !Regex("\\d").matches(it.groupValues[1].take(1)) }; if (cada == null && s == null) return null
        if (s != null) x = x.removeRange(s.range)
        val m = Fechas.momento(x, if (cada != null) LocalDate.now().atTime(3, 59) else LocalDateTime.now(), alarma = true) ?: return Orden.Preguntar("¿A qué hora pongo la alarma?", "$t a ")
        val n = Regex("\\b(?:para|llamada|que diga) (?!las?\\b)(.+)$").find(m.resto)?.groupValues?.get(1).orEmpty()
        return Orden.Propia(nombre, "alarma", mapOf("cuando" to m.cuando.toString(), "dias" to (cada?.first ?: 0).toString(), "nombre" to n, "sonido" to s?.groupValues?.get(1).orEmpty()))
    }

    override val ejemplos = listOf("organiza mi día", "hazme un plan para mañana: COSA, COSA y COSA", "agrega COSA a mi plan a las 5", "qué tengo planeado hoy", "abre mi día", "pon una alarma a las 6 con CANCIÓN", "pon una alarma de lunes a viernes a las 6", "cambia el sonido de mi alarma", "qué alarmas tengo", "cinco minutos más")
    override val guias = listOf(
        Guia("Organizar tu día", listOf("organizar el dia", "plan del dia", "planes", "mi dia", "horario", "agenda del dia"), listOf("Di «organiza mi día». Junto tu calendario, tus avisos y tus pendientes, y los acomodo en los ratos libres.", "O dime qué quieres hacer: «hazme un plan para mañana: gimnasio una hora, tarea y súper a las 5».", "Antes de guardarlo te lo enseño. Puedes decir «mueve tarea a las 7» o «quita súper».", "En «Tu día» ves el calendario, lo que sigue y lo que ya hiciste."), listOf("organiza mi día", "qué tengo planeado hoy")),
        Guia("Alarmas con tu sonido", listOf("sonido de alarma", "alarmas con musica", "alarma con cancion", "tonos de alarma", "cambiar el sonido de la alarma"), listOf("Di «pon una alarma a las 6 con» y el nombre de una canción que tengas en el teléfono.", "También se repiten: «pon una alarma de lunes a viernes a las 6».", "En «Alarmas» eliges un sonido de Bark, uno del teléfono, una canción o un archivo, y lo pruebas antes.", "Las alarmas sencillas siguen en el reloj de tu teléfono. Si quieres que todas suenen en Bark, enciéndelo ahí mismo."), listOf("cambia el sonido de mi alarma", "qué alarmas tengo")))

    private const val QUE_HACES = "¿Qué quieres hacer? Dímelo separado con comas."
    private const val ASI = "Lo acomodé así. ¿Lo dejo?"
    private const val LISTO = "Listo, ya está en tu plan."
    private const val NO_GUARDE = "Va, no guardé nada."
    private const val NO_CUPO = "Ya no caben en el día. ¿Los paso a mañana?"
    override val frases = listOf(QUE_HACES, ASI, LISTO, NO_GUARDE, NO_CUPO, "Lo cambié. ¿Lo dejo así?", "Lo quité. ¿Lo dejo así?", "Listo, lo agregué. ¿Lo dejo así?", "Aquí está tu día.", "Aquí está tu mes.", "Aquí están tus alarmas. Elige el sonido.", "Aquí están tus alarmas.", "No lo encontré en tu plan.", "Hecho. Uno menos.", "Lo quité de tu plan.", "Lo moví.", "Borré tu plan.", "Quité la alarma.", "Listo, le cambié el sonido.", "Va, cinco minutos más.", "No está sonando ninguna alarma.", "Listo, tus alarmas van a sonar en Bark.", "Listo, tus alarmas van al reloj del teléfono.", "No encontré esa canción, así que le puse el sonido normal.", "Alarma apagada.", "Esa alarma es del reloj de tu teléfono. Te lo abrí.")

    // ------------------------------------------------------------ hacer
    private fun pantalla(t: Taller, dice: String, ver: String = "dia", dia: LocalDate? = null, id: Long = -1) = Respuesta(t.abrir(Intent(t.ctx, DiaActivity::class.java).putExtra("ver", ver).putExtra("dia", dia?.toString()).putExtra("id", id), "tu día", dice))
    private fun rango(o: Orden.Propia) = Agenda.rango(o["cuando"])
    override fun pregunta(taller: Taller, o: Orden.Propia): String? = rango(o).let { r -> Memoria(taller.ctx).use { it.pasos(r.desde.toString(), r.hasta.toString()).size }.let { n -> if (n == 0) null else "¿Borro ${if (n == 1) "lo único" else "las $n cosas"} de tu plan para ${r.dicho}?" } }

    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta { val ctx = taller.ctx; return Memoria(ctx).use { m -> val d = Dia(ctx, m); val hoy = LocalDate.now(); when (o.accion) {
        "planear" -> planear(taller, m, d, o)
        "mes" -> pantalla(taller, "Aquí está tu mes.", "mes")
        "pasar" -> { val p = encontrar(m, o["que"], hoy); if (p == null) Respuesta("No lo encontré en tu plan.") else { d.cambiar(p.copy(dia = rango(o).desde.toString())); Respuesta("Lo moví.") } }
        "abrir" -> pantalla(taller, "Aquí está tu día.")
        "leer" -> { val r = rango(o); Centro.ensenar(listOf(Centro.Tarjeta("Tu día", "Calendario, plan, avisos y alarmas", R.drawable.i_campana, acciones = listOf("Abrir" to { ctx.startActivity(Intent(ctx, DiaActivity::class.java).putExtra("dia", r.desde.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })))); Respuesta(d.leer(r.desde, r.dicho)) }
        "agregar" -> { val e = Plan.encargo(o["texto"]); val dia = rango(o).desde; val x = Plan.acomodar(listOf(e), d.ocupado(dia), d.desde(dia))[0]; d.guardar(dia, listOf(x)); Respuesta(if (x.desde < 0) LISTO else "Listo, ${x.texto.replaceFirstChar { it.lowercase() }}, a ${Plan.hora(x.desde)}.") }
        "hecho" -> encontrar(m, o["que"], hoy)?.let { d.cambiar(it.copy(hecho = true)); Respuesta("Hecho. Uno menos.") } ?: Respuesta("No lo encontré en tu plan.")
        "quitar" -> encontrar(m, o["que"], rango(o).desde)?.let { d.quitar(it.id); Respuesta("Lo quité de tu plan.") } ?: Respuesta("No lo encontré en tu plan.")
        "mover" -> { val h = minuto(o["hora"]); val p = encontrar(m, o["que"], hoy); if (p == null || h < 0) Respuesta("No lo encontré en tu plan.") else { d.cambiar(p.copy(desde = h)); Respuesta("Lo moví.") } }
        "vaciar" -> { val r = rango(o); m.pasos(r.desde.toString(), r.hasta.toString()).forEach { d.quitar(it.id) }; Respuesta("Borré tu plan.") }
        "alarma" -> { val c = LocalDateTime.parse(o["cuando"]); alarma(taller, m, c, o["dias"].toInt(), o["nombre"], o["sonido"]) }
        "alarmas" -> pantalla(taller, "Aquí están tus alarmas.", "alarmas")
        "propias" -> { taller.ajustes.alarmasPropias = o["si"] == "si"; Respuesta(if (o["si"] == "si") "Listo, tus alarmas van a sonar en Bark." else "Listo, tus alarmas van al reloj del teléfono.") }
        "luego" -> if (ServicioAlarma.sonando != null) { ServicioAlarma.pedir(ctx, ServicioAlarma.LUEGO); Respuesta("Va, cinco minutos más.") } else Respuesta("No está sonando ninguna alarma.")
        "quitaralarma" -> { if (ServicioAlarma.sonando != null) { ServicioAlarma.pedir(ctx, ServicioAlarma.APAGAR); return@use Respuesta("Alarma apagada.") }
            val l = m.alarmas().filter { it.activa }; val x = if (o["hora"] == "todas") l else Alarmas.buscar(l, if (o["hora"].isEmpty()) -1 else minuto(o["hora"])).take(if (o["hora"].isEmpty() && l.size > 1) 0 else 1)
            if (x.isNotEmpty()) { x.forEach { m.guardarAlarma(it.copy(activa = false)); Alarmas.poner(ctx, it.copy(activa = false)) }; Respuesta("Quité la alarma.") } else if (l.isNotEmpty()) pantalla(taller, "Aquí están tus alarmas.", "alarmas") else Respuesta(taller.abrir(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), "tus alarmas", "Esa alarma es del reloj de tu teléfono. Te lo abrí.")) }
        "sonido" -> { val l = m.alarmas().filter { it.activa }; val a = Alarmas.buscar(l, if (o["hora"].isEmpty()) -1 else minuto(o["hora"])).minByOrNull { it.proxima(LocalDateTime.now()) ?: LocalDateTime.MAX }; val s = if (o["sonido"].isEmpty()) null else sonido(ctx, o["sonido"])
            if (a != null && s != null) { m.guardarAlarma(a.copy(sonido = s.first, dicho = s.second)); Respuesta("Listo, le cambié el sonido.") } else pantalla(taller, "Aquí están tus alarmas. Elige el sonido.", "alarmas", id = a?.id ?: -1) }
        else -> Respuesta("Eso todavía no lo sé hacer.")
    } } }

    fun minuto(h: String): Int = Fechas.momento("hoy " + (if (Regex("^(?:a |al )").containsMatchIn(h)) h else if (h.startsWith("medio")) "al $h" else "a $h"), LocalDate.now().atTime(5, 0))?.cuando?.let { it.hour * 60 + it.minute } ?: -1
    private fun encontrar(m: Memoria, que: String, d: LocalDate): Paso? = (m.pasos(d.toString(), d.toString()).filter { !it.hecho }.ifEmpty { m.pasos(d.toString(), d.plusDays(7).toString()).filter { !it.hecho } }).map { it to Plan.parece(Texto.plano(it.texto), Texto.plano(que)) }.filter { it.second > 0.6 }.maxByOrNull { it.second }?.first
    /** Desde «ya hice tal cosa», si no estaba en los pendientes. */
    fun hecho(ctx: Context, que: String): Boolean = Memoria(ctx).use { m -> encontrar(m, que, LocalDate.now())?.let { Dia(ctx, m).cambiar(it.copy(hecho = true)); true } ?: false }

    private val GENERICO = Regex("(?:una |otra |mi |la )?(?:musica|cancion|rola|tono|sonido|mp3)(?: favorita| que me guste)?")
    /** «La Bikina», «campana»: la dirección del sonido y su nombre, o null si no lo encontré. */
    fun sonido(ctx: Context, dicho: String): Pair<String, String>? { val q = Texto.plano(dicho).replace(Regex("^(?:la|el|una?) "), "")
        Alarmas.MIOS.firstOrNull { it.first == q || Texto.parecido(it.first, q) > 0.85 }?.let { return "bark:${it.first}" to it.second }
        return Buscador.mejor(dicho, Biblioteca(ctx).canciones())?.cancion?.let { it.uri.toString() to it.nombre } }

    fun alarma(taller: Taller, m: Memoria, c: LocalDateTime, dias: Int, nombre: String, suena: String): Respuesta {
        val ctx = taller.ctx; val s = if (GENERICO.matches(suena)) null else if (suena.isBlank()) taller.ajustes.sonidoAlarma.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } } else sonido(ctx, suena)
        val a = Alarmas.guardar(ctx, m, Alarma(0, c.hour * 60 + c.minute, dias, nombre.replaceFirstChar { it.uppercase() }, s?.first.orEmpty(), s?.second.orEmpty(), true, if (dias == 0 && c.isAfter(LocalDateTime.now())) c.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() else 0))
        val cuando = if (dias == 0) Cerebro.cuando(c) else "a ${Plan.hora(a.minuto)}, ${a.cuando.lowercase()}"
        if (s == null && GENERICO.matches(suena)) return pantalla(taller, "Aquí están tus alarmas. Elige el sonido.", "alarmas", id = a.id)
        if (s == null) return pantalla(taller, "No encontré esa canción, así que le puse el sonido normal.", "alarmas", id = a.id)
        Centro.ensenar(listOf(Centro.Tarjeta(DiaActivity.reloj(ctx, a.minuto), listOf(a.cuando, a.nombre, a.dicho).filter { it.isNotEmpty() }.joinToString(" · "), R.drawable.i_campana, acciones = listOf("Cambiar el sonido" to { ctx.startActivity(Intent(ctx, DiaActivity::class.java).putExtra("ver", "alarmas").putExtra("id", a.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }))))
        return Respuesta("Alarma puesta $cuando${if (s.second.isEmpty()) "" else ", con ${s.second}"}.")
    }

    // ------------------------------------------------------------ armar el plan platicando
    private fun planear(taller: Taller, m: Memoria, d: Dia, o: Orden.Propia): Respuesta {
        val r = rango(o); val dia = r.desde; var l = Plan.encargos(o["lista"])
        if (l.isEmpty()) l = m.pendientes().map { Plan.encargo(it.texto) } + m.pasos(dia.toString(), dia.toString()).filter { !it.hecho && it.desde < 0 }.map { Plan.Encargo(it.texto, it.dura) }
        if (l.isEmpty()) return Respuesta(QUE_HACES, seguir = true, luego = { t -> if (Cerebro.siONo(t) == false) Respuesta(NO_GUARDE) else Memoria(taller.ctx).use { x -> planear(taller, x, Dia(taller.ctx, x), o.copy(datos = o.datos + ("lista" to t))) } })
        return proponer(taller, dia, Plan.acomodar(l.take(14), d.ocupado(dia), d.desde(dia)), ASI)
    }

    private fun proponer(taller: Taller, dia: LocalDate, l: List<Plan.Encargo>, dice: String): Respuesta {
        val ctx = taller.ctx; val caben = l.filter { it.desde >= 0 }; val no = l.filter { it.desde < 0 }
        if (caben.isEmpty()) return Respuesta(NO_CUPO, siNo = true, seguir = true, luego = { t -> when (Cerebro.siONo(t)) { true -> Memoria(ctx).use { m -> val d = Dia(ctx, m); val s = dia.plusDays(1); proponer(taller, s, Plan.acomodar(no, d.ocupado(s), d.desde(s)), ASI) }; false -> Respuesta(NO_GUARDE); else -> null } })
        Centro.ensenar(l.map { e -> Centro.Tarjeta(if (e.desde < 0) e.texto else "${DiaActivity.reloj(ctx, e.desde)}  ${e.texto}", if (e.desde < 0) "No cupo" else "Hasta ${DiaActivity.reloj(ctx, e.desde + e.dura)}") })
        return Respuesta(dice, siNo = true, seguir = true, luego = { t -> cambios(taller, dia, l, t) })
    }
    /** «Sí», «no», «mueve tarea a las 7», «quita súper», «agrega lavar la ropa». null = hablaste de otra cosa. */
    private fun cambios(taller: Taller, dia: LocalDate, l: List<Plan.Encargo>, dicho: String): Respuesta? {
        val t = Numeros.aCifras(Texto.plano(dicho)); fun ocupado() = Memoria(taller.ctx).use { Dia(taller.ctx, it).run { ocupado(dia) to desde(dia) } }
        Regex("(?:mueve|pon|cambia|pasa|recorre|mejor) (?:lo de |el |la )?(.+?) (?:a|para|como a) (las? .+|medio ?dia)").matchEntire(t)?.let { m -> val i = Plan.parecido(l, m.groupValues[1]); val h = minuto(m.groupValues[2]); if (i >= 0 && h >= 0) { val (oc, ds) = ocupado(); return proponer(taller, dia, Plan.acomodar(l.mapIndexed { k, e -> if (k == i) Plan.Encargo(e.texto, e.dura, h) else if (e.desde in h until h + l[i].dura) Plan.Encargo(e.texto, e.dura) else e }, oc, ds), "Lo cambié. ¿Lo dejo así?") } }
        Regex("(?:quita|borra|saca|elimina|sin) (?:lo de |el |la )?(.+)").matchEntire(t)?.let { m -> val i = Plan.parecido(l, m.groupValues[1]); if (i >= 0) return if (l.size == 1) Respuesta(NO_GUARDE) else proponer(taller, dia, l.filterIndexed { k, _ -> k != i }, "Lo quité. ¿Lo dejo así?") }
        Regex("(?:agrega|añade|suma|pon tambien|mete|tambien)(?: tambien)? (.+)").matchEntire(t)?.let { m -> val (oc, ds) = ocupado(); return proponer(taller, dia, Plan.acomodar(l + Plan.encargos(Texto.comoSeDijo(m.groupValues[1], dicho)), oc, ds), "Listo, lo agregué. ¿Lo dejo así?") }
        return when (Cerebro.siONo(dicho)) { true -> Memoria(taller.ctx).use { m -> val d = Dia(taller.ctx, m); m.pasos(dia.toString(), dia.toString()).filter { it.desde < 0 && l.any { e -> e.texto == it.texto } }.forEach { d.quitar(it.id) }; d.guardar(dia, l); Centro.ensenar(emptyList()); pantalla(taller, LISTO, dia = dia) }; false -> Respuesta(NO_GUARDE); else -> null }
    }
}
