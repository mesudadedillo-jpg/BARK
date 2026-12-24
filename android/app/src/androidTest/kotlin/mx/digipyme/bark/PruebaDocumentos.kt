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

/** Los documentos en el teléfono: abrir desde otra app, editar, ver impreso, guardar una copia y volver a abrirla. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PruebaDocumentos : ConBark() {
    private val fallas = ArrayList<String>()
    private fun paso(n: String, f: () -> Unit) { val t = SystemClock.uptimeMillis(); try { f(); Log.i("BarkPrueba", "bien: $n (${SystemClock.uptimeMillis() - t} ms)") } catch (e: Throwable) { fallas += "$n: ${e.message?.take(600)}"; Log.e("BarkPrueba", "FALLA $n: ${e.message?.take(1500)}"); runCatching { foto("falla_${n.replace(Regex("[^a-z0-9]+"), "_").take(40)}") } } }
    private fun fin() { assertTrue("\n" + fallas.joinToString("\n"), fallas.isEmpty()) }

    private fun pantalla(): DocumentosActivity? { var a: DocumentosActivity? = null; ins.runOnMainSync { a = Stage.values().filter { it != Stage.DESTROYED }.flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it) }.filterIsInstance<DocumentosActivity>().lastOrNull() }; return a }
    private var cuenta = 0
    /** Corre código en la página y espera su resultado. `app` es la aplicación; `esp(ms)` espera; `q(s)` busca un elemento; `ok(x, m)` comprueba. */
    private fun js(codigo: String, ms: Long = 40_000): String {
        val n = "r${++cuenta}"; val a = pantalla() ?: throw AssertionError("no hay pantalla")
        val c = "(async()=>{const {app}=await import('$ORIGEN/js/app.js');const esp=t=>new Promise(r=>setTimeout(r,t)),q=s=>document.querySelector(s),ok=(x,m)=>{if(!x)throw new Error(m||'no se cumple')},hasta=async(f,m,t=15000)=>{const i=Date.now();for(;;){const v=await f();if(v)return v;if(Date.now()-i>t)throw new Error('esperando '+m+' | aviso: '+(q('#tostada')?.textContent||'')+' | '+(q('#cajon')?.textContent||'').slice(0,160));await esp(60)}},boton=t=>{const b=[...document.querySelectorAll('button')].filter(b=>b.offsetParent&&(b.textContent.trim()===t||b.getAttribute('aria-label')===t)).at(-1)||[...document.querySelectorAll('button')].filter(b=>b.offsetParent&&b.textContent.includes(t)).at(-1);if(!b)throw new Error('no hay botón '+t);b.click()};$codigo})().then(v=>{window.$n=JSON.stringify({v:v===undefined?null:v})},e=>{window.$n=JSON.stringify({e:String(e?.stack||e)})})"
        ins.runOnMainSync { a.web!!.evaluateJavascript(c, null) }
        val t = SystemClock.uptimeMillis(); while (true) {
            var r: String? = null; val l = java.util.concurrent.CountDownLatch(1); ins.runOnMainSync { a.web?.evaluateJavascript("window.$n") { r = it; l.countDown() } ?: l.countDown() }; l.await(20, java.util.concurrent.TimeUnit.SECONDS)
            if (r != null && r != "null") { val o = JSONObject(org.json.JSONTokener(r).nextValue() as String); if (o.has("e")) throw AssertionError(o.getString("e")); return o.opt("v").toString() }
            if (SystemClock.uptimeMillis() - t > ms) throw AssertionError("tardó más de $ms ms: ${codigo.take(120)}"); SystemClock.sleep(80)
        }
    }
    private fun prestar(n: String): Uri { val (f, u) = Compartido.nuevo(ctx, n); ins.context.assets.open("documentos/$n").use { e -> f.outputStream().use { e.copyTo(it) } }; return u }
    private fun mime(n: String) = Archivero.MIMES.entries.firstOrNull { it.value == n.substringAfterLast('.') }?.key ?: "text/plain"
    /** Como si otra app dijera «Abrir con Bark». */
    private fun abrir(n: String, espera: Boolean = true, extra: Intent.() -> Unit = {}) {
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(prestar(n), mime(n)).setPackage(ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION).apply(extra))
        esperar(20_000, "la pantalla de documentos") { pantalla()?.lista == true }
        if (espera) js("await hasta(()=>app.doc&&app.doc.nombre.startsWith('${n.substringBeforeLast('.')}')&&q('#espera').hidden,'abrir $n',30000);app.sucio=false;await esp(400)", 60_000)
    }
    private fun inicio(quien: String = "inicio") { pantalla()?.let { js("app.sucio=false;app.vista=null&&0;return 1") }; ctx.startActivity(Intent(ctx, DocumentosActivity::class.java).putExtra("ver", quien).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); esperar(20_000, "la pantalla de documentos") { pantalla()?.lista == true }; SystemClock.sleep(900) }
    private fun sinCambios() { js("app.sucio=false;const c=q('#cajon');return 1") }

    @Test fun a_abrirCon() {
        for ((m, e) in Archivero.MIMES) if (e in listOf("pdf", "docx", "doc", "xlsx", "xls", "pptx", "ppt", "odt", "ods", "odp", "rtf", "txt", "csv", "md", "html", "json")) paso("abrir con $m") {
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://alguien/1"), m); assertTrue("no sale", ctx.packageManager.queryIntentActivities(i, 0).any { it.activityInfo.packageName == ctx.packageName })
        }
        paso("inicio") { inicio(); js("await hasta(()=>q('.tarjetas'),'inicio')"); foto("30_inicio") }
        for (n in listOf("base.docx", "base.pptx", "base.xlsx", "ocho.pdf", "base.doc", "base.odt", "base.rtf", "base.xls", "base.ods", "base.ppt", "base.odp", "notas.txt", "viejo.txt", "datos.csv", "leeme.md", "grande.docx", "grande.pdf")) paso("abrir $n") { val t = SystemClock.uptimeMillis(); abrir(n); Log.i("BarkPrueba", "$n en ${SystemClock.uptimeMillis() - t} ms: ${js("return [app.doc.ext,app.vista.tipo,(await app.vista.texto()).length,q('#aviso').textContent.slice(0,120)]")}"); foto("31_${n.replace('.', '_')}") }
        for (n in listOf("roto.docx", "roto.pdf", "falso.docx")) paso("dañado $n") { inicio(); abrir(n, false); Log.i("BarkPrueba", "$n: ${js("await hasta(()=>q('#espera').hidden&&(q('.vacio')||app.doc),'respuesta');await esp(300);return [app.doc?.nombre||'',q('#vista').textContent.slice(0,200),q('#aviso').textContent]")}"); foto("32_${n.replace('.', '_')}") }
        fin()
    }

    @Test fun b_word() {
        paso("word abre") { abrir("base.docx") }
        paso("word escribir") { js("const p=[...document.querySelectorAll('.cuerpo .p')].find(x=>x.textContent.startsWith('Este es un'));p.closest('[contenteditable]').focus();const s=getSelection(),r=document.createRange();r.selectNodeContents(p);r.collapse(true);s.removeAllRanges();s.addRange(r);document.execCommand('insertText',false,'NUEVO ');await esp(300);ok(p.textContent.startsWith('NUEVO Este'),p.textContent.slice(0,50));ok(app.sucio,'sin marcar cambio')"); foto("33_word_teclado") }
        paso("word formato") { js("const p=[...document.querySelectorAll('.cuerpo .p')].find(x=>x.textContent.startsWith('NUEVO'));const s=getSelection(),r=document.createRange();r.setStart(p.querySelector('[data-r]').firstChild,0);r.setEnd(p.querySelector('[data-r]').firstChild,5);s.removeAllRanges();s.addRange(r);await esp(150);app.vista.r.tamano(24);app.vista.r.formato({color:'C62828'});app.vista.r.alternar('b');await esp(200);const e=app.vista.r.estado();ok(e.sz==24&&e.b,JSON.stringify(e))"); foto("34_word_formato"); for (b in listOf("color", "font", "jc", "tam", "estilo")) { js("document.activeElement;const b=q('#barra .hb[data-id=\"$b\"]')||q('.tam');b.click();await esp(150)"); foto("35_panel_$b") } }
        paso("word tabla e imagen") { js("app.vista.r.anotar();const {imagenLista}=await import('$ORIGEN/js/imagenes.js');ok(app.vista.cursor(),'sin cursor');app.vista.d.tablaNueva(app.vista.r,2,3);await esp(200);return app.vista.cont.querySelectorAll('table').length") }
        paso("word impreso") { js("document.activeElement.blur();await app.modo('hojas');await hasta(()=>document.querySelectorAll('#vista .hoja').length>1,'hojas');await esp(800)"); Log.i("BarkPrueba", "hojas: ${js("return document.querySelectorAll('#vista .hoja').length")}"); foto("36_word_impreso") }
        paso("word a pdf") { Log.i("BarkPrueba", "pdf del word: " + js("const b=await app.bytesPara('pdf');const {abrirPdf}=await import('$ORIGEN/js/v_pdf.js');const p=await abrirPdf(b);const v=(await p.pagina(0)).getViewport({scale:1});return [b.length,p.n,document.querySelectorAll('#vista .hoja').length,v.width,v.height,(await p.texto(0)).slice(0,200)]", 60_000)); js("const b=await app.bytesPara('pdf');await app.abrir({bytes:b,ext:'pdf',nombre:'impreso.pdf',nuevo:true});await esp(900)", 60_000); foto("37_word_en_pdf"); sinCambios() }
        paso("word guardar copia y volver a abrir") { abrir("base.docx"); js("app.vista.reemplazar('Introducción','INTRO NUEVA');app.toco();const r=await app.guardar({modo:'copia'});ok(r&&r.uri,'no guardó');await esp(300)"); foto("38_guardado"); Log.i("BarkPrueba", js("const u=app.doc.copia,{pedirA}=await import('$ORIGEN/js/puente.js');await app.abrir(await pedirA('reciente',{uri:u}));const t=await app.vista.texto();ok(t.includes('INTRO NUEVA')&&!t.includes('Introducción'),'no está el cambio');return app.doc")) }
        paso("word menús") { js("app.mas();await esp(300)"); foto("39_menu_mas"); js("(await import('$ORIGEN/js/ui.js')).cerrarCajon();app.preguntaOrden();await esp(400)"); foto("39_pidemelo"); js("(await import('$ORIGEN/js/ui.js')).cerrarCajon();app.vista.buscar();await esp(200);const i=q('.buscador input');i.value='texto';i.dispatchEvent(new Event('input'));await esp(200)"); foto("39_buscar"); sinCambios() }
        fin()
    }

    @Test fun c_pdf() {
        paso("pdf abre") { abrir("ocho.pdf"); foto("40_pdf") }
        paso("la 6 a la 5") { js("await app.pideme('cambia la página 6 a la posición 5');await hasta(()=>app.m==='paginas','páginas');const t=[];for(let i=0;i<app.vista.p.n;i++)t.push(/número (\\d+)/.exec(await app.vista.p.texto(i))?.[1]);ok(t.join()==='1,2,3,4,6,5,7,8',t.join())"); foto("41_pdf_orden") }
        paso("más órdenes de páginas") { Log.i("BarkPrueba", js("for(const o of ['elimina la página 3','gira la página 2','duplica la página 1','pon la última al principio','agrega una hoja en blanco al final','numera las páginas','pon marca de agua que diga BORRADOR'])await app.pideme(o);const t=[];for(let i=0;i<app.vista.p.n;i++)t.push(/número (\\d+)/.exec(await app.vista.p.texto(i))?.[1]||'-');return t.join()", 90_000)); js("await esp(700)"); foto("42_pdf_varias") }
        paso("pdf deshacer") { Log.i("BarkPrueba", js("for(let i=0;i<7;i++)await app.pideme('deshaz');const t=[];for(let i=0;i<app.vista.p.n;i++)t.push(/número (\\d+)/.exec(await app.vista.p.texto(i))?.[1]||'-');ok(t.join()==='1,2,3,4,6,5,7,8',t.join());return t.join()", 60_000)) }
        paso("pdf corregir palabra") { js("await app.modo('editar');await app.pideme('cambia la palabra pingüino por colibrí');await hasta(async()=>(await app.vista.p.texto(0)).includes('colibrí'),'cambio');ok(!(await app.vista.p.texto(0)).includes('pingüino'),'queda el viejo');await esp(900)", 60_000); foto("43_pdf_corregido") }
        paso("pdf renglón") { js("app.vista.usar('renglon');await esp(700)"); foto("44_pdf_renglones"); js("const r=(await app.vista.p.renglones(0))[0];app.vista.corregir(0,r);await esp(500)"); foto("45_pdf_corregir"); js("q('#cajon textarea').value='Portada corregida: ñandú';q('#cajon textarea').dispatchEvent(new Event('input'));boton('Cambiar');await hasta(async()=>(await app.vista.p.texto(0)).includes('ñandú'),'renglón');await esp(900)"); foto("46_pdf_renglon_listo") }
        paso("pdf contraseña") { Log.i("BarkPrueba", js("await app.pideme('ponle contraseña bark123');await esp(300);const b=await app.vista.bytes();const {abrirPdf}=await import('$ORIGEN/js/v_pdf.js');let m='';try{await abrirPdf(b)}catch(e){m=e.clave?'pide clave':String(e)}ok(m==='pide clave',m||'abrió sin clave');const p=await abrirPdf(b,'bark123');return [p.n,m]", 60_000)) }
        paso("pdf comprimir") { sinCambios(); abrir("tres.pdf"); Log.i("BarkPrueba", "comprimir: " + js("const a=(await app.vista.bytes()).length;await app.pideme('comprime el pdf');await esp(1500);const b=(await app.vista.bytes()).length;return [a,b,q('#tostada').textContent]", 90_000)); foto("47_pdf_comprimido"); sinCambios() }
        paso("pdf formulario") { abrir("formulario.pdf"); js("app.vista.formulario();await hasta(()=>q('#cajon form'),'campos')"); foto("48_formulario"); js("const f=q('#cajon form');const i=f.querySelector('input[type=text]');i.value='José Ñúñez';i.oninput?.();const c=f.querySelector('input[type=checkbox]');c.checked=true;c.onchange();boton('Llenar');await esp(2500);const l=await app.vista.p.campos();ok(l.some(x=>x.v==='José Ñúñez'),JSON.stringify(l))", 60_000); foto("49_formulario_lleno"); sinCambios() }
        paso("pdf a word") { abrir("tres.pdf"); Log.i("BarkPrueba", js("const b=await app.bytesPara('docx');await app.abrir({bytes:b,ext:'docx',nombre:'de pdf.docx',nuevo:true});const t=await app.vista.texto();ok(t.includes('Página número 2')&&t.includes('pingüino'),t.slice(0,200));return t.length", 60_000)); foto("50_pdf_a_word"); sinCambios() }
        paso("pdf grande") { abrir("grande.pdf"); Log.i("BarkPrueba", js("const t0=performance.now();await app.pideme('mueve la página 250 a la posición 2');const t=performance.now()-t0;ok((await app.vista.p.texto(1)).includes('número 250'),'no se movió');return Math.round(t)+' ms'", 90_000)); foto("51_pdf_grande"); sinCambios() }
        fin()
    }

    @Test fun d_presentacion() {
        paso("ppt abre") { abrir("base.pptx"); foto("60_ppt") }
        paso("ppt editar texto") { js("const f=q('.mesa [contenteditable]')||q('.mesa .fig');const v=app.vista;const t=[...v.zona.querySelectorAll('.p')].find(x=>x.textContent.trim());t.closest('[data-fig],.fig')?.dispatchEvent(new PointerEvent('pointerdown',{bubbles:true}));return v.zona.innerHTML.slice(0,900)").also { Log.i("BarkPrueba", it.take(900)) } }
        paso("ppt órdenes") { Log.i("BarkPrueba", js("const n=app.vista.p.dias.length;await app.pideme('duplica la diapositiva 1');await app.pideme('mueve la diapositiva 1 a la 2');await app.pideme('agrega una diapositiva');await esp(500);return [n,app.vista.p.dias.length]")); foto("61_ppt_orden") }
        paso("ppt presentar") { js("await app.modo('editar');app.vista.presentar();await esp(2500)"); foto("62_ppt_presentar"); js("app.vista.salir?app.vista.salir():app.atras();await esp(1800)"); foto("63_ppt_regreso") }
        paso("ppt a pdf") { Log.i("BarkPrueba", js("const b=await app.bytesPara('pdf');const {abrirPdf}=await import('$ORIGEN/js/v_pdf.js');const p=await abrirPdf(b);const v=(await p.pagina(0)).getViewport({scale:1});const n=app.vista.p.dias.length;await app.abrir({bytes:b,ext:'pdf',nombre:'dias.pdf',nuevo:true});await esp(900);return [p.n,n,v.width,v.height]", 60_000)); foto("64_ppt_pdf"); sinCambios() }
        fin()
    }

    @Test fun e_excel() {
        paso("excel abre") { abrir("base.xlsx"); foto("70_excel") }
        paso("excel órdenes") { Log.i("BarkPrueba", js("await app.pideme('pon 250 en B3');await esp(200);const t1=q('#tostada').textContent;await app.pideme('qué hay en B3');await esp(200);const t2=q('#tostada').textContent;await app.pideme('suma la columna B');await esp(300);return [t1,t2,q('#tostada').textContent]")); foto("71_excel_ordenes") }
        paso("excel impreso") { js("await app.modo('hojas');await hasta(()=>q('#vista .hoja'),'hojas');await esp(600)"); foto("72_excel_impreso"); sinCambios() }
        paso("csv a excel") { abrir("datos.csv"); foto("73_csv"); Log.i("BarkPrueba", js("const b=await app.bytesPara('xlsx');await app.abrir({bytes:b,ext:'xlsx',nombre:'d.xlsx',nuevo:true});return await app.vista.texto()")); sinCambios() }
        fin()
    }

    @Test fun f_crearYEscanear() {
        paso("crear") { inicio("inicio"); js("window.deAndroid('crear',{tema:'los volcanes',formato:'pptx'});await hasta(()=>q('.muestras'),'crear')"); foto("80_crear"); js("(await import('$ORIGEN/js/ui.js')).cerrarCajon();window.deAndroid('plantillas',{tema:'Mi reporte'});await esp(800)"); foto("81_plantillas") }
        for (f in listOf("docx" to "reporte", "pptx" to "propuesta", "xlsx" to "cotizacion")) paso("plantilla ${f.second}") { js("(await import('$ORIGEN/js/ui.js')).cerrarCajon();const {hacer}=await import('$ORIGEN/js/crear.js');await hacer(app,'plantilla','Energía solar en México',{clave:'${f.second}',formato:'${f.first}',estilo:'oceano'});await esp(700)"); foto("82_${f.second}"); sinCambios() }
        paso("wikipedia") { val r = runCatching { js("const {hacer}=await import('$ORIGEN/js/crear.js');const b=await hacer(app,'wiki','Volcán',{formato:'pptx',estilo:'coral',largo:'corto'});await esp(1200);return b?app.vista.p.dias.length:q('#tostada').textContent", 60_000) }; Log.i("BarkPrueba", "wikipedia: $r"); foto("83_wikipedia"); sinCambios() }
        paso("escanear") { val u = prestar("hoja_torcida.jpg"); ctx.startActivity(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u).setPackage(ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)); js("await hasta(()=>app.esc,'escáner',30000);await esp(2500)", 45_000); foto("84_escaner") }
        paso("escanear: texto") { Log.i("BarkPrueba", "escáner: " + js("return [Object.keys(app.esc),[...document.querySelectorAll('button')].filter(b=>b.offsetParent).map(b=>b.textContent.trim()||b.getAttribute('aria-label'))]")) }
        fin()
    }

    /** Pasa un archivo de prueba a la página y regresa su número. */
    private fun dar(n: String): String { val (id, f) = Archivero(ctx).nuevo(); ins.context.assets.open("documentos/$n").use { e -> f.outputStream().use { e.copyTo(it) } }; return id }
    /** Arrastra con el dedo de verdad, de un punto a otro de la página. */
    private fun arrastrar(desde: String, hasta: String) {
        val o = JSONObject(js("const a=($desde),b=($hasta);return {x:a[0],y:a[1],u:b[0],v:b[1]}")); val a = pantalla()!!; val p = IntArray(2); ins.runOnMainSync { a.web!!.getLocationOnScreen(p) }; val d = ctx.resources.displayMetrics.density
        fun x(k: String) = (p[0] + o.getDouble(k) * d).toInt()
        fun y(k: String) = (p[1] + o.getDouble(k) * d).toInt()
        shell("input swipe ${x("x")} ${y("y")} ${x("u")} ${y("v")} 900"); SystemClock.sleep(1600)
    }

    @Test fun h_corrector() {
        paso("marca las faltas") { abrir("faltas.docx"); js("await hasta(()=>(CSS.highlights.get('falta')?.size||0)>5,'marcas',20000)"); foto("92_faltas_marcadas") }
        paso("corrige una por una") { js("await app.ortografia();await hasta(()=>q('.revisor'),'panel')"); foto("93_corrector"); Log.i("BarkPrueba", js("const l=[];for(let i=0;i<40&&q('.revisor .rv-op');i++){l.push(q('.rv-txt mark').textContent+' → '+q('.rv-op').textContent);q('.rv-op').click();await esp(140)}const t=await app.vista.texto();for(const w of ['visita','a la escuela','también','laboratorio de cómputo','explicó','funciona','A ver si','están','muy contentos','programación'])ok(t.includes(w),'falta '+w+' en: '+t);return l")); foto("94_corregido"); js("await app.vista.deshacer();const r=await app.guardar({modo:'copia'});ok(r?.uri,'no guardó')") }
        paso("tildes al escribir") { js("const p=[...document.querySelectorAll('.cuerpo .p')].at(-1);p.closest('[contenteditable]').focus();app.vista.r.cursor(p,true);for(const c of ' tambien ')document.execCommand('insertText',false,c);await esp(400);ok(p.textContent.includes('también '),p.textContent.slice(-40))"); foto("95_tilde_sola") }
        paso("ortografía en PDF, Excel y PowerPoint") { sinCambios(); for (n in listOf("ocho.pdf", "base.pptx", "base.xlsx", "notas.txt")) { abrir(n); Log.i("BarkPrueba", "$n: " + js("await app.ortografia();await esp(500);const r=q('.revisor');const t=r?r.textContent.slice(0,120):q('#tostada').textContent;app.revisor?.cierra();return t", 60_000)); sinCambios() } }
        paso("errores con IA") { ServidorDePrueba { r -> val c = JSONObject().put("errores", org.json.JSONArray().put(JSONObject().put("n", 2).put("mal", "vimos").put("bien", "visitamos").put("por", "Es más preciso"))).toString(); ServidorDePrueba.Contestacion(tipo = "text/event-stream", cuerpo = "data: " + JSONObject().put("choices", org.json.JSONArray().put(JSONObject().put("delta", JSONObject().put("content", c)))) + "\n\ndata: [DONE]\n\n") }.use { s ->
            Ajustes(ctx).apply { iaProveedor = "compatible"; iaUrl = s.url; iaModelo(mx.digipyme.bark.ia.Proveedor.COMPATIBLE, "prueba"); mx.digipyme.bark.ia.Claves(ctx).guardar("compatible", "clave-de-mentiras-987"); iaActiva = true }
            try { abrir("faltas.docx"); js("app.errores();await hasta(()=>q('#cajon')&&!q('#cajon').hidden,'permiso')"); foto("96_ia_permiso"); js("boton('Sí, revisar');await hasta(()=>q('.revisor'),'respuesta')"); foto("97_ia_errores"); js("q('.rv-op').click();await esp(300);ok((await app.vista.texto()).includes('visitamos'),'no cambió')") } finally { mx.digipyme.bark.ia.Claves(ctx).borrar("compatible"); Ajustes(ctx).apply { iaActiva = false; iaProveedor = "gemini"; iaUrl = "" } } } }
        fin()
    }

    @Test fun i_imagenes() {
        paso("menú agregar") { abrir("base.docx"); js("boton('Agregar');await esp(400)"); foto("a0_agregar") }
        paso("poner una imagen") { val id = dar("foto.jpg"); js("(await import('$ORIGEN/js/ui.js')).cerrarCajon();const {leerArchivo}=await import('$ORIGEN/js/puente.js'),{imagenLista}=await import('$ORIGEN/js/imagenes.js');const p=[...document.querySelectorAll('.cuerpo .p')].find(x=>x.textContent.startsWith('Texto justificado'));app.vista.r.cursor(p,true);p.closest('[contenteditable]').focus();app.vista.r.cursor(p,true);app.vista.ponImagen(await imagenLista(await leerArchivo('$id')));await esp(700);ok(app.vista.img,'no quedó elegida')"); foto("a1_imagen") }
        paso("agrandar con el dedo") { val a = js("return app.vista.img.dataset.w0").toDouble(); arrastrar("(()=>{const r=app.vista.img.querySelector('.asa').getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})()", "(()=>{const r=app.vista.img.querySelector('.asa').getBoundingClientRect();return [r.left-40,r.top-10]})()"); val b = js("return app.vista.img.dataset.w0").toDouble(); assertTrue("no cambió: $a → $b", b < a - 5); foto("a2_chica") }
        paso("recortar") { js("app.vista.recorta();await hasta(()=>q('.rec-m'),'recorte');await esp(500)"); arrastrar("(()=>{const r=q('.rec-ai').getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})()", "(()=>{const r=q('.rec').getBoundingClientRect();return [r.left+r.width*.3,r.top+r.height*.35]})()"); foto("a3_recorte"); Log.i("BarkPrueba", js("boton('Recortar');await esp(600);const f=app.vista.d.fotoDe(app.vista.img);ok(f.rec[0]>15&&f.rec[1]>15,JSON.stringify(f.rec));return f.rec")); foto("a4_recortada") }
        paso("mover libre") { js("await app.vista.moverLibre();await hasta(()=>app.hojasV?.s,'hojas',20000);await esp(500)"); foto("a5_libre"); val a = js("return [app.hojasV.s.X,app.hojasV.s.Y]"); arrastrar("(()=>{const r=app.hojasV.s.g.getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})()", "(()=>{const r=app.hojasV.s.h.getBoundingClientRect();return [r.left+r.width*.72,r.top+r.height*.42]})()"); js("await hasta(()=>app.hojasV?.s&&!app.hojasV.ocupada,'acomodar');await esp(700)"); val b = js("return [app.hojasV.s.X,app.hojasV.s.Y,app.vista.d.fotoDe(app.vista.fuente(app.hojasV.s.id)).env]"); Log.i("BarkPrueba", "movida de $a a $b"); assertTrue("no se movió", a != b); foto("a6_movida") }
        paso("se guarda en su lugar") { Log.i("BarkPrueba", js("const id=app.hojasV.s.id,f0=app.vista.d.fotoDe(app.vista.fuente(id)),lugar=JSON.parse(app.vista.fuente(id).dataset.f).pos;const b=await app.vista.bytes();await app.abrir({bytes:b,ext:'docx',nombre:'con imagen.docx',nuevo:true});const l=[...document.querySelectorAll('.cuerpo .objeto')].map(x=>[app.vista.d.fotoDe(x),x.dataset.cuadro]);ok(l.some(([f,c])=>f?.env==='cuadro'&&f.rec[0]>15&&c&&Math.abs(JSON.parse(c).h-lugar.x)<1),JSON.stringify(l));return [lugar,l.length]")) }
        paso("imagen en PowerPoint") { sinCambios(); abrir("base.pptx"); val id = dar("foto.jpg"); js("const {leerArchivo}=await import('$ORIGEN/js/puente.js'),b=await leerArchivo('$id');const v=app.vista;v.paso(()=>v.p.agregarImagen(v.d,b,'jpg',800,480));v.ver(v.i);const l=[...v.d.querySelectorAll(':scope>.fig[data-fig]')];v.elegir(l.at(-1));await esp(400)"); foto("a7_ppt_imagen"); arrastrar("(()=>{const r=app.vista.fig.getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})()", "(()=>{const r=app.vista.d.getBoundingClientRect();return [r.left+r.width*.75,r.top+r.height*.3]})()"); Log.i("BarkPrueba", js("await app.vista.gira();await esp(400);const s=app.vista.fig.style;return [s.left,s.top,s.width,s.height]")); foto("a8_ppt_movida"); sinCambios() }
        paso("imagen en PDF") { abrir("ocho.pdf"); val id = dar("foto.jpg"); js("const {leerArchivo}=await import('$ORIGEN/js/puente.js'),{imagenLista}=await import('$ORIGEN/js/imagenes.js');app.vista.nuevaPieza(0,'imagen',await imagenLista(await leerArchivo('$id')));await esp(500)"); arrastrar("(()=>{const r=app.vista.pieza.e.getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})()", "(()=>{const r=app.vista.caja.children[0].getBoundingClientRect();return [r.left+r.width*.4,r.top+r.height*.8]})()"); foto("a9_pdf_imagen"); js("await app.vista.fijar();await esp(1200)", 60_000); foto("b0_pdf_fija"); sinCambios() }
        paso("firma") { js("app.vista.firmar();await esp(500)"); arrastrar("(()=>{const r=q('.papel-firma').getBoundingClientRect();return [r.left+40,r.top+r.height*.7]})()", "(()=>{const r=q('.papel-firma').getBoundingClientRect();return [r.left+r.width*.8,r.top+r.height*.3]})()"); foto("b1_firma"); js("boton('Poner en el PDF');await hasta(()=>app.vista.pieza,'firma');await esp(300);await app.vista.fijar();await esp(1200)", 60_000); foto("b2_firmado"); sinCambios() }
        paso("pegar") { ins.runOnMainSync { ctx.getSystemService(android.content.ClipboardManager::class.java)!!.setPrimaryClip(android.content.ClipData.newHtmlText("x", "Hola pegado", "<p>Hola <b>pegado</b></p><h2>Título pegado</h2>")) }; abrir("base.docx"); js("const {pegado,pegarConFormato}=await import('$ORIGEN/js/agregar.js');const p=await pegado();ok(p.html,'sin html '+JSON.stringify(p));const c=[...document.querySelectorAll('.cuerpo .p')].find(x=>x.textContent.startsWith('Este es'));c.closest('[contenteditable]').focus();app.vista.r.cursor(c,true);pegarConFormato(app.vista.r,p.html);app.vista.r.anotar();await esp(300);ok((await app.vista.texto()).includes('Título pegado'),'no pegó')"); foto("b3_pegado"); sinCambios() }
        fin()
    }

    @Test fun g_porVoz() {
        paso("orden sin documento") { inicio(); prender(); Log.i("BarkPrueba", pedir("abre mis documentos")) }
        paso("orden con documento") { abrir("ocho.pdf"); esperar(5000, "documento a la vista") { Mesa.visible && Mesa.conDocumento }; Log.i("BarkPrueba", pedir("elimina la página 3")); js("await hasta(()=>app.vista.p.n===7,'borrar',20000);await esp(2500);return app.doc.copia").also { Log.i("BarkPrueba", "copia: $it"); assertTrue("no guardó la copia", it != "null") }; foto("90_por_voz") }
        paso("atrás") { js("app.sucio=false;return 1"); shell("input keyevent 4"); SystemClock.sleep(1500); foto("91_atras") }
        mx.digipyme.bark.servicio.ServicioBark.apagar(ctx); fin()
    }
    @Test fun j_portadas() {
        paso("portadas: lista") { abrir("base.docx"); js("(await import('$ORIGEN/js/portadas.js')).portadas(app);await hasta(()=>document.querySelectorAll('.port-v .hoja').length>=7,'miniaturas',20000);await esp(400)"); foto("c0_portadas") }
        paso("portada: datos y ponerla") { js("[...document.querySelectorAll('.port-b')].find(b=>b.textContent.includes('Moderna azul')).click();await hasta(()=>q('#cajon form'),'datos');const V={'Materia':'Cálculo','Título':'Superficies en 3D','Subtítulo':'Reporte de práctica','Nombre':'Ana Ñúñez','Docente':'Luis Peña'};for(const l of document.querySelectorAll('#cajon label')){const t=l.querySelector('span').textContent;if(V[t])l.querySelector('input').value=V[t]}await esp(300)"); foto("c1_portada_datos"); js("boton('Poner portada');await hasta(()=>app.vista?.texto().includes('Superficies en 3D'),'portada',15000);await app.modo('hojas');await hasta(()=>q('#vista .hoja'),'hojas',20000);await esp(700);ok(document.querySelectorAll('#vista .hoja').length===7,'hojas '+document.querySelectorAll('#vista .hoja').length);ok(!document.querySelector('#vista .hoja').textContent.includes('Grupo'),'renglón vacío')"); foto("c2_portada_puesta") }
        paso("portada: guardar como modelo, usar y borrar") {
            js("await app.modo('editar');await (await import('$ORIGEN/js/portadas.js')).portadas(app);boton('Crear portada');await esp(200);[...document.querySelectorAll('#cajon .lista button')].find(b=>b.textContent.includes('De este documento')).click();await hasta(()=>q('.port-r'),'renglones',15000);const r=[...document.querySelectorAll('.port-r')].find(x=>x.textContent.includes('Superficies'));r.querySelector('[type=checkbox]').click();r.querySelector('input:not([type=checkbox])').value='Título';document.querySelectorAll('#cajon input')[0].value='Mi portada de prueba';document.querySelectorAll('#cajon input')[1].value='Escuela, Tercer parcial';await esp(200)"); foto("c3_portada_modelo")
            js("boton('Guardar portada');await hasta(()=>[...document.querySelectorAll('.port-b')].some(b=>b.textContent.includes('Mi portada de prueba')&&b.querySelector('.hoja')),'modelo',20000);await esp(300)"); foto("c4_portada_guardada")
            Log.i("BarkPrueba", js("const M=await import('$ORIGEN/js/portadas.js');const m=(await M.modelos())[0];ok(m.campos.join()==='Título'&&m.et.length===2,JSON.stringify(m));app.sucio=false;const abre=()=>[...document.querySelectorAll('[aria-label^=\"Opciones de Mi portada\"]')][0].click();abre();await esp(200);[...document.querySelectorAll('#cajon .lista button')].find(b=>b.textContent.startsWith('Editar')).click();await hasta(()=>app.doc?.modelo,'editor',15000);await esp(300);ok(app.vista.texto().includes('{Título}'),app.vista.texto().slice(0,200));app.vista.r.reemplazarTodo('Cálculo','Álgebra');app.vista.r.reemplazarTodo('CÁLCULO','ÁLGEBRA');await app.guardar();await esp(300);return m"))
            foto("c5_portada_editor"); js("app.sucio=false;const M=await import('$ORIGEN/js/portadas.js');const m=(await M.modelos())[0];await app.inicio();M.usar(app,m);await hasta(()=>q('#cajon form'),'datos');q('#cajon form input').value='Nuevo trabajo';boton('Crear documento');await hasta(()=>app.vista?.texto().includes('Nuevo trabajo'),'documento',15000);ok(/álgebra/i.test(app.vista.texto()),'no usó el cambio');app.sucio=false")
            js("const M=await import('$ORIGEN/js/portadas.js');M.portadas(app);await hasta(()=>q('[aria-label^=\"Opciones de Mi portada\"]'),'lista');q('[aria-label^=\"Opciones de Mi portada\"]').click();await esp(200);boton('Borrar');await esp(200);boton('Borrar');await esp(600);ok((await M.modelos()).length===0,'no borró')") }
        paso("portada en PDF") { sinCambios(); abrir("ocho.pdf"); js("const M=await import('$ORIGEN/js/portadas.js'),{DISENOS}=await import('$ORIGEN/js/portada.js');M.usar(app,{...DISENOS[0],base:true});await hasta(()=>q('#cajon form'),'datos');const i=[...document.querySelectorAll('#cajon form input')];i[0].value='Universidad Ejemplo';i[2].value='Título del PDF';boton('Poner portada');await hasta(()=>app.vista.p.n===9,'portada',25000);await esp(900)", 60_000); foto("c6_portada_pdf"); sinCambios() }
        paso("versiones") { val f = File(ctx.getExternalFilesDir(null), "versiones.docx"); ins.context.assets.open("documentos/base.docx").use { e -> f.outputStream().use { e.copyTo(it) } }; val u = android.net.Uri.fromFile(f); val a = Archivero(ctx); a.respaldarParaPruebas(u); Log.i("BarkPrueba", "versiones: " + a.versiones(u)); assertTrue(a.versiones(u).length() == 1)
            abrir("base.docx"); js("app.doc.uri=${JSONObject.quote(u.toString())};app.vista.r.reemplazarTodo('Introducción','CAMBIADO');app.toco();(await import('$ORIGEN/js/versiones.js')).versiones(app);await hasta(()=>[...document.querySelectorAll('#cajon .lista button')].length>=2,'lista');await esp(200)"); foto("c7_versiones"); js("[...document.querySelectorAll('#cajon .lista button')][1].click();await hasta(()=>app.vista?.texto().includes('Introducción'),'versión',15000);await esp(400);boton('Deshacer');await hasta(()=>app.vista?.texto().includes('CAMBIADO'),'deshacer',15000)"); sinCambios() }
        fin()
    }

    @Test fun k_leerYEstudiar() {
        paso("leer en voz alta") { abrir("faltas.docx"); js("app.leer();await hasta(()=>q('.lee-txt')?.textContent,'lector');await esp(700)"); foto("d0_leer"); Log.i("BarkPrueba", "leer: " + js("const a=q('.lee-txt').textContent;boton('Siguiente');await esp(700);const b=q('.lee-txt')?.textContent;app.lector?.cierra();return [a,b]")) }
        paso("modo estudio") { val j = JSONObject().put("titulo", "Volcanes").put("resumen", org.json.JSONArray(listOf("Un volcán es una abertura por donde sale magma.", "El Popocatépetl está activo."))).put("tarjetas", org.json.JSONArray(listOf(JSONObject().put("f", "¿Qué es el magma?").put("r", "Roca fundida bajo la superficie."), JSONObject().put("f", "¿Qué es la lava?").put("r", "Magma que ya salió.")))).put("preguntas", org.json.JSONArray(listOf(JSONObject().put("p", "¿Cómo se llama la roca fundida que ya salió?").put("op", org.json.JSONArray(listOf("Magma", "Lava", "Ceniza", "Basalto"))).put("ok", 1).put("por", "Al salir se llama lava.")))).toString()
            ServidorDePrueba { ServidorDePrueba.Contestacion(tipo = "text/event-stream", cuerpo = "data: " + JSONObject().put("choices", org.json.JSONArray().put(JSONObject().put("delta", JSONObject().put("content", j)))) + "\n\ndata: [DONE]\n\n") }.use { s ->
                Ajustes(ctx).apply { iaProveedor = "compatible"; iaUrl = s.url; iaModelo(mx.digipyme.bark.ia.Proveedor.COMPATIBLE, "prueba"); mx.digipyme.bark.ia.Claves(ctx).guardar("compatible", "clave-de-mentiras-987"); iaActiva = true }
                try { js("app.estudio();await hasta(()=>q('#cajon')&&!q('#cajon').hidden,'permiso')"); js("boton('Sí, prepararlo');await hasta(()=>q('.est'),'estudio',20000);await esp(300)"); foto("d1_resumen"); js("boton('Tarjetas');await esp(150);q('.est-t').click();await esp(200)"); foto("d2_tarjeta"); js("boton('Me la supe');await esp(100);q('.est-t').click();await esp(100);boton('Me la supe');await esp(150);ok(q('.est-t').textContent.includes('Terminaste'),q('.est-t').textContent);boton('Preguntas');await esp(150);[...document.querySelectorAll('.est-o button')].find(b=>b.textContent==='Ceniza').click();await esp(200);ok(q('.est-o .no')&&q('.est-o .si').textContent==='Lava','calificación')"); foto("d3_pregunta"); js("boton('Guardar en Word');await hasta(()=>/Guard/.test(q('#tostada')?.textContent||''),'guardado',15000)") } finally { mx.digipyme.bark.ia.Claves(ctx).borrar("compatible"); Ajustes(ctx).apply { iaActiva = false; iaProveedor = "gemini"; iaUrl = "" } } } }
        fin()
    }
    private companion object { const val ORIGEN = DocumentosActivity.ORIGEN }
}
