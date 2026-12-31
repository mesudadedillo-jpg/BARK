package mx.digipyme.bark.ui

import android.content.Context
import android.content.Intent
import mx.digipyme.bark.R
import mx.digipyme.bark.cerebro.Guias
import mx.digipyme.bark.conectores.ConectoresActivity
import mx.digipyme.bark.dia.DiaActivity
import mx.digipyme.bark.documentos.DocumentosActivity
import mx.digipyme.bark.limpieza.LimpiarActivity
import mx.digipyme.bark.medios.FotosActivity
import mx.digipyme.bark.medios.MediosActivity
import mx.digipyme.bark.musica.AudioActivity
import mx.digipyme.bark.musica.MusicaActivity
import mx.digipyme.bark.texto.Texto

/** A dónde lleva algo: una pantalla y con qué se abre. */
class Destino(val pantalla: Class<*>, vararg val con: Pair<String, String>) {
    /** La categoría cambia cada vez: si Bark ya tiene esa pantalla al fondo, Android solo lo traería al frente sin abrir lo pedido. */
    fun intent(ctx: Context): Intent = Intent(ctx, pantalla).addCategory("mx.digipyme.bark.vez.${System.nanoTime()}").apply { for ((k, v) in con) if (v == "true") putExtra(k, true) else putExtra(k, v) }
}

/** Algo que se puede encontrar. [palabras]: otras formas de llamarlo, para el buscador. */
class Opcion(val titulo: String, val nota: String, val icono: Int, val palabras: String, val donde: String, val a: Destino)

/** Los temas de Ajustes. [id] es el extra «ir» con el que se abren. */
enum class Seccion(val id: String, val titulo: String, val icono: Int, val grupo: String, val palabras: String) {
    ESCUCHA("escucha", "Escucha", R.drawable.i_mic, "Cómo te oigo y te contesto", "oir oido microfono despertar bark atento"),
    VOZ("voz", "Voz", R.drawable.i_voz, "Cómo te oigo y te contesto", "hablar sonido hombre mujer callar silencio"),
    ENCIMA("encima", "Asistente en pantalla", R.drawable.i_asistente, "Cómo te oigo y te contesto", "encima flotante gemini contorno azul qr boton accesibilidad asistente digital otras apps"),
    VIVO("vivo", "Que no me cierren", R.drawable.i_candado, "Para que siempre funcione", "xiaomi segundo plano se cierra se apaga matar bateria"),
    PERMISOS("permisos", "Permisos opcionales", R.drawable.i_escudo, "Para que siempre funcione", "permiso accesibilidad notificaciones brillo"),
    DATOS("datos", "Datos en vivo", R.drawable.i_mundo, "De dónde saco respuestas", "internet clima dolar noticias sismos ciudad"),
    IA("ia", "IA externa", R.drawable.i_ia, "De dónde saco respuestas", "gemini openai chatgpt groq clave api inteligencia artificial"),
    CEREBRO("cerebro", "Cerebro sin internet", R.drawable.i_chip, "De dónde saco respuestas", "modelo descargar bajar offline memoria platicar"),
    ENSENADO("ensenado", "Lo que me enseñaste", R.drawable.i_rayo, "Lo tuyo", "ordenes propias rutina atajo truco comando enseñar paginas nombres navegador melaleuca direccion"),
    MEMORIA("memoria", "Tu nombre y tu memoria", R.drawable.i_memoria, "Lo tuyo", "respaldo copia de seguridad historial nombre recuerdos"),
    VERSION("version", "Actualizaciones", R.drawable.i_nube, "Sobre Bark", "version nueva actualizar actualizacion novedades apk instalar"),
    RAPIDEZ("rapidez", "Qué tan rápido soy", R.drawable.i_velocidad, "Sobre Bark", "tiempo tarda lento velocidad respuesta"),
    LIMITES("limites", "Lo que Android no me deja", R.drawable.i_info, "Sobre Bark", "limites no puedo wifi bluetooth problemas ayuda");

    companion object { fun de(id: String?) = entries.firstOrNull { it.id == id } }
}

/**
 * Todo lo que hay en la app, en una sola lista. De aquí salen la pantalla principal, el buscador y «abre los ajustes de…»,
 * así que lo que se agregue aquí se encuentra en los tres. Una prueba revisa que cada opción exista en su pantalla.
 */
object Indice {
    private fun h(t: String, nota: String, icono: Int, palabras: String, pantalla: Class<*>, vararg con: Pair<String, String>) = Opcion(t, nota, icono, palabras, "Herramientas", Destino(pantalla, *con))

    /** Lo que se ve al abrir Bark, en este orden. */
    val PRINCIPAL = listOf(
        h("Documentos", "Ver, editar y crear Word, PDF, Excel y PowerPoint", R.drawable.i_documento, "archivo word pdf excel powerpoint presentacion hoja texto editar imprimir firmar", DocumentosActivity::class.java),
        h("Crear documento", "En blanco, con plantilla o sobre un tema", R.drawable.i_editar, "nuevo hacer generar tarea ensayo presentacion word excel plantilla blanco", DocumentosActivity::class.java, "ver" to "crear"),
        h("Imagen a PDF", "Recorta, aplana y mejora tus fotos de hojas", R.drawable.i_escanear, "escaner escanear camara hoja papel digitalizar libreta apuntes fotos imagenes convertir juntar recortar filtros blanco mejorar", DocumentosActivity::class.java, "ver" to "imagenpdf"),
        h("Música", "Tus canciones, listas y artistas", R.drawable.i_musica, "canciones rolas reproductor listas playlist mp3 tocar", MusicaActivity::class.java),
        h("Notas y pendientes", "Lo que me pediste apuntar", R.drawable.i_nota, "nota pendiente tarea lista apuntar recuerdos compras", NotasActivity::class.java, "ver" to "notas"),
        h("Tu día", "Calendario, plan y lo que sigue", R.drawable.i_calendario, "calendario agenda plan planes organizar horario mes semana citas eventos", DiaActivity::class.java),
        h("Alarmas", "Con el sonido o la canción que elijas", R.drawable.i_alarma, "alarma despertador sonido tono cancion despertar", DiaActivity::class.java, "ver" to "alarmas"),
        h("Recordatorios", "Lo que te voy a avisar y cuándo", R.drawable.i_campana, "alarma aviso temporizador recordar avisar", NotasActivity::class.java, "ver" to "avisos"),
        h("Limpiar", "Liberar espacio y que vaya más rápido", R.drawable.i_limpiar, "limpieza espacio lleno lento acelerar optimizar basura borrar memoria repetidos", LimpiarActivity::class.java),
        h("Audio a texto", "Clases, juntas y notas de voz", R.drawable.i_audiotexto, "transcribir transcripcion grabar grabadora clase junta nota de voz whatsapp dictar", MediosActivity::class.java, "ver" to "audio"),
        h("Subtítulos", "Ponerle letras a tus videos", R.drawable.i_subtitulos, "video letras srt tiktok reel subtitular", MediosActivity::class.java, "ver" to "video"),
        h("Fotos", "Quitar el fondo, bajar el peso, cambiar formato", R.drawable.i_foto, "foto imagen fondo recortar comprimir jpg png webp transparente", FotosActivity::class.java, "menu" to "true"),
        h("Audio de un video", "Sacar solo el sonido", R.drawable.i_audiovideo, "extraer sacar sonido mp3 m4a convertir video", AudioActivity::class.java),
        h("Conectores", "Calendario, contactos, Notion y otros", R.drawable.i_conector, "calendario contactos notion linear github servicios cuenta google agenda conectar mcp", ConectoresActivity::class.java),
        h("IA externa", "Conectar Gemini u otra, si quieres", R.drawable.i_ia, "gemini openai chatgpt groq clave inteligencia artificial", AjustesActivity::class.java, "ir" to "ia"),
        h("Mis órdenes", "Lo que me enseñaste: frases, páginas y nombres", R.drawable.i_rayo, "paginas nombres enseñar ordenes rutina atajo comando modo tarea truco", AjustesActivity::class.java, "ir" to "ensenado"),
        h("Qué puedo hacer", "Pasos y ejemplos para pedirme cosas", R.drawable.i_guia, "guia ayuda como se usa ejemplos aprender tutorial instrucciones que sabes", GuiaActivity::class.java),
        h("Todo", "Buscar cualquier opción", R.drawable.i_buscar, "buscar opciones menu todo", BuscarActivity::class.java),
    )

    /** Partes de una herramienta que vale la pena encontrar directo. */
    private val DENTRO = listOf(
        h("Abrir un documento", "Word, PDF, Excel, PowerPoint o texto", R.drawable.i_documento, "archivo abrir", DocumentosActivity::class.java, "ver" to "escoger"),
        h("Escanear con la cámara", "Toma la foto y sale derecha", R.drawable.i_escanear, "escaner escanear hoja papel digitalizar", DocumentosActivity::class.java, "ver" to "escanear"),
        h("Unir PDF", "Varios archivos en uno", R.drawable.i_documento, "juntar combinar", DocumentosActivity::class.java, "ver" to "unir"),
        h("Portadas", "Tus modelos de portada", R.drawable.i_documento, "caratula escuela", DocumentosActivity::class.java, "ver" to "portadas"),
        h("Listas de música", "Tus listas de canciones", R.drawable.i_musica, "playlist lista", MusicaActivity::class.java, "ver" to "listas"),
        h("Pendientes", "Lo que te falta por hacer", R.drawable.i_nota, "tareas lista por hacer", NotasActivity::class.java, "ver" to "pendientes"),
        h("Recuerdos y números", "Lo que me pediste recordar de ti", R.drawable.i_persona, "memoria contactos telefonos dictados sabes de mi", NotasActivity::class.java, "ver" to "recuerdos"),
        h("Buscar basura", "En todo el teléfono, también lo oculto", R.drawable.i_limpiar, "basura temporales cache ocultos carpetas vacias chatarra sobras", LimpiarActivity::class.java, "ver" to "faciles"),
        h("Archivos repetidos", "Copias idénticas; siempre queda una", R.drawable.i_limpiar, "duplicados copias iguales", LimpiarActivity::class.java, "ver" to "repetidos"),
        h("Archivos pesados", "Lo que más espacio ocupa", R.drawable.i_limpiar, "grandes espacio", LimpiarActivity::class.java, "ver" to "pesados"),
        h("Papelera", "Lo borrado, por 30 días", R.drawable.i_borrar, "recuperar restaurar regresar borrado", LimpiarActivity::class.java, "ver" to "papelera"),
        h("Revisar mis apps", "Las que tienen permisos fuertes", R.drawable.i_escudo, "virus sospechosas malware seguridad", LimpiarActivity::class.java, "ver" to "apps"),
        h("Apps que no uso", "Para desinstalar", R.drawable.i_telefono, "desinstalar aplicaciones quitar", LimpiarActivity::class.java, "ver" to "sin_usar"),
        h("Reproductor preferido", "Con qué app pongo la música", R.drawable.i_musica, "spotify youtube music app de musica predeterminada elegir", MusicaActivity::class.java, "ver" to "elegir"),
        h("Avisos de limpieza", "Cada cuánto te sugiero limpiar", R.drawable.i_campana, "notificacion recordar limpiar cada cuanto", LimpiarActivity::class.java, "cual" to "Avisarme"),
    )

    val HERRAMIENTAS = PRINCIPAL + DENTRO

    /** Órdenes de un toque para la principal: las de esta hora, y todas. */
    fun atajos(hora: Int): Pair<List<String>, List<String>> {
        val h = when (hora) { in 5..11 -> listOf("Organiza mi día", "¿Cómo está el clima?", "Noticias"); in 12..18 -> listOf("¿Qué tengo hoy?", "Pon música", "Noticias"); else -> listOf("Pon una alarma a las 6", "¿Qué tengo mañana?", "Pon no molestar") }
        return h to (h + listOf("Organiza mi día", "Prende la linterna", "Pon música", "¿Cómo está el clima?", "¿Cuánta batería tengo?", "¿Cuánto espacio tengo?", "Cuéntame un chiste", "¿Qué puedes hacer?")).distinct()
    }
    /** Lo que sale en la barra «Herramientas»: todo, por temas. Una prueba revisa que no falte ninguna. */
    val POR_TEMA: List<Pair<String, List<Opcion>>> by lazy {
        val m = (HERRAMIENTAS + AJUSTES.filter { it.a.con.toMap()["cual"] == null }).associateBy { it.titulo }; fun l(t: String, vararg o: String) = t to o.map { m.getValue(it) }
        listOf(l("Documentos", "Documentos", "Crear documento", "Imagen a PDF", "Abrir un documento", "Escanear con la cámara", "Unir PDF", "Portadas"),
            l("Música, video y fotos", "Música", "Listas de música", "Reproductor preferido", "Audio a texto", "Subtítulos", "Audio de un video", "Fotos"),
            l("Tu día", "Tu día", "Alarmas", "Notas y pendientes", "Pendientes", "Recordatorios", "Recuerdos y números", "Conectores", "Mis órdenes"),
            l("Tu teléfono", "Limpiar", "Buscar basura", "Archivos repetidos", "Archivos pesados", "Papelera", "Revisar mis apps", "Apps que no uso", "Avisos de limpieza"),
            l("Bark", "Asistente en pantalla", "Escucha", "Voz", "IA externa", "Permisos opcionales", "Actualizaciones", "Qué puedo hacer", "Todo"))
    }

    private fun a(s: Seccion, t: String, nota: String, palabras: String) = Opcion(t, nota, s.icono, palabras, "Ajustes · ${s.titulo}", Destino(AjustesActivity::class.java, "ir" to s.id, "cual" to t))

    /** Cada ajuste con el nombre exacto que tiene en su pantalla: ahí mismo se marca al llegar. */
    val AJUSTES: List<Opcion> = Seccion.entries.map { Opcion(it.titulo, it.grupo, it.icono, it.palabras, "Ajustes", Destino(AjustesActivity::class.java, "ir" to it.id)) } + a(Seccion.VERSION, "Avisarme si hay versión nueva", "Una vez al día", "aviso version diario") + with(Seccion.ESCUCHA) { listOf(
        a(this, "Siempre atento", "Que escuche cuando digas «Bark»", "encender apagar escuchar todo el tiempo"),
        a(this, "Solo con la pantalla encendida", "Ahorra batería", "bateria gasta escuchar"),
        a(this, "Solo mientras se carga", "Como una bocina", "cargador bateria"),
        a(this, "Pausar con 15 % de batería", "", "bateria baja"),
        a(this, "Qué tan fácil me despierto", "Sensibilidad", "sensibilidad no me oye no escucha no responde no contesta se activa solo falsas alarmas"),
        a(this, "Ajustar a mi voz", "Di «Bark» cinco veces", "calibrar entrenar reconocer mi voz"),
        a(this, "Dictado", "Con qué entiendo lo que dices", "reconocimiento android transcribir no me entiende"),
        a(this, "Seguir platicando", "Sin repetir «Bark»", "conversacion escuchar despues"),
        a(this, "Tono al escuchar", "", "sonido pitido beep"),
        a(this, "Proteger lo privado", "Con el teléfono bloqueado", "privacidad bloqueado seguridad"),
    ) } + with(Seccion.VOZ) { listOf(
        a(this, "Decir las respuestas en voz alta", "O solo por escrito", "callar silencio mudo sin voz hablar apagar voz"),
        a(this, "Elegir voz", "Diez voces, o la de Android", "cambiar voz hombre mujer"),
        a(this, "Velocidad", "Qué tan rápido hablo", "rapido despacio lento hablar"),
        a(this, "Voz de Android si la mía tarda", "", "sistema tarda"),
        a(this, "Calidad", "Rápida o alta", "calidad de voz pausas"),
    ) } + with(Seccion.ENCIMA) { listOf(
        a(this, "Como asistente digital", "Con el botón de encendido, en lugar de Gemini", "gemini asistencia digital encendido predeterminado google"),
        a(this, "Con el botón de accesibilidad", "Un botón flotante o las teclas de volumen", "accesibilidad flotante volumen permiso"),
        a(this, "Salir al decir «Bark»", "Encima de la app que estés usando", "aparecer asomarse encima voz"),
        a(this, "Preguntar «¿qué necesitas?»", "En voz alta al abrirme", "saludo preguntar"),
        a(this, "Ver lo que hay en la pantalla", "Para leer, copiar y sacar códigos QR", "privacidad captura texto pantalla qr"),
        a(this, "YouTube y parecidos", "En la app o en el navegador", "facebook navegador paginas sitios abrir app"),
    ) } + with(Seccion.VIVO) { listOf(
        a(this, "Asistente predeterminado", "Para abrir apps desde atrás", "gemini asistencia digital google predeterminado"),
        a(this, "Batería sin restricciones", "", "ahorro de bateria xiaomi"),
        a(this, "Candado en recientes", "", "bloquear recientes xiaomi"),
    ) } + with(Seccion.PERMISOS) { listOf(
        a(this, "Mostrar sobre otras apps", "Para abrir apps directo", "superponer ventana emergente"),
        a(this, "Botones del teléfono (accesibilidad)", "Cerrar apps, inicio, captura", "accesibilidad cerrar apps bloquear captura atras"),
        a(this, "Borrar notificaciones", "Acceso a notificaciones", "notificaciones acceso"),
        a(this, "No molestar", "Silencio total", "silencio modo"),
        a(this, "Brillo", "Subir y bajar el brillo", "pantalla modificar ajustes del sistema"),
        a(this, "Información de Bark", "La pantalla de Android para esta app", "ajuste restringido info de la app"),
    ) } + with(Seccion.DATOS) { listOf(
        a(this, "Usar internet para lo que cambia", "Clima, dólar, noticias", "internet datos apagar"),
        a(this, "Tu ciudad", "Para el clima", "ubicacion clima lugar donde vivo"),
    ) } + with(Seccion.CEREBRO) { listOf(
        a(this, "Usar el modelo", "O contestar solo lo que ya sé", "modelo rapido apagar inteligencia"),
    ) } + with(Seccion.MEMORIA) { listOf(
        a(this, "¿Cómo te digo?", "Tu nombre", "nombre llamarme apodo"),
        a(this, "Guardar copia", "De notas, pendientes y órdenes", "respaldo exportar copia de seguridad"),
        a(this, "Traer copia", "", "restaurar importar respaldo recuperar"),
        a(this, "Borrar historial de plática", "", "historial conversacion privacidad"),
    ) }

    val GUIAS: List<Opcion> by lazy { Guias.TODAS.map { Opcion(it.titulo, it.di.firstOrNull()?.let { d -> "«$d»" } ?: "", R.drawable.i_guia, (it.alias + it.di).joinToString(" "), "Cómo se usa", Destino(GuiaActivity::class.java, "tema" to it.titulo)) } }

    val TODO: List<Opcion> get() = HERRAMIENTAS.filter { it.a.pantalla != BuscarActivity::class.java } + AJUSTES + GUIAS

    // ------------------------------------------------------------ buscar
    private class Lista(val o: Opcion) { val titulo = palabras(o.titulo); val otras = palabras(o.palabras); val nota = palabras(o.nota) }
    private val preparado by lazy { TODO.map { Lista(it) } }
    private val SOBRAN = setOf("de", "del", "la", "el", "los", "las", "un", "una", "mi", "mis", "me", "a", "al", "que", "como", "para", "por", "en", "con", "y", "o", "se", "lo", "su", "tu", "tus", "quiero", "donde", "esta", "hay", "bark", "opcion", "ajuste", "ajustes", "configuracion")
    private fun palabras(t: String) = Texto.plano(t).split(' ', '(', ')', ',').filter { it.isNotEmpty() }
    private fun raiz(p: String) = if (p.length > 4) p.removeSuffix("s").let { if (it.length > 4 && it.endsWith("e")) it.dropLast(1) else it } else p

    private fun vale(p: String, l: Lista): Int {
        val r = raiz(p)
        return when {
            l.titulo.any { raiz(it) == r } -> 12; l.titulo.any { it.startsWith(p) } -> 9
            l.otras.any { raiz(it) == r } -> 8; l.otras.any { it.startsWith(p) } -> 6
            l.nota.any { it.startsWith(p) } -> 3
            p.length > 4 && (l.titulo + l.otras).any { it.length > 3 && Texto.parecido(it, p) >= 0.8 } -> 4
            else -> 0
        }
    }

    /** Lo que más se parece, primero lo que hace cosas, luego ajustes y al final los pasos. [exacto]: solo si todas las palabras caben, y sin los pasos: es para sugerir mientras se le escribe a Bark. */
    fun buscar(que: String, exacto: Boolean = false, tope: Int = 40): List<Opcion> {
        val todas = palabras(que); val p = todas.filter { it !in SOBRAN }.ifEmpty { todas }; if (p.isEmpty() || p.first().length < 2) return emptyList()
        val x = preparado.filter { !exacto || it.o.donde != "Cómo se usa" }.map { l -> val v = p.map { vale(it, l) }; Triple(l.o, v.sum(), v.count { it > 0 }) }.filter { it.third > 0 }
        val completas = x.filter { it.third == p.size }
        val sirven = completas.ifEmpty { if (exacto) emptyList() else x.filter { it.third * 2 >= p.size } }
        return sirven.sortedWith(compareByDescending<Triple<Opcion, Int, Int>> { it.second + if (it.first.donde == "Cómo se usa") -4 * p.size else 0 }.thenBy { it.first.titulo.length }).take(tope).map { it.first }
    }

    /** La pantalla de la que habla cada guía, para abrirla desde los pasos. */
    private val DE_GUIA = mapOf("Poner música" to "Música", "Alarmas y recordatorios" to "Recordatorios", "Notas y pendientes" to "Notas y pendientes", "Enseñarme cosas" to "Mis órdenes", "Enseñarme páginas y nombres" to "Mis órdenes", "Organizar tu día" to "Tu día", "Alarmas con tu sonido" to "Alarmas", "IA externa" to "IA externa", "Tu calendario" to "Conectores", "Tus contactos" to "Conectores", "Conectar servicios" to "Conectores",
        "Abrir y editar documentos" to "Documentos", "Corregir la ortografía" to "Documentos", "Imágenes en un documento" to "Documentos", "Páginas de un PDF" to "Documentos", "Editar un PDF" to "Documentos", "Unir, dividir y proteger un PDF" to "Documentos", "Presentaciones" to "Documentos", "Imagen a PDF" to "Imagen a PDF", "Portadas" to "Portadas", "Leer en voz alta" to "Documentos", "Modo estudio" to "Documentos", "Regresar un documento a como estaba" to "Documentos", "Crear documentos" to "Crear documento",
        "Limpiar el teléfono" to "Limpiar", "Hacer que el teléfono vaya más rápido" to "Limpiar", "Archivos repetidos" to "Archivos repetidos", "Revisar tus apps" to "Revisar mis apps", "Pasar audio a texto" to "Audio a texto", "Grabar una clase o una junta" to "Audio a texto", "Subtítulos para tus videos" to "Subtítulos", "Quitar el fondo y aligerar fotos" to "Fotos",
        "Música del teléfono" to "Música", "Elegir tu reproductor" to "Reproductor preferido", "Audio de un video" to "Audio de un video", "Encontrar cualquier opción" to "Todo")
    fun herramienta(guia: String): Opcion? = if (guia in setOf("Bark encima de otras apps", "Leer un código QR", "Copiar o leer lo que ves", "Abrir páginas")) AJUSTES.first { it.titulo == "Asistente en pantalla" } else DE_GUIA[guia]?.let { t -> HERRAMIENTAS.firstOrNull { it.titulo == t } } ?: when (guia) { "Clima, dólar y noticias" -> AJUSTES.first { it.titulo == "Datos en vivo" }; "Que siempre esté atento" -> AJUSTES.first { it.titulo == "Que no me cierren" }; "Volumen, brillo y silencio", "Abrir y cerrar apps" -> AJUSTES.first { it.titulo == "Permisos opcionales" }; else -> null }
}
