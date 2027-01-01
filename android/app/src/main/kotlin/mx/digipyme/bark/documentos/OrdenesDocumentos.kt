package mx.digipyme.bark.documentos

import android.content.Intent
import mx.digipyme.bark.Centro
import mx.digipyme.bark.cerebro.Arreglos
import mx.digipyme.bark.cerebro.Cerebro.Respuesta
import mx.digipyme.bark.cerebro.Guia
import mx.digipyme.bark.cerebro.Modulo
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Taller
import mx.digipyme.bark.texto.Numeros

/** Qué hay en la mesa de documentos. Aparte de la pantalla, para poder preguntarlo en cada frase sin cargarla. */
object Mesa {
    @Volatile var visible = false
    @Volatile var conDocumento = false
    /** Presentando a pantalla completa: nada de Bark se dibuja encima. */
    @Volatile var presentando = false
}

/**
 * «Cambia la página 6 a la posición 5», «escanea un documento», «hazme una presentación sobre volcanes».
 * Aquí solo se reconoce que la frase es para un documento; qué cambia exactamente lo entiende assets/documentos/js/ordenes.js,
 * que ve el documento abierto y pregunta si algo falta. El resultado es siempre una copia.
 */
object OrdenesDocumentos : Modulo {
    override val nombre = "documentos"

    private const val PAG = "(?:paginas?|hojas?|diapositivas?|laminas?|slides?)"
    private const val DOC = "(?:pdfs?|documentos?|archivos? (?:pdf|de word|de excel|de powerpoint)|words?|excels?|powerpoints?|presentacion(?:es)?|hojas? de calculo|diapositivas)"
    private const val UN = "(?:un|una|unos|unas|el|la|los|las|mi|mis|este|esta|ese|esa|algun|otro|otra|al|del)"
    private const val HAZ = "(?:haz|hazme|hacer|hacerme|crea|creame|crear|genera|generame|generar|escribe|escribeme|redacta|redactame|redactar|prepara|preparame|arma|armame|elabora|elaborame|necesito|quiero|ayudame a hacer|ayudame con|ayudame a crear|diseña|diseñame)"
    private const val NUM = "(?:\\d+|primera|segunda|tercera|cuarta|quinta|sexta|septima|octava|novena|decima|penultima|ultima|esta)"

    private val ESCANEA = Regex("(?:(?:quiero |ayudame a )?(?:escanea|escaneame|escanear|digitaliza|digitalizar)(?: (?:$UN |unas |mis )?(?:documentos?|hojas?|papel(?:es)?|recibos?|tareas?|apuntes|paginas?|contratos?|facturas?|tickets?|algo|identificacion|libretas?|cuadernos?))?(?: (?:con la camara|a pdf|en pdf|y (?:hazl[oa]|pasal[oa]|conviertel[oa]) (?:a |en )?pdf))?|abre (?:el )?escaner(?: de documentos)?|(?:toma(?:le)?|saca(?:le)?) (?:una )?foto a? ?$UN? ?(?:documento|hoja|papel|recibo|tarea|apuntes) (?:y )?(?:hazl[oa]|pasal[oa]|conviertel[oa]|ponl[oa]) (?:a |en )?pdf|(?:copia|saca|lee|reconoce|extrae) el texto de (?:una|la|esta) (?:foto|hoja|imagen))")
    private val FOTOS = Regex("(?:convierte|convertir|pasa|pasar|haz|junta|mete|pon|une) (?:$UN )?(?:fotos?|imagen(?:es)?)(?: de (?:mi |la )?galeria)? (?:a|en) (?:$UN )?pdf|(?:$HAZ) (?:un )?pdf (?:con|de) (?:mis |unas |las |varias |algunas )?(?:fotos|imagenes)|fotos a pdf")
    private const val PAPEL = "(?:libretas?|cuadernos?|apuntes|hojas?|tareas?|pizarron(?:es)?|documentos?|recibos?|papel(?:es)?)"
    /** «Imagen a pdf», «mejora la foto de mi libreta», «recorta la foto de una hoja». Sin nombrar un papel, una foto cualquiera es de la herramienta Fotos. */
    private val IMAGEN_PDF = Regex("(?:(?:abre|abreme|usa|quiero|muestrame) (?:$UN )?(?:herramienta (?:de |para )?)?)?(?:pasar |convertir |hacer )?(?:imagen(?:es)?|fotos?) (?:a|en) pdf|(?:mejora|mejorame|mejorar|arregla|limpia|aclara|blanquea|aplana|aplanar|endereza|recorta|recortame|recortar)(?:le)? (?:$UN )?(?:(?:fotos?|imagen(?:es)?) )(?:que (?:le )?tome )?(?:de(?:l)?|a) (?:$UN )?$PAPEL|(?:aplana|blanquea|endereza|ponle fondo blanco a) (?:$UN )?$PAPEL|(?:pon|deja)(?:le|me)? (?:en blanco |blanca |blanco )(?:$UN )?(?:foto de (?:$UN )?)?$PAPEL|(?:pasa|convierte|haz)(?:me)? (?:$UN )?(?:apuntes|libreta|cuaderno) (?:a|en) pdf")
    private val UNIR = Regex("(?:une|unir|junta|juntar|combina|combinar|fusiona|fusionar|mezcla|pega)(?:me)? (?:(?:$UN|varios|\\d+) )?(?:pdfs?|archivos pdf|documentos pdf)(?: en (?:un solo|uno|uno solo)(?: (?:pdf|archivo))?)?")
    private val PLANTILLAS = Regex("(?:abre|abreme|muestra|muestrame|enseñame|ver|dame|quiero|tienes) (?:$UN )?plantillas?(?: de (?:documentos?|presentacion(?:es)?|reportes?))?|plantillas de documentos")
    private val INICIO = Regex("(?:abre|abreme|muestra|muestrame|ve a|entra a) (?:mis documentos|(?:el )?editor(?: de (?:documentos|pdf|texto|word))?|(?:la |las )?herramientas? de (?:documentos|pdf)|documentos de bark)|(?:quiero )?(?:editar|modificar) (?:documentos|archivos)|editor de (?:documentos|pdf)|mis documentos")
    private val ABRE = Regex("(?:abre|abreme|abrir|edita|editame|editar|modifica|modificar|quiero editar|quiero abrir|quiero modificar|muestra|muestrame|lee|leer|corrige|ver) (un|una|el|la|mi|este|ese|otro|otra) (pdf|documento|archivo|word|excel|powerpoint|presentacion|hoja de calculo|archivo de (?:word|excel|powerpoint|texto)|documento de (?:word|excel|texto))(?: (?:que se llama|llamad[oa]|de nombre|con el nombre|con nombre|de|del|sobre))?(?: (.+))?")
    private val ABRE_RUTA = Regex("(?:abre|abreme|edita|editar|modifica|muestra|lee) (?:(?:el|la|este) )?(?:(?:archivo|pdf|documento) )?(?:(?:de|en) (?:la ruta )?)?(/?[^/]+(?:/[^/]+)+)")

    private val LEE = Regex("(?:lee|leeme|leer|escuchar|quiero escuchar|quiero oir)(?: en voz alta)? (?:el|la|este|esta|mi|un|una|otro) (?:pdf|documento|archivo|word|presentacion|texto|libro)(?: (?:(?:que se llama|llamad[oa]|de nombre|de|del|sobre) )?((?!en voz alta).+?))?(?: en voz alta)?")
    private val PORTADAS = Regex("(?:(?:abre|abreme|muestra|muestrame|ver|dame|quiero|edita|editar|crea|creame|haz|hazme|guarda|borra|disena|diseñame|diseña)(?:me)? )?(?:(?:mis|las|una|la|mi|otra|nuevas?) )*(?:portadas?|plantillas? de portadas?|modelos? de portadas?)(?: (?:nueva|guardadas?|de documentos?|para (?:un |mi |mis )?(?:trabajos?|tareas?|documentos?)))?")

    private const val SOBRE = "(?:sobre|acerca de|de|del|que hable de|que hable sobre|que trate de|que trate sobre|para|con el tema|del tema|con|en)"
    private val CREA = Regex("$HAZ (?:un|una|el|la|mi|otro|otra) (?:(?:nuevo|nueva|buen|buena) )?(documento|word|archivo de word|pdf|presentacion|powerpoint|exposicion|diapositivas|excel|hoja de calculo|tabla de excel|archivo de excel|reporte|informe|ensayo|trabajo|tarea|investigacion|propuesta|carta|oficio|acta|minuta|plan de trabajo|cotizacion|presupuesto|control de gastos|monografia|resumen ejecutivo|folleto)(?: (?:muy )?(?:modern[oa]|bonit[oa]|profesional|formal|nuev[oa]|elegante|en blanco|larg[oa]|cort[oa]|complet[oa]|escolar))*(?: (?:en|de) (word|powerpoint|excel|pdf))?(?: $SOBRE (.+))?")
    private val CREA_DIAPOS = Regex("$HAZ (?:unas |las |\\d+ |algunas )?(?:diapositivas|laminas)(?: $SOBRE (.+))?")
    private val HOJA = setOf("excel", "hoja de calculo", "tabla de excel", "archivo de excel", "cotizacion", "presupuesto", "control de gastos"); private val DIAS = setOf("presentacion", "powerpoint", "exposicion", "diapositivas")
    /** Estas palabras solas pueden ser otra cosa («necesito una tarea», «quiero el plan»): solo con el tema dicho. */
    private val CON_TEMA = setOf("trabajo", "tarea", "investigacion", "propuesta", "acta", "carta", "folleto", "exposicion", "resumen ejecutivo", "plan de trabajo", "presupuesto", "minuta", "oficio")

    /** «…del pdf contrato», «…en el archivo descargas/tarea». Lo demás es la orden. */
    private val CUAL = Regex("(.+?) (?:del?|en|al?|en el|en la) (?:(?:el |la |mi |este )?(?:pdf|documento|archivo|word|excel|presentacion)) (?:(?:que se llama|llamad[oa]|de nombre|de) )?((?!a |al |en |por |con |que |y ).+)")
    private val EN_CUAL = Regex("(?:en|del?|a|al) (?:(?:el |la |mi )?(?:pdf|documento|archivo|word|excel|presentacion)) (?:(?:que se llama|llamad[oa]|de nombre) )?(.+?) ((?:cambia|mueve|pasa|pon|borra|elimina|quita|gira|rota|duplica|extrae|saca|divide|comprime|numera|une|agrega|reemplaza|busca|intercambia|deja|invierte)\\b.+)")
    private val CON_RUTA = Regex("(.+?) (?:del?|en|al?) (?:(?:el |la )?(?:archivo|pdf|documento) )?(?:(?:en |de )?la ruta )?((?:/|[\\w .()-]+/)[^/]+(?:/[^/]+)*)")

    /** Se entiende sin nada más, aunque no haya un documento a la vista: pregunta cuál. */
    private val CLARA = Regex(listOf(
        "(?:cambia|mueve|pasa|pon|manda|lleva|coloca|acomoda|borra|elimina|quita|gira|rota|voltea|endereza|duplica|copia|extrae|saca|separa|intercambia|deja|conserva|recorre|traslada|repite)(?:me|le|la|las|lo)? (?:(?:solo|solamente|la|las|el|los|de|del|a|al|y|e|con|por|en|hasta|desde|posicion|lugar|numero|numeros|principio|final|inicio|derecha|izquierda|cabeza|antes|despues|que|orden|primeras?|ultimas?|en blanco|grados|x|una?) |$NUM |$PAG |, )*$PAG(?: .*)?",
        "(?:agrega|añade|inserta|pon|mete)(?:le|me)? (?:una|otra|\\d+) (?:nueva )?(?:diapositivas?|hojas? en blanco|paginas? en blanco)(?: .*)?",
        "(?:comprime|comprimir|reduce|achica|aligera|divide|dividir|parte|separa|numera|firma|firmar|protege|bloquea|desbloquea|imprime|imprimir|rellena|llena|resume|resumeme|traduce|corrige|convierte|pasa|presenta|gira|voltea|cifra)(?:me|le|lo)? (?:$UN )(?:$DOC)(?: .*)?",
        "(?:pon(?:le)?|agrega(?:le)?|quita(?:le)?|cambia(?:le)?) (?:la |una )?(?:contraseña|clave|marca de agua|firma|numeracion)(?: .*)? $DOC(?: .*)?|(?:numera|enumera|invierte)(?: el orden de)? las $PAG|(?:baja(?:le)?|reduce(?:le)?) (?:el )?(?:peso|tamaño) (?:al?|del?|de un) $DOC",
        "(?:como se (?:ve|veria)|ver como se (?:ve|veria)|muestrame como se ve) (?:$UN )?(?:$DOC )?(?:ya )?(?:impres[oa]|presentada)(?: $UN $DOC)?",
        "(?:abre |pon )?(?:el )?modo (?:de )?estudio|(?:ayudame a |quiero )?estudiar (?:con )?$UN $DOC|(?:lee|leeme|leer) en voz alta|(?:ver |muestrame )?(?:las )?versiones anteriores|historial de versiones|(?:hazme|haz|dame|creame) (?:unas |un |una )?(?:tarjetas de estudio|preguntas|examen|cuestionario)(?: (?:de|con|sobre) $UN $DOC)|(?:pon(?:le)?|agrega(?:le)?|cambia(?:le)?|quita(?:le)?) (?:una |la |otra )?portada(?: .+)? (?:al?|del?|en) ?$UN? $DOC|(?:ver |muestrame )?(?:las )?versiones (?:anteriores )?(?:de|del) ?$UN? $DOC",
        "(?:revisa|corrige|checa)(?:me|le)? (?:la |las )?(?:ortografia|faltas(?: de ortografia)?|redaccion|errores)(?: (?:del?|en|al?) $UN? ?$DOC)?(?: con (?:la )?(?:ia|gemini))?|(?:busca|encuentra)(?:me)? (?:(?:las|los|si hay) )?(?:faltas(?: de ortografia)?|errores(?: de (?:ortografia|redaccion))?)(?: (?:en|del?) $UN? ?$DOC)?(?: con (?:la )?(?:ia|gemini))?|(?:abre |pasa )?(?:el )?(?:corrector|autocorrector)(?: de ortografia)?",
    ).joinToString("|") { "(?:$it)" })
    /** Con el documento a la vista basta con mucho menos: «la 6 a la 5», «más grande», «deshaz». */
    private val A_LA_VISTA = Regex(listOf(
        "(?:cambia|mueve|pasa|pon|manda|lleva|borra|elimina|quita|gira|rota|voltea|duplica|extrae|intercambia|deja)(?:me|le|la|las|lo)? (?:(?:solo|la|las|de|del) )*(?:$NUM)(?: .*)?", "(?:deshaz|deshacer|deshazlo|deshaz eso|rehaz|regresa el cambio|dejalo como estaba|como estaba|me equivoque)(?: .*)?",
        "(?:guarda|guardar|guardalo|guardala|guarda (?:una copia|los cambios|el documento|el archivo)|comparte|compartelo|compartela|imprime|imprimelo|imprimela|imprimir|presenta|presentar|presentala|pantalla completa|firmar|firmalo|comprimelo|comprime|numeralas|dividelo|protegelo|ponle contraseña|quitale la contraseña|resume|resumelo|resumela|corrigelo|traducelo|vista previa|llena el formulario|invierte el orden|une otro|copia el texto|cuantas (?:paginas|hojas|diapositivas) (?:tiene|son|hay)|que hay en [a-z]{1,2}\\d+)(?: .*)?",
        ".*\\b(?:letra|letras|negritas?|cursivas?|subrayad[oa]|subrayalo|fuente|interlineado|justifica(?:do|lo)?|margen(?:es)?|parrafos?|titulos?|encabezado|tabla|filas?|columnas?|celdas?|formula|viñetas|sangria|renglon(?:es)?|marca de agua|contraseña|arial|calibri|times)\\b.*",
        "(?:leelo|leela|leemelo|leemela|lee|leeme|lee en voz alta|leeme en voz alta|en voz alta|lee desde aqui|lee todo|para de leer|deja de leer|ya no leas|estudiar|quiero estudiar|repasar|ayudame a estudiar|tarjetas|preguntame|quiz|(?:ver )?(?:el )?historial(?: de versiones)?|(?:ver |muestrame )?(?:las )?versiones(?: anteriores)?|como estaba (?:antes|ayer|al abrirlo))", "(?:hazme|haz|dame|creame|quiero)(?: (?:un|una|unas))? (?:tarjetas|preguntas|examen|cuestionario|quiz|guia de estudio)(?: .*)?", "(?:.* )?portadas?(?: .*)?",
        "(?:agrega|inserta|pon|pega|mete|añade)(?:me|le|la|lo)?(?: (?:$UN )?(?:imagen|foto|captura|logo|texto|tabla|fecha|hoja nueva|cuadro de texto).*)?", "(?:revisa|corrige|busca errores|busca faltas).*", "(?:cambia|reemplaza|sustituye|corrige) .+ (?:por|con) .+", "(?:busca|encuentra) (?:la palabra |el texto |donde dice )?.+", "(?:suma|promedia|promedio|total|maximo|minimo|ordena)\\b.*", "(?:pon|escribe) .+ en [a-z]{1,2}\\d+", "(?:pasal[oa]|conviertel[oa]|hazl[oa]|exportal[oa]|guardal[oa]) (?:a|en|como) (?:pdf|word|excel|texto|powerpoint)", "(?:centra|centralo|centrado|alinea|alinealo|hazlo mas (?:grande|chico|pequeño|ligero)|mas (?:grande|chico)|ponl[oa] (?:en|a) .+)(?: .*)?",
    ).joinToString("|") { "(?:$it)" })
    /** Aunque haya un documento abierto, esto le habla al teléfono. */
    private val DEL_TELEFONO = Regex(".*\\b(?:volumen|brillo|linterna|alarmas?|temporizador|recordatorio|musica|cancion(?:es)?|spotify|youtube|whatsapp|notificaciones|google|internet|clima|wifi|bluetooth|bark|chrome|maps)\\b.*|(?:pon|sube|baja) (?:el |la )?(?:telefono|celular|musica|cancion|alarma).*")

    private fun p(accion: String, vararg d: Pair<String, String?>) = Orden.Propia(nombre, accion, d.mapNotNull { (k, v) -> v?.trim()?.takeIf { it.isNotEmpty() }?.let { k to it } }.toMap(), completa = accion != "orden" && accion != "crear")

    /** Lo que se dice mientras se presenta: «siguiente», «regresa», «ponme el puntero», «termina la presentación». */
    private val PRESENTANDO = Regex("(?:pasa(?:le)? |ve |vamos |cambia )?(?:a )?(?:la |el )?(?:siguiente|sigue|adelante|avanza|otra|proxima|anterior|atras|regresa(?:te|le)?|retrocede|de atras)(?: (?:diapositiva|pagina|hoja|lamina|slide))?|(?:sal|salir|salte|termina|terminar|cierra|deja|quita|acaba)(?: (?:de )?(?:la |el )?(?:presentacion|presentar|pantalla completa|modo presentar))?|(?:pon(?:me)?|usa|quiero|dame|saca)?(?: ?(?:el|la|un))? ?(?:puntero|laser|pluma|lapiz|marcador)(?: rojo)?|(?:pon la )?pantalla (?:en )?negr[ao]|borra (?:todo|lo escrito|las rayas|los dibujos)")

    override fun entender(t: String): Orden? {
        if (t.length > 240) return null
        if (Mesa.presentando && PRESENTANDO.matches(t)) return p("orden", "texto" to t)
        if (ESCANEA.matches(t)) return p("escanear"); if (IMAGEN_PDF.matches(t)) return p("imagenpdf"); if (FOTOS.matches(t)) return p("fotos"); if (PLANTILLAS.matches(t)) return p("plantillas"); if (UNIR.matches(t) && !(Mesa.visible && Mesa.conDocumento)) return p("unir"); if (INICIO.matches(t)) return p("inicio")
        val aLaVista = Mesa.visible && Mesa.conDocumento
        if (!aLaVista && PORTADAS.matches(t)) return p("portadas")
        LEE.matchEntire(t)?.let { return p("orden", "texto" to "lee en voz alta", "buscar" to it.groupValues[1]) }
        ABRE_RUTA.matchEntire(t)?.let { return p("abrir", "buscar" to it.groupValues[1]) }
        crear(t)?.let { return it }
        ABRE.matchEntire(t)?.let { m -> val (art, que, cual) = m.destructured; val c = cual.takeUnless { it in setOf("nuevo", "nueva", "mio", "por favor", "aqui") }; if (art == "este" && Mesa.visible) return null; return if (que == "presentacion" && c == null && Mesa.visible) p("orden", "texto" to "presentar") else p("abrir", "buscar" to c) }
        val aqui = Mesa.visible && Mesa.conDocumento && !DEL_TELEFONO.matches(t)
        EN_CUAL.matchEntire(t)?.let { m -> if (CLARA.matches(m.groupValues[2])) return p("orden", "texto" to m.groupValues[2], "buscar" to m.groupValues[1]) }
        if ('/' in t) CON_RUTA.matchEntire(t)?.let { m -> if (CLARA.matches(m.groupValues[1])) return p("orden", "texto" to m.groupValues[1], "buscar" to m.groupValues[2]) }
        CUAL.matchEntire(t)?.let { m -> if (CLARA.matches(m.groupValues[1])) return p("orden", "texto" to m.groupValues[1], "buscar" to m.groupValues[2]) }
        return if (CLARA.matches(t) || aqui && A_LA_VISTA.matches(t)) p("orden", "texto" to t) else null
    }
    private fun crear(t: String): Orden? {
        CREA_DIAPOS.matchEntire(t)?.let { return falta(it.groupValues[1], "pptx", "la presentación", "hazme una presentacion sobre ") }
        val m = CREA.matchEntire(t) ?: return null; val (que, formato, tema) = m.destructured; if (tema.isEmpty() && que in CON_TEMA) return null; if ("en blanco" in t && tema.isEmpty()) return p("plantillas")
        val f = when { formato == "powerpoint" || que in DIAS -> "pptx"; formato == "excel" || que in HOJA -> "xlsx"; formato == "pdf" || que == "pdf" -> "pdf"; else -> "docx" }; val clase = que.takeIf { it in setOf("carta", "acta", "minuta", "cotizacion", "propuesta", "ensayo", "reporte", "informe", "plan de trabajo", "control de gastos", "presupuesto") }
        return falta(tema, f, "el $que".replace("el presentacion", "la presentación"), t.removeSuffix(" sobre") + " sobre ", clase)
    }
    private fun falta(tema: String, f: String, que: String, sigue: String, clase: String? = null): Orden = if (tema.isBlank()) Orden.Preguntar("¿Sobre qué tema?", sigue) else p("crear", "tema" to tema, "formato" to f, "clase" to clase).also { que.length }

    override val ejemplos = listOf("revisa la ortografía", "busca errores en el documento", "cambia la página 6 a la posición 5", "elimina la página 3 del pdf", "gira la página 2", "divide un pdf", "comprime un pdf", "ponle contraseña a un pdf", "une varios pdf", "escanea un documento", "convierte mis fotos a pdf", "imagen a pdf", "mejora la foto de mi libreta", "abre un documento", "abre el pdf NOMBRE", "abre mis documentos", "hazme un documento sobre TEMA", "hazme una presentación sobre TEMA", "hazme un excel de TEMA", "abre plantillas de documentos", "abre mis portadas", "léeme el pdf NOMBRE", "modo estudio", "cómo se ve impreso el documento", "elimina la página 3 del pdf NOMBRE")

    override val guias = listOf(
        Guia("Abrir y editar documentos", listOf("documentos", "documento", "word", "excel", "editar documentos", "editar un documento", "abrir documentos", "editor", "editor de documentos", "tamaño de letra", "archivos de word"),
            listOf("En WhatsApp, Drive o tu gestor toca el archivo y elige Bark en «Abrir con».", "También di «abre un documento» o «abre el PDF» y su nombre.", "Se abre a pantalla completa, solo para verlo. Un toque enseña u oculta los botones, y dos toques acercan.", "Toca el lápiz para editar: ahí salen las barras, y tocas cualquier texto para cambiarlo. Con «Ver» regresas.", "Al guardar hago una copia en Documentos › Bark. El original no cambia, salvo que tú lo pidas."),
            listOf("abre un documento", "abre mis documentos", "cómo se ve impreso el documento", "abre el PDF contrato"), "abre mis documentos"),
        Guia("Corregir la ortografía", listOf("ortografia", "corrector", "autocorrector", "faltas de ortografia", "corregir ortografia", "buscar errores"),
            listOf("Toca el lápiz y luego «Ortografía», o di «revisa la ortografía».", "Te enseño una falta a la vez: toca la opción correcta, ignórala o agrégala a tus palabras.", "Las faltas salen subrayadas en rojo. Toca una para ver cómo va.", "Para redacción y datos que no cuadran di «busca errores en el documento». Eso usa tu IA y te aviso antes de mandar el texto."),
            listOf("revisa la ortografía", "busca errores en el documento"), "revisa la ortografía"),
        Guia("Imágenes en un documento", listOf("imagenes", "insertar imagenes", "agregar una imagen", "mover imagenes", "recortar imagenes", "pegar imagenes"),
            listOf("Toca el lápiz, luego «Agregar», y elige la imagen de tu galería, de la cámara o la que copiaste.", "Toca la imagen para hacerla más grande, recortarla, girarla o cambiarla.", "En Word toca «Mover libre» y arrástrala por la hoja. Con «Texto» eliges si va a los lados, encima o detrás.", "En un PDF también: toca cualquier foto, incluso las que ya traía, y arrástrala."),
            listOf("abre un documento")),
        Guia("Editar un PDF", listOf("editar pdf", "editar un pdf", "modificar un pdf", "cambiar el texto de un pdf", "mover una imagen de un pdf", "escribir en un pdf", "corregir un pdf"),
            listOf("Abre el PDF, toca el lápiz y luego un párrafo, una foto o un dibujo: se pone un marco azul.", "Arrástralo para moverlo. Con las esquinas cambias el tamaño, y con el círculo de arriba lo giras.", "Toca otra vez un párrafo para escribir. Se acomoda solo, y si ya no cabe te ofrezco bajar lo que sigue.", "Toca un hueco para escribir o poner una foto ahí.", "Si la hoja es una foto o un escaneo, reconozco su texto solo: toca un párrafo y cámbialo, con su letra, tamaño y color."),
            listOf("abre un documento", "abre el PDF contrato"), "abre un documento"),
        Guia("Páginas de un PDF", listOf("pdf", "paginas de un pdf", "paginas", "mover paginas", "cambiar paginas", "borrar paginas", "ordenar paginas", "girar paginas", "acomodar paginas"),
            listOf("Abre el PDF y di qué hago, por ejemplo «cambia la página 6 a la posición 5».", "Si no hay un PDF abierto te pregunto cuál. También puedes decir su nombre o su ruta.", "A mano: toca el lápiz, entra a «Páginas», mantén presionada una hoja y arrástrala.", "Ves el resultado en una copia. Si no era eso, di «deshaz»."),
            listOf("cambia la página 6 a la posición 5", "elimina la página 3", "gira la página 2", "borra de la página 4 a la 7", "extrae las páginas 2 a 4", "elimina la página 3 del PDF contrato"), "elimina la página 3"),
        Guia("Unir, dividir y proteger un PDF", listOf("unir pdf", "dividir pdf", "comprimir pdf", "comprimir", "contraseña de un pdf", "poner contraseña", "proteger pdf", "unir archivos", "juntar pdf"),
            listOf("Di «une varios PDF» y elígelos en el orden en que van.", "Para dividir di «divide un PDF» y te pregunto cómo.", "Comprimir baja la calidad de las fotos, no la del texto.", "Si le pones contraseña, apúntala: sin ella nadie lo abre, ni yo."),
            listOf("une varios PDF", "divide un PDF", "comprime un PDF", "ponle contraseña a un PDF"), "une varios PDF"),
        Guia("Presentaciones", listOf("presentacion", "powerpoint", "diapositivas", "editar presentaciones"),
            listOf("Abre el PowerPoint y desliza para verlo. Con el lápiz cambias textos y mueves imágenes.", "En «Ordenar» arrastras, duplicas o borras diapositivas.", "Toca «Presentar» para verla en pantalla completa."),
            listOf("abre una presentación", "mueve la diapositiva 3 a la 1", "hazme una presentación sobre volcanes"), "abre una presentación"),
        Guia("Presentar", listOf("presentar", "modo presentar", "presentar un pdf", "puntero", "puntero rojo", "presentar diapositivas", "pasar diapositivas"),
            listOf("Abre una presentación o un PDF y toca «Presentar». Se oculta todo lo demás.", "Toca el lado derecho o desliza a la izquierda para avanzar. Al revés, para regresar.", "Deja el dedo presionado y sale el menú: puntero rojo, pluma, marcador, borrador y notas.", "Con dos dedos acercas. Lo que escribes no cambia tu archivo.", "Para salir usa el gesto de atrás. También puedes decir «siguiente» o «regresa»."),
            listOf("abre una presentación"), "abre una presentación"),
        Guia("Imagen a PDF", listOf("imagen a pdf", "escanear", "escaner", "escanear un documento", "escanear hojas", "foto a pdf", "fotos a pdf", "mejorar una foto de una hoja", "recortar una hoja", "aplanar una hoja", "copiar texto de una foto", "digitalizar"),
            listOf("Di «imagen a PDF» y elige varias fotos, o tómalas ahí. También puedes compartirlas a Bark desde tu galería.", "Busco las orillas de cada hoja y la aplano. Si una sale en amarillo, toca «Recortar» y acomoda las esquinas.", "En «Filtros» eliges cómo queda: Documento, Libreta blanca, Sin cuadrícula, Gris y más. Deja el dedo en la hoja para ver cómo era.", "Con «Ordenar» las cambias de lugar, y con «Copiar texto» leo lo que dicen, sin internet.", "Toca «Hacer PDF». Todo pasa en tu teléfono, y tus fotos originales no cambian."),
            listOf("imagen a PDF", "escanea un documento", "convierte mis fotos a PDF", "mejora la foto de mi libreta"), "imagen a PDF"),
        Guia("Portadas", listOf("portadas", "portada", "hacer una portada", "crear una portada", "guardar portadas", "modelos de portada"),
            listOf("Di «abre mis portadas». Hay diseños listos y los tuyos.", "Toca una, llena materia, título y lo que pida, y queda como primera hoja.", "Para hacer la tuya toca «Crear portada»: de un trabajo que ya tengas, de un diseño o en blanco.", "Lo que cambia cada vez va entre llaves, como {Materia}. Recuerdo tus datos en el teléfono.", "En los tres puntos de cada una la editas, le pones etiquetas o la borras."),
            listOf("abre mis portadas", "ponle una portada al documento"), "abre mis portadas"),
        Guia("Leer en voz alta", listOf("leer en voz alta", "leer documentos", "escuchar documentos", "escuchar un pdf"),
            listOf("Con el documento abierto di «lee en voz alta».", "Voy marcando lo que leo. Puedes pausar, regresar o saltar un párrafo.", "También di «léeme el PDF» y su nombre."), listOf("lee en voz alta", "léeme el PDF contrato"), "lee en voz alta"),
        Guia("Modo estudio", listOf("modo estudio", "estudiar", "tarjetas de estudio", "preguntas de examen", "estudiar con un pdf"),
            listOf("Abre tus apuntes y di «modo estudio».", "Tu IA saca un resumen, tarjetas y preguntas. Te aviso antes de mandarle el texto.", "Las tarjetas que no te sepas vuelven a salir hasta que te las sepas.", "Puedes guardar todo en un Word."), listOf("modo estudio", "abre el PDF apuntes"), "modo estudio"),
        Guia("Regresar un documento a como estaba", listOf("versiones", "versiones anteriores", "historial de versiones", "recuperar un documento", "regresar un documento"),
            listOf("Cada vez que guardas sobre un archivo, guardo cómo estaba antes.", "Con el documento abierto di «ver versiones anteriores» y toca una para verla.", "Si te gusta esa, guárdala. Si no, toca «Deshacer».", "Se quedan 30 días en tu teléfono."), listOf("ver versiones anteriores")),
        Guia("Crear documentos", listOf("crear documentos", "crear un documento", "hacer un documento", "generar documentos", "plantillas", "hacer una presentacion", "crear presentaciones", "crear una presentacion"),
            listOf("Di qué quieres y de qué tema, como «hazme una presentación sobre volcanes».", "Con tu IA conectada lo escribe completo. Sin ella uso Wikipedia o una plantilla para llenar.", "Revisa lo que dice antes de entregarlo: la IA se puede equivocar.", "Todo queda editable: cambia textos, colores y orden."),
            listOf("hazme un documento sobre el agua", "hazme una presentación sobre volcanes", "hazme un excel de gastos", "abre plantillas de documentos"), "hazme una presentación sobre volcanes"),
    )

    private val DICE = mapOf("inicio" to "Aquí están tus documentos.", "abrir" to "Elige el documento.", "buscar" to "Lo busco y lo abro.", "escanear" to "Toma la foto de la hoja.", "fotos" to "Elige las fotos.", "imagenpdf" to "Elige las fotos.", "unir" to "Elige los PDF en el orden en que van.", "plantillas" to "Elige una plantilla.", "portadas" to "Elige una portada.", "leer" to "Te lo leo.", "crear" to "Revisa los detalles y lo hago.", "orden" to "Va. Revisa el resultado en la pantalla.", "cual" to "¿En qué documento? Elígelo y lo hago.")
    override val frases = DICE.values.toList() + listOf("Listo. Es una copia, el original no cambió.", "No te entendí bien. Elige una opción en la pantalla.", "Listo.", "Te falta decirme la contraseña.", "Deshice el último cambio.")

    override fun hacer(taller: Taller, o: Orden.Propia): Respuesta {
        val i = Intent(taller.ctx, DocumentosActivity::class.java); val busca = o["buscar"]
        val dice = when (o.accion) {
            "orden" -> { i.putExtra("orden", comoLoDijo(o["texto"])); if (busca.isNotEmpty()) { i.putExtra("buscar", busca); "buscar" } else if (Mesa.conDocumento && o["texto"].startsWith("lee")) "leer" else if (Mesa.conDocumento) "orden" else "cual" }
            "abrir" -> if (busca.isNotEmpty()) { i.putExtra("buscar", busca); "buscar" } else { i.putExtra("ver", "escoger"); "abrir" }
            "crear" -> { i.putExtra("ver", "crear").putExtra("tema", comoLoDijo(o["tema"])).putExtra("formato", o["formato"]).putExtra("clase", o["clase"]); "crear" }
            else -> { i.putExtra("ver", o.accion); o.accion }
        }
        return Respuesta(taller.abrir(i, "tus documentos", DICE[dice]!!))
    }

    /** La orden llega en minúsculas. Si está en lo último que dijo, usa sus palabras tal cual: importa en «cambia Juan por Andrés». */
    private fun comoLoDijo(t: String): String {
        val dicho = Centro.dijiste.trim().trimEnd('.', '?', '!'); val w = dicho.split(Regex("\\s+")); val largo = t.split(' ').size; val x = Numeros.aCifras(Arreglos.limpiar(t))
        for (desde in w.indices) for (hasta in w.size downTo maxOf(desde + 1, desde + largo - 2)) { val s = w.subList(desde, hasta).joinToString(" "); if (Numeros.aCifras(Arreglos.limpiar(s)) == x) return s.trim(',', ' ') }
        return t
    }
}
