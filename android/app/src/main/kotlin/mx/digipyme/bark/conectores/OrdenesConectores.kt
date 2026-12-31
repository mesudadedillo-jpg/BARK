package mx.digipyme.bark.conectores

import android.content.Intent
import mx.digipyme.bark.cerebro.Cerebro
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Taller
import mx.digipyme.bark.ia.Llamada
import mx.digipyme.bark.texto.Numeros
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

/** Tu calendario, tus contactos y los servicios que conectes. */
object OrdenesConectores : Modulo {
    override val nombre = "conectores"
    private val CU = Agenda.CUANDO
    private const val EV = "(?:eventos?|citas?|juntas?|reunion(?:es)?|compromisos?|clases?|agendad[oa]s?|programad[oa]s?)"
    private const val AG = "(?:agenda|calendario)"
    private val LEER = Regex("(?:que|cuales)(?: es lo que)? (?:tengo|hay)(?: (?:para|en (?:mi|la|el) $AG|agendado|programado|planeado|que hacer))* $CU(?: (?:en (?:mi|la|el) $AG|agendado))?|que (?:tengo|hay) (?:en (?:mi|la|el) $AG|agendado|programado)|(?:que|cuales|cuantas|cuantos) $EV (?:tengo|hay|son)(?: (?:para )?$CU)?|(?:tengo|hay) (?:algo|alguna? $EV|$EV)(?: (?:agendado|para|programado))* $CU" +
        "|(?:lee|leeme|dime|muestrame|abre|abreme|ver|cual es|revisa|checa)(?: a)? (?:mi |la |el )?$AG(?: (?:de |para |del )?$CU)?|mi (?:agenda|calendario)(?: (?:de |para |del )?$CU)?|como (?:viene|esta|pinta|se ve) mi (?:dia|semana|agenda)(?: (?:de |para )?$CU)?|que hay (?:de |para )?(?:mi dia|mi semana)")
    private val PROXIMO = Regex("(?:cual es |dime |cuando es |a que hora es )?(?:mi |el |la )?(?:proxim[oa]|siguiente) $EV|que sigue(?: hoy)? en (?:mi|la|el) $AG|que sigue en mi dia|a que hora (?:es|tengo) (?:mi|la|el) (cita|junta|reunion|clase|evento)(?: (.+))?")
    private const val TIPO = "(cita|junta|reunion|evento|compromiso|clase|videollamada|llamada)"
    private val AGENDAR = listOf(Regex("(?:agenda|agendame|agendar|quiero agendar|programa|programame)(?: (?:una?|mi|la|el) $TIPO)? (.+)"), Regex("(?:pon|ponme|agrega|agregame|añade|anota|apunta|mete|crea|creame|guarda|haz|registra) (?:una?|mi) $TIPO (.+?)(?: en (?:mi|la|el) $AG)?"),
        Regex("(?:pon|ponme|agrega|agregame|añade|anota|apunta|mete|crea|guarda|registra)(?: (?:una?) $TIPO)? (?:en|a) (?:mi|la|el) $AG(?: (?:que|una?))? (.+)"), Regex("(?:pon|agrega|añade|anota|apunta|mete|guarda|registra)()? (.+?) (?:en|a) (?:mi|la|el) $AG(?: ($CU.*))?"))
    private val MOVER = Regex("(?:borra|cancela|elimina|quita|mueve|cambia|reagenda|recorre) (?:la|el|mi|una) $TIPO(?: (.+))?")
    private val NUMERO = Regex("(?:cual es|dime|dame|pasame|busca|buscame|tienes|necesito) (?:el |un )?(?:numero|telefono|celular)(?: de telefono| de celular)? (?:de|del) (.+)")
    private val ABRIR = Regex("(?:abre|abreme|muestrame|ver|ve a|que|cuales) (?:mis |los |tus )?conectores(?: tengo| hay| tienes)?|mis conectores|conectores|(?:conecta|conectame|conectar|quiero conectar|conectate (?:a|con))(?: (?:a|con))? (?:un servicio|otro servicio|servicios|una app|notion|linear|github|zapier|gmail|google calendar|mi (?:cuenta de .+|correo|calendario)|mis contactos|el calendario)|(?:usa|lee|conecta|ve) mis contactos")

    override fun entender(t: String): Orden? {
        if (t.length > 200) return null
        if (ABRIR.matches(t)) return Orden.Propia(nombre, "abrir")
        if ("pendiente" in t || "alarma" in t || "temporizador" in t || "recordatorio" in t) return null
        PROXIMO.matchEntire(t)?.let { return Orden.Propia(nombre, "proximo", mapOf("cual" to it.groupValues[1], "de" to it.groupValues[2]).filterValues { v -> v.isNotEmpty() }, mira = true, ajena = true, privada = true) }
        if (LEER.matches(t)) return Orden.Propia(nombre, "agenda", mapOf("dicho" to t), mira = true, ajena = true, privada = true)
        NUMERO.matchEntire(t)?.let { m -> if (!m.groupValues[1].contains(Regex("emergencia|bomberos|policia|cruz roja|ambulancia|locatel|serie|guia|cuenta|tarjeta"))) return Orden.Propia(nombre, "numero", mapOf("quien" to m.groupValues[1].removePrefix("mi ")), mira = true, privada = true) }
        MOVER.matchEntire(t)?.let { return Orden.Propia(nombre, "mover", mapOf("dicho" to t)) }
        for (r in AGENDAR) { val m = r.matchEntire(t) ?: continue
            val tipo = m.groupValues[1]; val resto = (m.groupValues[2] + " " + m.groupValues.getOrElse(3) { "" }).trim()
            if (tipo.isEmpty() && resto.contains(Regex("^(?:a |al )|\\b(?:numero|telefono|contacto)\\b"))) return null // «agenda a Juan» es guardar su número
            val c = Agenda.cita(resto, tipo) ?: return Orden.Preguntar("¿Para qué día y a qué hora?", "agenda ${if (tipo.isEmpty()) "" else "una $tipo "}$resto ")
            if (c.titulo.length < 2) return Orden.Preguntar("¿Qué agendo?", "agenda ")
            return Orden.Propia(nombre, "agendar", mapOf("titulo" to c.titulo, "inicio" to c.inicio.toString(), "todo" to if (c.todoElDia) "si" else ""), completa = !c.todoElDia)
        }
        return null
    }

    override val ejemplos = listOf("qué tengo hoy", "qué tengo mañana", "qué tengo esta semana", "cuál es mi próxima cita", "agenda EVENTO el viernes a las 5 de la tarde", "agenda EVENTO el 15 de enero", "cuál es el número de PERSONA", "abre mis conectores")

    override val guias = listOf(
        Guia("Tu calendario", listOf("calendario", "agenda", "citas", "eventos", "agendar", "agendar una cita"), listOf("Di «qué tengo mañana» y te leo tu calendario.", "Para agendar di qué, qué día y a qué hora: «agenda dentista el viernes a las 5».", "Sin hora lo pongo de todo el día, como un cumpleaños.", "La primera vez te pido permiso. Sin él, te abro tu calendario con todo escrito y tú guardas."), listOf("qué tengo hoy", "agenda dentista el viernes a las 5 de la tarde", "cuál es mi próxima cita"), "qué tengo hoy"),
        Guia("Tus contactos", listOf("contactos", "mis contactos", "numeros de telefono"), listOf("En Conectores me das permiso de ver tus contactos. Es opcional.", "Luego di «llama a» y el nombre. Dejo el número marcado y tú tocas llamar.", "También «mándale un mensaje a» y lo dejo escrito en WhatsApp."), listOf("llama a mamá", "cuál es el número de Juan", "abre mis conectores"), "abre mis conectores"),
        Guia("Conectar servicios", listOf("conectores", "conector", "notion", "linear", "github", "zapier", "gmail", "conectar"), listOf("Di «abre mis conectores» y toca el servicio.", "Entras con tu cuenta en su página, o pegas una clave que tú creas. Nunca me des tu contraseña.", "Los usa la IA externa, así que esa también debe estar conectada en Ajustes.", "Ya conectado, pídelo normal: «busca en Notion mis ideas de videos». Antes de cambiar algo te pregunto."), listOf("abre mis conectores"), "abre mis conectores"),
    )

    private const val SIN_CAL = "Para leer tu calendario necesito tu permiso. Te abro Conectores."
    override val frases = listOf(SIN_CAL, "Aquí están tus conectores.", "No tienes nada para hoy.", "No tienes nada para mañana.", "No tienes nada para esta semana.", "No tienes nada en los próximos días.", "Te dejé la cita escrita en tu calendario. Tú tocas guardar.", "Eso lo cambias en tu calendario. Te lo abrí.", "Ya lo tenías agendado.", "¿Para qué día y a qué hora?", "Para buscar en tus contactos necesito tu permiso. Te abro Conectores.")

    // ------------------------------------------------------------ lo que pide la IA
    fun deLlamada(ctx: android.content.Context, l: Llamada): Orden? {
        val (c, u) = Conectores(ctx).de(l.nombre) ?: return null
        return Orden.Propia(nombre, "usar", mapOf("con" to c.id, "util" to u.nombre, "args" to l.datos.toString()), pide = !u.soloLee && !c.confiado, mira = u.soloLee, ajena = true)
    }
    fun describir(taller: Taller, o: Orden.Propia): String {
        val c = Conectores(taller.ctx).todos().firstOrNull { it.id == o["con"] } ?: return "usar un conector"; val u = c.utiles.firstOrNull { it.nombre == o["util"] }
        val a = runCatching { JSONObject(o["args"]) }.getOrDefault(JSONObject()); val datos = a.keys().asSequence().map { k -> "$k: ${a.get(k).toString().replace('\n', ' ').take(80)}" }.joinToString(", ").take(240)
        return "usar ${c.nombre} para «${u?.titulo ?: o["util"]}»" + if (datos.isEmpty()) "" else " con $datos"
    }
    override fun pregunta(taller: Taller, o: Orden.Propia) = if (o.accion == "usar") "¿Me dejas ${describir(taller, o)}?" else "¿Lo hago?"

    // ------------------------------------------------------------ hacerlo
    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta {
        val ctx = taller.ctx; val tel = Telefono(ctx); fun pantalla(dice: String) = Respuesta(taller.abrir(Intent(ctx, ConectoresActivity::class.java), "tus conectores", dice))
        return when (o.accion) {
            "abrir" -> pantalla("Aquí están tus conectores.")
            "agenda" -> {
                val r = Agenda.rango(o["dicho"])
                // Lo que hay en tu plan y en tus avisos también cuenta como tu día.
                val mio = if (!r.unDia) emptyList() else mx.digipyme.bark.datos.Memoria(ctx).use { m -> mx.digipyme.bark.dia.Dia(ctx, m).de(r.desde).filter { !it.hecho && it.de != mx.digipyme.bark.dia.Dia.De.ALARMA && it.de != mx.digipyme.bark.dia.Dia.De.CALENDARIO } }
                if (mio.isNotEmpty()) return Respuesta(mx.digipyme.bark.datos.Memoria(ctx).use { m -> mx.digipyme.bark.dia.Dia(ctx, m).leer(r.desde, r.dicho) })
                if (!tel.veCalendario) return pantalla(SIN_CAL)
                 val ahora = LocalDateTime.now(); val l = tel.eventos(r.desde, r.hasta).filter { it.todoElDia || it.fin >= ahora || r.desde > ahora.toLocalDate() }
                if (l.isEmpty()) return Respuesta("No tienes nada para ${r.dicho}.")
                val x = l.take(8).joinToString(". ") { e -> (if (r.unDia) "" else dia(e.inicio.toLocalDate()) + ", ") + decir(e) } + if (l.size > 8) ". Y ${l.size - 8} más" else ""
                Respuesta("${if (l.size == 1) "Tienes una cosa" else "Tienes ${l.size} cosas"} para ${r.dicho}: $x.")
            }
            "proximo" -> {
                if (!tel.veCalendario) return pantalla(SIN_CAL)
                val ahora = LocalDateTime.now(); val q = mx.digipyme.bark.texto.Texto.plano(listOf(o["cual"], o["de"].replace(Regex("^(?:con|de|del) "), "")).filter { it.isNotEmpty() }.joinToString(" "))
                val l = tel.eventos(ahora.toLocalDate(), ahora.toLocalDate().plusDays(60)).filter { !it.todoElDia && it.inicio >= ahora }
                val e = (if (q.isEmpty()) l.firstOrNull() else l.firstOrNull { x -> val t = mx.digipyme.bark.texto.Texto.plano(x.titulo); q.split(' ').filter { it.length > 2 }.let { p -> p.any { it in t } && (o["de"].isEmpty() || p.drop(1).any { it in t }) } }) ?: return Respuesta(if (q.isEmpty()) "No tienes nada en los próximos días." else "No la encontré en tu calendario.")
                Respuesta("${e.titulo}, ${Cerebro.cuando(e.inicio)}${if (e.lugar.isNotBlank()) ", en ${e.lugar.lineSequence().first().take(60)}" else ""}.")
            }
            "agendar" -> {
                val c = Agenda.Cita(o["titulo"], LocalDateTime.parse(o["inicio"]), o["todo"] == "si"); val cuando = if (c.todoElDia) dia(c.inicio.toLocalDate()) + ", todo el día" else Cerebro.cuando(c.inicio)
                when (tel.agendar(c)) {
                    Telefono.Quedo.AGENDADO -> Respuesta("Agendado: ${c.titulo}, $cuando." + if (c.todoElDia) "" else " Te avisa media hora antes.")
                    Telefono.Quedo.YA_ESTABA -> Respuesta("Ya lo tenías agendado.")
                    Telefono.Quedo.NO_PUDE -> Respuesta(taller.abrir(tel.pantallaDe(c), "tu calendario", "Te dejé la cita escrita en tu calendario. Tú tocas guardar."))
                }
            }
            "mover" -> Respuesta(taller.abrir(tel.abrirEn(Agenda.rango(o["dicho"]).desde), "tu calendario", "Eso lo cambias en tu calendario. Te lo abrí."))
            "numero" -> { val q = o["quien"]; if (!tel.veContactos) return pantalla("Para buscar en tus contactos necesito tu permiso. Te abro Conectores."); val n = tel.numero(q) ?: return Respuesta("No encontré a $q en tus contactos."); Respuesta("${n.first}: ${n.second}.", voz = "${n.first}: ${n.second.filter { it.isDigit() }.chunked(2).joinToString(", ")}.") }
            "usar" -> {
                val k = Conectores(ctx); val c = k.todos().firstOrNull { it.id == o["con"] && it.activo } ?: return Respuesta("Ese conector ya no está.")
                try { val r = k.usar(c, o["util"], JSONObject(o["args"])); Respuesta(if (r.fallo) "${c.nombre} contestó que no se pudo: ${r.texto}" else r.texto, fuente = c.nombre) } catch (e: ErrorMcp) { Respuesta(e.message!!) }
            }
            else -> Respuesta("Eso todavía no lo sé hacer.")
        }
    }
    private val ES = Locale("es", "MX")
    private fun dia(d: LocalDate): String = when (java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), d)) { 0L -> "hoy"; 1L -> "mañana"; in 2L..6L -> "el " + d.dayOfWeek.getDisplayName(TextStyle.FULL, ES); else -> "el ${d.dayOfMonth} de ${d.month.getDisplayName(TextStyle.FULL, ES)}" }
    private fun decir(e: Telefono.Evento) = if (e.todoElDia) "${e.titulo}, todo el día" else "${e.titulo}, a ${Numeros.hora(e.inicio.hour, e.inicio.minute)}"
}
