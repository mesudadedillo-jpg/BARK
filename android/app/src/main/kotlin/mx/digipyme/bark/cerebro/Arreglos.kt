package mx.digipyme.bark.cerebro

import mx.digipyme.bark.texto.Texto

/** Deja la frase lista para el enrutador: quita cortesías y corrige lo que el dictado (o el dedo) suele cambiar. */
object Arreglos {
    private val CORTESIA = Regex("^(?:oye|oyes|hey|ey|eh|este|a ver|bueno|mira|andale|orale|porfa|porfis|por favor|porfavor|podrias|puedes|puede|podras|me puedes|me podrias|me haces el favor de|hazme el favor de|hazme el paro de|haz favor de|favor de|ayudame a|ayuda me a|te encargo que|te pido que|quiero que|quisiera que|necesito que|ocupo que|que me|ahora|ahorita|rapido|bark|y luego|tambien) (?=.)")
    private val COLA = Regex(" (?:por favor|porfa|porfis|porfavor|gracias|bark|si puedes|de una vez|en chinga|de volada|carnal|bro|wey|guey|we|compa|amigo|please|plis)$")

    /** Palabra completa → como la espera el enrutador. Solo las que no significan otra cosa en una orden. */
    private val PALABRAS = mapOf(
        "pn" to "pon", "ponn" to "pon", "pom" to "pon", "habre" to "abre", "abree" to "abre", "avre" to "abre", "abr" to "abre", "habreme" to "abreme", "havre" to "abre", "ciera" to "cierra", "sierrame" to "cierrame", "siera" to "cierra", "zierra" to "cierra",
        "borre" to "borra", "vorra" to "borra", "bora" to "borra", "bolumen" to "volumen", "volumem" to "volumen", "volúmen" to "volumen", "bolumenes" to "volumen", "volumenes" to "volumen",
        "notificasiones" to "notificaciones", "notificacion" to "notificaciones", "notis" to "notificaciones", "notificacione" to "notificaciones", "notificaiones" to "notificaciones",
        "pestanas" to "pestañas", "pestañ" to "pestañas", "pestana" to "pestaña", "espotifai" to "spotify", "espotify" to "spotify", "spotifai" to "spotify", "spotifi" to "spotify", "espotifi" to "spotify", "espotifay" to "spotify", "spoti" to "spotify", "sputify" to "spotify",
        "yutub" to "youtube", "yutube" to "youtube", "yutu" to "youtube", "youtub" to "youtube", "yotube" to "youtube", "yutú" to "youtube", "wasap" to "whatsapp", "guasap" to "whatsapp", "whatsap" to "whatsapp", "watsap" to "whatsapp", "guatsap" to "whatsapp", "wats" to "whatsapp", "whats" to "whatsapp", "wasa" to "whatsapp", "guats" to "whatsapp",
        "telefno" to "telefono", "selular" to "celular", "cel" to "celular", "aplicasion" to "aplicacion", "aplicasiones" to "aplicaciones", "aplicaccion" to "aplicacion", "linerna" to "linterna", "internas" to "linterna", "alarama" to "alarma", "reprodusca" to "reproduce", "reprodúceme" to "reproduceme", "reprodus" to "reproduce", "reprodusce" to "reproduce", "caption" to "captura",
        "q" to "que", "k" to "que", "xfa" to "porfa", "pls" to "porfa", "x" to "x")
    private val FRASES = listOf(
        Regex("^(?:sierra|ciérrame|cierre|cierran) (?=(?:me )?(?:todo|todas|todos|la|las|el|los|esta|este|eso|spotify|youtube|whatsapp|chrome|app|pestaña|recientes))") to "cierra ",
        Regex("^abre me ") to "abreme ", Regex("^cierra me ") to "cierrame ", Regex("^pon me ") to "ponme ", Regex("^sube le\\b") to "subele", Regex("^baja le\\b") to "bajale",
        Regex("^(?:a bre|ha abre|hay abre|ya abre|sabre|la abre) ") to "abre ", Regex("\\bdeja me de escuchar\\b") to "deja de escucharme", Regex("\\bwhat s app?\\b|\\bwhats app\\b|\\bwats app\\b|\\bwhat's app\\b|\\bguats ap\\b|\\bwas app\\b") to "whatsapp",
        Regex("\\byou tube\\b|\\byu tub\\b|\\byu tube\\b") to "youtube", Regex("\\bspot if[iy]\\b|\\bes potify\\b|\\bespo tify\\b") to "spotify", Regex("\\bde la larma\\b|\\bde larma\\b|\\bde l alarma\\b") to "de la alarma", Regex("\\bal ciento por ciento\\b|\\bal cien por cien\\b") to "al 100 por ciento",
        Regex("\\bno te fijes caciones\\b|\\bnotifica ciones\\b|\\bnoti ficaciones\\b") to "notificaciones", Regex("\\bbuelve\\b") to "vuelve", Regex("\\btic toc\\b|\\btik tok\\b|\\btic tok\\b|\\btictoc\\b") to "tiktok", Regex("\\binstagran\\b") to "instagram", Regex("\\bfeisbuk\\b|\\bfeisbuc\\b|\\bfacebok\\b") to "facebook")

    fun limpiar(dicho: String): String {
        var t = Texto.plano(Texto.quitarLlamado(dicho)).split(' ').joinToString(" ") { PALABRAS[it] ?: it }
        while (true) { val n = t.replace(CORTESIA, "").replace(COLA, ""); if (n == t || n.isEmpty()) break; t = n }
        for ((de, a) in FRASES) t = t.replace(de, a)
        return t
    }
}
