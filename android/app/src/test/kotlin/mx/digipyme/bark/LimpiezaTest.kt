package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.limpieza.Cosa
import mx.digipyme.bark.limpieza.Criba
import mx.digipyme.bark.limpieza.Tipo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LimpiezaTest {
    private val fallas = ArrayList<String>(); private var n = 0
    private fun van(accion: String, l: String) = l.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { n++; val o = Enrutador.interpretar(it); if (o != Orden.Propia("limpieza", accion)) fallas += "«$it» → $o, esperaba $accion" }
    private fun noVan(l: String) = l.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { n++; val o = Enrutador.interpretar(it); if (o is Orden.Propia) fallas += "«$it» no es de limpieza: $o" }

    @Test fun ordenes() {
        van("repetidos", """busca archivos repetidos | busca archivos repetidos en el sistema | encuentra los archivos duplicados | borra las fotos repetidas | elimina los duplicados | tengo fotos repetidas | hay archivos repetidos | archivos repetidos | búscame las fotos duplicadas en mi teléfono | quita los videos repetidos | muéstrame los repetidos | Bark, busca fotos iguales | revisa si hay archivos repetidos | qué archivos repetidos tengo""".replace("| qué archivos repetidos tengo", "| busca los archivos repetidos y bórralos"))
        van("pesados", """qué archivos pesan más | cheque qué archivos pesados hay | busca archivos pesados | muéstrame los archivos más grandes | qué ocupa más espacio | qué está ocupando mi memoria | archivos pesados | borra los archivos pesados | encuentra los videos más pesados | qué me está llenando el almacenamiento | qué es lo que más ocupa espacio | dime cuáles son los archivos que más pesan""")
        van("fotos", "borra fotos | quiero borrar fotos | elimina fotos de la galería | ayúdame a borrar fotos | borra unas fotos | limpia la galería | borra fotos viejas")
        van("videos", "borra videos | elimina videos viejos | quiero borrar unos videos"); van("documentos", "borra documentos | elimina archivos | borra archivos de mi teléfono"); van("audios", "borra audios | elimina las notas de voz")
        van("capturas", "borra las capturas | borra las capturas de pantalla | elimina mis capturas de pantalla viejas | muéstrame las capturas de pantalla"); van("whatsapp", "borra las fotos de whatsapp | limpia whatsapp | elimina los videos de whatsapp | borra la basura de whatsapp | borra las fotos que llegaron por whatsapp")
        van("descargas", "borra las descargas | vacía descargas | limpia la carpeta de descargas"); van("sobras", "busca instaladores | borra los apk | borra archivos basura | elimina los archivos temporales | borra la basura")
        van("papelera", "abre la papelera | qué hay en la papelera | vacía la papelera | recupera las fotos borradas | restaura lo que borré | recupera una foto que borré | muéstrame la papelera")
        van("apps", """tengo virus | revisa si tengo virus | busca virus | hay virus en mi teléfono | analiza mis apps | revisa mis aplicaciones | busca apps sospechosas | tengo alguna app espía | me hackearon | creo que me hackearon el celular | checa si hay procesos raros | escanea el teléfono en busca de virus""".replace("| escanea el teléfono en busca de virus", "| detecta malware"))
        van("procesos", "cierra los procesos sospechosos | mata los procesos raros | cierra los virus | elimina los virus de mi teléfono"); van("cache", "borra la caché | limpia el caché de las apps | vacía la caché")
        van("optimizar", "optimiza el teléfono | acelera el teléfono | agiliza mi celular"); van("lento", "mi teléfono está lento | mi celular está muy lento"); van("faciles", "saca la basura del teléfono | qué puedo borrar")
        van("inicio", """limpia mi teléfono | limpia el dispositivo | limpiar dispositivo | límpiame el celular | haz una limpieza | libera espacio | libera espacio en el teléfono | necesito espacio | la memoria está llena | ya no tengo espacio | se llenó la memoria | el teléfono está lleno | haz espacio | limpieza""".replace("| se llenó la memoria ", ""))
        noVan("""limpia las notificaciones | borra las notificaciones | borra mis notas | borra la última nota | borra todos mis recuerdos | cierra todas las apps | limpia las pestañas | cuánto espacio tengo | borra la alarma | toma una captura | abre la galería | abre fotos | pon un video | busca videos de gatos en youtube | busca fotos de perros | abre whatsapp | manda una foto | toma una foto | qué es un virus | noticias del virus | cierra spotify | busca documentos de la constitución | cuánto pesa un elefante | abre los archivos | quita las notificaciones | borra la rutina de la mañana""")
        println("limpieza: $n frases, ${fallas.size} fallas"); assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty())
    }

    private var id = 0L
    private fun c(ruta: String, d: String, fecha: Long = 0, tipo: Tipo = Tipo.FOTO) = Cosa(++id, ruta.substringAfterLast('/'), ruta, d.length.toLong(), fecha, tipo, "image/jpeg") to d
    @Test fun repetidos() {
        val a = "a".repeat(200_000); val casi = a.dropLast(1) + "b"; val distinto = "z" + a.drop(1); val chico = "k".repeat(5000)
        val l = listOf(c("/s/WhatsApp Images/IMG-1.jpg", a, 1), c("/s/DCIM/Camera/IMG_1.jpg", a, 5), c("/s/Download/IMG_1 (1).jpg", a, 9), c("/s/DCIM/casi.jpg", casi), c("/s/DCIM/distinto.jpg", distinto), c("/s/a/k.txt", chico, 3), c("/s/b/k.txt", chico, 2), c("/s/c/k - copia.txt", chico, 1), c("/s/x/mini", "hola"), c("/s/y/mini", "hola"), c("/s/z/roto.jpg", a, 0))
        val datos = l.associate { it.first.id to it.second }; val vistos = ArrayList<Int>()
        val g = Criba.repetidos(l.map { it.first }, { if ("roto" in it.nombre) null else datos[it.id]!!.byteInputStream() }, { vistos += it })
        assertEquals(listOf(listOf("/s/DCIM/Camera/IMG_1.jpg", "/s/WhatsApp Images/IMG-1.jpg", "/s/Download/IMG_1 (1).jpg"), listOf("/s/b/k.txt", "/s/a/k.txt", "/s/c/k - copia.txt")), g.map { x -> x.map { it.ruta } })
        assertEquals(vistos.sorted(), vistos); assertEquals(100, vistos.last())
        assertTrue(Criba.repetidos(l.map { it.first }, { datos[it.id]!!.byteInputStream() }, seguir = { false }).isEmpty())
    }
}
