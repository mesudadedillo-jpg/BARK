package mx.digipyme.bark

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import mx.digipyme.bark.documentos.Archivero
import mx.digipyme.bark.documentos.Compartido
import mx.digipyme.bark.documentos.DocumentosActivity
import mx.digipyme.bark.documentos.Mesa
import org.json.JSONObject
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Lo que necesitan todas las pruebas de documentos: abrir como si viniera de otra app y correr código en la página. */
abstract class ConDocumentos : ConBark() {
    protected val fallas = ArrayList<String>()
    protected fun paso(n: String, f: () -> Unit) { val t = SystemClock.uptimeMillis(); try { f(); Log.i("BarkPrueba", "bien: $n (${SystemClock.uptimeMillis() - t} ms)") } catch (e: Throwable) { fallas += "$n: ${e.message?.take(600)}"; Log.e("BarkPrueba", "FALLA $n: ${e.message?.take(1500)}"); runCatching { foto("falla_${n.replace(Regex("[^a-z0-9]+"), "_").take(40)}") } } }
    protected fun fin() { assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty()) }

    protected fun pantalla(): DocumentosActivity? { var a: DocumentosActivity? = null; ins.runOnMainSync { a = Stage.values().filter { it != Stage.DESTROYED }.flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it) }.filterIsInstance<DocumentosActivity>().lastOrNull() }; return a }
    protected var cuenta = 0
    /** Corre código en la página y espera su resultado. `app` es la aplicación; `esp(ms)` espera; `q(s)` busca un elemento; `ok(x, m)` comprueba. */
    protected fun js(codigo: String, ms: Long = 40_000): String {
        val n = "r${++cuenta}"; val a = pantalla() ?: throw AssertionError("no hay pantalla")
        val c = "(async()=>{const {app}=await import('$ORIGEN/js/app.js');const esp=t=>new Promise(r=>setTimeout(r,t)),q=s=>document.querySelector(s),ok=(x,m)=>{if(!x)throw new Error(m||'no se cumple')},hasta=async(f,m,t=15000)=>{const i=Date.now();for(;;){const v=await f();if(v)return v;if(Date.now()-i>t)throw new Error('esperando '+m+' | aviso: '+(q('#tostada')?.textContent||'')+' | '+(q('#cajon')?.textContent||'').slice(0,160));await esp(60)}},boton=t=>{const b=[...document.querySelectorAll('button')].filter(b=>b.offsetParent&&(b.textContent.trim()===t||b.getAttribute('aria-label')===t)).at(-1)||[...document.querySelectorAll('button')].filter(b=>b.offsetParent&&b.textContent.includes(t)).at(-1);if(!b)throw new Error('no hay botón '+t);b.click()};$codigo})().then(v=>{window.$n=JSON.stringify({v:v===undefined?null:v})},e=>{window.$n=JSON.stringify({e:String(e?.stack||e)})})"
        ins.runOnMainSync { a.web!!.evaluateJavascript(c, null) }
        val t = SystemClock.uptimeMillis(); while (true) {
            var r: String? = null; val l = java.util.concurrent.CountDownLatch(1); ins.runOnMainSync { a.web?.evaluateJavascript("window.$n") { r = it; l.countDown() } ?: l.countDown() }; l.await(20, java.util.concurrent.TimeUnit.SECONDS)
            if (r != null && r != "null") { val o = JSONObject(org.json.JSONTokener(r).nextValue() as String); if (o.has("e")) throw AssertionError(o.getString("e")); return o.opt("v").toString() }
            if (SystemClock.uptimeMillis() - t > ms) throw AssertionError("tardó más de $ms ms: ${codigo.take(120)}"); SystemClock.sleep(80)
        }
    }
    protected fun prestar(n: String): Uri { val (f, u) = Compartido.nuevo(ctx, n); ins.context.assets.open("documentos/$n").use { e -> f.outputStream().use { e.copyTo(it) } }; return u }
    protected fun mime(n: String) = Archivero.MIMES.entries.firstOrNull { it.value == n.substringAfterLast('.') }?.key ?: if (n.endsWith(".jpg")) "image/jpeg" else "text/plain"
    /** Como si otra app dijera «Abrir con Bark». Se abre solo para verlo; casi todas las pruebas editan, y para eso tocan el lápiz. */
    protected fun abrir(n: String, espera: Boolean = true, ver: Boolean = false, extra: Intent.() -> Unit = {}) {
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(prestar(n), mime(n)).setPackage(ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION).apply(extra))
        esperar(20_000, "la pantalla de documentos") { pantalla()?.lista == true }
        if (espera) js("await hasta(()=>app.doc&&app.doc.nombre.startsWith('${n.substringBeforeLast('.')}')&&q('#espera').hidden&&document.body.classList.contains('viendo'),'abrir $n en vista',30000);app.sucio=false;await esp(400)${if (ver) "" else ";q('#lapiz').click();await hasta(()=>!document.body.classList.contains('viendo')&&q('#barra .hb'),'las barras');await esp(300)"}", 60_000)
    }
    protected fun inicio(quien: String = "inicio") { pantalla()?.let { js("app.sucio=false;app.vista=null&&0;return 1") }; ctx.startActivity(Intent(ctx, DocumentosActivity::class.java).putExtra("ver", quien).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); esperar(20_000, "la pantalla de documentos") { pantalla()?.lista == true }; SystemClock.sleep(900) }
    protected fun sinCambios() { js("app.sucio=false;const c=q('#cajon');return 1") }

    protected val PIXEL = "(()=>{const c=app.vista.caja.children[0].querySelector('canvas');return [c.width,c.height,...c.getContext('2d').getImageData(4,4,1,1).data]})()"
    protected val MEDIO = "(()=>{const r=app.vista.sel.e.getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})()"
    /** Un toque de verdad en un punto de la página web. */
    protected fun tocar(donde: String) { val o = JSONObject(js("const a=$donde;return {x:a[0],y:a[1]}")); val a = pantalla()!!; val p = IntArray(2); ins.runOnMainSync { a.web!!.getLocationOnScreen(p) }; val d = ctx.resources.displayMetrics.density; shell("input tap ${(p[0] + o.getDouble("x") * d).toInt()} ${(p[1] + o.getDouble("y") * d).toInt()}"); SystemClock.sleep(300) }
    protected fun pieza(lista: String, busca: String) = "(await (async()=>{const v=app.vista,x=(await v.p.objetos(0)).$lista.find(x=>$busca);ok(x,'no la encontró');const r=v.vista4(0,x.caja),h=v.caja.children[0].getBoundingClientRect(),k=h.width/v.vps[0].width;return [h.left+(r[0]+Math.min(r[2]/2,90))*k,h.top+(r[1]+Math.min(r[3]/2,12))*k]})())"

    /** Un PDF se edita tocándolo: sin elegir herramienta, sobre lo que ya traía. */
    protected fun dar(n: String): String { val (id, f) = Archivero(ctx).nuevo(); ins.context.assets.open("documentos/$n").use { e -> f.outputStream().use { e.copyTo(it) } }; return id }
    /** Arrastra con el dedo de verdad, de un punto a otro de la página. */
    protected fun arrastrarLargo(desde: String, hasta: String) = arrastrar(desde, hasta, 900, "draganddrop")
    protected fun arrastrar(desde: String, hasta: String, ms: Int = 900, como: String = "swipe") {
        val o = JSONObject(js("const a=($desde),b=($hasta);return {x:a[0],y:a[1],u:b[0],v:b[1]}")); val a = pantalla()!!; val p = IntArray(2); ins.runOnMainSync { a.web!!.getLocationOnScreen(p) }; val d = ctx.resources.displayMetrics.density
        fun x(k: String) = (p[0] + o.getDouble(k) * d).toInt()
        fun y(k: String) = (p[1] + o.getDouble(k) * d).toInt()
        shell("input $como ${x("x")} ${y("y")} ${x("u")} ${y("v")} $ms"); SystemClock.sleep(1600)
    }
    /** Guarda encima del original y, si pregunta, dice que sí, como lo haría la persona. */
    protected val ENCIMA = "await (async()=>{const g=app.guardar({modo:'original'}),b=()=>[...document.querySelectorAll('button')].find(b=>b.offsetParent&&b.textContent.trim()==='Sí, cambiarlo');if(!app.doc.reemplaza)(await hasta(b,'que pregunte antes de cambiar el original')).click();return g})()"
    companion object { const val ORIGEN = DocumentosActivity.ORIGEN }
}
