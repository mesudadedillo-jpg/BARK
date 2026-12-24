package mx.digipyme.bark.cerebro

import android.app.KeyguardManager
import android.content.Context
import android.util.Log
import mx.digipyme.bark.sistema
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.Centro
import mx.digipyme.bark.acciones.Acciones
import mx.digipyme.bark.datos.Memoria
import mx.digipyme.bark.servicio.Avisos
import mx.digipyme.bark.texto.Numeros
import mx.digipyme.bark.texto.Texto
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Decide qué hacer con lo que dijiste: orden directa, permiso pendiente o plática con el modelo local. */
class Cerebro(private val ctx: Context, private val ajustes: Ajustes, val memoria: Memoria, val modelo: ModeloLocal, private val servicio: Servicio) {
    /** Lo que el cerebro le pide al servicio. */
    interface Servicio { fun dormir(); fun pausar(segundos: Long) }

    /** [seguir]: Bark hizo una pregunta y conviene escuchar la respuesta sin que digan «Bark». */
    data class Respuesta(val texto: String, val seguir: Boolean = false, val yaDicha: Boolean = false)

    private val acciones = Acciones(ctx)
    private var porConfirmar: Orden? = null
    private var porCompletar: String? = null

    fun cancelar() = modelo.cancelar()
    fun soltarPregunta() { porConfirmar = null; porCompletar = null; Centro.preguntar(null) }

    /** [hablar] recibe el texto del modelo conforme se escribe, para empezar a decirlo antes de que termine. */
    fun atender(dicho: String, hablar: ((String) -> Unit)? = null): Respuesta {
        val t = Texto.quitarLlamado(dicho)
        Centro.oido(t.ifBlank { dicho })
        val r = try { resolver(t, hablar) } catch (e: Exception) { Log.e("Bark", "cerebro", e); Respuesta("Algo falló y no pude terminar: ${e.message ?: "error desconocido"}") }
        if (r.texto.isNotBlank()) Centro.responde(r.texto)
        return r
    }

    private fun resolver(t: String, hablar: ((String) -> Unit)?): Respuesta {
        porConfirmar?.let { o ->
            when (siONo(t)) {
                true -> { soltarPregunta(); return ejecutar(o) }
                false -> { soltarPregunta(); return Respuesta("Va, no lo hago.") }
                null -> soltarPregunta() // dijo otra cosa: se atiende como orden nueva
            }
        }
        val completo = porCompletar?.let { porCompletar = null; if (Enrutador.interpretar(t) is Orden.Callar) t else if (Enrutador.interpretar(t) != null && t.split(' ').size > 3) t else it + t } ?: t
        if (completo.isBlank()) return Respuesta("Dime.", seguir = true)
        val orden = Enrutador.interpretar(completo) ?: return platicar(completo, hablar)
        return proponer(orden)
    }

    private fun proponer(orden: Orden): Respuesta {
        if (orden is Orden.Preguntar) { porCompletar = orden.completar; return Respuesta(orden.pregunta, seguir = true) }
        if (privada(orden) && ajustes.privadoBloqueado && ctx.sistema<KeyguardManager>().isKeyguardLocked)
            return Respuesta("Eso es privado. Desbloquea el teléfono y te lo digo.")
        if (orden.delicada) {
            val p = pregunta(orden) ?: return Respuesta("No encontré nada que coincida.")
            porConfirmar = orden; Centro.preguntar(p)
            return Respuesta(p, seguir = true)
        }
        return ejecutar(orden)
    }

    /** Lo dedujo el modelo, que a veces se equivoca: primero dice qué entendió. */
    private fun confirmar(o: Orden, texto: String): Respuesta {
        porConfirmar = o; Centro.preguntar("¿${texto.trim().mayuscula()}?")
        return Respuesta("Creo que quieres esto: ${texto.trim()}. ¿Lo hago?", seguir = true)
    }

    private fun privada(o: Orden) = o is Orden.LeerNotas || o is Orden.LeerRecuerdos || o is Orden.LeerPendientes || o is Orden.BorrarNotas || o is Orden.Olvidar || o is Orden.Llamar || o is Orden.Mensaje

    /** La pregunta de permiso, con los datos reales de lo que va a pasar. null = no hay nada que hacer. */
    private fun pregunta(o: Orden): String? = when (o) {
        is Orden.BorrarNotas -> notasDe(o.cual).let { n -> when { n.isEmpty() -> null; n.size == 1 -> "¿Borro la nota «${corta(n[0].texto)}»?"; else -> "¿Borro ${n.size} notas?" } }
        is Orden.Olvidar -> recuerdosDe(o.que).let { n -> when { o.que == "todo" -> "¿Olvido todo lo que sé de ti y nuestra plática?"; n.isEmpty() -> null; n.size == 1 -> "¿Olvido que ${corta(n[0].texto)}?"; else -> "¿Olvido ${n.size} recuerdos sobre eso?" } }
        is Orden.CancelarAvisos -> avisosDe(o.que).let { n -> when { n.isEmpty() -> null; n.size == 1 -> "¿Cancelo ${nombreAviso(n[0])}?"; else -> "¿Cancelo ${n.size} avisos?" } }
        is Orden.Llamar -> "¿Marco a ${o.quien}?"
        is Orden.Mensaje -> "¿Le escribo a ${o.quien}: «${o.texto}»?"
        else -> "¿Lo hago?"
    }

    private fun ejecutar(o: Orden): Respuesta = when (o) {
        is Orden.AbrirApp -> di(acciones.abrirApp(o.nombre))
        is Orden.AbrirAjustes -> di(acciones.abrirAjustes(o.seccion))
        is Orden.NoMolestarAjuste -> di(acciones.abrirAjustes("no_molestar"))
        is Orden.Volumen -> di(acciones.volumen(o.accion, o.porcentaje))
        is Orden.Linterna -> di(acciones.linterna(o.encender))
        is Orden.Alarma -> {
            // El reloj de Android solo acepta alarmas para la próxima vez que den esa hora.
            val proxima = LocalDateTime.now().let { a -> a.toLocalDate().atTime(o.cuando.toLocalTime()).let { if (it.isAfter(a)) it else it.plusDays(1) } }
            if (o.cuando.toLocalDate() == proxima.toLocalDate()) di(acciones.alarma(o.cuando, o.nombre, cuando(o.cuando)))
            else { Avisos.programar(ctx, memoria, "alarma", milis(o.cuando), o.nombre.ifBlank { "Alarma" }); di("Tu reloj no acepta alarmas para otro día, así que yo te aviso ${cuando(o.cuando)}. No me cierres.") }
        }
        is Orden.Temporizador -> {
            Avisos.programar(ctx, memoria, "temporizador", System.currentTimeMillis() + o.segundos * 1000, o.nombre)
            di("Temporizador de ${duracion(o.segundos)}${if (o.nombre.isBlank()) "" else " para ${o.nombre}"}.")
        }
        is Orden.Recordatorio -> { Avisos.programar(ctx, memoria, "recordatorio", milis(o.cuando), o.texto); di("Te recuerdo ${o.texto} ${cuando(o.cuando)}.") }
        is Orden.CuantoFalta -> memoria.avisos().filter { it.cuando > System.currentTimeMillis() }.let { l ->
            if (l.isEmpty()) di("No tengo nada programado.") else di(l.take(3).joinToString(" ") { "Faltan ${duracion((it.cuando - System.currentTimeMillis()) / 1000)} para ${nombreAviso(it)}." })
        }
        is Orden.CancelarAvisos -> { val l = avisosDe(o.que); l.forEach { Avisos.cancelar(ctx, memoria, it.id) }; di(if (l.size == 1) "Cancelado." else "Cancelé ${l.size} avisos.") }
        is Orden.Anotar -> { memoria.anotar(o.texto.mayuscula()); di("Anotado: ${o.texto}.") }
        is Orden.LeerNotas -> leer(memoria.notas(), "nota", "notas", "No tienes notas.")
        is Orden.BorrarNotas -> { val n = notasDe(o.cual); n.forEach { memoria.borrarNota(it.id) }; di(if (n.size == 1) "Nota borrada." else "Borré ${n.size} notas.") }
        is Orden.AgregarPendiente -> { memoria.agregarPendiente(o.texto.mayuscula()); di("Agregué ${o.texto} a tus pendientes.") }
        is Orden.LeerPendientes -> leer(memoria.pendientes(), "pendiente", "pendientes", "No tienes pendientes. Bien ahí.")
        is Orden.CompletarPendiente -> parecida(memoria.pendientes(), o.cual).let { f -> if (f == null) di("No encontré ese pendiente.") else { memoria.completarPendiente(f.id); di("Listo, quité «${corta(f.texto)}».") } }
        is Orden.Recordar -> di(if (memoria.recordar(o.dato)) "Lo voy a recordar: ${o.dato}." else "Eso ya lo sabía.")
        is Orden.LeerRecuerdos -> leer(memoria.recuerdos(), "recuerdo tuyo", "recuerdos tuyos", "Todavía no me has pedido recordar nada.")
        is Orden.Olvidar -> { if (o.que == "todo") memoria.olvidarTodo() else recuerdosDe(o.que).forEach { memoria.olvidar(it.id) }; di("Olvidado.") }
        is Orden.Musica -> di(acciones.musica(o.accion))
        is Orden.PonerMusica -> di(acciones.ponerMusica(o.busqueda, o.app))
        is Orden.Buscar -> di(acciones.buscar(o.consulta, o.sitio))
        is Orden.GuardarContacto -> { memoria.guardarContacto(o.nombre, o.numero); di("Guardé el número de ${o.nombre}: ${o.numero.chunked(2).joinToString(" ")}.") }
        is Orden.Llamar -> numeroDe(o.quien).let { n -> if (n == null) di("No sé el número de ${o.quien}. Dime: el número de ${o.quien} es, y los diez dígitos.") else di(acciones.marcar(n.second, n.first)) }
        is Orden.Mensaje -> numeroDe(o.quien).let { n -> di(acciones.mensaje(n?.second, n?.first ?: o.quien, o.texto.mayuscula())) }
        is Orden.Hora -> LocalDateTime.now().let { di((if (it.hour % 12 == 1) "Es " else "Son ") + Numeros.hora(it.hour, it.minute) + ".") }
        is Orden.Fecha -> LocalDate.now().plusDays(o.dias.toLong()).let { di((when (o.dias) { 0 -> "Hoy es "; 1 -> "Mañana es "; else -> "Ayer fue " }) + "${it.dayOfWeek.getDisplayName(TextStyle.FULL, ES)} ${it.dayOfMonth} de ${it.month.getDisplayName(TextStyle.FULL, ES)} de ${it.year}.") }
        is Orden.Bateria -> di(acciones.bateria())
        is Orden.Espacio -> di(acciones.espacio())
        is Orden.Calcular -> di(Calculadora.evaluar(o.expresion)?.let { "Son $it." } ?: "Esa cuenta no la puedo hacer.")
        is Orden.Ayuda -> di("Puedo abrir apps, poner alarmas, temporizadores y recordatorios, mover el volumen y la linterna, controlar tu música, tomar notas y pendientes, recordar cosas de ti, hacer cuentas y dejar listos mensajes y llamadas." + if (modelo.disponible) " Y platicar, todo sin internet." else " Si bajas mi cerebro en Ajustes, también platico sin internet.")
        is Orden.Callar -> { soltarPregunta(); Respuesta("") }
        is Orden.Dormir -> { servicio.dormir(); di("Dejo de escuchar. Tócame cuando me necesites.") }
        is Orden.PausarEscucha -> { servicio.pausar(o.segundos); di("No escucho por ${duracion(o.segundos)}.") }
        is Orden.Preguntar -> proponer(o)
    }

    private fun di(t: String) = Respuesta(t, seguir = t.trimEnd().endsWith("?"))

    private fun leer(l: List<Memoria.Fila>, uno: String, varios: String, vacio: String): Respuesta = di(when {
        l.isEmpty() -> vacio
        l.size == 1 -> "Tienes un $uno: ${l[0].texto}.".replace("un nota", "una nota")
        else -> "Tienes ${l.size} $varios. " + l.takeLast(6).joinToString(". ") { it.texto } + "." + if (l.size > 6) " Esas son las últimas seis." else ""
    })

    // ------------------------------------------------------------ plática con el modelo
    private fun platicar(t: String, hablar: ((String) -> Unit)?): Respuesta {
        if (!modelo.disponible) return Respuesta("Para platicar de eso necesito mi cerebro sin internet, y todavía no lo bajas. Está en Ajustes. ¿Quieres que lo busque en Google?", seguir = true).also { porConfirmar = Orden.Buscar(t, "google"); Centro.preguntar("¿Lo busco en Google?") }
        val mensajes = buildList {
            addAll(PREFIJO)
            memoria.ultimosTurnos(6).forEach { add((if (it.first == "bark") "assistant" else "user") to it.second) }
            add("user" to contexto() + t)
        }
        if (!modelo.despierto) hablar?.invoke("Déjame pensar.") // cargarlo tarda unos segundos: que no parezca que no te oyó
        val filtro = Filtro { f -> hablar?.invoke(f); Centro.responde((Centro.respuesta + " " + f).trim()) }
        val todo = modelo.conversar(mensajes) { filtro.escribir(it) }
        filtro.cerrar()
        if (todo.isBlank()) return Respuesta("")
        // El modelo pide una acción escribiéndola entre corchetes: pasa por el mismo enrutador y los mismos permisos.
        ORDEN.find(todo)?.let { m ->
            Enrutador.interpretar(m.groupValues[1])?.let { o -> return if (o.delicada || o is Orden.Preguntar) proponer(o) else confirmar(o, m.groupValues[1]) }
            // A veces mete entre corchetes algo que solo quería decir.
            return Respuesta(if (m.groupValues[1].split(' ').size > 6) m.groupValues[1].mayuscula() else "Eso todavía no lo sé hacer en el teléfono.")
        }
        memoria.guardarTurno("tu", t); memoria.guardarTurno("bark", todo)
        return Respuesta(todo, seguir = todo.trimEnd().endsWith("?"), yaDicha = hablar != null)
    }

    /** Entrega frases completas y se calla si el modelo está escribiendo una orden entre corchetes. */
    class Filtro(private val frase: (String) -> Unit) {
        private val b = StringBuilder(); private var decidido = false; private var orden = false
        fun escribir(t: String) {
            b.append(t)
            if (!decidido) { val x = b.trimStart(); if (x.isEmpty()) return; decidido = true; orden = x.startsWith("[") }
            if (orden) return
            while (true) {
                val m = CORTE.find(b) ?: return
                val f = b.substring(0, m.range.first + 1).trim(); b.delete(0, m.range.last + 1)
                if (f.isNotEmpty()) frase(f)
            }
        }
        fun cerrar() { if (!orden && b.isNotBlank()) frase(b.toString().trim()); b.clear() }
        private companion object { val CORTE = Regex("[.!?…:]\\s+|\\n+") }
    }

    /** Lo que cambia (fecha, nombre, recuerdos) va pegado a la pregunta: así lo anterior siempre es igual y ya está leído. */
    private fun contexto(): String {
        val a = LocalDateTime.now()
        val bloqueado = ajustes.privadoBloqueado && ctx.sistema<KeyguardManager>().isKeyguardLocked
        val r = if (bloqueado) emptyList() else memoria.recuerdos().map { it.texto }.takeLast(12)
        return "(Quien te habla" + (if (ajustes.nombre.isNotBlank()) " se llama ${ajustes.nombre}. " else " es tu usuario. ") +
            (if (r.isEmpty()) "" else "Te contó de su vida: " + r.joinToString("; ") { "«$it»" } + ". ") + "Hoy es ${a.dayOfWeek.getDisplayName(TextStyle.FULL, ES)} ${a.dayOfMonth} de ${a.month.getDisplayName(TextStyle.FULL, ES)} de ${a.year}.)\n"
    }

    // ------------------------------------------------------------ ayudas
    private fun notasDe(cual: String): List<Memoria.Fila> = memoria.notas().let { n -> when (cual) { "todas" -> n; "ultima" -> n.takeLast(1); else -> listOfNotNull(parecida(n, cual)) } }
    private fun recuerdosDe(que: String): List<Memoria.Fila> {
        if (que == "todo") return memoria.recuerdos()
        val p = Texto.plano(que).split(' ').filter { it.length > 3 }
        return memoria.recuerdos().filter { r -> val x = Texto.plano(r.texto); p.isNotEmpty() && p.count { x.contains(it) } >= maxOf(1, (p.size + 1) / 2) }
    }
    private fun avisosDe(t: String): List<Memoria.Aviso> = memoria.avisos().filter { it.cuando > System.currentTimeMillis() - 60_000 }.let { l ->
        val tipo = when { t.contains("temporizador") || t.contains("cronometro") -> "temporizador"; t.contains("recordatorio") -> "recordatorio"; else -> null }
        val del = l.filter { tipo == null || it.tipo == tipo }
        val nombre = Regex("(?:de|del|para) (?:la |el |los |las )?(.+)$").find(t)?.groupValues?.get(1)
        if (nombre != null) del.filter { Texto.plano(it.texto).contains(nombre) }.ifEmpty { del } else del
    }
    private fun nombreAviso(a: Memoria.Aviso) = (if (a.tipo == "alarma") "la alarma" else "el ${a.tipo}") + if (a.texto.isBlank()) "" else " de ${corta(a.texto)}"
    private fun parecida(l: List<Memoria.Fila>, q: String): Memoria.Fila? {
        val x = Texto.plano(q)
        return l.map { it to Texto.plano(it.texto).let { t -> if (t.contains(x) || x.contains(t)) 1.0 else Texto.parecido(t, x) } }.filter { it.second > 0.55 }.maxByOrNull { it.second }?.first
    }
    private fun numeroDe(quien: String): Pair<String, String>? {
        if (quien.filter { it.isDigit() }.length >= 7) return quien to quien.filter { it.isDigit() }
        val x = Texto.plano(quien)
        return memoria.contactos().entries.map { it to Texto.parecido(Texto.plano(it.key), x) }.filter { it.second > 0.7 }.maxByOrNull { it.second }?.first?.toPair()
    }

    companion object {
        private val ES = Locale("es", "MX")
        private val ORDEN = Regex("^\\s*(?:\\[[^\\]\\n]{3,120}]\\s*)*\\[([^\\]\\n]{3,120})]") // si escribió varias, la última es la buena

        /** Resumen de config/personalidad.txt para el teléfono: corto, porque el procesador lo lee completo. */
        const val PERSONALIDAD = "Eres Bark, el asistente personal que vive en el teléfono de la persona y funciona sin internet. " +
            "Hablas en español de México, directo y natural, con voz serena y cálida, y con humor ligero solo si la persona bromea primero. " +
            "Tus respuestas se leen en voz alta: una a tres frases, sin listas, sin emojis y sin formato. " +
            "Si no sabes algo o necesitarías internet, dilo; nunca inventes datos ni digas que hiciste algo que no hiciste.\n" +
            "Si te piden una acción del teléfono, contesta ÚNICAMENTE la orden entre corchetes. Ejemplos: [abre spotify] [pon una alarma a las 7 de la mañana] " +
            "[pon un temporizador de 10 minutos] [recuérdame a las 5 sacar la ropa] [sube el volumen] [prende la linterna] [anota comprar leche] [busca noticias de hoy]. " +
            "Si solo platican, contesta normal, sin corchetes."

        /** A un modelo chico le enseñan más unos ejemplos que las instrucciones. */
        val EJEMPLOS = listOf(
            "¿me despiertas mañana a las siete?" to "[pon una alarma a las 7 de la mañana]",
            "ando medio aburrido" to "¿Te pongo música, o prefieres que platiquemos de algo?",
            "no veo nada" to "[prende la linterna]",
            "¿quién escribió Pedro Páramo?" to "Juan Rulfo, un escritor de Jalisco. Es su novela más famosa y cambió la literatura mexicana.",
            "apúntame que hay que pagar la luz" to "[anota pagar la luz]",
            "cuéntame un chiste" to "¿Qué le dice un pez a otro pez? Nada.",
            "se oye muy fuerte" to "[baja el volumen]",
            "¿cómo quedó el América anoche?" to "Eso no lo sé, porque no tengo internet. Si quieres, lo busco en Google.",
            "quiero oír algo de rock" to "[pon rock en spotify]",
            "qué flojera ir a la escuela hoy" to "Te entiendo. A veces ayuda empezar por lo más corto. ¿Qué es lo más pesado que tienes hoy?",
        )

        /** Siempre igual: el modelo lo lee una vez y se guarda ya leído (ver ModeloLocal). */
        val PREFIJO = listOf("system" to PERSONALIDAD) + EJEMPLOS.flatMap { listOf("user" to it.first, "assistant" to it.second) }

        fun siONo(t: String): Boolean? {
            val x = Texto.plano(t)
            return when {
                x.matches(Regex("(?:no|nel|nop|negativo|cancela|cancelar|mejor no|dejalo|olvidalo|para nada)(?: .*)?")) -> false
                x.matches(Regex("(?:si|sip|simon|claro|dale|va|ok|okey|okay|hazlo|adelante|confirmo|confirmado|por favor|correcto|afirmativo|asi es|de acuerdo|bueno|orale)(?: .*)?")) -> true
                else -> null
            }
        }

        fun corta(t: String) = if (t.length <= 60) t else t.take(57).substringBeforeLast(' ') + "…"
        fun String.mayuscula() = replaceFirstChar { it.uppercase() }
        fun milis(c: LocalDateTime) = c.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        fun duracion(s: Long): String {
            val h = s / 3600; val m = s % 3600 / 60; val seg = s % 60
            val p = buildList {
                if (h > 0) add(if (h == 1L) "una hora" else "$h horas")
                if (m > 0) add(if (m == 1L) "un minuto" else "$m minutos")
                if (seg > 0 && h == 0L && m < 5) add(if (seg == 1L) "un segundo" else "$seg segundos")
            }
            return p.joinToString(" y ").ifEmpty { "un momento" }
        }

        fun cuando(c: LocalDateTime, ahora: LocalDateTime = LocalDateTime.now()): String {
            val dias = java.time.temporal.ChronoUnit.DAYS.between(ahora.toLocalDate(), c.toLocalDate())
            val dia = when { dias == 0L -> ""; dias == 1L -> "mañana "; dias < 7 -> "el ${c.dayOfWeek.getDisplayName(TextStyle.FULL, ES)} "; else -> "el ${c.dayOfMonth} de ${c.month.getDisplayName(TextStyle.FULL, ES)} " }
            return dia + "a " + Numeros.hora(c.hour, c.minute)
        }
    }
}
