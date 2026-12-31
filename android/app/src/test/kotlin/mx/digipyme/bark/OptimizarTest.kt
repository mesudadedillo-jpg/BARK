package mx.digipyme.bark

import mx.digipyme.bark.cerebro.Arreglos
import mx.digipyme.bark.cerebro.Enrutador
import mx.digipyme.bark.cerebro.Modulos
import mx.digipyme.bark.cerebro.Orden
import mx.digipyme.bark.limpieza.AvisoLimpieza
import mx.digipyme.bark.limpieza.Criba
import mx.digipyme.bark.limpieza.Cosa
import mx.digipyme.bark.limpieza.Diagnostico
import mx.digipyme.bark.limpieza.Freno
import mx.digipyme.bark.limpieza.Medidas
import mx.digipyme.bark.limpieza.Tipo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizarTest {
    private fun accion(t: String) = (Enrutador.interpretar(t) as? Orden.Propia)?.takeIf { it.modulo == "limpieza" }?.accion
    /** Lo que haría Bark: directo, preguntando («?accion») o nada. */
    private fun queHace(t: String): String? = accion(t) ?: if (Enrutador.interpretar(t).let { it != null && it !is Orden.Saber }) "otra" else Modulos.quiza(Arreglos.limpiar(t))?.let { (if (it.pregunta != null) "?" else "") + (it.orden as Orden.Propia).accion }
    private fun todas(a: String, vararg f: String) { val mal = f.map { it to queHace(it) }.filter { it.second != a }; assertTrue("$a: $mal", mal.isEmpty()) }

    @Test fun ordenesDirectas() {
        todas("lento", "por qué está lento mi teléfono", "¿Por qué mi celular está tan lento?", "mi teléfono está muy lento", "mi cel anda bien lento", "el celular se traba mucho", "mi teléfono se está trabando", "se me traba el teléfono", "mi teléfono va lentísimo", "está lento el celular", "mi celular se calienta mucho", "revisa mi teléfono", "haz un diagnóstico del teléfono", "cómo está mi teléfono",
            "qué está haciendo lento mi teléfono", "el teléfono se pasma", "mi celular no responde", "por qué se traba mi celular", "mi teléfono se congela a cada rato", "Bark, ¿por qué tarda tanto mi teléfono?", "checa la velocidad de mi teléfono")
        todas("optimizar", "optimiza mi teléfono", "optimiza el celular", "optimizar", "acelera mi teléfono", "haz que mi teléfono vaya más rápido", "haz más rápido mi celular", "pon más rápido el teléfono", "arregla mi teléfono lento", "quiero que mi teléfono vaya más rápido", "quiero que abra las apps más rápido", "libera memoria ram", "mejora el rendimiento del teléfono", "agiliza mi celular", "dale mantenimiento a mi teléfono")
        todas("sin_usar", "qué apps no uso", "muéstrame las apps que no uso", "desinstala las aplicaciones que ya no uso")
        todas("inicio", "limpia mi teléfono", "libera espacio", "ya no tengo espacio", "la memoria está llena", "mi teléfono está lleno", "haz una limpieza")
    }

    @Test fun parecidasYMalOidas() {
        todas("lento", "oye fíjate que mi teléfono últimamente anda como lento", "este aparato está de la patada de lento", "siento el celular medio trabado", "mi cel está lente", "mi celular va bien despacio", "qué onda con mi teléfono que se trava", "el android me anda laggeando", "se siente pesado y lento el teléfono")
        todas("optimizar", "octimiza el celular", "me puedes optimisar tantito el teléfono", "aselera mi cel", "le hace falta mantenimiento a este teléfono")
        todas("inicio", "límpiame tantito el celular", "linpia mi telefono", "ya casi no le cabe nada al teléfono, libérale espacio", "limpiesa del telefono")
        todas("apps", "creo que mi teléfono tiene un birus", "siento que mi celular está hackeado")
        todas("faciles", "saca la basura del teléfono", "mi cel está lleno de basura", "quita la chatarra del celular")
    }

    @Test fun unaPalabraSueltaPregunta() {
        todas("?lento", "lento", "está lento", "anda muy trabado", "se calienta", "va despacio"); todas("?inicio", "saturado", "está sucio y saturado"); todas("?optimizar", "mantenimiento", "que vaya más fluido"); todas("?faciles", "la basura", "pura chatarra"); todas("?repetidos", "hay duplicado")
    }

    @Test fun loQueNoEs() {
        for (t in listOf("el internet está lento", "estoy muy lento hoy", "mi perro anda lento", "qué calor hace", "saca la basura de la casa", "no limpies el teléfono", "no quiero borrar nada", "mi mamá tiene un virus", "limpia la cocina mañana", "qué teléfono me recomiendas que no sea lento", "quiero comprar un celular más rápido", "cuéntame un chiste", "hola", "me siento pesado", "la tortuga es un animal lento que vive muchos años en el mar y en la tierra y nadie sabe por qué"))
            assertTrue("$t -> ${queHace(t)}", queHace(t).let { it == null || it == "otra" })
        assertTrue(Enrutador.interpretar("cierra todas las apps") is Orden.CerrarRecientes); assertTrue(Enrutador.interpretar("borra las notificaciones") is Orden.BorrarNotificaciones); assertTrue(Enrutador.interpretar("pon una alarma a las 7") is Orden.Alarma)
    }

    @Test fun conVozYSinVoz() {
        fun si(v: Boolean?, vararg f: String) { val mal = f.map { it to (Enrutador.interpretar(it) as? Orden.Hablar)?.si }.filter { it.second != v }; assertTrue("$v: $mal", mal.isEmpty()) }
        si(false, "desactiva el modo voz", "desactiva la voz", "apaga tu voz", "quita la voz", "sin voz", "modo texto", "ponte en modo texto", "contéstame por escrito", "respóndeme sin hablar", "solo escríbeme", "ya no me contestes en voz alta", "no quiero que me hables", "no digas todo en voz alta", "solo texto", "apaga la voz por favor", "quédate mudo", "silencia tu voz", "escríbeme en vez de hablar", "desactiva las respuestas por voz")
        si(true, "activa la voz", "activa el modo voz", "prende tu voz", "vuelve a hablar", "ya puedes hablar", "habla otra vez", "contéstame con voz", "contesta en voz alta", "quita el modo texto", "quiero que me hables", "pon la voz", "háblame en voz alta")
        si(null, "deja de hablar", "cállate", "silencio", "deja de escucharme", "pon la voz de Luis Miguel", "sube la voz", "habla a mi mamá", "graba una nota de voz", "busca voz en google")
        assertEquals(Orden.Callar, Enrutador.interpretar("deja de hablar")); assertEquals(Orden.Dormir, Enrutador.interpretar("deja de escucharme"))
    }

    @Test fun diagnostico() {
        assertTrue(Diagnostico.frenos(Diagnostico.revisar(Medidas())).isEmpty()); assertEquals("${Diagnostico.NADA} ${Diagnostico.CONSEJO}", Diagnostico.decir(Diagnostico.revisar(Medidas()))); assertEquals(Diagnostico.NADA, Diagnostico.decir(Diagnostico.revisar(Medidas(animacion = 0f))))
        val m = Medidas(libre = 2_000_000_000, lleno = true, dias = 12, ramApretada = true, ramLibre = 700_000_000, animacion = 0f, grados = 44f, masLento = 40); val l = Diagnostico.revisar(m)
        assertEquals(listOf(Freno.ESPACIO, Freno.CALOR, Freno.MEMORIA, Freno.REINICIO), l.map { it.que }); assertTrue(l[1].detalle, "44 grados" in l[1].detalle && "40 %" in l[1].detalle)
        assertEquals("${Diagnostico.VARIAS} Casi no le queda espacio. Está caliente, y así Android lo frena. Le queda poca memoria libre. ${Diagnostico.ENSENO}", Diagnostico.decir(l))
        assertEquals("${Diagnostico.UNA} Lleva varios días sin reiniciarse. ${Diagnostico.ENSENO}", Diagnostico.decir(Diagnostico.revisar(Medidas(dias = 7, animacion = 0f))))
        // Solo presume lo que cambió.
        assertEquals("Solté mi modelo de plática. La memoria libre pasó de 1.9 GB a 3.0 GB.", Diagnostico.resultado(listOf("solté mi modelo de plática"), 1_900_000_000, 3_000_000_000)); assertTrue("casi no cambió" in Diagnostico.resultado(listOf("cerré tus apps abiertas"), 1_900_000_000, 1_920_000_000))
    }

    @Test fun aviso() {
        val d = 86_400_000L; fun toca(dias: Int, cada: Int, hora: Int = 12, lleno: Boolean = false) = AvisoLimpieza.toca(100 * d, (100 - dias) * d, cada, hora, lleno)
        assertTrue(toca(7, 7)); assertFalse(toca(6, 7)); assertFalse("de noche no", toca(9, 7, 23)); assertFalse("apagado", toca(99, 0, lleno = true)); assertTrue(toca(3, 30, lleno = true)); assertFalse(toca(29, 30))
        fun nota(m: Medidas, s: Long = 0) = AvisoLimpieza.nota(Diagnostico.revisar(m), m, s)
        assertNull("sin motivo no interrumpe", nota(Medidas())); assertNull("el calor se pasa solo", nota(Medidas(grados = 45f))); assertEquals("Una cosa hace lento tu teléfono", nota(Medidas(dias = 9))!!.titulo); assertEquals("Casi no queda espacio en tu teléfono", nota(Medidas(lleno = true, libre = 1_000_000_000), 300_000_000)!!.titulo); assertEquals("Puedes liberar 700 MB", nota(Medidas(), 700_000_000)!!.titulo)
        val ahora = 100 * d; fun c(i: Long, ruta: String, dias: Int) = Cosa(i, ruta.substringAfterLast('/'), ruta, 1000, ahora - dias * d, if (ruta.endsWith("png")) Tipo.FOTO else Tipo.OTRO, "")
        assertEquals(listOf(3L, 1L), Criba.faciles(listOf(c(1, "/s/Pictures/Screenshots/a.png", 90), c(2, "/s/Pictures/Screenshots/b.png", 5), c(3, "/s/Download/x.apk", 1), c(4, "/s/DCIM/f.png", 400)), ahora).map { it.id })
    }
}
