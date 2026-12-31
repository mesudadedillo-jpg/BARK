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

/** Texto en imagen, archivos de cientos de MB y el modo presentar. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PruebaPresentar : ConDocumentos() {
    // ------------------------------------------------------------ archivos de cientos de MB: las fotos de un archivo chico, engordadas con bytes al azar
    private val relleno by lazy { ByteArray(8_000_000).also { java.util.Random(7).nextBytes(it) } }
    private fun zipPesado(n: String, mb: Int): Uri {
        val (f, u) = Compartido.nuevo(ctx, n); java.util.zip.ZipInputStream(ins.context.assets.open("documentos/$n")).use { e -> java.util.zip.ZipOutputStream(f.outputStream().buffered(1 shl 20)).use { s ->
            while (true) { val x = e.nextEntry ?: break; val b = e.readBytes(); if (!x.name.contains("/media/")) { s.putNextEntry(java.util.zip.ZipEntry(x.name)); s.write(b); continue }
                val c = java.util.zip.CRC32().apply { update(b); repeat(mb / 8) { update(relleno) } }; val t = b.size + (mb / 8) * relleno.size.toLong(); s.putNextEntry(java.util.zip.ZipEntry(x.name).apply { method = java.util.zip.ZipEntry.STORED; size = t; compressedSize = t; crc = c.value }); s.write(b); repeat(mb / 8) { s.write(relleno) } }
        } }; return u
    }
    private fun pdfPesado(hojas: Int): Uri {
        val (f, u) = Compartido.nuevo(ctx, "pesado.pdf"); val fotos = ArrayList<ByteArray>(); java.util.zip.ZipInputStream(ins.context.assets.open("documentos/pesada.pptx")).use { e -> while (true) { val x = e.nextEntry ?: break; if (x.name.contains("/media/")) fotos += e.readBytes() } }
        val pos = ArrayList<Long>(); var va = 0L; f.outputStream().buffered(1 shl 20).use { s ->
            fun di(t: String) { val b = t.toByteArray(Charsets.ISO_8859_1); s.write(b); va += b.size }; fun ob(t: String) { pos += va; di("${pos.size} 0 obj\n$t\nendobj\n") }
            di("%PDF-1.5\n"); ob("<< /Type /Catalog /Pages 2 0 R >>"); ob("<< /Type /Pages /Count $hojas /Kids [${(0 until hojas).joinToString(" ") { "${4 + it * 3} 0 R" }}] >>"); ob("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
            for (i in 0 until hojas) { val k = 4 + i * 3; val c = "q 480 0 0 270 66 380 cm /F Do Q BT /T 22 Tf 66 700 Td (Hoja ${i + 1}: avance del proyecto) Tj ET BT /T 12 Tf 66 340 Td (Este texto se puede editar.) Tj ET"
                ob("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents ${k + 1} 0 R /Resources << /Font << /T 3 0 R >> /XObject << /F ${k + 2} 0 R >> >> >>"); ob("<< /Length ${c.length} >>\nstream\n$c\nendstream"); val j = fotos[i % fotos.size]
                pos += va; di("${pos.size} 0 obj\n<< /Type /XObject /Subtype /Image /Width 2400 /Height 1350 /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${j.size + relleno.size} >>\nstream\n"); s.write(j); s.write(relleno); va += j.size + relleno.size; di("\nendstream\nendobj\n") }
            val x = va; di("xref\n0 ${pos.size + 1}\n0000000000 65535 f \n" + pos.joinToString("") { "%010d 00000 n \n".format(it) } + "trailer\n<< /Size ${pos.size + 1} /Root 1 0 R >>\nstartxref\n$x\n%%EOF\n")
        }; return u
    }
    private fun abrirPesado(n: String, u: Uri, mb: Long) {
        val t = SystemClock.uptimeMillis(); ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, mime(n)).setPackage(ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)); esperar(20_000, "la pantalla de documentos") { pantalla()?.lista == true }
        js("await hasta(()=>app.doc&&app.doc.nombre.startsWith('${n.substringBeforeLast('.')}')&&q('#espera').hidden&&document.body.classList.contains('viendo'),'abrir $n',150000);app.sucio=false;return 1", 170_000); Log.i("BarkPrueba", "PESADO $n de $mb MB abrió en ${SystemClock.uptimeMillis() - t} ms; quedan ${ctx.cacheDir.usableSpace / 1_000_000} MB")
    }
    /** Guarda una copia, la abre, la cambia y la guarda encima; al final la borra. */
    private fun guardarPesado(n: String, cambia: String, revisa: String) {
        js("q('#lapiz').click();await hasta(()=>!document.body.classList.contains('viendo')&&q('#barra .hb'),'las barras');await esp(300);$cambia;app.toco();await esp(200)", 120_000)
        Log.i("BarkPrueba", "PESADO $n copia: " + js("const t=performance.now();const r=await app.guardar({modo:'copia'});ok(r&&r.uri,'no guardó: '+q('#tostada')?.textContent);return Math.round(performance.now()-t)+' ms'", 170_000)); val uri = js("return app.doc.copia")
        val tam = ctx.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")!!.use { it.length }; Log.i("BarkPrueba", "PESADO $n la copia pesa $tam")
        try { js("const {pedirA}=await import('$ORIGEN/js/puente.js');const t=performance.now();app.sucio=false;await app.abrir(await pedirA('reciente',{uri:'$uri'}));window.t9=Math.round(performance.now()-t);await esp(800);$revisa;return 1", 170_000); Log.i("BarkPrueba", "PESADO $n reabrir: ${js("return t9")} ms")
            js("if(q('#lapiz')&&document.body.classList.contains('viendo'))q('#lapiz').click();await esp(900);$cambia;app.toco();const t=performance.now();const r=$ENCIMA;ok(r,'no guardó encima: '+q('#tostada')?.textContent);window.t9=Math.round(performance.now()-t)", 170_000); Log.i("BarkPrueba", "PESADO $n encima: ${js("return t9")} ms")
        } finally { runCatching { ctx.contentResolver.delete(Uri.parse(uri), null, null) } }
    }
    @Test fun o_pesados() {
        val libre = ctx.cacheDir.usableSpace / 1_000_000; Log.i("BarkPrueba", "PESADO espacio libre $libre MB"); val mb = if (libre > 2600) 8 else 0
        paso("pesada pptx") { val u = zipPesado("pesada.pptx", mb); abrirPesado("pesada.pptx", u, mb * 40L); js("await hasta(()=>[...document.querySelectorAll('.sobre-dia img')].some(i=>i.naturalWidth===2400),'la foto')"); foto("o1_pesada"); js("app.vista.ver(32);await hasta(()=>[...document.querySelectorAll('.sobre-dia img')].some(i=>i.naturalWidth===2400),'la foto 33')"); foto("o2_pesada_33")
            guardarPesado("pesada.pptx", "app.vista.reemplazar('avance','PROGRESO')", "ok((await app.vista.texto()).includes('PROGRESO'),'sin el cambio')"); foto("o3_pesada_editada") }
        paso("pesado pdf") { val u = pdfPesado(if (mb > 0) 40 else 2); abrirPesado("pesado.pdf", u, mb * 40L); SystemClock.sleep(1500); foto("o4_pdf"); guardarPesado("pesado.pdf", "await app.vista.p.girar([1],90)", "ok(app.vista.p.n>1&&(await app.vista.p.pagina(1)).rotate===90,'sin girar')"); foto("o5_pdf_editado") }
        paso("pesado docx") { val u = zipPesado("pesado.docx", mb); abrirPesado("pesado.docx", u, mb * 24L); foto("o6_docx"); guardarPesado("pesado.docx", "app.vista.reemplazar('para editarlo','YA EDITADO')", "ok((await app.vista.texto()).includes('YA EDITADO'),'sin el cambio')"); foto("o7_docx_editado") }
        paso("pesado sin espacio") { Log.i("BarkPrueba", "sobra ${ctx.cacheDir.usableSpace / 1_000_000} MB; trabajo ${File(ctx.cacheDir, "documentos").listFiles()?.sumOf { it.length() }}") }
        val otra = ctx.cacheDir.usableSpace / 1_000_000; if (otra > 3600) paso("pptx de más de 1 GB") { val u = zipPesado("pesada.pptx", 32); abrirPesado("pesada.pptx", u, 1280); js("app.vista.ver(39);await hasta(()=>[...document.querySelectorAll('.sobre-dia img')].some(i=>i.naturalWidth===2400),'la foto 40')"); foto("o8_1gb") }
        inicio(); fin()
    }

    // ------------------------------------------------------------ presentar con el dedo
    private fun tam() = shell("wm size").let { Regex("(\\d+)x(\\d+)").findAll(it).last().destructured.let { (a, b) -> a.toInt() to b.toInt() } }.let { (a, b) -> val o = pantalla()!!.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE; if (o) maxOf(a, b) to minOf(a, b) else minOf(a, b) to maxOf(a, b) }
    private fun desliza(x0: Double, y0: Double, x1: Double, y1: Double, ms: Int) { val (w, h) = tam(); shell("input swipe ${(x0 * w).toInt()} ${(y0 * h).toInt()} ${(x1 * w).toInt()} ${(y1 * h).toInt()} $ms"); SystemClock.sleep(700) }
    private fun toca(x: Double, y: Double) { val (w, h) = tam(); shell("input tap ${(x * w).toInt()} ${(y * h).toInt()}"); SystemClock.sleep(700) }
    private fun en(i: Int) = js("ok(app.vista.pres,'ya no presenta');ok(app.vista.pres.i===$i,'va en '+app.vista.pres.i+' y no en $i: '+(window.dedo||[]).slice(-14).join(' '));return 1")
    private fun menu(boton: String) { desliza(.5, .5, .5, .5, 900); js("ok(q('.menu-p'),'no salió el menú');return 1"); js("const b=[...document.querySelectorAll('.menu-p button')].find(b=>b.textContent==='$boton');ok(b,'no está $boton');b.click();await esp(250);return 1") }
    private fun recorrido(n: String, corto: String) {
        paso("presentar $n") { abrir(n, ver = true); js("ok(!app.mira?.presenta?.hidden,'sin botón');app.vista.presentar();if(!window.dedo){window.dedo=[];for(const t of ['pointerdown','pointermove','pointerup','pointercancel','touchstart','touchend','touchcancel'])q('#pantalla').addEventListener(t,e=>{if(t==='pointermove'&&dedo.at(-1)?.startsWith(t))dedo.pop();dedo.push(t+'@'+Math.round(e.timeStamp)+'/'+Math.round(performance.now())+':'+Math.round(e.clientX||0))},true)}await esp(200);return 1"); SystemClock.sleep(4200); foto("q1_$corto")
            js("const v=[...document.body.children].filter(e=>e.id!=='pantalla'&&getComputedStyle(e).visibility!=='hidden'&&e.offsetWidth&&!/SCRIPT|STYLE|LINK/.test(e.tagName));ok(!v.length,'se ve '+v.map(e=>e.id||e.className).join());ok(q('#pantalla').children.length===4,'algo encima: '+q('#pantalla').children.length);return 1"); val i = pantalla()!!.window.decorView.rootWindowInsets; if (android.os.Build.VERSION.SDK_INT >= 30) assertTrue("se ven las barras del sistema", !i.isVisible(android.view.WindowInsets.Type.systemBars())) }
        paso("pasar $n") { en(0); toca(.8, .5); en(1); desliza(.75, .5, .3, .52, 220); en(2); desliza(.3, .5, .75, .5, 220); en(1); toca(.15, .5); en(0); toca(.15, .5); en(0); toca(.9, .5); en(1); foto("q2_${corto}_2") }
        paso("menú $n") { desliza(.5, .5, .5, .5, 900); foto("q3_${corto}_menu"); js("ok(q('.menu-p'),'no salió el menú');return 1"); shell("input keyevent 4"); SystemClock.sleep(600); js("ok(!q('.menu-p')&&app.vista.pres,'atrás debía cerrar solo el menú');return 1"); en(1) }
        paso("escribir $n") { menu("Pluma"); desliza(.3, .4, .7, .6, 500); desliza(.35, .7, .65, .7, 500); menu("Marcador"); desliza(.3, .3, .7, .3, 500); en(1); js("const t=app.vista.pres.tinta.get(1);ok(t.length===3,'trazos: '+t.length);ok(t[2].m,'marcador');return 1"); foto("q4_${corto}_tinta")
            menu("Borrador"); desliza(.5, .62, .5, .78, 400); js("const t=app.vista.pres.tinta.get(1);ok(t.length===2,'quedan: '+t.length);return 1"); menu("Deshacer"); js("ok(app.vista.pres.tinta.get(1).length===3,'no deshizo');return 1") }
        paso("puntero $n") { menu("Puntero"); val (w, h) = tam(); val hilo = Thread { shell("input swipe ${w / 3} ${h / 2} ${w * 2 / 3} ${h / 2} 2500") }; hilo.start(); SystemClock.sleep(1700); js("ok(!q('.laser').hidden,'sin punto');return 1"); foto("q5_${corto}_puntero"); hilo.join(); SystemClock.sleep(500); en(1); toca(.8, .5); en(2); menu("Pasar"); toca(.15, .5); en(1); js("ok(app.vista.pres.tinta.get(1).length===3,'se perdió lo escrito');return 1") }
        paso("salir $n") { shell("input keyevent 4"); SystemClock.sleep(1500); js("ok(!app.vista.pres&&q('#pantalla').hidden,'no salió');ok(!app.sucio,'cambió el archivo');ok(document.body.classList.contains('viendo'),'no regresó a ver');return 1"); foto("q6_${corto}_regreso") }
    }
    @Test fun p_presentar() {
        shell("settings put secure immersive_mode_confirmations confirmed") // el aviso de Android «Viendo en pantalla completa», que sale una sola vez en cada teléfono
        recorrido("base.pptx", "ppt"); recorrido("ocho.pdf", "pdf")
        paso("video en la presentación") { abrir("video.pptx", ver = true); js("app.vista.presentar();await hasta(()=>q('.tocar-v'),'el botón');await esp(600);return 1"); SystemClock.sleep(4200); val b = JSONObject(js("const r=q('.tocar-v').getBoundingClientRect();return {x:(r.left+r.width/2)/innerWidth,y:(r.top+r.height/2)/innerHeight}")); toca(b.getDouble("x"), b.getDouble("y")); js("await hasta(()=>q('.escena video')?.currentTime>.4,'que corra: '+q('.escena')?.textContent,15000);return 1"); foto("q7_video"); js("app.vista.pres.sale();return 1") }
        paso("fiel al original") { abrir("fiel.pptx", ver = true); js("app.vista.presentar(0);return 1"); SystemClock.sleep(4200); val n = js("return app.vista.p.dias.length").toInt(); for (i in 0 until n) { js("app.vista.pres.ir($i);await esp(900);return 1"); foto("s%02d".format(i + 1)) }; js("app.vista.pres.sale();return 1") }
        paso("sin nada de Bark encima") { val p = ctx.packageName; shell("settings put secure accessibility_button_mode 1"); shell("settings put secure accessibility_button_targets $p/$p.encima.BarkPantalla"); shell("settings put secure enabled_accessibility_services $p/$p.encima.BarkPantalla"); shell("settings put secure accessibility_enabled 1"); esperar(15_000, "conectar accesibilidad") { mx.digipyme.bark.encima.BarkPantalla.actual != null }
            try { abrir("base.pptx", ver = true); SystemClock.sleep(1500); foto("q8_con_boton"); js("app.vista.presentar();return 1"); SystemClock.sleep(4500); foto("q9_sin_boton"); toca(.8, .5); en(1); desliza(.75, .5, .3, .5, 220); en(2); desliza(.3, .5, .75, .5, 220); en(1); menu("Pluma"); desliza(.3, .4, .7, .6, 500); foto("q9_tinta"); js("ok(app.vista.pres.tinta.get(1)?.length===1,'sin trazo');return 1"); desliza(.5, .5, .5, .5, 900); shell("input keyevent 4"); SystemClock.sleep(600); js("ok(!q('.menu-p')&&app.vista.pres,'atrás debía cerrar solo el menú');return 1"); shell("input keyevent 3"); SystemClock.sleep(2500); foto("q9_inicio"); ctx.getSystemService(android.app.ActivityManager::class.java).appTasks.first { it.taskInfo.topActivity?.className?.endsWith("DocumentosActivity") == true }.moveToFront(); SystemClock.sleep(3000); foto("q9_vuelve"); js("ok(app.vista.pres,'dejó de presentar');return 1"); js("app.vista.pres.sale();return 1"); SystemClock.sleep(1500); foto("qa_boton_de_vuelta") } finally { shell("settings delete secure enabled_accessibility_services"); shell("settings delete secure accessibility_button_targets"); SystemClock.sleep(1500) } }
        fin()
    }

    @Test fun m_textoEnImagen() {
        val lista = "await hasta(()=>!app.vista.ocupado&&q('#espera').hidden,'acabar');await esp(500)"; val reabre = "const r=await app.guardar({modo:'copia'});ok(r&&r.uri,'no guardó');const {pedirA}=await import('$ORIGEN/js/puente.js');await app.abrir(await pedirA('reciente',{uri:r.uri}));await esp(500)"
        val leer = "const t0=performance.now();await hasta(()=>app.vista.leidas?.size&&!app.vista.leyendo,'que lea sola',90000);await esp(150)"
        paso("un pdf con texto no es imagen") { abrir("carta_texto.pdf"); js("const o=await app.vista.p.objetos(0);ok(!o.foto,'lo tomó como foto');ok(o.textos.length>=12,'párrafos '+o.textos.length);ok(o.textos.some(x=>x.r.length===4),'el párrafo de cuatro renglones');const x=o.textos.find(x=>x.r[0].t.startsWith('Durante'));app.vista.elige(0,x);await app.vista.formatoPieza(()=>({sz:13}));$lista;await app.vista.formatoPieza(null,{alinea:'c'});$lista;await app.vista.formatoPieza(()=>({nombre:'Times New Roman',serif:true,otra:true}));$lista;const y=app.vista.sel.x;ok(Math.abs(y.sz-13)<.2,'tamaño '+y.sz);ok(y.alinea==='c','alineación '+y.alinea)", 90_000); foto("n1_pdf_texto"); sinCambios() }
        paso("un pdf escaneado se lee solo") { abrir("carta_esc.pdf"); js("await esp(700)"); foto("n2_leyendo"); Log.i("BarkPrueba", "escaneado: " + js("$leer;const l=app.vista.vivas(0),t=l.map(x=>x.t).join(' ');for(const p of ['Colegio Lázaro Cárdenas','Estimados padres de familia','viernes 23 de enero a las 18:00 horas','Atentamente'])ok(t.includes(p),'no leyó '+p+': '+t.slice(0,600));const g=l[0].E[0];ok(g.b&&g.nombre==='Arial'&&Math.abs(l[0].sz-20)<1.6,JSON.stringify(g));return l.map(x=>[x.alinea,x.sz,x.r.length,x.E.map(e=>e.nombre+(e.b?'*':'')+(e.i?'/':'')).join('+'),x.t.slice(0,24)])", 120_000)); foto("n3_escaneado") }
        paso("cambiar un párrafo escaneado con el dedo") { tocar("(()=>{const v=app.vista,x=v.vivas(0).find(x=>x.t.startsWith('Durante')),r=v.vista4(0,x.caja),h=v.caja.children[0].getBoundingClientRect(),k=h.width/v.vps[0].width;return [h.left+(r[0]+60)*k,h.top+(r[1]+10)*k]})()"); js("await hasta(()=>app.vista.sel?.x.leido,'elegirlo')"); SystemClock.sleep(400); foto("n4_elegido"); tocar(MEDIO); js("await hasta(()=>app.vista.ed,'el editor');await esp(500)"); foto("n5_escribiendo")
            js("const e=app.vista.ed.e,s=getSelection();s.selectAllChildren(e);s.collapseToEnd();document.execCommand('insertText',false,' Habrá café y pan para todos.');await esp(150);await app.vista.terminaEditar();$lista;const x=app.vista.sel?.x;ok(x&&!x.leido,'no quedó como texto');ok(x.r.length>=3,'renglones '+x.r.length);ok((await app.vista.p.texto(0)).replace(/\\s+/g,' ').includes('Habrá café y pan para todos.'),'no quedó')", 90_000); foto("n6_cambiado") }
        paso("formato en lo escaneado") { js("const v=app.vista,x=v.vivas(0).find(x=>x.t.startsWith('Estimados'));ok(x,'ya no está');v.elige(0,x);await v.formatoPieza(()=>({sz:16,b:true,color:'#1F3864'}));$lista;await v.formatoPieza(s=>({u:!s.u}));$lista;await v.formatoPieza(null,{alinea:'d'});$lista;const y=v.sel.x;ok(Math.abs(y.sz-16)<.2,'tamaño '+y.sz)", 120_000); foto("n7_formato"); js("$reabre;const o=await app.vista.p.objetos(0),t=o.textos.map(x=>x.r.map(r=>r.t).join(' ')).join(' ');ok(t.includes('Habrá café y pan')&&t.includes('Estimados padres'),'al reabrir: '+t.slice(0,300));const x=o.textos.find(x=>x.r[0].t.startsWith('Estimados'));ok(Math.abs(x.sz-16)<.2,'tamaño '+x.sz);ok(/Bold/.test((await app.vista.p.infoLetra(0,x.r[0].ts[0].font)).nombre),'perdió la negrita')", 120_000); foto("n8_reabierto") }
        paso("pasar toda la hoja y tabla") { sinCambios(); abrir("recibo_esc.pdf"); js("$leer;const l=app.vista.vivas(0),t=l.map(x=>x.t);for(const p of ['Factura 2041','Concepto','Impresión a color','250'])ok(t.includes(p),p+' en '+t.join('|'));ok(await app.vista.pasaTodo(0),'no pasó');$lista;ok(!app.vista.vivas(0).length,'quedaron '+app.vista.vivas(0).length);ok((await app.vista.p.texto(0)).includes('Entrega a domicilio'),'texto')", 150_000); foto("n9_recibo_texto"); js("const b=await app.bytesPara('docx');app.sucio=false;await app.abrir({bytes:b,ext:'docx',nombre:'recibo pasado.docx',nuevo:true,editar:true});await esp(500);ok((await app.vista.texto()).includes('Entrega a domicilio'),'word')", 90_000); foto("na_recibo_word"); sinCambios() }
        paso("un pdf con el texto escondido detrás") { abrir("capa.pdf"); js("const o=await app.vista.p.objetos(0);ok(o.foto,'no notó que es foto');ok(!o.textos.length,'dejó letras invisibles');$leer;ok(app.vista.vivas(0).some(x=>x.t==='Factura 2041'),'no leyó')", 120_000); sinCambios() }
        paso("word con texto") { abrir("contrato_texto.docx"); js("ok((await app.vista.texto()).includes('CONTRATO DE ARRENDAMIENTO'),'texto');ok(!app.vista.hojasFoto().length,'lo tomó como imagen')"); sinCambios() }
        paso("word con la hoja como imagen") { abrir("carta_foto.docx"); js("await hasta(()=>app.vista.ofrecido,'que lo ofrezca',90000)", 120_000); foto("nb_word_ofrece"); js("boton('Editar su texto');await hasta(()=>app.vista.r.texto().includes('Colegio Lázaro'),'pasarlo');await esp(600);const t=app.vista.r.texto();for(const p of ['Estimados padres de familia','viernes 23 de enero a las 18:00 horas','Texto normal de abajo'])ok(t.includes(p),p+' en '+t.slice(0,500));ok(!q('.cuerpo .objeto'),'sigue la imagen');const n=[...document.querySelectorAll('.cuerpo [data-r]')].find(x=>x.textContent.includes('viernes'));ok(parseInt(getComputedStyle(n).fontWeight)>=600,'sin negrita')", 120_000); foto("nc_word_texto")
            js("const p=[...document.querySelectorAll('.cuerpo .p')].find(x=>x.textContent.startsWith('Estimados'));p.closest('[contenteditable]').focus();const s=getSelection();s.selectAllChildren(p);app.vista.r.formato({sz:18,color:'C00000'});app.vista.r.parrafo({jc:'center'});app.vista.r.anotar();app.toco();$reabre;const t=await app.vista.texto();ok(t.includes('Estimados padres de familia')&&t.includes('Atentamente'),t.slice(0,300));const z=[...document.querySelectorAll('.cuerpo .p')].find(x=>x.textContent.startsWith('Estimados'));ok(getComputedStyle(z).textAlign==='center','alineación')", 90_000); foto("nd_word_reabierto"); sinCambios() }
        paso("cuadros de texto en grupo") { abrir("grupo.docx"); foto("ne_grupo"); js("const c=[...document.querySelectorAll('.cuerpo [data-caja]')];ok(c.length===2,'cuadros '+c.length);ok(c.every(x=>x.isContentEditable),'no se dejan editar');app.vista.reemplazar('Misión','MISIÓN NUEVA');app.toco();$reabre;ok((await app.vista.texto()).includes('MISIÓN NUEVA de la escuela'),'no se guardó')", 60_000); foto("nf_grupo_guardado"); sinCambios() }
        fin()
    }
}
