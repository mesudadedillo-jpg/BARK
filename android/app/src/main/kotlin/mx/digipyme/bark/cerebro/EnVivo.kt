package mx.digipyme.bark.cerebro

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Xml
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.sistema
import mx.digipyme.bark.texto.Texto
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * Datos en vivo con fuentes gratuitas y sin clave. Es lo único que Bark pregunta en internet, y solo cuando se lo piden:
 * sale el texto de la pregunta (una ciudad, un tema), nunca el audio. Las respuestas se guardan un rato para no repetir la consulta.
 */
class EnVivo(private val ctx: Context, private val ajustes: Ajustes) {
    /** [voz]: lo que se dice, si es más corto que lo que se muestra. [fuente]: el crédito que piden las fuentes. */
    data class Dato(val texto: String, val fuente: String, val voz: String = texto)
    class SinDatos(m: String) : Exception(m)

    private class Guardado(val cuerpo: String, val cuando: Long)
    private val cache = object : LinkedHashMap<String, Guardado>(16, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Guardado>?) = size > 24 }

    fun hayRed(): Boolean { val c = ctx.sistema<ConnectivityManager>(); return c.getNetworkCapabilities(c.activeNetwork ?: return false)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }

    private fun pedir(url: String, minutos: Int): String {
        val ahora = System.currentTimeMillis()
        synchronized(cache) { cache[url]?.takeIf { ahora - it.cuando < minutos * 60_000L }?.let { return it.cuerpo } }
        if (!ajustes.datosEnVivo) throw SinDatos("Los datos en vivo están apagados en Ajustes.")
        if (!hayRed()) throw SinDatos("No hay internet para eso.")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 3000; c.readTimeout = 4500
            c.setRequestProperty("User-Agent", "Bark-Android/0.2 (https://github.com/mesudadedillo-jpg/BARK)")
            if (c.responseCode != 200) throw SinDatos("La fuente no respondió. Intenta en un momento.")
            val t = c.inputStream.use { it.readBytes().decodeToString() }
            synchronized(cache) { cache[url] = Guardado(t, ahora) }
            return t
        } catch (e: IOException) { throw SinDatos("La fuente no respondió. Intenta en un momento.") }
        finally { c.disconnect() }
    }
    private fun json(url: String, minutos: Int) = JSONObject(pedir(url, minutos))
    private fun q(t: String) = Uri.encode(t)

    // ------------------------------------------------------------ lugar
    data class Lugar(val nombre: String, val region: String, val lat: Double, val lon: Double)

    fun ubicar(ciudad: String): Lugar {
        fun buscar(c: String) = json("https://geocoding-api.open-meteo.com/v1/search?name=${q(c)}&count=10&language=es&format=json", 60 * 24).optJSONArray("results")
        val p = Texto.plano(ciudad).split(' ')
        // «Tula Hidalgo»: si junto no existe, se busca la ciudad y el resto sirve para elegir el estado.
        var n = p.size; var l = buscar(ciudad.trim()); while (l == null && --n > 0) l = buscar(p.take(n).joinToString(" "))
        if (l == null) throw SinDatos("No encontré esa ciudad.")
        val b = p.take(n).joinToString(" "); val estado = p.drop(n).joinToString(" ").removePrefix("de ")
        // Nombre exacto primero; entre homónimos, la de México y luego la más poblada.
        val m = (0 until l.length()).map { l.getJSONObject(it) }.maxByOrNull { (if (Texto.plano(it.optString("name")) == b) 1e10 else 0.0) + (if (it.optString("country_code") == "MX") 3e6 else 0.0) + (if (estado.isNotEmpty() && Texto.plano(it.optString("admin1") + " " + it.optString("country")).contains(estado)) 1e9 else 0.0) + it.optDouble("population", 0.0).let { p -> if (p.isNaN()) 0.0 else p } } ?: throw SinDatos("No encontré esa ciudad.")
        return Lugar(m.getString("name"), m.optString("admin1").ifEmpty { m.optString("country") }, m.getDouble("latitude"), m.getDouble("longitude"))
    }

    fun mudar(ciudad: String): Lugar = ubicar(ciudad).also { ajustes.ciudad = it.nombre; ajustes.latitud = it.lat.toFloat(); ajustes.longitud = it.lon.toFloat() }

    private fun lugar(ciudad: String): Lugar? = when {
        ciudad.isNotBlank() && Texto.plano(ciudad) != Texto.plano(ajustes.ciudad) -> ubicar(ciudad)
        ajustes.ciudad.isNotBlank() -> Lugar(ajustes.ciudad, "", ajustes.latitud.toDouble(), ajustes.longitud.toDouble())
        else -> null
    }

    // ------------------------------------------------------------ clima (Open-Meteo)
    /** null = falta saber la ciudad. */
    fun clima(o: Orden.Clima): Dato? {
        val l = lugar(o.ciudad) ?: return null
        val d = json("https://api.open-meteo.com/v1/forecast?latitude=${"%.3f".format(java.util.Locale.US, l.lat)}&longitude=${"%.3f".format(java.util.Locale.US, l.lon)}&timezone=auto&forecast_days=7" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code,sunrise,sunset,uv_index_max", 15)
        return Dato(textoClima(d, o, if (o.ciudad.isBlank()) "" else l.nombre), "Open-Meteo.com")
    }

    fun aire(ciudad: String): Dato? {
        val l = lugar(ciudad) ?: return null
        val n = json("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${l.lat}&longitude=${l.lon}&current=us_aqi", 30).getJSONObject("current").getDouble("us_aqi")
        return Dato("La calidad del aire es ${when { n <= 50 -> "buena"; n <= 100 -> "regular"; n <= 150 -> "mala"; else -> "muy mala" }}.", "Open-Meteo.com y CAMS")
    }

    // ------------------------------------------------------------ dinero
    fun cambio(o: Orden.Cambio): Dato {
        val t = json("https://open.er-api.com/v6/latest/${o.de}", 60 * 6).getJSONObject("rates").optDouble(o.a)
        if (t.isNaN()) throw SinDatos("No encontré nada sobre eso.")
        return Dato(textoCambio(o, t), "Tasas de ExchangeRate-API, se actualizan cada día")
    }

    fun cripto(o: Orden.Cripto): Dato {
        val v = json("https://api.coingecko.com/api/v3/simple/price?ids=${o.id}&vs_currencies=mxn", 5).optJSONObject(o.id)?.optDouble("mxn") ?: throw SinDatos("No encontré nada sobre eso.")
        return Dato("El ${o.nombre} está en ${redondo(v)} pesos.", "CoinGecko")
    }

    // ------------------------------------------------------------ noticias, sismos, Wikipedia
    fun noticias(tema: String): Dato {
        val base = "https://news.google.com/rss" + (if (tema.isBlank()) "?" else "/search?q=${q(tema)}&") + "hl=es-419&gl=MX&ceid=MX:es-419"
        val l = titulares(pedir(base, 10)).ifEmpty { throw SinDatos("No encontré nada sobre eso.") }.take(5)
        return Dato(l.joinToString("\n") { "• $it" }, "Google Noticias", "Lo más reciente: ${l.first().substringBeforeLast(" - ")}. Las demás están en pantalla.")
    }

    fun sismos(): Dato {
        val desde = Instant.now().minus(24, ChronoUnit.HOURS).truncatedTo(ChronoUnit.HOURS)
        val l = json("https://earthquake.usgs.gov/fdsnws/event/1/query?format=geojson&starttime=$desde&minlatitude=13&maxlatitude=33&minlongitude=-119&maxlongitude=-86&minmagnitude=4&orderby=time&limit=5", 2).getJSONArray("features")
        return Dato(textoSismos(l, System.currentTimeMillis()), "USGS. Los sismos chicos o muy recientes los publica antes el SSN de la UNAM")
    }

    fun saber(tema: String): Dato {
        val d = json("https://es.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${q(tema)}&gsrlimit=4&prop=extracts|pageprops&ppprop=disambiguation&exintro=1&explaintext=1&exlimit=4&format=json&formatversion=2", 60 * 24)
        val p = d.optJSONObject("query")?.optJSONArray("pages") ?: throw SinDatos("No encontré nada sobre eso.")
        val (titulo, texto) = elegirArticulo(p, tema) ?: throw SinDatos("No encontré nada sobre eso.")
        return Dato(resumen(texto, 3), "Wikipedia: $titulo (CC BY-SA)", resumen(texto, 1))
    }

    companion object {
        private val CIELO = mapOf(0 to "despejado", 1 to "casi despejado", 2 to "medio nublado", 3 to "nublado", 45 to "con niebla", 48 to "con niebla", 51 to "con llovizna", 53 to "con llovizna", 55 to "con llovizna", 56 to "con lluvia helada", 57 to "con lluvia helada",
            61 to "lloviendo", 63 to "lloviendo", 65 to "lloviendo fuerte", 66 to "con lluvia helada", 67 to "con lluvia helada", 71 to "nevando", 73 to "nevando", 75 to "nevando", 77 to "nevando", 80 to "con chubascos", 81 to "con chubascos", 82 to "lloviendo fuerte", 85 to "nevando", 86 to "nevando", 95 to "con tormenta", 96 to "con tormenta y granizo", 99 to "con tormenta y granizo")
        fun cielo(c: Int) = CIELO[c] ?: "nublado"
        private fun grados(n: Int) = if (n == 1) "1 grado" else "$n grados"

        fun textoClima(d: JSONObject, o: Orden.Clima, donde: String): String {
            val dia = d.getJSONObject("daily"); val a = d.getJSONObject("current"); val i = o.dia.coerceIn(0, 6)
            fun n(k: String) = dia.getJSONArray(k).optDouble(i, 0.0).let { if (it.isNaN()) 0 else it.roundToInt() }
            val cuando = when (i) { 0 -> "Hoy"; 1 -> "Mañana"; 2 -> "Pasado mañana"; else -> "El " + LocalDate.parse(dia.getJSONArray("time").getString(i)).dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale("es", "MX")) }
            val en = if (donde.isEmpty()) "" else "En $donde: "
            val lluvia = n("precipitation_probability_max")
            fun hora(k: String) = dia.getJSONArray(k).getString(i).substringAfter('T').split(':').let { mx.digipyme.bark.texto.Numeros.hora(it[0].toInt(), it[1].toInt()) }
            return en + when (o.tipo) {
                "lluvia" -> when { lluvia < 20 -> if (i < 2) "$cuando no parece que vaya a llover." else "$cuando: no parece que vaya a llover."
                    lluvia < 60 -> "$cuando puede que llueva: $lluvia por ciento de probabilidad de lluvia."
                    else -> "$cuando es muy probable que llueva: $lluvia por ciento de probabilidad de lluvia. Lleva paraguas." }
                "sale" -> "El sol sale a ${hora("sunrise")}."
                "mete" -> "El sol se mete a ${hora("sunset")}."
                "uv" -> "El índice de rayos ultravioleta llega a ${n("uv_index_max")}." + if (n("uv_index_max") >= 6) " Usa protector solar." else ""
                else -> {
                    val dato = "$cuando llega a ${n("temperature_2m_max")} y baja a ${grados(n("temperature_2m_min"))}" + (if (lluvia >= 20) ", con $lluvia por ciento de probabilidad de lluvia." else ".")
                    if (i > 0) "$dato" else {
                        val t = a.getDouble("temperature_2m").roundToInt(); val s = a.getDouble("apparent_temperature").roundToInt()
                        "Ahora hay ${grados(t)}" + (if (kotlin.math.abs(t - s) >= 3) " y se sienten como $s" else "") + ", ${cielo(a.getInt("weather_code"))}. $dato"
                    }
                }
            }
        }

        fun textoCambio(o: Orden.Cambio, tasa: Double): String {
            val v = o.cantidad * tasa
            val m = { c: String, uno: Boolean -> NOMBRES[c]?.let { if (uno) it.first else it.second } ?: c }
            val total = if (v >= 1000) "${v.roundToInt()} ${m(o.a, false)}" else { val e = v.toInt(); val c = ((v - e) * 100).roundToInt().coerceAtMost(99); "$e ${m(o.a, e == 1)}" + if (c > 0) (if (o.a == "MXN" || o.a == "USD" || o.a == "EUR") " con $c centavos" else " punto $c") else "" }
            return if (o.cantidad == 1.0) "El ${m(o.de, true)} está a $total." else "${Saber.numero(o.cantidad)} ${m(o.de, false)} son $total."
        }
        private val NOMBRES = mapOf("USD" to ("dólar" to "dólares"), "MXN" to ("peso" to "pesos"), "EUR" to ("euro" to "euros"), "GBP" to ("libra" to "libras"), "JPY" to ("yen" to "yenes"), "CAD" to ("dólar canadiense" to "dólares canadienses"), "COP" to ("peso colombiano" to "pesos colombianos"), "ARS" to ("peso argentino" to "pesos argentinos"), "BRL" to ("real" to "reales"), "CNY" to ("yuan" to "yuanes"), "GTQ" to ("quetzal" to "quetzales"), "KRW" to ("won" to "wones"), "CLP" to ("peso chileno" to "pesos chilenos"), "PEN" to ("sol" to "soles"))

        /** 1 612 384 → «1 millón 612 mil»: nadie quiere oír los centavos de un bitcoin. */
        fun redondo(v: Double): String { val n = v.toLong(); return when { n >= 1_000_000 -> { val m = n / 1_000_000; val k = n % 1_000_000 / 1000; (if (m == 1L) "un millón" else "$m millones") + if (k > 0) " $k mil" else " de" } ; n >= 10_000 -> "${n / 1000} mil"; n >= 100 -> "$n"; else -> Saber.numero(v) } }

        fun titulares(xml: String): List<String> {
            val r = ArrayList<String>(); val p = Xml.newPullParser(); p.setInput(xml.reader()); var dentro = false
            while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
                XmlPullParser.START_TAG -> if (p.name == "item") dentro = true else if (dentro && p.name == "title") { r += p.nextText().trim(); dentro = false }
            }
            return r
        }

        fun textoSismos(l: JSONArray, ahora: Long): String {
            if (l.length() == 0) return "En las últimas veinticuatro horas no hubo sismos fuertes en México."
            val p = l.getJSONObject(0).getJSONObject("properties"); val min = (ahora - p.getLong("time")) / 60_000
            val donde = Regex("^(\\d+) km \\w+ of (.+?)(?:, .*)?$").find(p.optString("place"))?.let { "a ${it.groupValues[1]} kilómetros de ${it.groupValues[2]}" } ?: ("en la región de " + p.optString("place").removeSuffix(" region").replace("Revilla Gigedo Islands", "las islas Revillagigedo").replace("Gulf of California", "el golfo de California").replace("offshore ", "la costa de ").replace("near the coast of ", "la costa de "))
            return "El más reciente fue de magnitud ${Saber.numero(p.getDouble("mag"))} hace ${if (min < 60) "$min minutos" else if (min < 120) "una hora" else "${min / 60} horas"}, $donde."
        }

        /** El primer resultado que no sea una página de «puede referirse a»; mejor si el título es justo lo que se preguntó. */
        fun elegirArticulo(p: JSONArray, tema: String): Pair<String, String>? {
            val b = Texto.plano(tema)
            return (0 until p.length()).map { p.getJSONObject(it) }.filter { it.optJSONObject("pageprops")?.has("disambiguation") != true && it.optString("extract").length > 40 }
                .minByOrNull { it.optInt("index", 9) - (if (Texto.plano(it.optString("title")) == b) 10 else 0) }?.let { it.getString("title") to it.getString("extract") }
        }

        /** Las primeras frases, sin paréntesis (fechas, pronunciaciones) que estorban al oído. */
        fun resumen(t: String, frases: Int): String {
            var s = t.substringBefore("\n\n").replace('\n', ' ')
            repeat(3) { s = s.replace(Regex("\\s*[(\\[][^()\\[\\]]*[)\\]]"), "") }
            s = s.replace(Regex("[\u200B\u00AD]"), "").replace(Regex("\\s+"), " ").replace(Regex("\\s+([,.;:])"), "$1").trim()
            val l = Regex(".+?(?<!\\b[A-ZÁÉÍÓÚ])(?<! (?:Dr|Sr|Sra|St|Jr|aC|dC|etc|núm|a\\. C|d\\. C))\\.(?=\\s+[A-ZÁÉÍÓÚ¿¡«\"]|$)").findAll(s).map { it.value.trim() }.toList().ifEmpty { listOf(s) }
            return l.take(frases).joinToString(" ").let { if (it.length > 420) it.take(417).substringBeforeLast(' ') + "…" else it }
        }
    }
}
