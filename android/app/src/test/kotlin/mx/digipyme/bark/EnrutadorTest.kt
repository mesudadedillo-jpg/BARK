package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Calculadora
import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.texto.Numeros
import mx.digipyme.bark.texto.Texto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class EnrutadorTest {
    private val ahora = LocalDateTime.of(2026, 12, 23, 16, 40) // miércoles por la tarde
    private fun de(t: String) = Enrutador.interpretar(t, ahora)
    private fun a(dia: Int, h: Int, m: Int = 0, mes: Int = 12, ano: Int = 2026) = LocalDateTime.of(ano, mes, dia, h, m)

    @Test fun abreApps() {
        assertEquals(Orden.AbrirApp("whatsapp"), de("Bark, abre WhatsApp"))
        assertEquals(Orden.AbrirApp("spotify"), de("oye bart abre spotify por favor"))
        assertEquals(Orden.Camara("foto"), de("Abre la cámara"))
        assertEquals(Orden.AbrirAjustes("general"), de("abre los ajustes"))
        assertEquals(Orden.AbrirAjustes("wifi"), de("prende el wifi"))
    }

    @Test fun alarmas() {
        assertEquals(Orden.Alarma(a(24, 7), ""), de("Bark pone una alarma a las siete de la mañana"))
        assertEquals(Orden.Alarma(a(24, 6, 30), ""), de("despiértame a las seis y media de la mañana"))
        assertEquals(Orden.Alarma(a(23, 17), ""), de("pon una alarma a las cinco"))
        assertEquals(Orden.Alarma(a(24, 7), ""), de("pon una alarma mañana a las 7"))
        assertEquals(Orden.Alarma(a(23, 17, 45), ""), de("pon una alarma a las seis menos cuarto"))
        assertEquals(Orden.Alarma(a(24, 5, 15), "salir"), de("pon una alarma a las 5:15 am para salir"))
        assertTrue(de("pon una alarma") is Orden.Preguntar)
    }

    @Test fun temporizadores() {
        assertEquals(Orden.Temporizador(600, ""), de("Park pone un temporizador de diez minutos"))
        assertEquals(Orden.Temporizador(5400, ""), de("temporizador de una hora y media"))
        assertEquals(Orden.Temporizador(1800, ""), de("pon un temporizador de media hora"))
        assertEquals(Orden.Temporizador(300, "arroz"), de("pon un temporizador de 5 minutos para el arroz").let { (it as Orden.Temporizador).copy(nombre = it.nombre.removePrefix("el ")) })
        assertTrue(de("cuánto falta") is Orden.CuantoFalta)
        assertTrue(de("cancela el temporizador") is Orden.CancelarAvisos)
    }

    @Test fun recordatorios() {
        assertEquals(Orden.Recordatorio(a(23, 17), "sacar la ropa"), de("Bark, recuérdame a las cinco sacar la ropa"))
        assertEquals(Orden.Recordatorio(a(23, 17), "saque la ropa"), de("recuérdame a las 5 que saque la ropa"))
        assertEquals(Orden.Recordatorio(a(23, 17, 0), "apagar la estufa"), de("recuérdame en 20 minutos apagar la estufa"))
        assertEquals(Orden.Recordatorio(a(25, 9), "llamar a mamá"), de("recuérdame el viernes llamar a mamá"))
        assertEquals(Orden.Recordatorio(a(24, 16), "comprar pan"), de("recuérdame comprar pan mañana a las 4"))
        assertTrue(de("recuérdame comprar pan") is Orden.Preguntar)
    }

    @Test fun notasYRecuerdos() {
        assertEquals(Orden.Anotar("comprar tortillas y leche"), de("Bart anota comprar tortillas y leche"))
        assertEquals(Orden.LeerNotas, de("léeme mis notas"))
        assertEquals(Orden.AgregarPendiente("entregar el reporte"), de("agrega entregar el reporte a mis pendientes"))
        assertEquals(Orden.LeerPendientes, de("¿qué pendientes tengo?"))
        assertEquals(Orden.CompletarPendiente("entregar el reporte"), de("marca entregar el reporte como hecho"))
        assertEquals(Orden.Recordar("mi color favorito es el negro"), de("recuerda que mi color favorito es el negro"))
        assertEquals(Orden.LeerRecuerdos, de("¿qué sabes de mí?"))
        assertTrue(de("olvida lo de mi color favorito")!!.delicada)
        assertTrue(de("borra todas mis notas")!!.delicada)
    }

    @Test fun telefono() {
        assertEquals(Orden.Linterna(true), de("Bark prende la linterna"))
        assertEquals(Orden.Linterna(false), de("apaga la linterna"))
        assertEquals(Orden.Volumen("subir"), de("Bark, sube el volumen"))
        assertEquals(Orden.Volumen("fijar", 40), de("pon el volumen al cuarenta"))
        assertEquals(Orden.Volumen("silenciar"), de("quita el sonido"))
        assertEquals(Orden.Bateria, de("Bark, ¿cuánta batería tengo?"))
        assertEquals(Orden.GuardarContacto("mamá", "7751234567"), de("el número de mi mamá es 775 123 4567"))
        assertEquals(Orden.Llamar("mama"), de("llama a mi mamá"))
        assertEquals(Orden.Mensaje("mama", "ya voy"), de("mándale un WhatsApp a mamá que diga ya voy"))
        assertTrue(de("llama a mamá")!!.delicada)
    }

    @Test fun musicaYConsultas() {
        assertEquals(Orden.Musica("pausa"), de("pausa la música"))
        assertEquals(Orden.Musica("siguiente"), de("siguiente canción"))
        assertEquals(Orden.PonerMusica("daft punk", "spotify"), de("pon algo de Daft Punk en Spotify"))
        assertEquals(Orden.Hora, de("Oye Bark, ¿qué hora es?"))
        assertEquals(Orden.Fecha(), de("¿qué día es hoy?"))
        assertEquals(Orden.Buscar("recetas de carnitas", "google"), de("busca recetas de carnitas"))
        assertEquals(Orden.Buscar("pachuca", "maps"), de("cómo llego a Pachuca"))
        assertEquals(Orden.Callar, de("Bark, cállate"))
        assertEquals(Orden.Dormir, de("duérmete"))
        assertEquals(Orden.PausarEscucha(3600), de("deja de escuchar por una hora"))
    }

    @Test fun cuentas() {
        fun c(t: String) = Calculadora.evaluar((de(t) as Orden.Calcular).expresion)
        assertEquals("100", c("Bark, ¿cuánto es veinticinco por cuatro?"))
        assertEquals("45", c("cuánto es el 15 por ciento de 300"))
        assertEquals("12", c("cuánto es la raíz de 144"))
        assertEquals("17.5", c("cuánto es 35 entre 2"))
        assertEquals("1234", c("cuánto es mil doscientos más treinta y cuatro"))
        assertEquals("30", c("suma 10 y 20"))
        assertNull(Calculadora.evaluar("5/0"))
    }

    /** Lo que es plática se lo queda el modelo: el enrutador no debe inventar una orden. */
    @Test fun platicaNoEsOrden() {
        for (t in listOf("Hola Bark, ¿cómo estás?", "cuéntame un chiste", "¿qué opinas de los videojuegos?", "estoy cansado",
            "gracias", "me gusta mucho la música", "ayer fui a la tienda", "¿por qué el cielo es azul?"))
            assertNull(t, de(t))
    }

    @Test fun llamado() {
        for (t in listOf("Bark, abre", "Bart abre", "Barque abre", "oye bark abre", "hola barc abre", "Park abre", "Mark abre", "barcoabre".replace("co", "k"))) assertEquals(t, "abre", Texto.quitarLlamado(t))
        for (t in listOf("bark", "Oye Bark, ¿qué hora es?", "Bart anota")) assertTrue(t, Texto.empiezaConLlamado(t))
        for (t in listOf("El barco llegó", "Vamos al bar", "Vamos a comer", "Mañana tengo clase", "La barba le creció", "Compré una barra", "Para mañana", "Barcelona ganó", "Barato", "Parte la carta"))
            assertFalse(t, Texto.empiezaConLlamado(t))
    }

    @Test fun numeros() {
        assertEquals("25 por 4", Numeros.aCifras("veinticinco por cuatro"))
        assertEquals("a las 5 30", Numeros.aCifras("a las cinco treinta"))
        assertEquals("45 minutos", Numeros.aCifras("cuarenta y cinco minutos"))
        assertEquals("2026", Numeros.aCifras("dos mil veintiseis"))
        assertEquals("una alarma", Numeros.aCifras("una alarma"))
        assertEquals("Son las cinco y media de la tarde", Numeros.enPalabras("Son las 5:30 pm"))
        assertEquals("Cuesta mil doscientos pesos con cincuenta centavos", Numeros.enPalabras("Cuesta $1,200.50"))
        assertEquals("tres punto catorce", Numeros.enPalabras("3.14"))
        assertEquals("veintiún mil", Numeros.enPalabras("21000"))
    }

    @Test fun textoParaVoz() {
        assertEquals("Tienes el ochenta por ciento.", Texto.paraVoz("**Tienes** el 80%. 🔋"))
        assertEquals("Mira el enlace", Texto.paraVoz("Mira https://ejemplo.com/a?b=1"))
        assertEquals(listOf("Listo. Ya abrí la aplicación que pediste."), Texto.frases("Listo. Ya abrí la aplicación que pediste."))
    }

    /** El dictado escribe «Bark» de muchas maneras; las dudosas solo cuentan si el detector también lo oyó. */
    @Test fun formasDelLlamado() {
        assertEquals("cuánta batería tengo", mx.digipyme.bark.texto.Texto.despuesDelLlamado("Bark, cuánta batería tengo"))
        assertEquals("prende la linterna", mx.digipyme.bark.texto.Texto.despuesDelLlamado("Oye Barc prende la linterna"))
        assertEquals(null, mx.digipyme.bark.texto.Texto.despuesDelLlamado("Var cuánta batería tengo"))
        assertEquals(true, mx.digipyme.bark.texto.Texto.quizaLlamado("Var cuánta batería tengo"))
        assertEquals("cuánta batería tengo", mx.digipyme.bark.texto.Texto.quitarLlamado("Var cuánta batería tengo"))
        assertEquals("qué hora es?", mx.digipyme.bark.texto.Texto.quitarLlamado("¿Varr qué hora es?"))
        for (x in listOf("Barcelona ganó ayer", "Vamos al parque", "El barco zarpó", "Para mañana")) assertEquals(x, false, mx.digipyme.bark.texto.Texto.quizaLlamado(x))
    }

    /** Formas de pedirlo sin nombrar la función: mejor aquí que dejárselo a un modelo chico. */
    @Test fun coloquial() {
        assertEquals(Orden.Linterna(true), de("está muy oscuro aquí, échame luz"))
        assertEquals(Orden.Volumen("bajar"), de("le puedes bajar tantito a la música"))
        assertEquals(Orden.Volumen("subir"), de("súbele un poco a la música"))
        assertEquals(Orden.AbrirApp("youtube"), de("quiero ver videos en YouTube"))
        assertEquals(Orden.Anotar("comprar pilas"), de("no se me vaya a olvidar comprar pilas, apúntalo por ahí"))
        assertEquals(Orden.Alarma(a(24, 6), ""), de("oye necesito levantarme temprano, como a las seis"))
        assertEquals(Orden.Alarma(a(24, 7, 30), ""), de("tengo que despertarme mañana a las siete y media"))
        for (t in listOf("hay que levantar la mesa", "quiero ver una película", "me cuesta despertar", "no me gusta la música")) assertNull(t, de(t))
    }
}
