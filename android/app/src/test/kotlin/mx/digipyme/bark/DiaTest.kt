package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.dia.Alarma
import mx.digipyme.bark.dia.OrdenesDia
import mx.digipyme.bark.dia.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Planes, calendario y alarmas: lo que se entiende y cómo se acomoda. */
class DiaTest {
    private val fallas = ArrayList<String>()
    private fun van(accion: String, l: String, vararg datos: Pair<String, String>) = l.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { val o = Enrutador.interpretar(it) as? Orden.Propia
        if (o?.modulo != "dia" || o.accion != accion || datos.any { (k, v) -> o[k] != v }) fallas += "«$it» → ${Enrutador.interpretar(it)}, esperaba $accion ${datos.toList()}" }
    private fun ya() = assertTrue(fallas.joinToString("\n", "\n"), fallas.isEmpty())

    @Test fun planes() {
        van("planear", "organiza mi día | organízame el día | planea mi día | ayúdame a organizar mi día | hazme un plan para hoy | dame un plan para el día | hazme un horario | bark acomoda mis pendientes | arma mi día | qué hago hoy | necesito un plan del día", "lista" to "")
        van("planear", "hazme un plan para mañana | organiza mi día de mañana | planea el día de mañana", "cuando" to "mañana")
        van("planear", "hazme un plan para mañana: gimnasio, tarea y súper | Hazme un plan de mañana con gimnasio, tarea y súper", "cuando" to "mañana", "lista" to "gimnasio, tarea y súper")
        van("planear", "organiza mi día, tengo que ir al súper, estudiar cálculo una hora y lavar", "lista" to "ir al súper, estudiar cálculo una hora y lavar")
        van("agregar", "agrega ir al gym a mi plan | pon ir al gym en mi plan del día", "texto" to "ir al gym")
        van("agregar", "agrega correr a mi plan de mañana", "texto" to "correr", "cuando" to "mañana"); van("agregar", "agrega correr a mi plan a las 5", "texto" to "correr a las 5")
        van("leer", "qué hay en mi plan | cuál es mi plan del día | qué tengo planeado hoy | léeme mi plan | cómo va mi día | qué me falta hoy")
        van("planear", "me ayudas a organizar mi día | quiero organizar mi día | necesito que me organices el día de mañana"); van("agregar", "agrega al plan estudiar a las 8", "texto" to "estudiar a las 8"); van("agregar", "agrega gimnasio a las 6 a mi día", "texto" to "gimnasio a las 6")
        van("pasar", "pasa el gimnasio a mañana | mueve el gimnasio para el viernes", "que" to "el gimnasio"); van("mes", "muéstrame el mes | enséñame mi semana | planea mi semana")
        van("abrir", "abre mi día | muéstrame mi plan | mi día"); van("hecho", "ya hice la tarea de mi plan | marca la tarea en mi plan como hecha", "que" to "la tarea")
        van("quitar", "quita el gym de mi plan | borra lo del gym de mi plan"); van("vaciar", "borra mi plan | vacía mi plan de hoy"); van("mover", "mueve el gimnasio a las 7 | cambia el gimnasio de mi plan a las 7", "que" to "el gimnasio"); ya()
    }

    @Test fun alarmas() {
        van("alarma", "pon una alarma a las 6 con La Bikina | ponme una alarma a las 6 con la canción La Bikina | despiértame a las 6 con La Bikina", "sonido" to "la bikina", "dias" to "0")
        van("alarma", "pon una alarma todos los días a las 6 | pon una alarma diario a las 6 de la mañana | despiértame todos los días a las 6 am", "dias" to "127", "sonido" to "")
        van("alarma", "despiértame con La Chona a las 7 | pon una alarma con La Chona a las 7", "sonido" to "la chona")
        van("sonido", "quiero que mi alarma suene con La Bikina | pon La Bikina de alarma | que la alarma suene con La Bikina", "sonido" to "la bikina"); van("sonido", "cámbiale la canción a la alarma | ponle otro sonido a mi alarma"); van("luego", "snooze | dame cinco minutos | cinco minutos más porfa")
        van("alarma", "pon una alarma de lunes a viernes a las 6 | pon una alarma a las 6 entre semana", "dias" to "31"); van("alarma", "pon una alarma los fines de semana a las 9 | ponme una alarma sábados y domingos a las 9", "dias" to "96")
        van("alarma", "pon una alarma los lunes a las 7 | pon una alarma cada lunes a las 7 de la mañana", "dias" to "1"); van("alarma", "pon una alarma los martes y jueves a las 7", "dias" to "10")
        van("sonido", "cambia el sonido de mi alarma | cambia el tono de la alarma | ponle música a mi alarma | elige el sonido de la alarma"); van("sonido", "cambia el sonido de mi alarma por campana", "sonido" to "campana")
        van("alarmas", "qué alarmas tengo | mis alarmas | abre mis alarmas | muéstrame las alarmas"); van("quitaralarma", "quita la alarma | borra la alarma | cancela la alarma de las 6 | apaga la alarma | quita todas las alarmas"); van("luego", "cinco minutos más | 5 minutitos más | pospón la alarma | déjame dormir otro ratito")
        van("propias", "que las alarmas suenen en Bark", "si" to "si"); van("propias", "que mis alarmas suenen en el reloj", "si" to ""); ya()
        for (t in listOf("pon una alarma a las 6", "despiértame a las 7 de la mañana")) assertTrue(t, Enrutador.interpretar(t) is Orden.Alarma)
        assertTrue(Enrutador.interpretar("pon el volumen de la alarma al 50") is Orden.Volumen)
    }

    /** Para despertar, «mañana a las 6» es en la mañana, y lo de todos los días no depende de la hora que es ahora. */
    @Test fun lasSeisDeLaManana() {
        val tarde = LocalDateTime.of(2027, 1, 4, 15, 30)
        for ((t, h) in listOf("despiértame mañana a las 6" to 6, "pon una alarma mañana a las 5 y media" to 5, "pon una alarma para mañana a las 6 de la tarde" to 18, "ponme una alarma mañana a las 7" to 7)) assertEquals(t, h, (Enrutador.interpretar(t, tarde) as Orden.Alarma).cuando.hour)
        for ((t, h) in listOf("pon una alarma de lunes a viernes a las 6" to 6, "pon una alarma todos los días a las 5 de la tarde" to 17, "ponme una alarma los lunes a las 7" to 7, "ponme una alarma mañana a las 5 y media con La Bikina" to 5)) assertEquals(t, h, LocalDateTime.parse((Enrutador.interpretar(t) as Orden.Propia)["cuando"]).hour)
        assertEquals(18, (Enrutador.interpretar("recuérdame comprar pan mañana a las 6", tarde) as Orden.Recordatorio).cuando.hour)
    }

    /** Que no se meta donde no va. */
    @Test fun platica() { for (t in listOf("tuve un mal día", "qué día es hoy", "mueve la página 3 a la 1", "no tengo planes", "cuál es el plan de estudios de medicina", "buenos días", "me gusta mi plan de celular", "pasa la canción", "cambia el brillo a 50", "otro día te cuento", "qué opinas de los planes de internet", "pasa la foto a mañana", "ese mes estuvo pesado", "la alarma de mi casa es cara", "quiero una alarma para mi coche")) assertTrue("«$t» → ${Enrutador.interpretar(t)}", (Enrutador.interpretar(t) as? Orden.Propia)?.modulo != "dia") }

    private val ahora = LocalDateTime.of(2027, 1, 4, 9, 7)
    @Test fun encargos() {
        val l = Plan.encargos("gimnasio una hora, hacer la tarea de cálculo hora y media, súper a las 5 y lavar la ropa", ahora)
        assertEquals(listOf("Gimnasio", "Hacer la tarea de cálculo", "Súper", "Lavar la ropa"), l.map { it.texto }); assertEquals(listOf(60, 90, 45, 45), l.map { it.dura }); assertEquals(listOf(-1, -1, 17 * 60, -1), l.map { it.desde })
        assertEquals(listOf("Pan y leche").size, Plan.encargos("estudiar dos horas y media", ahora).size); assertEquals(150, Plan.encargo("estudiar 2 horas y media", ahora).dura)
    }
    @Test fun acomodar() {
        val l = Plan.acomodar(listOf(Plan.Encargo("A", 60), Plan.Encargo("B", 60), Plan.Encargo("C", 30, 11 * 60)), listOf(9 * 60 + 30 until 10 * 60), 9 * 60 + 7)
        assertEquals(3, l.count { it.desde >= 0 }); for (x in l) for (y in l) if (x !== y) assertTrue("${x.texto} y ${y.texto} se enciman", x.desde + x.dura <= y.desde || y.desde + y.dura <= x.desde)
        for (x in l) assertTrue("${x.texto} cae en lo ocupado", x.desde >= 600 || x.desde + x.dura <= 570); assertEquals(11 * 60, l.first { it.texto == "C" }.desde); assertTrue(l.all { it.desde % 15 == 0 })
        assertEquals(-1, Plan.acomodar(listOf(Plan.Encargo("Z", 120)), emptyList(), 20 * 60)[0].desde)
        assertEquals(1, Plan.parecido(listOf(Plan.Encargo("Gimnasio"), Plan.Encargo("Hacer la tarea")), "la tarea")); assertEquals(-1, Plan.parecido(listOf(Plan.Encargo("Gimnasio")), "la tarea"))
    }
    @Test fun proxima() {
        assertEquals(ahora.toLocalDate().plusDays(1).atTime(6, 0), Alarma(1, 360, Alarma.DIARIO, "", "", "", true).proxima(ahora)); assertEquals(ahora.toLocalDate().atTime(10, 0), Alarma(1, 600, Alarma.HABILES, "", "", "", true).proxima(ahora))
        assertEquals(LocalDate.of(2027, 1, 9).atTime(10, 0), Alarma(1, 600, Alarma.FINDE, "", "", "", true).proxima(ahora)); assertEquals(LocalDate.of(2027, 1, 11).atTime(6, 0), Alarma(1, 360, 1, "", "", "", true).proxima(ahora))
        val f = LocalDateTime.of(2027, 1, 6, 5, 0); assertEquals(f, Alarma(1, 300, 0, "", "", "", true, f.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()).proxima(ahora))
        assertNull(Alarma(1, 360, 127, "", "", "", false).proxima(ahora)); assertEquals(10, OrdenesDia.dias("los martes y jueves")!!.first); assertNull(OrdenesDia.dias("mañana a las 6"))
    }
}
