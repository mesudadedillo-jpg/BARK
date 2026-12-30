package mx.digipyme.bark.encima

import android.app.assist.AssistStructure
import android.graphics.Bitmap
import android.graphics.Rect
import android.text.InputType
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import mx.digipyme.bark.texto.Texto

/** Lo que había en la pantalla cuando llamaste a Bark. Vive en la memoria mientras está abierto encima, y se borra al cerrarlo: nunca se guarda ni se manda. */
class Mirada(val app: String, val trozos: List<Trozo>, val foto: Bitmap?, /** La dirección de la página, si la app la dice. */ val pagina: String = "") {
    class Trozo(val texto: String, val caja: Rect, val seToca: Boolean = false)

    /** El texto de arriba hacia abajo, sin repetidos ni adornos sueltos. */
    val texto: String by lazy { renglones.joinToString("\n") }
    val renglones: List<String> by lazy { limpiar(trozos.sortedWith(compareBy({ it.caja.top / 24 }, { it.caja.left })).map { it.texto }) }
    /** Lo leído de verdad: sin botones, para leerlo en voz alta. */
    val lectura: String by lazy { limpiar(trozos.filter { !it.seToca || it.texto.length > 40 }.sortedWith(compareBy({ it.caja.top / 24 }, { it.caja.left })).map { it.texto }).filter { it.length > 2 }.joinToString(". ") { it.trimEnd('.', ' ') } }
    val codigos: List<Codigo> by lazy {
        val b = foto ?: return@lazy emptyList()
        // Con la captura a la mitad se lee igual y en la cuarta parte del tiempo; si no sale, se intenta completa.
        val chica = if (b.width > 900) Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true) else b
        fun lee(x: Bitmap, f: Int): List<Codigo> { val p = IntArray(x.width * x.height); x.getPixels(p, 0, x.width, 0, 0, x.width, x.height); return Codigos.leer(p, x.width, x.height).map { c -> if (f == 1 || c.caja == null) c else Codigo(c.tipo, c.crudo, c.titulo, c.nota, c.datos, c.ojo, c.caja.map { it * f }.toIntArray()) } }
        lee(chica, if (chica === b) 1 else 2).ifEmpty { if (chica === b) emptyList() else lee(b, 1) }
    }
    val vacia get() = trozos.isEmpty() && foto == null

    companion object {
        fun limpiar(l: List<String>): List<String> { val r = ArrayList<String>(); for (x in l) { val t = x.replace(Regex("[\\s\\u200b\\u200e\\u200f]+"), " ").trim(); if (t.isEmpty() || t.none { it.isLetterOrDigit() } || t in r) continue; r += t }; return r }

        // ------------------------------------------------------------ como asistente digital
        fun deEstructura(e: AssistStructure?, foto: Bitmap?, pagina: String): Mirada {
            val l = ArrayList<Trozo>(); var app = ""
            if (e != null) { app = e.activityComponent?.packageName.orEmpty()
                for (i in 0 until e.windowNodeCount) e.getWindowNodeAt(i).let { w -> w.rootViewNode?.let { bajar(it, w.left, w.top, l, 0) } } }
            return Mirada(app, l, foto, pagina)
        }
        private fun bajar(n: AssistStructure.ViewNode, x: Int, y: Int, l: MutableList<Trozo>, hondo: Int) {
            if (n.visibility != View.VISIBLE || hondo > 60 || l.size > 1500) return
            val a = x + n.left; val b = y + n.top
            val clave = n.isAssistBlocked || esClave(n.inputType) || n.autofillHints?.any { it.contains("password", true) || it.contains("creditCard", true) } == true
            if (!clave) (n.text ?: n.contentDescription)?.toString()?.takeIf { it.isNotBlank() }?.let { l += Trozo(it.take(4000), Rect(a, b, a + n.width, b + n.height), n.isClickable) }
            for (i in 0 until n.childCount) bajar(n.getChildAt(i), a - n.scrollX, b - n.scrollY, l, hondo + 1)
        }
        private fun esClave(t: Int): Boolean { val v = t and InputType.TYPE_MASK_VARIATION; val c = t and InputType.TYPE_MASK_CLASS
            return c == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) || c == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD }

        // ------------------------------------------------------------ con el permiso de accesibilidad
        fun deNodos(raiz: AccessibilityNodeInfo?, foto: Bitmap?): Mirada {
            val l = ArrayList<Trozo>(); var pagina = ""
            fun baja(n: AccessibilityNodeInfo, hondo: Int) {
                if (!n.isVisibleToUser || hondo > 60 || l.size > 1500) return
                if (!n.isPassword) (n.text ?: n.contentDescription)?.toString()?.takeIf { it.isNotBlank() }?.let { t ->
                    val r = Rect(); n.getBoundsInScreen(r); l += Trozo(t.take(4000), r, n.isClickable)
                    if (pagina.isEmpty() && n.viewIdResourceName?.endsWith("url_bar") == true) pagina = t.let { if (it.contains("://")) it else "https://$it" }
                }
                for (i in 0 until n.childCount) n.getChild(i)?.let { baja(it, hondo + 1) }
            }
            raiz?.let { baja(it, 0) }
            return Mirada(raiz?.packageName?.toString().orEmpty(), l, foto, pagina)
        }
    }
}

/** Encuentra en un texto lo que se puede usar: enlaces, teléfonos, correos y códigos de verificación. Sin Android, para poder probarlo. */
object Hallazgos {
    private val ENLACE = Regex("(?i)\\b(?:https?://[^\\s<>«»\"]+|(?:www\\.)[a-z0-9-]+(?:\\.[a-z0-9-]+)+(?:/[^\\s<>«»\"]*)?|[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|mx|org|net|edu|gob|io|app|dev|tv|ly|me|gl|be)(?:/[^\\s<>«»\"]*)?)")
    private val CORREO = Regex("(?i)\\b[a-z0-9._%+-]+@[a-z0-9-]+(?:\\.[a-z0-9-]+)+\\b")
    private val TELEFONO = Regex("(?<![\\d/.,$-])(?:\\+?52[ -]?)?(?:1[ -]?)?(?:\\(\\d{2,3}\\)|\\d{2,3})[ .-]?\\d{3,4}[ .-]?\\d{2}[ .-]?\\d{2}(?![\\d/,-])")
    private val CODIGO = Regex("(?i)(?:c[oó]digo|clave|pin|token|verificaci[oó]n|otp|code)\\D{0,60}?\\b(\\d{3}[ -]?\\d{3}|\\d{4,8})\\b|\\b(\\d{3}[ -]?\\d{3}|\\d{4,8})\\b\\D{0,40}?(?:es tu|is your|es el)")

    fun enlaces(t: String): List<String> { val correos = CORREO.findAll(t).map { it.range }.toList(); return ENLACE.findAll(t).filter { m -> correos.none { m.range.first in it || it.first in m.range } }.map { it.value.trimEnd('.', ',', ')', ';', ':', '!', '?', '…') }.map { if (it.contains("://")) it else "https://$it" }.distinct().toList() }
    fun correos(t: String) = CORREO.findAll(t).map { it.value }.distinct().toList()
    fun telefonos(t: String) = TELEFONO.findAll(t).map { it.value.trim() }.filter { x -> x.count { it.isDigit() } in 10..13 }.distinctBy { x -> x.filter { it.isDigit() }.takeLast(10) }.toList()
    fun codigo(t: String): String? = CODIGO.find(t)?.let { m -> m.groupValues.drop(1).first { it.isNotEmpty() }.filter { it.isDigit() } }
    /** El renglón de la pantalla que más se parece a lo que pidió tocar. */
    fun <T> parecido(q: String, l: List<T>, dice: (T) -> String): T? {
        val x = Texto.plano(q); if (x.isEmpty()) return null
        return l.map { it to Texto.plano(dice(it)).let { d -> if (d == x) 1.0 else if (d.startsWith("$x ") || d.endsWith(" $x")) 0.93 else if (" $d ".contains(" $x ") && d.length < 60) 0.88 else Texto.parecido(d, x) } }.filter { it.second >= 0.75 }.maxByOrNull { it.second }?.first
    }
}
