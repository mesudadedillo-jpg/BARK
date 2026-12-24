package mx.digipyme.bark

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Un servidor mínimo en esta misma máquina, para probar lo que sale y cómo se lee lo que llega sin usar claves ni servicios reales. */
class ServidorDePrueba(private val responder: (Peticion) -> Contestacion) : AutoCloseable {
    class Peticion(val metodo: String, val ruta: String, val cabeceras: Map<String, String>, val cuerpo: String)
    class Contestacion(val codigo: Int = 200, val cuerpo: String = "", val tipo: String = "application/json", val cabeceras: Map<String, String> = emptyMap(), val demora: Long = 0)

    private val s = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${s.localPort}"
    val peticiones = CopyOnWriteArrayList<Peticion>()

    init { thread(isDaemon = true) { while (!s.isClosed) { val c = runCatching { s.accept() }.getOrNull() ?: break; thread(isDaemon = true) { c.use { x -> runCatching {
        val e = x.getInputStream().buffered(); val o = x.getOutputStream()
        fun linea(): String { val b = StringBuilder(); while (true) { val n = e.read(); if (n < 0 || n == '\n'.code) break; if (n != '\r'.code) b.append(n.toChar()) }; return b.toString() }
        val (m, r) = linea().split(' ')
        val h = generateSequence { linea().ifEmpty { null } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val n = h["content-length"]?.toInt() ?: 0; val b = ByteArray(n); var i = 0; while (i < n) { val k = e.read(b, i, n - i); if (k < 0) break; i += k }
        val p = Peticion(m, r, h, b.decodeToString()); peticiones += p
        val a = responder(p); val q = a.cuerpo.toByteArray()
        if (a.demora > 0) { o.write("HTTP/1.1 ${a.codigo} X\r\nContent-Type: ${a.tipo}\r\nConnection: close\r\n\r\n".toByteArray()); o.flush(); Thread.sleep(a.demora) }
        else o.write(("HTTP/1.1 ${a.codigo} X\r\nContent-Type: ${a.tipo}\r\nContent-Length: ${q.size}\r\nConnection: close\r\n" + a.cabeceras.entries.joinToString("") { "${it.key}: ${it.value}\r\n" } + "\r\n").toByteArray())
        o.write(q); o.flush()
    } } } } } }
    override fun close() = s.close()
}
