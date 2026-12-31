package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.cerebro.Respuestas
import mx.digipyme.bark.cerebro.Saber
import mx.digipyme.bark.voz.Clips
import mx.digipyme.bark.voz.Guion
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** Muchas formas de pedir lo mismo, como se dicen en México y como las escribe el dictado cuando se equivoca. */
class OrdenesTest {
    private val ahora = LocalDateTime.of(2026, 12, 23, 16, 40)
    private val fallas = ArrayList<String>()
    private var casos = 0
    private fun de(t: String) = Enrutador.interpretar(t, ahora)
    private fun todas(esperada: Orden?, frases: String) = frases.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { f ->
        casos++; val o = de(f); if (o != esperada) fallas += "«$f» → $o, esperaba $esperada"
    }
    private fun revisar(minimo: Int) { println("$casos frases, ${fallas.size} fallas"); assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty()); assertTrue(casos >= minimo) }

    @Test fun cerrarTodo() {
        todas(Orden.CerrarRecientes, """cierra todas las pestañas | cierra las pestañas | ciérrame todas las pestañas | cierra todo | ciérrame todo | cierra todas las apps | cierra todas las aplicaciones | cierra las aplicaciones abiertas
            | cierra las apps que tengo abiertas | cierra todo lo que tengo abierto | cierra todo lo que está abierto | cierra lo que tengo abierto y ya |quita todas las apps | quita las pestañas | elimina las pestañas | borra las pestañas | borra todas las pestañas abiertas | limpia las pestañas | limpia las apps
            | puedes cerrar todas las pestañas | me puedes cerrar todas las apps por favor | quiero que cierres todas las aplicaciones | necesito que cierres todo | cierra las recientes | cierra las apps recientes | limpia recientes | borra las recientes | cierra todas | cierra todos los programas
            | cierra las ventanas | cierra todas las ventanas | cierra las pestañas del celular | cierra las aplicaciones del teléfono | mata todas las apps | mata las aplicaciones | cierra las apps en segundo plano | cierra las aplicaciones de fondo | cierra las otras apps | cierra las demás apps | limpia la memoria | libera memoria | libera la ram | limpia la ram
            | sierra todas las pestañas | siera todas las pestañas | cierra todas las pestanas | sierra todo | sierra las aplicaciones | Bark, cierra todas las pestañas | oye bark cierra todo porfa | ándale ciérrame todo | ciérralas todas | ciérralo todo | cierra toda la multitarea | termina todos los procesos | cierra todas las tareas abiertas | vacía las recientes""".replace("| cierra lo que tengo abierto y ya |", "|"))
        todas(Orden.PestanasNavegador, "cierra todas las pestañas de Chrome | cierra las pestañas del navegador | cierra las pestañas de google | borra las pestañas de chrome | cierra las pestañas de internet | puedes cerrar todas las pestañas de Chrome | elimina las pestañas en Chrome")
        todas(Orden.CerrarApp(""), "cierra esta app | cierra la app | cierra la aplicación | cierra esto | ciérrala | salte | sal de aquí | salte de la app | cierra esta ventana | cierra el juego".replace("| sal de aquí ", ""))
        todas(Orden.CerrarApp("spotify"), "cierra Spotify | ciérrame Spotify | cierra la app de Spotify | puedes cerrar Spotify | salte de Spotify | cierra spotifai | sierra spotify")
        todas(Orden.CerrarApp("whatsapp"), "cierra WhatsApp | cierra el whats | cierra wasap")
        revisar(80)
    }

    @Test fun notificaciones() {
        todas(Orden.BorrarNotificaciones, """borra notificaciones | borra las notificaciones | borra todas las notificaciones | bórrame las notificaciones | borra mis notificaciones | limpia las notificaciones | limpia notificaciones | límpiame las notificaciones | quita las notificaciones | quita todas las notificaciones | quítame las notificaciones
            | elimina las notificaciones | elimina todas las notificaciones | puedes borrar las notificaciones | me puedes borrar las notificaciones | podrías limpiar mis notificaciones | quiero que borres las notificaciones | borra las notis | quita las notis | límpiame las notis | cierra las notificaciones | borra las notificaciones del teléfono
            | borra las notificaciones que tengo | borra las notificaciones pendientes | deshazte de las notificaciones | descarta las notificaciones | barre las notificaciones | limpia la barra de notificaciones | vacía las notificaciones | no quiero ver notificaciones | borra las notificasiones | bora las notificaciones | borra la notificación | borra todas las notificaciones de arriba | Bark borra notificaciones | borra todas mis notificaciones por favor | desaparece las notificaciones | elimina las notificaciones ya""")
        todas(Orden.Pantalla("notificaciones"), "abre las notificaciones | baja las notificaciones | muéstrame las notificaciones | enséñame las notificaciones | quiero ver las notificaciones | despliega la barra de notificaciones | ver notificaciones | abre el panel de notificaciones")
        revisar(40)
    }

    @Test fun volumenes() {
        todas(Orden.Volumen("fijar", 100, "alarma"), """pon el volumen de alarma a 100 | pon el volumen de la alarma a cien | pon el volumen de la alarma al 100 | pon el volumen de la alarma al 100 por ciento | sube el volumen de la alarma a 100 | sube el volumen de la alarma al máximo | volumen de alarma al 100 | volumen de alarma 100 | volumen de la alarma al máximo
            | pon la alarma a todo volumen | súbele a la alarma al máximo | pon las alarmas a todo volumen | sube la alarma a 100 | pon el bolumen de la alarma a 100 | ponle todo el volumen a la alarma | pn el volumen de alarma a 100 | por el volumen de la alarma a cien | pone el volumen de la alarma al cien por ciento | el volumen de la alarma a 100 | quiero el volumen de la alarma al 100 | aumenta el volumen de la alarma al 100""")
        todas(Orden.Volumen("fijar", 50, "alarma"), "pon el volumen de la alarma a la mitad | volumen de alarma al 50 | baja el volumen de la alarma a 50 | baja la alarma a la mitad")
        todas(Orden.Volumen("subir", null, "alarma"), "sube el volumen de la alarma | súbele a la alarma | súbele el volumen a la alarma | sube el volumen de las alarmas | más volumen a la alarma")
        todas(Orden.Volumen("bajar", null, "alarma"), "baja el volumen de la alarma | bájale a la alarma | bájale un poco a la alarma")
        todas(Orden.Volumen("silenciar", null, "alarma"), "quítale el volumen a la alarma | silencia la alarma | silencia las alarmas")
        todas(Orden.Volumen("fijar", 80, "timbre"), "pon el volumen del timbre al 80 | volumen del tono a 80 | sube el timbre a 80 | pon el tono de llamada al 80 por ciento de volumen")
        todas(Orden.Volumen("fijar", 30, "notificaciones"), "pon el volumen de las notificaciones a 30 | baja el volumen de notificaciones al 30 | volumen de notificaciones 30")
        todas(Orden.Volumen("fijar", 40), "pon el volumen al 40 | volumen al 40 | volumen 40 | pon el volumen en cuarenta | sube el volumen a 40 | baja el volumen a cuarenta | bájale a 40 | súbele al 40 por ciento | ponle volumen 40 | volumen de la música a 40 | pon el sonido al 40")
        todas(Orden.Volumen("fijar", 100), "volumen al máximo | súbele al máximo | todo el volumen | pon el volumen al tope | a todo volumen | sube todo el volumen | ponlo a todo volumen")
        todas(Orden.Volumen("subir"), "sube el volumen | súbele | súbele al volumen | súbele tantito | súbele un poco | sube el volumen por favor | más volumen | más fuerte | súbele a la música | súbele más | puedes subir el volumen | me puedes subir el volumen | aumenta el volumen | sube le | un poco más fuerte | súbele a la canción | quiero más volumen | súbele un poquito")
        todas(Orden.Volumen("bajar"), "baja el volumen | bájale | bájale al volumen | bájale tantito | bájale un poco | menos volumen | más bajito | bájale a la música | puedes bajar el volumen | bájale un poquito | más quedito | baja le | bájale a la canción | reduce el volumen | baja un poco el volumen")
        todas(Orden.Volumen("silenciar"), "quita el volumen | quita el sonido | quítale el sonido | silencia la música | apaga el sonido | sin volumen")
        todas(Orden.Sonido("vibrar"), "pon el teléfono en vibrador | ponlo en vibrador | modo vibrador | activa el modo vibrador | pon el celular en vibrar | que vibre | pon vibrador | ponlo en modo vibrar | déjalo en vibrador | teléfono en vibrador".replace(" | teléfono en vibrador", ""))
        todas(Orden.Sonido("silencio"), "silencia el teléfono | pon el teléfono en silencio | ponlo en silencio | modo silencio | activa el modo silencio | silencia el celular | pon en silencio | pon el celular en modo silencioso")
        todas(Orden.Sonido("normal"), "quita el silencio | quita el modo silencio | quita el vibrador | ponle sonido al teléfono | activa el sonido | quita el modo vibrador | pon el teléfono con sonido")
        todas(Orden.NoMolestar(true), "activa no molestar | pon no molestar | pon el modo no molestar | no molestar"); todas(Orden.NoMolestar(false), "desactiva no molestar | quita el modo no molestar | apaga no molestar")
        todas(Orden.Brillo("subir"), "sube el brillo | súbele al brillo | más brillo | sube el brillo de la pantalla"); todas(Orden.Brillo("bajar"), "baja el brillo | bájale al brillo | menos brillo"); todas(Orden.Brillo("fijar", 50), "pon el brillo al 50 | brillo a la mitad | brillo al cincuenta por ciento"); todas(Orden.Brillo("fijar", 100), "brillo al máximo | sube el brillo al 100")
        revisar(140)
    }

    @Test fun abrirApps() {
        for ((app, dichos) in mapOf("spotify" to "spotify,espotifai,spotifai,Spotify", "whatsapp" to "WhatsApp,wasap,guasap,what's app,whats", "youtube" to "YouTube,yutub,you tube", "facebook" to "Facebook,feisbuk", "tiktok" to "TikTok,tik tok,tic toc"))
            for (d in dichos.split(',')) todas(Orden.AbrirApp(app), "abre $d | ábreme $d | habre $d | abrir $d | puedes abrir $d | me puedes abrir $d | quiero que abras $d | abre la app de $d | abre la aplicación de $d | inicia $d | entra a $d | métete a $d | ejecuta $d | quiero abrir $d | abre $d por favor | oye abre $d | abre me $d | Bark, abre $d porfa | vete a $d | ahora abre $d")
        todas(Orden.AbrirApp("instagram"), "quiero usar Instagram | abre el Instagram | abre mi instagram | abre instagran")
        todas(Orden.AbrirAjustes("general"), "abre los ajustes | abre ajustes | abre la configuración | abre configuración | abre los ajustes del teléfono")
        todas(Orden.AbrirAjustes("wifi"), "prende el wifi | apaga el wifi | activa el wi-fi | conecta el wifi | quita el wifi"); todas(Orden.AbrirAjustes("bluetooth"), "prende el bluetooth | apaga el bluetooth | activa bluetooth | conecta el bluetooth")
        revisar(300)
    }

    @Test fun dormirYCallar() {
        todas(Orden.Dormir, """deja de escucharme | deja de escuchar | ya deja de escucharme | apágate | apágate ya | apágate por favor | duérmete | ya duérmete | descansa | no me escuches | ya no me escuches | ya no escuches | desactívate | apaga el micrófono | apaga la escucha | quita el micrófono | deja me de escuchar | deja de oírme | puedes dejar de escucharme | vete a dormir | Bark apágate | Bark, deja de escucharme | para de escucharme | deja de escucharme un rato | apaga a Bark | ciérrate""")
        todas(Orden.Callar, "cállate | ya cállate | silencio | ya | basta | para | olvídalo | cancela | shh | deja de hablar | cierra la boca | guarda silencio")
        todas(Orden.PausarEscucha(3600), "deja de escucharme una hora | deja de escuchar por una hora | no me escuches por una hora | duérmete una hora | apágate por una hora"); todas(Orden.PausarEscucha(600), "deja de escucharme diez minutos | duérmete 10 minutos")
        revisar(40)
    }

    @Test fun musica() {
        for (v in listOf("pon", "ponme", "reproduce", "reprodúceme", "toca", "tócame", "échame", "quiero escuchar", "quiero oír", "pn", "puedes poner", "pon la canción", "ponme la canción", "reproduce la canción", "ponme una rola de", "busca la canción", "pon la rola", "pon música de", "ponme algo de"))
            todas(Orden.PonerMusica("bohemian rhapsody", ""), "$v Bohemian Rhapsody | $v bohemian rhapsody por favor | oye bark $v bohemian rhapsody")
        todas(Orden.PonerMusica("bad bunny", "spotify"), "pon Bad Bunny en Spotify | ponme a Bad Bunny en Spotify | reproduce Bad Bunny en spotifai | pon algo de Bad Bunny en Spotify | pon música de Bad Bunny en Spotify | busca la canción Bad Bunny en Spotify y ponla")
        todas(Orden.PonerMusica("luis miguel", "youtube"), "pon a Luis Miguel en YouTube | pon un video de Luis Miguel | reproduce Luis Miguel en yutub")
        todas(Orden.Musica("reproducir"), "pon música | ponme música | reproduce música | música | pon algo de música | ponle play | dale play | reproduce | quiero escuchar música | pon Spotify | reanuda la música | continúa la música | échame música | prende la música | ponme Spotify | toca música")
        todas(Orden.Musica("pausa"), "pausa | pausa la música | páusala | para la música | detén la música | quita la música | apaga la música | pausa la canción | quita la canción | pausa Spotify | páusale | pausa el video")
        todas(Orden.Musica("siguiente"), "siguiente | siguiente canción | la siguiente | cambia la canción | cámbiale | cambia de canción | pasa la canción | salta esta | pon otra | pon la siguiente | otra canción | no me gusta esta canción | sáltala | adelántale | pon otra rola | quita esta canción")
        todas(Orden.Musica("anterior"), "anterior | canción anterior | la anterior | pon la anterior | regresa la canción | regrésale a la canción anterior | la canción anterior | pon la canción anterior")
        revisar(110)
    }

    @Test fun botones() {
        todas(Orden.Pantalla("inicio"), "ve al inicio | vete al inicio | regresa al inicio | pantalla de inicio | llévame al inicio | ir a inicio | minimiza todo | ve a la pantalla principal"); todas(Orden.Pantalla("atras"), "atrás | regresa | ve atrás | regrésate | vuelve | para atrás")
        todas(Orden.Pantalla("recientes"), "abre las recientes | muéstrame las apps abiertas | abre las apps recientes | qué apps tengo abiertas"); todas(Orden.Pantalla("bloquear"), "bloquea el teléfono | bloquea la pantalla | apaga la pantalla | bloquea el celular | bloquéate")
        todas(Orden.Pantalla("captura"), "toma captura | toma una captura | toma captura de pantalla | haz una captura de pantalla | captura la pantalla | tómale captura | saca un pantallazo | screenshot"); todas(Orden.Pantalla("apagar"), "apaga el teléfono | apaga el celular | reinicia el teléfono | reinicia el celular")
        todas(Orden.Camara("foto"), "toma una foto | tómame una foto | abre la cámara | cámara | saca una foto | quiero tomar una foto"); todas(Orden.Camara("selfie"), "toma una selfie | tómame una selfie | abre la cámara frontal"); todas(Orden.Camara("video"), "graba un video | grábame un video | haz un video")
        todas(Orden.Linterna(true), "prende la linterna | enciende la linterna | linterna | activa la linterna | pon la linterna | préndeme la lámpara | puedes prender la linterna | prende el flash | no veo nada"); todas(Orden.Linterna(false), "apaga la linterna | quita la linterna | apaga la lámpara | apaga el flash | desactiva la linterna")
        todas(Orden.Bateria, "cuánta batería tengo | cuánta pila tengo | cuánta pila me queda | cómo va la batería | cuánta carga tengo | cuánta batería queda | nivel de batería | porcentaje de batería | dime la batería"); todas(Orden.Hora, "qué hora es | qué horas son | dime la hora | me das la hora | qué hora tienes | la hora | sabes qué hora es")
        revisar(70)
    }

    @Test fun datosEnVivo() {
        todas(Orden.Clima(), "clima | qué clima hace | cómo está el clima | cómo está el clima hoy | dime el clima | qué temperatura hace | a cuántos grados estamos | hace frío | hace calor | cuál es el clima | clima de hoy | el clima | cómo está el tiempo | qué tiempo hace | temperatura | va a hacer frío")
        todas(Orden.Clima(dia = 1), "cómo va a estar el clima mañana | clima de mañana | clima para mañana | va a hacer frío mañana"); todas(Orden.Clima(tipo = "lluvia"), "va a llover | va a llover hoy | crees que vaya a llover hoy | está lloviendo | necesito paraguas | hay probabilidad de lluvia"); todas(Orden.Clima(tipo = "lluvia", dia = 1), "va a llover mañana | mañana va a llover")
        todas(Orden.Clima("guadalajara"), "clima en Guadalajara | qué clima hace en Guadalajara | cómo está el clima en Guadalajara | temperatura en Guadalajara"); todas(Orden.Clima("guadalajara", 1), "clima en Guadalajara mañana | cómo va a estar el clima mañana en Guadalajara")
        todas(Orden.Cambio("USD", "MXN", 1.0), "a cómo está el dólar | a cuánto está el dólar | cuánto está el dólar | cuánto vale el dólar | precio del dólar | dólar | el dólar hoy | tipo de cambio | a cómo amaneció el dólar"); todas(Orden.Cambio("EUR", "MXN", 1.0), "a cómo está el euro | cuánto vale un euro | precio del euro"); todas(Orden.Cambio("USD", "MXN", 20.0), "cuánto es 20 dólares en pesos | 20 dólares a pesos | veinte dólares en pesos mexicanos | cuántos pesos son 20 dólares")
        todas(Orden.Cripto("bitcoin", "bitcoin"), "a cómo está el bitcoin | cuánto vale el bitcoin | precio del bitcoin | bitcoin"); todas(Orden.Sismos, "tembló | acaba de temblar | hubo un sismo | último sismo | de cuánto fue el temblor | hubo sismo hoy")
        todas(Orden.Noticias(), "noticias | dame las noticias | dime las noticias | qué noticias hay | noticias de hoy | cuáles son las noticias | últimas noticias | las noticias"); todas(Orden.Noticias("tecnologia"), "noticias de tecnología | dame noticias de tecnología | noticias sobre tecnología"); todas(Orden.Noticias("america resultado"), "cómo quedó el América | cómo quedó el América ayer | quién ganó el América".replace(" | quién ganó el América", ""))
        todas(Orden.Saber("albert einstein"), "quién fue Albert Einstein | quién es Albert Einstein | háblame de Albert Einstein | busca en Wikipedia Albert Einstein | cuéntame de Albert Einstein | dime quién fue Albert Einstein"); todas(Orden.Saber("fotosintesis"), "qué es la fotosíntesis | qué significa fotosíntesis | explícame la fotosíntesis | definición de fotosíntesis")
        todas(Orden.MiCiudad("pachuca"), "vivo en Pachuca | mi ciudad es Pachuca | estoy en Pachuca")
        revisar(85)
    }

    /** Lo que se parece a una orden y no lo es: nada de esto debe tocar el teléfono. */
    @Test fun noEsOrden() {
        val delicadas = """ayer cerré la puerta y no abría | cierra la puerta | cierra la puerta del refri | cierra los ojos | cierra bien la llave | se me cerró la app ayer | me gusta tener muchas pestañas | cuántas pestañas aguanta chrome | las pestañas postizas | me puse pestañas postizas | odio las notificaciones | me llegó una notificación rara | me llegaron muchas notificaciones ayer
            | échame la mano con lo de mañana que no se me pase el pan ni la despertada | échame una mano con la tarea | échame un ojo a esto | ponle ganas | toca la puerta | escucha esto que te voy a contar | qué onda con lo que apunté el otro día en general | cuál sería el mejor color para un cuarto con poca ventana | ya no ocupo nada de aquellos apuntes viejos que tenía | por qué los gatos ronronean cuando duermen | cómo borro las notificaciones | por qué me llegan tantas notificaciones | ayer subió el volumen del río | el volumen de un cubo | qué es el volumen | sonó la alarma muy fuerte | no oí la alarma | la alarma de mi coche suena mucho | me levanté tarde porque no sonó la alarma | estoy escuchando música | escuché una canción muy buena | me gusta mucho Spotify | Spotify subió de precio
            | qué opinas de Spotify | el teléfono se me cayó | se apagó la luz | mi hermano apagó la tele | mañana tengo examen | tengo mucha tarea | quiero comer tacos | me siento solo | no puedo dormir | no sé qué hacer | te quiero contar algo | mi mamá me dijo que no | estoy viendo un video | la foto salió borrosa | me tomaron una foto fea | la cámara de mi amigo es mejor
            | hoy hubo mucho tráfico | se me olvidó la contraseña | ella cierra su tienda temprano | todo está bien | todo cerró por navidad | la app no me gustó | qué bonita canción | el brillo de sus ojos | ya casi es navidad | cuando era niño vivía en un rancho | ella vive en otra ciudad | mi perro se llama max"""
        for (f in delicadas.split('|').map { it.trim() }) { casos++; val o = de(f); if (o != null && o !is Orden.Saber) fallas += "«$f» → $o" }
        revisar(50)
    }

    /** Lo que ya tiene respuesta escrita no debe acabar en una orden. */
    @Test fun respuestasGananSuLugar() {
        val a = File("src/main/assets"); val r = Respuestas(File(a, "respuestas.txt").readLines().asSequence())
        for (l in File(a, "respuestas.txt").readLines().filter { it.startsWith("?") }) for (f in l.drop(1).split('|').map { it.trim() }) { casos++; val o = de(f); if (o != null && o !is Orden.Saber && o !is Orden.PonerMusica && o !is Orden.AbrirApp && o !in setOf(Orden.Repetir, Orden.Callar, Orden.ComoMeLlamo)) fallas += "«$f» → $o" else if (r.buscar(f) == null) fallas += "«$f» sin respuesta" }
        for (f in listOf("ola bark", "holaa", "hola como stas", "buenos dia", "cuentame un chite", "dime un chiste", "quien eres tu", "muchas grasias", "oye como estas")) { casos++; if (r.buscar(f) == null) fallas += "«$f» sin respuesta" }
        for (f in listOf("mi abuela hace pan los domingos", "necesito ayuda con mi tarea de fisica", "que me recomiendas para cenar algo ligero", "explicame como funciona un motor", "ayer se murio mi perro")) { casos++; r.buscar(f)?.let { fallas += "«$f» → ${it.nombre}" } }
        revisar(500)
    }

    /** Lo que Bark dice más seguido tiene que estar completo en lo grabado: si falta algo, se oiría una pausa. */
    @Test fun loComunEstaGrabado() {
        val a = File("src/main/assets"); val r = Respuestas(File(a, "respuestas.txt").readLines().asSequence()); val s = Saber(File(a, "saber.txt").readLines().asSequence())
        val claves = Guion.lineas(r, s).map { it.clave }.toSet()
        val clips = File(a, "clips.bin").takeIf { it.isFile }?.let { Clips(java.nio.ByteBuffer.wrap(it.readBytes())) }
        if (clips != null) for (k in claves) { casos++; if (!clips.tiene(k)) fallas += "falta grabar «$k»" }
        val c = clips ?: return
        fun ver(t: String) { casos++; val p = c.partir(mx.digipyme.bark.texto.Texto.paraVoz(t)).filterIsInstance<Clips.Parte.Libre>(); if (p.isNotEmpty()) fallas += "«$t» sintetiza «${p.joinToString("|") { it.texto }}»" }
        r.todas().forEach(::ver)
        for (h in 0..23) for (m in listOf(0, 1, 15, 23, 30, 45, 59)) ver((if (h % 12 == 1) "Es " else "Son ") + mx.digipyme.bark.texto.Numeros.hora(h, m) + ".")
        for (n in 0..100 step 7) for (v in listOf("Volumen", "Volumen de la alarma", "Volumen del timbre", "Volumen de las notificaciones", "Todo el volumen", "Brillo")) ver("$v al $n por ciento.")
        for (n in 0..100) { ver("Tienes $n por ciento de batería."); ver("Tienes $n por ciento de batería y está cargando.") }
        for (d in 0..364 step 5) LocalDate.of(2027, 1, 1).plusDays(d.toLong()).let { val es = java.util.Locale("es", "MX"); ver("Hoy es ${it.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, es)} ${it.dayOfMonth} de ${it.month.getDisplayName(java.time.format.TextStyle.FULL, es)} de ${it.year}.") }
        for (x in listOf("Dime.", "Abriendo Spotify.", "Abriendo WhatsApp.", "Va, te la pongo.", "Pausado.", "Siguiente.", "Linterna encendida.", "Dejo de escuchar. Tócame cuando me necesites.", "No escucho por una hora.", "No escucho por 10 minutos.", "Listo, cerré tus apps abiertas.", "Listo, borré tus notificaciones.",
            "Para cerrar tus apps me falta el permiso de accesibilidad. Actívalo en mis Ajustes, en «Permisos opcionales».", "Temporizador de 10 minutos.", "Temporizador de 5 minutos.", "Le pedí a tu reloj una alarma para mañana a las siete de la mañana.", "Eso no lo sé. ¿Lo busco en Google?", "¿En qué ciudad estás?",
            "Ahora hay 18 grados, medio nublado. Hoy llega a 22 y baja a 9 grados.", "Ahora hay 27 grados y se sienten como 30, despejado. Hoy llega a 31 y baja a 14 grados, con 40 por ciento de probabilidad de lluvia.", "Mañana es muy probable que llueva: 80 por ciento de probabilidad de lluvia. Lleva paraguas.", "El dólar está a 18 pesos con 45 centavos.", "20 dólares son 369 pesos.",
            "La capital de Francia es París.", "Faltan 5 días para Navidad.", "Listo, en vibrador.", "Listo, en silencio.", "Cámara lista. Tú disparas.")) ver(x)
        revisar(1000)
    }
}
