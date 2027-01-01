package mx.digipyme.bark.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * El dibujo del logo animado de Bark, el mismo de la PC (nucleo-visual/CoreRenderer.js). Cada pieza se dibuja una sola vez, con su resplandor, en su propia capa;
 * en cada cuadro las capas solo se giran, se escalan y se suman, que es lo que el chip de video hace casi gratis.
 */
class Nucleo private constructor(private val r: Float, private val detalle: Detalle, ctx: Context) {
    private val app = ctx.applicationContext; private val f by lazy { formas(app) } // se leen aparte, junto con las capas
    enum class Detalle { ICONO, MEDIO, COMPLETO }
    private class Paleta(val principal: Int, val segundo: Int, val hondo: Int, val claro: Int)
    private class Capa(val b: Bitmap)
    class Pista(val largos: FloatArray, val puntos: FloatArray) {
        val largo = largos.last()
        fun en(d: Float, s: FloatArray) {
            if (d <= 0) { s[0] = puntos[0]; s[1] = puntos[1]; return }; if (d >= largo) { s[0] = puntos[puntos.size - 2]; s[1] = puntos.last(); return }
            var i = 1; while (largos[i] < d) i++; val t = (d - largos[i - 1]) / max(1e-6f, largos[i] - largos[i - 1]); for (k in 0..1) s[k] = puntos[i * 2 - 2 + k] + (puntos[i * 2 + k] - puntos[i * 2 - 2 + k]) * t
        }
    }
    /** Las formas, en un círculo de radio 1. */
    class Formas(ctx: Context) {
        private val j = JSONObject(ctx.assets.open("nucleo.json").use { it.readBytes().decodeToString() })
        val una = HashMap<String, Path>(); val varias = HashMap<String, List<Path>>()
        val pistas: List<Pista>; val trazos: List<Path>; val fuera: List<Boolean>
        fun numeros(k: String) = nums(j.getJSONArray(k)); fun pares(k: String) = j.getJSONArray(k).let { a -> List(a.length()) { nums(a.getJSONArray(it)) } }
        private fun nums(a: JSONArray) = FloatArray(a.length()) { a.getDouble(it).toFloat() }
        init {
            for (k in j.keys()) { if (k == "pistas" || k == "raiz" || k == "puntosNervio" || k == "pernos" || k == "brillos") continue; val x = j.get(k); if (x is JSONArray) varias[k] = List(x.length()) { trazo(x.getString(it)) } else una[k] = trazo(x as String) }
            val p = j.getJSONArray("pistas"); val l = List(p.length()) { p.getJSONObject(it) }; pistas = l.map { Pista(nums(it.getJSONArray("largos")), nums(it.getJSONArray("puntos"))) }; trazos = l.map { trazo(it.getString("d")) }; fuera = l.map { it.getString("zona") == "fuera" }
            una["collar"]!!.fillType = Path.FillType.EVEN_ODD
        }
    }

    @Volatile private var capas: Map<String, Capa> = emptyMap()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val suma = PorterDuffXfermode(PorterDuff.Mode.ADD); private val luces = arrayOfNulls<Luz>(4); private val m = Matrix(); private val a = FloatArray(2); private val b = FloatArray(2)
    private class Luz(val clave: Long, val s: Shader)
    private val penta = Path().apply { // un pentágono con las esquinas redondas, de radio 1
        val v = List(5) { polar(1.10f, it * SECTOR) }; val med = List(5) { val q = v[(it + 1) % 5]; floatArrayOf((v[it][0] + q[0]) / 2, (v[it][1] + q[1]) / 2) }; val k = 0.247f / 0.6466f // cuánto del lado ocupa la curva
        moveTo(med[4][0], med[4][1]); for (i in 0..4) { val e = med[(i + 4) % 5]; val s = med[i]; val c = v[i]; lineTo(c[0] + (e[0] - c[0]) * k, c[1] + (e[1] - c[1]) * k); quadTo(c[0], c[1], c[0] + (s[0] - c[0]) * k, c[1] + (s[1] - c[1]) * k); lineTo(s[0], s[1]) }; close()
    }
    val listo get() = capas.isNotEmpty()

    // ------------------------------------------------------------ las capas, una sola vez y fuera de la pantalla
    private inner class Pincel(val c: Canvas) {
        val q = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }; private val hechos = HashMap<Path, Path>()
        /** El trazo ya en pixeles: así el resplandor mide lo que debe. */
        fun x(t: Path) = hechos.getOrPut(t) { Path().also { t.transform(Matrix().apply { setScale(r, r) }, it); it.fillType = t.fillType } }
        fun grosor(g: Float, minimo: Float = 1f) = max(g * r, minimo)
        fun halo(col: Int, tam: Float) = if (tam <= 0) q.clearShadowLayer() else q.setShadowLayer(max(0.5f, (tam * r / 2 - 0.5f) / 0.57735f), 0f, 0f, col)
        fun raya(t: Path, col: Int, g: Float, minimo: Float = 1f) { q.shader = null; q.style = Paint.Style.STROKE; q.color = col; q.strokeWidth = grosor(g, minimo); c.drawPath(x(t), q) }
        fun llena(t: Path, col: Int, s: Shader? = null) { q.style = Paint.Style.FILL; q.color = col; q.shader = s; c.drawPath(x(t), q); q.shader = null }
        fun punto(px: Float, py: Float, ra: Float, col: Int, s: Shader? = null) { q.style = Paint.Style.FILL; q.color = col; q.shader = s; c.drawCircle(px * r, py * r, ra * r, q); q.shader = null }
        fun aro(px: Float, py: Float, ra: Float, col: Int, g: Float, minimo: Float = 1f) { q.shader = null; q.style = Paint.Style.STROKE; q.color = col; q.strokeWidth = grosor(g, minimo); c.drawCircle(px * r, py * r, ra * r, q) }
        /** Línea de neón: resplandor ancho, color, y un hilo claro al centro. */
        fun neon(t: Path, col: Int, claro: Int, g: Float, brillo: Float = 1f, ancho: Float = 0.05f) {
            halo(con(col, 0.9f * brillo), ancho); raya(t, con(col, brillo), g); halo(con(col, 0.9f * brillo), ancho * 0.35f); raya(t, con(col, brillo), g); halo(0, 0f)
            q.style = Paint.Style.STROKE; q.color = con(Hud.mezclar(col, claro, 0.75f), 0.85f * brillo); q.strokeWidth = max(grosor(g) * 0.42f, 0.7f); c.drawPath(x(t), q)
        }
        fun cinco(f: () -> Unit) { for (k in 0..4) { c.save(); c.rotate(k * 72f); f(); c.restore() } }
        fun disco(px: Float, py: Float, ra: Float, col: IntArray, en: FloatArray) = RadialGradient(px * r, py * r, max(0.5f, ra * r), col, en, Shader.TileMode.CLAMP)
    }
    private fun capa(radio: Float, pinta: Pincel.() -> Unit): Capa {
        val lado = ceil(radio * r).toInt() * 2 + 2; val b = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.translate(lado / 2f, lado / 2f); Pincel(c).pinta(); b.prepareToDraw(); return Capa(b)
    }
    private fun preparar() {
        val l = LinkedHashMap<String, Capa>(); val completo = detalle == Detalle.COMPLETO
        if (detalle == Detalle.ICONO) { PALETAS.forEachIndexed { i, q -> l["icono$i"] = capa(1.04f) { icono(q) } }; capas = l; return }
        l["m_helices"] = capa(0.78f) { cinco {
            halo(con(Color.BLACK, 0.9f), 0.03f); llena(f.una["silueta"]!!, 0xFF04070D.toInt()); halo(0, 0f)
            f.varias["placas"]!!.forEachIndexed { i, t -> val g = f.pares("brillos")[i]
                llena(t, Color.BLACK, LinearGradient(g[0] * r, g[1] * r, g[2] * r, g[3] * r, intArrayOf(0xFF46566F.toInt(), 0xFF222D40.toInt(), 0xFF121A28.toInt(), 0xFF0B111C.toInt(), 0xFF0E1623.toInt(), 0xFF26324A.toInt()), floatArrayOf(0f, 0.10f, 0.44f, 0.50f, 0.86f, 1f), Shader.TileMode.CLAMP)); raya(t, 0x577892B8, 0.0022f, 0.8f) }
            if (completo) f.varias["rejillas"]!!.forEach { raya(it, 0xFF02040A.toInt(), 0.007f) }
            val (x, y) = f.numeros("raiz").let { it[0] to it[1] }; punto(x, y, 0.029f, Color.BLACK, disco(x - 0.008f, y - 0.010f, 0.036f, intArrayOf(0xFF61728F.toInt(), 0xFF1C2638.toInt(), 0xFF080D16.toInt()), floatArrayOf(0.05f, 0.5f, 1f))); aro(x, y, 0.029f, 0x738CA6CC, 0.002f, 0.8f); punto(x, y, 0.014f, 0xFF03060C.toInt())
        } }
        l["m_aro"] = capa(0.96f) { val g = disco(0f, 0f, 0.928f, intArrayOf(0xFF26324A.toInt(), 0xFF131B2A.toInt(), 0xFF090E18.toInt(), 0xFF172133.toInt(), 0xFF43536E.toInt()), entre(0.876f, 0.928f, 0f, 0.14f, 0.5f, 0.84f, 1f))
            cinco { llena(f.una["aro"]!!, Color.BLACK, g); raya(f.una["aro"]!!, 0x4D7892B8, 0.002f, 0.8f); llena(f.una["conector"]!!, 0xFF0D1422.toInt()); raya(f.una["conector"]!!, 0x4D7892B8, 0.002f, 0.8f); f.pares("pernos").forEach { punto(it[0], it[1], 0.0085f, 0xFF35445E.toInt()); punto(it[0], it[1], 0.0042f, 0xFF05080F.toInt()) } } }
        l["m_collar"] = capa(0.34f) { punto(0f, 0f, 0.266f, 0xFF020409.toInt()); llena(f.una["collar"]!!, Color.BLACK, disco(0f, 0f, 0.306f, intArrayOf(0xFF05080F.toInt(), 0xFF1A2437.toInt(), 0xFF0B111C.toInt(), 0xFF3C4B66.toInt()), entre(0.262f, 0.306f, 0f, 0.2f, 0.6f, 1f))); raya(f.una["collar"]!!, 0x597892B8, 0.002f, 0.8f); cinco { llena(f.una["muescas"]!!, 0xFF04070D.toInt()) } }
        PALETAS.forEachIndexed { i, q -> luces(l, i, q, completo); if (i == 0) capas = HashMap(l) } // con el azul ya se puede enseñar; el morado llega enseguida
        capas = l
    }
    private fun luces(l: MutableMap<String, Capa>, i: Int, q: Paleta, completo: Boolean) {
        l["helices$i"] = capa(0.86f) { cinco {
            neon(f.una["filoVivo"]!!, q.principal, q.claro, 0.0088f, 1f, 0.055f); raya(f.una["filoTenue"]!!, con(q.segundo, 0.55f), 0.0034f); f.varias["juntas"]!!.forEach { neon(it, q.principal, q.claro, 0.0052f, 0.8f, 0.035f) }
            if (completo) { raya(f.una["nervio"]!!, con(q.principal, 0.62f), 0.0030f); raya(f.una["costilla"]!!, con(q.segundo, 0.55f), 0.0030f); halo(q.principal, 0.02f); f.pares("puntosNervio").forEach { punto(it[0], it[1], 0.0062f, con(q.claro, 0.9f)) }; halo(0, 0f) }
            val z = f.numeros("raiz"); halo(q.principal, 0.03f); aro(z[0], z[1], 0.0175f, con(q.principal, 0.95f), 0.005f); halo(0, 0f)
        } }
        l["circuitos$i"] = capa(0.90f) {
            cinco { f.trazos.forEachIndexed { k, t -> if (completo || !f.fuera[k] || k % 2 == 0) {
                halo(con(q.principal, 0.8f), 0.016f); raya(t, con(Hud.mezclar(q.segundo, q.principal, if (k % 3 == 0) 0.85f else 0.35f), 0.78f), 0.0036f); halo(0, 0f); val z = f.pistas[k].puntos
                for (e in 0..1) { val x = if (e == 0) z[0] else z[z.size - 2]; val y = if (e == 0) z[1] else z.last(); punto(x, y, 0.0088f, 0xFF02040A.toInt()); aro(x, y, 0.0088f, con(q.principal, 0.95f), 0.0034f); if (e == 1) punto(x, y, 0.0034f, con(q.claro, 0.9f)) } } } }
            raya(f.una["guia"]!!, con(q.segundo, 0.42f), 0.0028f)
        }
        l["aro$i"] = capa(1.02f) { cinco { neon(f.una["ranura"]!!, q.principal, q.claro, 0.0066f, 0.95f, 0.045f); raya(f.una["ranuraCorta"]!!, con(q.claro, 0.75f), 0.0030f); halo(q.principal, 0.04f); llena(f.una["conector"]!!, con(q.principal, 0.85f)); halo(0, 0f) } }
        l["borde$i"] = capa(1.12f) { raya(f.una["borde"]!!, con(q.segundo, 0.55f), 0.0030f); cinco { neon(f.una["corchetes"]!!, q.principal, q.claro, 0.0095f, 0.95f, 0.05f); raya(f.una["cejas"]!!, con(q.principal, 0.8f), 0.0036f) } }
        l["marcas$i"] = capa(1.02f) { this.q.strokeCap = Paint.Cap.BUTT; if (completo) raya(f.una["chicas"]!!, con(q.segundo, 0.62f), 0.0030f); raya(f.una["grandes"]!!, con(q.principal, 0.95f), 0.0048f) }
        l["collar$i"] = capa(0.38f) { halo(q.principal, 0.03f); cinco { llena(f.una["muescas"]!!, con(q.principal, 0.72f)) }; halo(q.principal, 0.035f); aro(0f, 0f, 0.262f, con(q.principal, 0.9f), 0.0048f) }
    }
    /** El logo en chico: las mismas cinco hélices, sin detalles que a ese tamaño solo ensucian. */
    private fun Pincel.icono(q: Paleta) {
        punto(0f, 0f, 0.945f, Color.BLACK); aro(0f, 0f, 0.945f, q.principal, 0.085f)
        val g = disco(0f, 0f, 0.85f, intArrayOf(Hud.mezclar(q.principal, q.claro, 0.25f), Hud.mezclar(q.principal, q.segundo, 0.45f)), floatArrayOf(0.35f, 1f)); val t = x(f.una["silueta"]!!)
        cinco { c.save(); c.scale(1.08f, 1.08f); this.q.style = Paint.Style.FILL_AND_STROKE; this.q.color = Color.BLACK; this.q.shader = g; this.q.strokeWidth = 0.062f * r; c.drawPath(t, this.q); c.restore() }
    }

    // ------------------------------------------------------------ un cuadro
    /** Dibuja con el centro en [cx], [cy]. [fuerza]: 1 normal, menos si está apagado. */
    fun dibujar(c: Canvas, cx: Float, cy: Float, v: Latido, fuerza: Float = 1f) {
        val k = capas; if (k.isEmpty()) return; val t = v.morado; val q = if (t <= 0f) PALETAS[0] else if (t >= 1f) PALETAS[1] else PALETAS.let { (x, y) -> Paleta(Hud.mezclar(x.principal, y.principal, t), Hud.mezclar(x.segundo, y.segundo, t), Hud.mezclar(x.hondo, y.hondo, t), Hud.mezclar(x.claro, y.claro, t)) }
        c.save(); c.translate(cx, cy)
        fun pega(n: String, giro: Float, e: Float, alfa: Float, luz: Boolean) { val b = k[n]?.b ?: return; if (alfa < 0.004f) return; p.shader = null; p.xfermode = if (luz) suma else null; p.alpha = (min(1f, alfa) * 255).roundToInt(); c.save(); c.rotate(giro); if (e != 1f) c.scale(e, e); c.drawBitmap(b, -b.width / 2f, -b.height / 2f, p); c.restore() }
        fun luz(n: String, giro: Float, e: Float, brillo: Float) { val z = brillo * fuerza; for (i in 0..1) { val w = (if (i == 0) 1 - t else t) * z; pega(n + i, giro, e, w, true); if (w > 1.02f) pega(n + i, giro, e, w - 1, true) } }
        val g = v.giro; val e = v.escala; val b = v.brillo; val rn = REPOSO + (MAXIMO - REPOSO) * e[Latido.NUCLEO]
        if (detalle == Detalle.ICONO) { luz("icono", g[Latido.HELICES], 1f, 0.9f + 0.1f * b[Latido.B_HELICES]); p.xfermode = null; p.shader = null; p.style = Paint.Style.FILL; p.color = con(q.claro, fuerza); c.drawCircle(0f, 0f, (0.20f + 0.10f * e[Latido.NUCLEO]) * r, p); c.restore(); return }

        // Aire luminoso detrás de todo. Llega a cero antes de la orilla: el fondo sigue siendo negro puro.
        val h = b[Latido.B_HALO] * fuerza; val ra = 0.985f / MARGEN
        disco(c, 0, ra, h, t) { x -> RadialGradient(0f, 0f, ra * r, intArrayOf(con(Hud.mezclar(q.hondo, q.principal, 0.4f), 0.55f * x), con(q.hondo, 0.42f * x), con(q.hondo, 0.16f * x), con(q.hondo, 0f)), floatArrayOf(0.043f, 0.38f, 0.72f, 1f), Shader.TileMode.CLAMP) }
        pega("m_aro", g[Latido.ARO], e[Latido.E_ARO], 1f, false); pega("m_helices", g[Latido.HELICES], e[Latido.E_HELICES], 1f, false)
        luz("borde", g[Latido.BORDE], e[Latido.E_BORDE], b[Latido.B_ARO]); luz("marcas", g[Latido.MARCAS], e[Latido.E_BORDE], b[Latido.B_ARO] * 0.9f); luz("aro", g[Latido.ARO], e[Latido.E_ARO], b[Latido.B_ARO])
        luz("circuitos", g[Latido.HELICES], e[Latido.E_HELICES], b[Latido.B_CIRCUITOS]); luz("helices", g[Latido.HELICES], e[Latido.E_HELICES], b[Latido.B_HELICES])

        // Pulsos que corren por las pistas.
        p.xfermode = suma; p.strokeCap = Paint.Cap.ROUND
        for (x in v.pulsos) { val z = f.pistas.getOrNull(x.pista) ?: continue; c.save(); c.rotate(g[Latido.HELICES] + x.sector * 72f); c.scale(e[Latido.E_HELICES], e[Latido.E_HELICES]); val cabeza = x.t * (z.largo + 0.12f); p.style = Paint.Style.STROKE
            for (i in 0..3) { z.en(cabeza - 0.03f * (i + 1), this.a); z.en(cabeza - 0.03f * i, this.b); if (this.a[0] == this.b[0] && this.a[1] == this.b[1]) continue; p.color = con(if (i == 0) q.claro else q.principal, x.fuerza * fuerza * (1 - i / 4f) * 0.95f); p.strokeWidth = max((0.0085f - i * 0.0011f) * r, 1.2f); c.drawLine(this.a[0] * r, this.a[1] * r, this.b[0] * r, this.b[1] * r, p) }
            if (cabeza < z.largo) { z.en(cabeza, this.a); p.style = Paint.Style.FILL; p.color = con(q.principal, 0.22f * x.fuerza * fuerza); c.drawCircle(this.a[0] * r, this.a[1] * r, 0.024f * r, p); p.color = con(q.claro, 0.8f * x.fuerza * fuerza); c.drawCircle(this.a[0] * r, this.a[1] * r, 0.008f * r, p) }; c.restore() }
        p.xfermode = null

        pega("m_collar", g[Latido.COLLAR], e[Latido.E_COLLAR], 1f, false); luz("collar", g[Latido.COLLAR], e[Latido.E_COLLAR], b[Latido.B_COLLAR]); centro(c, v, rn, q, t, fuerza)

        // Ondas de voz: salen del núcleo cuando empieza una sílaba fuerte.
        p.xfermode = suma; p.style = Paint.Style.STROKE; for (o in v.ondas) { p.color = con(q.principal, o.a); p.strokeWidth = (0.012f + 0.03f * o.r) * r; c.drawCircle(0f, 0f, o.r * r, p); p.color = con(q.claro, o.a * 0.8f); p.strokeWidth = max(0.003f * r, 1f); c.drawCircle(0f, 0f, o.r * r, p) }
        p.xfermode = null; p.style = Paint.Style.FILL; p.alpha = 255; c.restore()
    }

    private fun centro(c: Canvas, v: Latido, rn: Float, q: Paleta, t: Float, fuerza: Float) {
        val camara = 0.245f * v.escala[Latido.E_COLLAR]; val b = v.brillo[Latido.B_NUCLEO] * fuerza; val giro = v.giro[Latido.IRIS]; val h = v.brillo[Latido.B_HALO] * fuerza
        // Cámara oscura con las cinco hojas del iris, que se abren junto con el núcleo.
        p.xfermode = null; p.shader = null; p.style = Paint.Style.FILL; p.color = 0xFF010206.toInt(); c.drawCircle(0f, 0f, camara * r, p)
        disco(c, 1, camara, b, t + 2 * (rn / camara * 40).roundToInt()) { x -> RadialGradient(0f, 0f, camara * r, intArrayOf(con(q.principal, min(0.85f, 0.42f * x)), con(q.hondo, 0.35f * x)), floatArrayOf(min(0.95f, rn * 0.8f / camara), 1f), Shader.TileMode.CLAMP) }
        val abre = rn * 1.08f; val hoja = sqrt(max(0f, camara * camara - abre * abre * 0.6545f)); val corre = abre * sin(SECTOR / 2); p.xfermode = suma; p.style = Paint.Style.STROKE; p.color = con(q.segundo, 0.9f * fuerza); p.strokeWidth = max(0.0044f * r, 1f)
        if (hoja + corre > 0.004f) for (i in 0..4) { val x = giro * GRADO + i * SECTOR; val medio = x + SECTOR / 2; val n = abre * cos(SECTOR / 2); c.drawLine(sin(x) * abre * r, -cos(x) * abre * r, (sin(medio) * n + cos(medio) * hoja) * r, (-cos(medio) * n + sin(medio) * hoja) * r, p) }
        // El núcleo: un pentágono encendido desde adentro, con un filo claro y un segundo pentágono que gira al revés.
        val s = rn * r; p.xfermode = null; p.style = Paint.Style.FILL; p.color = 0xFF02040A.toInt(); c.save(); c.rotate(giro); c.scale(s, s); c.drawPath(penta, p)
        p.shader = luz(2, b, t, 1f) { x -> val z = min(1.25f, x); RadialGradient(0f, 0f, 1.08f, intArrayOf(con(Hud.mezclar(q.claro, Color.WHITE, min(1f, x * 0.8f)), min(1f, 0.25f + fuerza)), q.claro, q.principal, Hud.mezclar(q.principal, q.hondo, 0.55f), Hud.mezclar(q.principal, q.hondo, 0.35f)), floatArrayOf(0f, 0.14f + 0.10f * z, 0.34f + 0.16f * z, 0.80f, 1f), Shader.TileMode.CLAMP) }
        p.color = Color.BLACK; p.alpha = (255 * min(1f, 0.35f + 0.65f * fuerza)).roundToInt(); c.drawPath(penta, p); p.shader = null
        p.style = Paint.Style.STROKE; p.color = con(Hud.mezclar(q.principal, q.claro, 0.7f), min(1f, 0.55f + 0.4f * b) * fuerza); p.strokeWidth = max(0.0064f * r, 1f) / s; c.drawPath(penta, p); c.restore()
        c.save(); c.rotate(-giro * 0.6f); c.scale(s * 0.7f, s * 0.7f); p.color = con(q.claro, 0.5f * fuerza); p.strokeWidth = max(0.0026f * r, 0.8f) / (s * 0.7f); c.drawPath(penta, p); c.restore()
        // Resplandor que se derrama fuera del núcleo.
        val rh = rn * 2.5f + 0.10f; val i0 = min(0.6f, rn * 0.75f / rh); val i1 = min(0.7f, rn * 1.05f / rh)
        disco(c, 3, rh, h, t) { x -> RadialGradient(0f, 0f, rh * r, intArrayOf(con(q.principal, 0f), con(q.principal, 0f), con(q.principal, min(0.8f, 0.40f * x)), con(q.principal, min(0.3f, 0.09f * x)), con(q.principal, 0f)), floatArrayOf(0f, i0, i1, 0.78f, 1f), Shader.TileMode.CLAMP) }
    }
    /** Un disco de luz sumada. El degradado se guarda mientras se vea igual, para no crear uno en cada cuadro. */
    private fun disco(c: Canvas, cual: Int, radio: Float, brillo: Float, t: Float, haz: (Float) -> Shader) { p.shader = luz(cual, brillo, t, radio, haz); p.xfermode = suma; p.style = Paint.Style.FILL; p.color = Color.BLACK; c.drawCircle(0f, 0f, radio * r, p); p.shader = null; p.xfermode = null }
    private fun luz(cual: Int, brillo: Float, t: Float, radio: Float, haz: (Float) -> Shader): Shader {
        val n = (brillo * 40).roundToInt(); val clave = n.toLong() or ((t * 64).roundToInt().toLong() shl 12) or ((radio * 400).roundToInt().toLong() shl 36); luces[cual]?.let { if (it.clave == clave) return it.s }; return haz(n / 40f).also { luces[cual] = Luz(clave, it) }
    }

    companion object {
        /** Qué parte del lugar ocupa el logo; el resto es para el resplandor. */
        const val MARGEN = 0.84f
        private const val REPOSO = 0.128f; private const val MAXIMO = 0.225f; private const val SECTOR = 1.2566371f; private const val GRADO = PI.toFloat() / 180
        private val PALETAS = listOf(Paleta(0xFF00CFFF.toInt(), 0xFF2674FF.toInt(), 0xFF092662.toInt(), 0xFFD6F8FF.toInt()), Paleta(0xFFA020F0.toInt(), 0xFF6248FF.toInt(), 0xFF281068.toInt(), 0xFFECD8FF.toInt()))
        private val cola = Executors.newSingleThreadExecutor { Thread(it, "nucleo").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
        private var formas: Formas? = null; private val hechos = object : LinkedHashMap<Int, Nucleo>(4, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, Nucleo>?) = size > 3 }
        private fun polar(r: Float, a: Float) = floatArrayOf(sin(a) * r, -cos(a) * r)
        private fun con(c: Int, a: Float) = (c and 0xFFFFFF) or ((Color.alpha(c) * a.coerceIn(0f, 1f)).roundToInt() shl 24)
        private fun entre(a: Float, b: Float, vararg t: Float) = FloatArray(t.size) { (a + (b - a) * t[it]) / b }
        fun trazo(d: String) = Path().also { t -> val o = RectF(); Trazo.dictar(d, object : Trazo.Pluma {
            override fun mover(x: Float, y: Float) = t.moveTo(x, y); override fun linea(x: Float, y: Float) = t.lineTo(x, y); override fun cerrar() = t.close(); override fun curva(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) = t.cubicTo(x1, y1, x2, y2, x, y)
            override fun arco(cx: Float, cy: Float, r: Float, desde: Float, barre: Float) { o.set(cx - r, cy - r, cx + r, cy + r); t.arcTo(o, desde, barre, false) }
        }) }
        /** El núcleo para un cuadro de [lado] pixeles. Se prepara aparte y se guarda, así volver a una pantalla no cuesta nada. Avisa con [ya]. */
        fun de(ctx: Context, lado: Int, ya: () -> Unit): Nucleo = synchronized(hechos) {
            val l = min(lado, 1100); val d = if (l < 110) Detalle.ICONO else if (l < 260) Detalle.MEDIO else Detalle.COMPLETO; hechos.getOrPut(l) { Nucleo(l / 2f * if (d == Detalle.ICONO) 0.95f else MARGEN, d, ctx) }
        }.also { it.hacer(ya) }
        fun hecho(lado: Int) = synchronized(hechos) { hechos[min(lado, 1100)]?.listo == true }
        /** La versión sencilla, del mismo tamaño: está lista enseguida y se enseña mientras se dibuja la completa. */
        fun previo(ctx: Context, lado: Int, ya: () -> Unit): Nucleo? = if (lado < 110) null else min(lado, 1100).let { l -> Nucleo(l / 2f * MARGEN, Detalle.ICONO, ctx).also { it.hacer(ya) } }
        private fun Nucleo.hacer(ya: () -> Unit) { if (!listo) cola.execute { val t = android.os.SystemClock.uptimeMillis(); if (!listo) runCatching { preparar() }.onFailure { android.util.Log.e("Bark", "núcleo", it) }; android.util.Log.i("Bark", "núcleo $detalle listo en ${android.os.SystemClock.uptimeMillis() - t} ms"); ya() } }
        @Synchronized private fun formas(ctx: Context) = formas ?: Formas(ctx).also { formas = it }
        /** Quieto, para encabezados y avisos. */
        fun foto(ctx: Context, lado: Int): Bitmap = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888).also { b -> val n = Nucleo(lado / 2f * 0.95f, Detalle.ICONO, ctx); n.preparar(); n.dibujar(Canvas(b), lado / 2f, lado / 2f, Latido()) }
        fun soltar() = synchronized(hechos) { hechos.clear() }
    }
}
