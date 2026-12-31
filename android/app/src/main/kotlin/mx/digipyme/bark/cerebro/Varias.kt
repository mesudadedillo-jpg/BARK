package mx.digipyme.bark.cerebro

/** «Prende la linterna y sube el volumen»: dos órdenes en un mensaje, sin necesitar a la IA. */
internal class Varias(private val interpretar: (String) -> Orden?, private val esApp: (String) -> Boolean) {
    /** Las órdenes en su orden, o null si es una sola (o no se entiende completa). */
    fun separar(t: String, verbo: String = ""): List<Orden>? {
        // Un corte cuenta solo si se entiende lo de los dos lados: «a las 7 y media» o «pan y leche» se quedan enteros.
        for (c in CORTE.findAll(t).take(8)) {
            val izquierda = t.substring(0, c.range.first); val o = leer(izquierda, verbo) ?: continue
            if (o is Orden.Mensaje || o is Orden.Ensenar) return null // lo que se manda o se enseña va completo
            // Lo que se dicta libre (una nota, un recordatorio) se queda con todo, salvo que diga «y luego…», «también…».
            if (libre(o) && !c.value.contains(CLARO)) continue
            val v = VERBO.find(izquierda)?.groupValues?.get(1) ?: verbo
            val resto = t.substring(c.range.last + 1)
            return listOf(o) + (separar(resto, v) ?: listOf(leer(resto, v) ?: continue))
        }
        return null
    }

    private fun leer(t: String, verbo: String): Orden? {
        interpretar(t)?.takeIf { sirve(it, t) }?.let { return it }
        // «abre Spotify y WhatsApp», «sube el volumen y el brillo»: la segunda hereda el verbo.
        val nombre = t.removePrefix("el ").removePrefix("la ")
        return when {
            verbo.isEmpty() || VERBO.containsMatchIn("$t ") -> null
            verbo.startsWith("abre") -> if (esApp(nombre)) Orden.AbrirApp(nombre) else null
            verbo.startsWith("cierra") -> if (esApp(nombre)) Orden.CerrarApp(nombre) else null
            else -> interpretar("$verbo $t")?.takeIf { it is Orden.Volumen || it is Orden.Brillo || it is Orden.Linterna || it is Orden.NoMolestar }
        }
    }

    private fun libre(o: Orden) = o is Orden.Anotar || o is Orden.Recordatorio || o is Orden.Recordar || o is Orden.AgregarPendiente || o is Orden.Olvidar || o is Orden.PreguntarIA
    private fun sirve(o: Orden, t: String) = o !is Orden.Saber && o !is Orden.Preguntar && o !is Orden.Callar && !(o is Orden.AbrirAjustes && !t.contains(VERBO)) && !(o is Orden.PonerMusica && !t.contains(' '))

    private companion object {
        val CORTE = Regex(" (?:(?:y|e)(?: (?:luego|despues|tambien|ademas|ya))?|luego|despues|tambien|ademas)(?: de eso)? ")
        val CLARO = Regex("\\b(?:luego|despues|tambien|ademas)\\b")
        val VERBO = Regex("^(abre|abreme|cierra|cierrame|sube|subele|baja|bajale|prende|enciende|apaga|pon|ponme|quita|activa|desactiva)(?= )")
    }
}
