package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Guias
import mx.digipyme.bark.cerebro.Modulos
import mx.digipyme.bark.cerebro.Orden
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Varias órdenes en un solo mensaje, sin IA. Y lo que parece varias pero es una. */
class VariasTest {
    private val ahora = LocalDateTime.of(2026, 12, 23, 16, 40)
    private val apps = setOf("spotify", "whatsapp", "youtube", "chrome", "calculadora", "facebook")
    private fun de(t: String) = Enrutador.varias(t, { it.trim() in apps }, ahora)
    private val fallas = ArrayList<String>()
    private fun son(t: String, vararg o: Orden) { val r = de(t); if (r != o.toList()) fallas += "«$t» → $r" }
    private fun una(l: String) = l.split('|').map { it.trim() }.forEach { val r = de(it); if (r != null) fallas += "«$it» se partió: $r" }
    private fun revisar() = assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty())

    @Test fun variasOrdenes() {
        val luz = Orden.Linterna(true); val sube = Orden.Volumen("subir")
        for (t in listOf("prende la linterna y sube el volumen", "Bark, prende la linterna, sube el volumen", "prende la linterna y luego sube el volumen", "prende la linterna. Sube el volumen.", "por favor prende la linterna y después sube el volumen", "prende la linterna y también sube el volumen", "prende la linterna, y sube el volumen porfa")) son(t, luz, sube)
        son("abre spotify y whatsapp", Orden.AbrirApp("spotify"), Orden.AbrirApp("whatsapp"))
        son("abre whatsapp y pon rock", Orden.AbrirApp("whatsapp"), Orden.PonerMusica("rock", ""))
        son("pon bad bunny y sube el volumen al 80", Orden.PonerMusica("bad bunny", ""), Orden.Volumen("fijar", 80))
        son("sube el volumen y el brillo", sube, Orden.Brillo("subir"))
        son("qué hora es y cuánta batería tengo", Orden.Hora, Orden.Bateria)
        son("cierra todas las apps y borra las notificaciones", Orden.CerrarRecientes, Orden.BorrarNotificaciones)
        son("cierra todas las apps, borra las notificaciones y pon el volumen de la alarma al 100", Orden.CerrarRecientes, Orden.BorrarNotificaciones, Orden.Volumen("fijar", 100, "alarma"))
        son("pon una alarma a las 7 de la mañana y apaga la linterna", Orden.Alarma(LocalDateTime.of(2026, 12, 24, 7, 0), ""), Orden.Linterna(false))
        son("pon un temporizador de 10 minutos y pon música", Orden.Temporizador(600, ""), Orden.Musica("reproducir"))
        son("anota comprar leche y luego prende la linterna", Orden.Anotar("comprar leche"), luz)
        son("dime el clima y a cuánto está el dólar", Orden.Clima(), Orden.Cambio("USD", "MXN", 1.0))
        son("pausa la música y bloquea el teléfono", Orden.Musica("pausa"), Orden.Pantalla("bloquear"))
        son("cierra spotify y abre youtube", Orden.CerrarApp("spotify"), Orden.AbrirApp("youtube"))
        revisar()
    }

    @Test fun esUnaSola() {
        una("""pon una alarma a las 7 y media | anota comprar pan y leche | anota comprar pan y abrir la ventana | recuérdame mañana a las 5 comprar pan y prender la linterna | mándale un mensaje a Ana que diga ya llegué y prende la linterna
            | pon la vida y la muerte | pon ángeles y demonios | pon rock y pop | busca pan y chocolate | pon un temporizador de una hora y media | recuerda que me gusta el café y el pan | cuánto es 5 y 3 | quién fue Romeo y Julieta | prende la linterna
            | cuando te diga modo estudio, pon el volumen al 20 y anota estudiar
            | pon amor y control de rubén blades | pon la de tú y yo | agrega huevos y jamón a mis pendientes | noticias de méxico y estados unidos | qué es la oferta y la demanda | hola y adiós | ve al inicio | abre los ajustes de wifi""")
        revisar()
    }

    /** Cada forma que se le enseña a la IA tiene que entenderla el enrutador; si no, prometería algo que no pasa. */
    @Test fun loQueSeLeEnsenaALaIA() {
        val c = Class.forName("mx.digipyme.bark.cerebro.Manos").getDeclaredField("FORMAS").apply { isAccessible = true }.get(null) as String
        val datos = mapOf("APP" to "Spotify", "CANCIÓN" to "La Bikina", "ARTISTA" to "Luis Miguel", "TEXTO" to "comprar leche", "CIUDAD" to "Puebla", "TEMA" to "tecnología", "PERSONA" to "Benito Juárez", "LUGAR" to "Pachuca", "NOMBRE" to "Ana")
        for (f in c.split(';').map { it.trim() }.filter { it.isNotEmpty() }) {
            val t = datos.entries.fold(f) { a, (k, v) -> a.replace(Regex("\\b$k\\b"), v) }; val o = Enrutador.interpretar(t, ahora)
            if (o == null || o is Orden.Preguntar) fallas += "«$t» → $o"
        }
        revisar()
    }

    /** Los ejemplos de cada guía y de cada módulo se tienen que entender de verdad. */
    @Test fun guiasYModulos() {
        for (g in Guias.TODAS) { for (d in g.di + listOf(g.probar).filter { it.isNotEmpty() }) if ((de(d) ?: Enrutador.interpretar(d, ahora)?.takeIf { it !is Orden.Preguntar }) == null) fallas += "guía ${g.titulo}: «$d»"
            for (a in g.alias + g.titulo) if (Guias.buscar(a) !== null && Guias.buscar(a)!!.titulo != g.titulo) fallas += "«$a» lleva a ${Guias.buscar(a)!!.titulo}, no a ${g.titulo}"
            if (g.pasos.isEmpty() || g.di.isEmpty()) fallas += "${g.titulo} está vacía" }
        for (m in Modulos.TODOS) for (e in m.ejemplos) { val o = Enrutador.interpretar(e.replace(Regex("\\b[A-ZÁÉÍÓÚ]{3,}\\b"), "prueba"), ahora); if ((o as? Orden.Propia)?.modulo != m.nombre) fallas += "${m.nombre}: «$e» → $o" }
        fun es(t: String, titulo: String?) { val r = Enrutador.interpretar(t, ahora); if ((r as? Orden.ComoSeUsa)?.titulo != titulo) fallas += "«$t» → $r" }
        for (t in listOf("¿cómo uso las alarmas?", "enséñame a usar las alarmas", "cómo funcionan los recordatorios", "ayuda con las alarmas", "explícame cómo usar el temporizador", "enséñame a poner alarmas")) es(t, "Alarmas y recordatorios")
        es("cómo se usa la música", "Música del teléfono"); es("enséñame a cocinar", null); es("cómo funciona un motor", null); es("cómo funciona el corazón", null)
        revisar()
    }

    @Test fun loQueLeEnsenas() {
        fun es(t: String, o: Orden?) { val r = Enrutador.interpretar(t, ahora); if (r != o) fallas += "«$t» → $r" }
        es("cuando te diga modo estudio activa no molestar y pon lofi", Orden.Ensenar("modo estudio", "activa no molestar y pon lofi"))
        es("Bark, aprende que cuando diga buenas noches, bloquea el teléfono", Orden.Ensenar("buenas noches", "bloquea el telefono"))
        es("cuando diga ya llegué haz esto prende la linterna", Orden.Ensenar("ya llegue", "prende la linterna"))
        es("te voy a enseñar algo", Orden.Preguntar("Va. ¿Con qué frase me lo vas a pedir?", "cuando te diga "))
        es("cuando te diga modo estudio, anota repasar", Orden.Ensenar("modo estudio", "anota repasar"))
        es("cuando te diga hora de apuntes, escanea un documento", Orden.Ensenar("hora de apuntes", "escanea un documento"))
        es("cuando diga modo silencio activa no molestar", Orden.Ensenar("modo silencio", "activa no molestar"))
        es("cuando te diga ya llegué, recuérdame lavar en 10 minutos", Orden.Ensenar("ya llegue", "recuerdame lavar en 10 minutos"))
        es("cuando te diga modo estudio", Orden.Preguntar("¿Y qué hago cuando digas eso?", "cuando te diga modo estudio haz "))
        es("qué te he enseñado", Orden.LeerEnsenadas); es("olvida la orden modo estudio", Orden.OlvidarEnsenada("modo estudio"))
        revisar()
    }

    @Test fun laIAPorSuNombre() {
        fun es(t: String, o: Orden?) { val r = Enrutador.interpretar(t, ahora); if (r != o) fallas += "«$t» → $r" }
        es("pregúntale a Gemini cuál es el sentido de la vida", Orden.PreguntarIA("cual es el sentido de la vida")); es("usa la IA", Orden.UsarIA(true)); es("ya no uses gemini", Orden.UsarIA(false)); es("abre gemini", Orden.AbrirApp("gemini"))
        revisar()
    }
}
