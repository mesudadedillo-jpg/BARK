package mx.digipyme.bark.documentos

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Trae un artículo completo de Wikipedia en español. Solo sale el tema que la persona escribió. */
internal object Enciclopedia {
    fun articulo(tema: String, otra: Boolean = true): JSONObject {
        val q = URLEncoder.encode(tema.take(200), "UTF-8")
        val c = URL("https://es.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&redirects=1&generator=search&gsrlimit=1&gsrsearch=$q&prop=extracts%7Cinfo%7Cdescription&explaintext=1&exlimit=1&inprop=url").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000; c.setRequestProperty("User-Agent", "BarkAndroid/1.0"); if (c.responseCode != 200) throw Archivero.Falla("Wikipedia no respondió. Intenta en un momento.", "red")
            val r = JSONObject(c.inputStream.use { it.readBytes().decodeToString() })
            // Un tropiezo del buscador llega como 200 con «error» o «warnings»: no es que no exista el artículo.
            if (!r.has("query") && (r.has("error") || r.has("warnings"))) { if (!otra) throw Archivero.Falla("Wikipedia no respondió. Intenta en un momento.", "red"); Thread.sleep(1200); return articulo(tema, false) }
            val p = r.optJSONObject("query")?.optJSONArray("pages")?.optJSONObject(0) ?: return JSONObject().put("texto", "")
            return JSONObject().put("titulo", p.optString("title")).put("descripcion", p.optString("description").replaceFirstChar { it.uppercase() }).put("texto", p.optString("extract")).put("url", p.optString("fullurl"))
        } catch (e: java.io.IOException) { throw Archivero.Falla("Para eso necesito internet. También puedes usar una plantilla.", "red") } finally { c.disconnect() }
    }
}
