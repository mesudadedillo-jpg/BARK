package mx.digipyme.bark.conectores

import android.content.Context
import mx.digipyme.bark.ia.Claves
import mx.digipyme.bark.ia.Herramienta
import org.json.JSONArray
import org.json.JSONObject

/** Los servicios que conectaste. La lista va aquí; el permiso o la clave de cada uno, cifrado en [Claves]. */
class Conectores(private val ctx: Context) {
    class Conector(val id: String, val nombre: String, val url: String, var activo: Boolean = true, /** No preguntar antes de cambiar cosas. */ var confiado: Boolean = false, var utiles: List<Mcp.Util> = emptyList(), var apagadas: Set<String> = emptySet()) {
        val usables get() = utiles.filter { it.nombre !in apagadas }
        fun json(): JSONObject = JSONObject().put("id", id).put("nombre", nombre).put("url", url).put("activo", activo).put("confiado", confiado).put("utiles", JSONArray(utiles.map { it.json() })).put("apagadas", JSONArray(apagadas.toList()))
    }
    private val datos = ctx.getSharedPreferences("bark_conectores", Context.MODE_PRIVATE); private val claves = Claves(ctx)

    fun todos(): List<Conector> = JSONArray(datos.getString("lista", "[]")).let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).run {
        Conector(getString("id"), getString("nombre"), getString("url"), getBoolean("activo"), getBoolean("confiado"), getJSONArray("utiles").let { u -> (0 until u.length()).map { Mcp.Util.de(u.getJSONObject(it)) } }, getJSONArray("apagadas").let { u -> (0 until u.length()).map { u.getString(it) }.toSet() }) } } }
    fun guardar(c: Conector) { datos.edit().putString("lista", JSONArray(((todos().filter { it.id != c.id }) + c).map { it.json() }).toString()).apply() }
    fun quitar(c: Conector) { claves.borrar(llave(c.id)); datos.edit().putString("lista", JSONArray(todos().filter { it.id != c.id }.map { it.json() }).toString()).apply() }
    private fun llave(id: String) = "conector_$id"

    /** Conecta y trae sus herramientas. Con [clave] vacía intenta sin permiso y, si lo pide, abre su página en el navegador. */
    fun conectar(nombre: String, url: String, clave: String, abrir: (String) -> Unit, sigue: () -> Boolean): Conector {
        val u = url.trim(); if (!Mcp.segura(u)) throw ErrorMcp(ErrorMcp.Tipo.SERVICIO, "La dirección debe empezar con https.")
        val id = (nombre.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.take(12).ifEmpty { "servicio" }).let { b -> val otros = todos().filter { it.url != u }.map { it.id }; generateSequence(1) { it + 1 }.map { if (it == 1) b else "$b$it" }.first { it !in otros } }
        val c = Conector(id, nombre, u); if (clave.isNotBlank()) claves.guardar(llave(id), CLAVE + clave.trim()) else claves.borrar(llave(id))
        try {
            c.utiles = try { cliente(c).herramientas() } catch (e: ErrorMcp) {
                if (e.tipo != ErrorMcp.Tipo.PERMISO) throw e
                if (clave.isNotBlank()) throw ErrorMcp(ErrorMcp.Tipo.PERMISO, "$nombre no aceptó esa clave.")
                claves.guardar(llave(id), OAUTH + Permiso(u, nombre).pedir(e.reto, abrir, sigue).json()); cliente(c).herramientas()
            }
        } catch (e: Exception) { if (todos().none { it.id == id }) claves.borrar(llave(id)); throw e }
        // Cada herramienta ocupa lugar en cada pregunta: si trae muchísimas, se prenden las primeras y las demás se eligen a mano.
        c.apagadas = c.utiles.drop(TOPE).map { it.nombre }.toSet(); guardar(c); return c
    }
    fun actualizar(c: Conector): Conector { val u = cliente(c).herramientas(); val antes = c.utiles.map { it.nombre }.toSet(); c.apagadas = c.apagadas + u.map { it.nombre }.filter { it !in antes }.drop((TOPE - c.usables.size).coerceAtLeast(0)); c.utiles = u; guardar(c); return c }

    private fun permiso(c: Conector): String? {
        val t = claves.leer(llave(c.id)) ?: return null
        if (t.startsWith(CLAVE)) return t.removePrefix(CLAVE)
        // Uno a la vez: varios servicios cancelan todo si se renueva dos veces con el mismo permiso.
        synchronized(TURNO) {
            val d = Permiso.Datos.de((claves.leer(llave(c.id)) ?: return null).removePrefix(OAUTH)); if (!d.vencido) return d.acceso
            val n = Permiso(c.url, c.nombre).renovar(d); claves.guardar(llave(c.id), OAUTH + n.json()); return n.acceso
        }
    }
    private fun cliente(c: Conector) = VIVOS.getOrPut(c.id + c.url) { Mcp(c.url, c.nombre) { permiso(c) } }
    fun usar(c: Conector, util: String, args: JSONObject): Mcp.Resultado = cliente(c).usar(c.utiles.first { it.nombre == util }, args)

    /** Lo que se le ofrece a la IA. El nombre lleva el conector para saber a quién regresar la llamada. */
    fun herramientas(): List<Herramienta> = todos().filter { it.activo }.flatMap { c -> c.usables.map { Herramienta(clave(c, it), "[${c.nombre}] ${it.titulo}. ${it.descripcion}", it.esquema) } }.take(120)
    fun de(llamada: String): Pair<Conector, Mcp.Util>? { if (!llamada.startsWith("c_")) return null; for (c in todos()) if (c.activo) for (u in c.usables) if (clave(c, u) == llamada) return c to u; return null }

    companion object {
        private const val CLAVE = "clave:"; private const val OAUTH = "oauth:"; const val TOPE = 40
        private val TURNO = Any(); private val VIVOS = java.util.concurrent.ConcurrentHashMap<String, Mcp>()
        fun clave(c: Conector, u: Mcp.Util): String { val n = "c_${c.id}_" + u.nombre.replace(Regex("[^A-Za-z0-9_-]"), "_"); return if (n.length <= 60) n else n.take(52) + "_" + (u.nombre.hashCode().toUInt() % 1_000_000u) }
    }

    /** [paginaClave] vacía = se conecta con tu cuenta, en su página. */
    class Conocido(val nombre: String, val url: String, val paraQue: String, val paginaClave: String = "", val nota: String = "")
    val conocidos = listOf(
        Conocido("Notion", "https://mcp.notion.com/mcp", "Buscar, leer y escribir tus páginas.", nota = "Entras con tu cuenta en la página de Notion."),
        Conocido("Linear", "https://mcp.linear.app/mcp", "Ver y crear tareas de tus proyectos.", nota = "Entras con tu cuenta en la página de Linear."),
        Conocido("GitHub", "https://api.githubcopilot.com/mcp/", "Tus repositorios, issues y pull requests.", "https://github.com/settings/personal-access-tokens", "Necesita una clave tuya: créala solo con los permisos que quieras darme."),
        Conocido("Zapier", "https://mcp.zapier.com/api/v1/connect", "Gmail, Google Calendar, Sheets y miles más, a través de tu cuenta de Zapier.", "https://mcp.zapier.com", "Necesita una cuenta de Zapier. Ahí eliges qué apps y acciones, y creas la clave. Zapier puede cobrar según tu plan."),
    )
}
