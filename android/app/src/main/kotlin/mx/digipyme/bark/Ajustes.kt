package mx.digipyme.bark

import android.content.Context
import android.content.SharedPreferences
import mx.digipyme.bark.ia.Proveedor

/** Preferencias de Bark. Todo se queda en el teléfono. */
class Ajustes(ctx: Context) {
    val datos: SharedPreferences = ctx.getSharedPreferences("bark", Context.MODE_PRIVATE)

    private fun b(k: String, d: Boolean) = datos.getBoolean(k, d)
    private fun p(k: String, v: Boolean) = datos.edit().putBoolean(k, v).apply()

    /** El usuario quiere que Bark esté atento (sobrevive a reinicios de la app). */
    var atento get() = b("atento", false); set(v) = p("atento", v)
    var soloPantalla get() = b("solo_pantalla", false); set(v) = p("solo_pantalla", v)
    var soloCargando get() = b("solo_cargando", false); set(v) = p("solo_cargando", v)
    var pausaBateriaBaja get() = b("pausa_bateria", true); set(v) = p("pausa_bateria", v)
    var seguirPlatica get() = b("seguir_platica", false); set(v) = p("seguir_platica", v)
    var tonos get() = b("tonos", true); set(v) = p("tonos", v)
    var privadoBloqueado get() = b("privado_bloqueado", true); set(v) = p("privado_bloqueado", v)
    var bienvenida get() = b("bienvenida", false); set(v) = p("bienvenida", v)
    /** Pausa temporal pedida por el usuario, en milisegundos de reloj. */
    var pausaHasta get() = datos.getLong("pausa_hasta", 0); set(v) = datos.edit().putLong("pausa_hasta", v).apply()

    /** 0 = más estricto, 100 = responde con más facilidad. */
    var sensibilidad get() = datos.getInt("sensibilidad", 50); set(v) = datos.edit().putInt("sensibilidad", v.coerceIn(0, 100)).apply()

    /** Decir las respuestas en voz alta. Apagado, solo se escriben y no se carga ninguna voz. No tiene que ver con escuchar. */
    var hablar get() = b("hablar", true); set(v) = p("hablar", v)
    /** Preguntar una vez al día si hay versión nueva. Solo avisa. */
    var buscarVersion get() = b("buscar_version", true); set(v) = p("buscar_version", v)
    /** Cada cuántos días puede sugerir una limpieza. 0 = nunca. */
    var avisoLimpieza get() = datos.getInt("aviso_limpieza", 7); set(v) = datos.edit().putInt("aviso_limpieza", v).apply()

    /** «auto» (la mía, y la de Android si haría esperar), «bark» (siempre la mía) o «sistema» (siempre la de Android). */
    var motorVoz: String get() = datos.getString("motor_voz", "auto")!!; set(v) = datos.edit().putString("motor_voz", v).apply()
    /** Número de voz de Supertonic: 7 es la M3, la que Joshua eligió para la PC. */
    var voz get() = datos.getInt("voz", 7); set(v) = datos.edit().putInt("voz", v).apply()
    var ritmo get() = datos.getFloat("ritmo", 1.0f); set(v) = datos.edit().putFloat("ritmo", v).apply()
    /** Pasos de síntesis: más pasos suena mejor y tarda más. 0 = automático. */
    var pasosVoz get() = datos.getInt("pasos_voz", 0); set(v) = datos.edit().putInt("pasos_voz", v).apply()
    var pasosMedidos get() = datos.getInt("pasos_medidos", 5); set(v) = datos.edit().putInt("pasos_medidos", v).apply()
    var velocidadVoz get() = datos.getFloat("rtf_voz", 0f); set(v) = datos.edit().putFloat("rtf_voz", v).apply()

    /** «auto», «bark» (dictado incluido) o «android» (el del teléfono, sin cargar modelos). */
    var motorOido: String get() = datos.getString("motor_oido", "auto")!!; set(v) = datos.edit().putString("motor_oido", v).apply()

    /** Con qué app pongo la música: «bark», un paquete, o vacío si no ha elegido. Ver musica/Tocador.kt. */
    var reproductor: String get() = datos.getString("reproductor", "")!!; set(v) = datos.edit().putString("reproductor", v).apply()

    // Asistente encima de otras apps
    /** «app», «web» o vacío si todavía no elige: dónde abrir lo que tiene app y página. */
    var sitios: String get() = datos.getString("sitios", "")!!; set(v) = datos.edit().putString("sitios", v).apply()
    /** Con cuál navegador abro las páginas que me enseñas. Vacío = el de siempre; [navegadorElegido] dice si ya me lo contestaste. */
    var navegador: String get() = datos.getString("navegador", "")!!; set(v) = datos.edit().putString("navegador", v).apply()
    var navegadorElegido get() = b("navegador_elegido", false); set(v) = p("navegador_elegido", v)
    // Tu día
    /** Que todas las alarmas suenen en Bark, y no en el reloj del teléfono. */
    var alarmasPropias get() = b("alarmas_propias", false); set(v) = p("alarmas_propias", v)
    /** El sonido de las alarmas nuevas: «dirección|nombre». Vacío = el del teléfono. */
    var sonidoAlarma: String get() = datos.getString("sonido_alarma", "")!!; set(v) = datos.edit().putString("sonido_alarma", v).apply()
    /** Al apagar la alarma de la mañana, decir cómo viene el día. */
    var buenosDias get() = b("buenos_dias", true); set(v) = p("buenos_dias", v)
    /** Avisar cuando toca algo del plan. */
    var avisarPlan get() = b("avisar_plan", true); set(v) = p("avisar_plan", v)

    /** Que salga encima de la app que esté abierta al decir «Bark». */
    var asomarse get() = b("asomarse", true); set(v) = p("asomarse", v)
    /** Al abrirlo con el botón, preguntar «¿qué necesitas?» en voz alta. */
    var saludar get() = b("saludar", true); set(v) = p("saludar", v)
    /** Que al abrirse pueda ver el texto y la imagen de la pantalla. Apagado, solo escucha. */
    var verPantalla get() = b("ver_pantalla", true); set(v) = p("ver_pantalla", v)

    // Datos en vivo
    var datosEnVivo get() = b("datos_en_vivo", true); set(v) = p("datos_en_vivo", v)
    var ciudad: String get() = datos.getString("ciudad", "")!!; set(v) = datos.edit().putString("ciudad", v.trim().take(60)).apply()
    var latitud get() = datos.getFloat("latitud", 0f); set(v) = datos.edit().putFloat("latitud", v).apply()
    var longitud get() = datos.getFloat("longitud", 0f); set(v) = datos.edit().putFloat("longitud", v).apply()

    /** Usar el modelo de plática para lo que no está ya resuelto. */
    var usarModelo get() = b("usar_modelo", true); set(v) = p("usar_modelo", v)
    var modelo: String get() = datos.getString("modelo", "")!!; set(v) = datos.edit().putString("modelo", v).apply()
    var velocidadModelo get() = datos.getFloat("tps_modelo", 0f); set(v) = datos.edit().putFloat("tps_modelo", v).apply()
    /** Clave del reloj del usuario: cómo quiere que Bark le diga. */
    var nombre: String get() = datos.getString("nombre", "")!!; set(v) = datos.edit().putString("nombre", v.trim().take(40)).apply()

    // IA externa (la clave no va aquí: ver ia/Claves.kt)
    var iaActiva get() = b("ia_activa", false); set(v) = p("ia_activa", v)
    var iaProveedor: String get() = datos.getString("ia_proveedor", "gemini")!!; set(v) = datos.edit().putString("ia_proveedor", v).apply()
    var iaUrl: String get() = datos.getString("ia_url", "")!!; set(v) = datos.edit().putString("ia_url", v.trim().trimEnd('/')).apply()
    fun iaModelo(p: Proveedor): String = datos.getString("ia_modelo_${p.id}", "")!!
    fun iaModelo(p: Proveedor, v: String) = datos.edit().putString("ia_modelo_${p.id}", v.trim()).apply()
    /** Contestar con la IA externa lo que Bark no sabe. */
    var iaPlatica get() = b("ia_platica", true); set(v) = p("ia_platica", v)
    /** Mandarle también el nombre y los recuerdos. Apagado de fábrica. */
    var iaRecuerdos get() = b("ia_recuerdos", false); set(v) = p("ia_recuerdos", v)

    companion object { /** La voz con la que se grabaron las respuestas (clips.bin). */ const val VOZ_GRABADA = 7 }
}
