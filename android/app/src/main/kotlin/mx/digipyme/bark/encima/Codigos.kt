package mx.digipyme.bark.encima

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.GenericMultipleBarcodeReader
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import java.net.IDN

/** Lo que trae un código QR o de barras, ya explicado. Leerlo nunca abre nada. */
class Codigo(val tipo: Tipo, val crudo: String, /** Lo que se enseña: el sitio, el nombre de la red, el contacto. */ val titulo: String, val nota: String = "", val datos: Map<String, String> = emptyMap(), /** Algo que conviene mirar antes de abrirlo. */ val ojo: String = "", /** Dónde está en la imagen: izquierda, arriba, derecha, abajo. */ val caja: IntArray? = null) {
    enum class Tipo { PAGINA, WIFI, CONTACTO, TELEFONO, MENSAJE, CORREO, LUGAR, EVENTO, PAGO, PRODUCTO, TEXTO }

    /** Una frase para decirla en voz alta. */
    val frase: String get() = when (tipo) {
        Tipo.PAGINA -> "Es un enlace a $titulo."; Tipo.WIFI -> "Es la red Wi-Fi $titulo."; Tipo.CONTACTO -> "Es el contacto de $titulo."; Tipo.TELEFONO -> "Es un número de teléfono: $titulo."
        Tipo.MENSAJE -> "Es un mensaje para $titulo."; Tipo.CORREO -> "Es un correo para $titulo."; Tipo.LUGAR -> "Es un lugar en el mapa."; Tipo.EVENTO -> "Es un evento: $titulo."; Tipo.PAGO -> "Parece un código para pagar o cobrar. Ese ábrelo desde la app de tu banco."
        Tipo.PRODUCTO -> "Es el código de barras de un producto."; Tipo.TEXTO -> "Dice: ${titulo.take(160)}"
    } + if (ojo.isEmpty()) "" else " $ojo"
}

/** Lee códigos con ZXing, aquí mismo: la imagen no sale del teléfono. Sin nada de Android, para poder probarlo. */
object Codigos {
    private val PISTAS = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.ALSO_INVERTED to true)
    private val QR = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.ALSO_INVERTED to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
    /** De un producto se lee bien; los demás de barras se confunden con renglones de texto, así que piden varias letras. */
    private val DE_PRODUCTO = setOf(BarcodeFormat.EAN_13, BarcodeFormat.UPC_A, BarcodeFormat.EAN_8, BarcodeFormat.UPC_E)
    private val CUADRADOS = setOf(BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC, BarcodeFormat.DATA_MATRIX, BarcodeFormat.PDF_417)

    /** [pixeles]: ARGB. Los que haya, de arriba hacia abajo y sin repetir. */
    fun leer(pixeles: IntArray, ancho: Int, alto: Int): List<Codigo> {
        val r = LinkedHashMap<String, Result>()
        fun junta(l: Array<Result>?) = l?.forEach { if (vale(it)) r.putIfAbsent(it.text, it) }
        val fuente = RGBLuminanceSource(ancho, alto, pixeles)
        for (b in listOf(BinaryBitmap(HybridBinarizer(fuente)), BinaryBitmap(GlobalHistogramBinarizer(fuente)))) {
            try { junta(QRCodeMultiReader().decodeMultiple(b, QR)) } catch (e: NotFoundException) { }
            if (r.isEmpty()) try { junta(GenericMultipleBarcodeReader(MultiFormatReader()).decodeMultiple(b, PISTAS)) } catch (e: NotFoundException) { }
            if (r.isNotEmpty()) break
        }
        // Blanco sobre negro, como en un tema oscuro.
        if (r.isEmpty()) try { junta(QRCodeMultiReader().decodeMultiple(BinaryBitmap(HybridBinarizer(fuente.invert())), QR)) } catch (e: NotFoundException) { }
        return r.values.map { x -> entender(x.text, x.barcodeFormat in DE_PRODUCTO, caja(x)) }.sortedBy { it.caja?.get(1) ?: 0 }
    }
    private fun vale(r: Result) = r.text.isNotBlank() && (r.barcodeFormat in CUADRADOS || r.barcodeFormat in DE_PRODUCTO || r.barcodeFormat == BarcodeFormat.CODE_128 && r.text.length >= 6)

    /** Los tres cuadritos de un QR están en las esquinas, por dentro: se agranda para rodearlo completo. */
    private fun caja(r: Result): IntArray? {
        val p = r.resultPoints?.filterNotNull()?.ifEmpty { null } ?: return null
        val x1 = p.minOf { it.x }; val x2 = p.maxOf { it.x }; val y1 = p.minOf { it.y }; val y2 = p.maxOf { it.y }; val m = maxOf(x2 - x1, y2 - y1) * 0.2f + 6
        return intArrayOf((x1 - m).toInt(), (y1 - m).toInt(), (x2 + m).toInt(), (y2 + m).toInt())
    }

    fun entender(t: String, producto: Boolean = false, caja: IntArray? = null): Codigo {
        val s = t.trim(); val b = s.lowercase()
        fun c(tipo: Codigo.Tipo, titulo: String, nota: String = "", datos: Map<String, String> = emptyMap(), ojo: String = "") = Codigo(tipo, s, titulo, nota, datos, ojo, caja)
        return when {
            s.matches(Regex("000201\\d{4}.*")) -> c(Codigo.Tipo.PAGO, "Código de pago", s.take(80))
            producto -> c(Codigo.Tipo.PRODUCTO, s, "Código de barras")
            b.startsWith("http://") || b.startsWith("https://") -> c(Codigo.Tipo.PAGINA, sitio(s), s, mapOf("url" to s), sospecha(s))
            b.startsWith("urlto:") -> entender(s.drop(6).substringAfter(':').let { if (it.contains("://")) it else "https://$it" }, false, caja)
            b.matches(Regex("(?:www\\.)?[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,10}(?:/\\S*)?")) -> c(Codigo.Tipo.PAGINA, sitio("https://$s"), s, mapOf("url" to "https://$s"), sospecha("https://$s"))
            b.startsWith("wifi:") -> campos(s.drop(5)).let { c(Codigo.Tipo.WIFI, it["S"].orEmpty().ifEmpty { "sin nombre" }, if (it["P"].isNullOrEmpty()) "Red abierta, sin contraseña" else "Trae la contraseña", mapOf("red" to it["S"].orEmpty(), "clave" to it["P"].orEmpty(), "tipo" to it["T"].orEmpty()), if (it["P"].isNullOrEmpty()) "Es una red abierta." else "") }
            b.startsWith("begin:vcard") || b.startsWith("mecard:") -> contacto(s).let { c(Codigo.Tipo.CONTACTO, it["nombre"].orEmpty().ifEmpty { "alguien" }, listOfNotNull(it["tel"], it["correo"], it["empresa"]).joinToString(" · "), it) }
            b.startsWith("tel:") -> c(Codigo.Tipo.TELEFONO, s.drop(4), "", mapOf("tel" to s.drop(4)))
            b.startsWith("smsto:") || b.startsWith("sms:") -> s.substringAfter(':').split(':', limit = 2).let { c(Codigo.Tipo.MENSAJE, it[0], it.getOrElse(1) { "" }, mapOf("tel" to it[0], "texto" to it.getOrElse(1) { "" })) }
            b.startsWith("mailto:") -> s.drop(7).let { c(Codigo.Tipo.CORREO, it.substringBefore('?'), "", mapOf("uri" to s)) }
            b.startsWith("matmsg:") -> campos(s.drop(7)).let { c(Codigo.Tipo.CORREO, it["TO"].orEmpty(), it["SUB"].orEmpty(), mapOf("uri" to "mailto:${it["TO"].orEmpty()}")) }
            b.startsWith("geo:") -> c(Codigo.Tipo.LUGAR, s.drop(4).substringBefore('?'), "", mapOf("uri" to s))
            b.startsWith("begin:vevent") || b.startsWith("begin:vcalendar") -> linea(s, "SUMMARY").let { c(Codigo.Tipo.EVENTO, it.ifEmpty { "sin título" }, linea(s, "LOCATION")) }
            // Los de CoDi y los de cobro traen un JSON o el formato EMV: no se abren en un navegador.
            b.startsWith("{") && (b.contains("\"ic\"") || b.contains("codi") || b.contains("cifrado")) || b.startsWith("bitcoin:") -> c(Codigo.Tipo.PAGO, "Código de pago", s.take(80))
            else -> c(Codigo.Tipo.TEXTO, s)
        }
    }

    /** Lo que va entre letras y punto y coma: «S:Casa;T:WPA;P:clave;;». Las diagonales protegen los signos. */
    private fun campos(t: String): Map<String, String> {
        val r = LinkedHashMap<String, String>(); val x = StringBuilder(); var k: String? = null; var i = 0
        while (i < t.length) { val ch = t[i]
            when { ch == '\\' && i + 1 < t.length -> { x.append(t[i + 1]); i++ }; ch == ':' && k == null -> { k = x.toString().uppercase(); x.clear() }; ch == ';' -> { k?.let { r.putIfAbsent(it, x.toString().removeSurrounding("\"")) }; k = null; x.clear() }; else -> x.append(ch) }; i++ }
        k?.let { r.putIfAbsent(it, x.toString()) }
        return r
    }
    private fun linea(t: String, k: String) = Regex("(?im)^$k(?:;[^:\\n]*)?:(.*)$").find(t)?.groupValues?.get(1)?.trim()?.replace("\\,", ",")?.replace("\\n", " ").orEmpty()
    private fun contacto(s: String): Map<String, String> {
        val m = if (s.startsWith("mecard:", true)) campos(s.drop(7)).let { mapOf("nombre" to it["N"].orEmpty().split(',').reversed().joinToString(" ").trim(), "tel" to it["TEL"].orEmpty(), "correo" to it["EMAIL"].orEmpty(), "empresa" to it["ORG"].orEmpty()) }
            else mapOf("nombre" to linea(s, "FN").ifEmpty { linea(s, "N").split(';').take(2).reversed().joinToString(" ").trim() }, "tel" to linea(s, "TEL"), "correo" to linea(s, "EMAIL"), "empresa" to linea(s, "ORG").replace(";", " ").trim())
        return m.filterValues { it.isNotEmpty() }
    }

    /** El sitio de verdad de un enlace: lo que va antes de la primera diagonal, sin usuario ni puerto. */
    fun sitio(url: String): String = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@').substringBefore(':').lowercase().removePrefix("www.").let { h -> runCatching { IDN.toUnicode(h) }.getOrDefault(h) }

    private val CORTOS = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "ow.ly", "cutt.ly", "rb.gy", "shorturl.at", "s.id", "tiny.cc", "acortar.link", "n9.cl", "qrco.de", "me-qr.com", "q-r.to", "scnv.io", "linktr.ee")
    /** No dice que sea malo: dice qué tiene de raro, para que lo mires antes. */
    fun sospecha(url: String): String {
        val h = sitio(url); val crudo = url.substringAfter("://").substringBefore('/')
        return when {
            crudo.contains('@') -> "Ojo: el enlace esconde a dónde va."
            h.matches(Regex("[0-9.]+")) -> "Ojo: no trae el nombre del sitio, solo números."
            crudo.lowercase().contains("xn--") || h.any { it.code > 127 } -> "Ojo: el nombre usa letras que se parecen a otras."
            h in CORTOS -> "Es un enlace corto, así que no se ve a dónde lleva."
            url.startsWith("http://", true) -> "No usa conexión segura."
            else -> ""
        }
    }
}
