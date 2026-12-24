package mx.digipyme.bark

import android.content.Context
import android.content.SharedPreferences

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

    /** «bark» (voz neuronal incluida) o «sistema» (la voz de Android). */
    var motorVoz: String get() = datos.getString("motor_voz", "bark")!!; set(v) = datos.edit().putString("motor_voz", v).apply()
    /** Número de voz de Supertonic: 7 es la M3, la que Joshua eligió para la PC. */
    var voz get() = datos.getInt("voz", 7); set(v) = datos.edit().putInt("voz", v).apply()
    var ritmo get() = datos.getFloat("ritmo", 1.05f); set(v) = datos.edit().putFloat("ritmo", v).apply()
    /** Pasos de síntesis: más pasos suena mejor y tarda más. 0 = automático. */
    var pasosVoz get() = datos.getInt("pasos_voz", 0); set(v) = datos.edit().putInt("pasos_voz", v).apply()
    var pasosMedidos get() = datos.getInt("pasos_medidos", 5); set(v) = datos.edit().putInt("pasos_medidos", v).apply()
    var velocidadVoz get() = datos.getFloat("rtf_voz", 0f); set(v) = datos.edit().putFloat("rtf_voz", v).apply()

    var modelo: String get() = datos.getString("modelo", "")!!; set(v) = datos.edit().putString("modelo", v).apply()
    var velocidadModelo get() = datos.getFloat("tps_modelo", 0f); set(v) = datos.edit().putFloat("tps_modelo", v).apply()
    /** Clave del reloj del usuario: cómo quiere que Bark le diga. */
    var nombre: String get() = datos.getString("nombre", "")!!; set(v) = datos.edit().putString("nombre", v.trim().take(40)).apply()
}
