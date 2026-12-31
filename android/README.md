# Bark para Android

El mismo Bark de la PC, hecho para el teléfono: dices **«Bark, pon una alarma a las siete»** y lo hace, sin internet y sin esperar.
Es una app nativa en Kotlin, sin librerías de interfaz. No es el programa de Windows empaquetado: comparte la idea (enrutador directo, permiso antes de lo delicado, memoria local, el núcleo animado) y la voz.

## Cómo escucha

```
micrófono ─► ¿hay sonido? ─► detector de «Bark» ─► dictado en español ─► enrutador ─► acción ─► voz ya grabada
             (casi gratis)    (dos redes, 0.6 MB)   (FastConformer)       ├► respuestas ya escritas
                                                                          ├► datos en vivo (internet)
                                                                          └► modelo local, solo si nada de lo anterior contestó
```

1. **En silencio** solo mide el volumen.
2. **Si hay sonido**, dos redes muy chicas buscan la palabra «Bark» en el último segundo. Se entrenaron para este proyecto solo con voces sintéticas (ver `herramientas/detector/`).
3. **Después de «Bark»** graba la orden en memoria, la transcribe y la descarta. Si el detector dudó y el dictado tampoco oyó «Bark», no hace nada.

### Por qué contesta rápido

- **Corta en cuanto ya entendió.** A los 0.2 s de silencio transcribe por adelantado; si la orden ya está completa («qué hora es»), no espera los 0.9 s normales.
- **El modelo es el último recurso.** Un «hola» o un chiste salen de `assets/respuestas.txt`; capitales, unidades, inglés y fechas, de `cerebro/Saber.kt`.
- **La voz ya está grabada.** `assets/clips.bin` trae unas 1,800 frases y pedazos con la voz 8, que se unen al vuelo («Son las ocho» + «y cuarto»). Lo que no está se genera y se guarda para la próxima; si generarlo tardaría más de un segundo, lo dice la voz de Android.
- **Se mide solo.** Ajustes › Qué tan rápido soy enseña cuánto tardó cada parte en ese teléfono.

### Sin modelos

Si el teléfono tiene menos de 3 GB de RAM o el dictado no carga, Bark usa el dictado y la voz de Android. El dictado de Android puede necesitar internet y mandar el audio a quien lo hizo; se elige en Ajustes › Escucha. Escribir siempre funciona.

El dictado propio nunca escribe audio en disco. Mientras escucha hay una notificación fija con **Apagar** y **Pausar 1 hora**, y un botón para los ajustes rápidos.

## Qué sabe hacer

| | |
|---|---|
| Apps | «abre WhatsApp», «Spotify», también mal dictadas («wasap», «yutub»); «cierra todas las pestañas» ⚙️ |
| Notificaciones | «borra las notificaciones» ⚙️ |
| Volumen | música, alarma, timbre, notificaciones o llamada: «pon el volumen de la alarma a 100»; vibrador, silencio ⚙️ y brillo ⚙️ |
| Botones | inicio, atrás ⚙️, bloquear ⚙️, captura ⚙️, cámara, linterna |
| Reloj | alarmas en el reloj del teléfono, temporizadores, recordatorios, «cuánto falta» |
| Música | «pon La bikina de Luis Miguel» en tu reproductor preferido, pausa, siguiente. Con Spotify gratis puede sonar otra canción: así lo limita Spotify |
| Tu música | «abre mi música», «pon la lista fiesta», «renombra la canción…»: la del teléfono, sin anuncios, con listas y selección múltiple |
| Audio | «saca el audio de un video», «descarga» y un enlace directo a un archivo de audio 🌐 |
| Calendario | «qué tengo mañana», «agenda dentista el viernes a las 5» ⚙️ |
| Contactos | «llama a mamá», «cuál es el número de Juan» ⚙️ |
| Conectores | Notion, Linear, GitHub, Zapier o cualquier servicio que hable MCP, a través de la IA externa 🌐 🔒 |
| Listas | notas, pendientes, «recuerda que…», «¿qué sabes de mí?» |
| En vivo 🌐 | clima, calidad del aire, dólar y otras monedas, bitcoin, noticias, sismos, «¿quién fue…?» |
| Plática corta | saludos, chistes, adivinanzas, capitales, unidades, inglés básico, cuentas, fechas |
| Comunicación | deja listos llamadas y WhatsApp; **tú tocas llamar o enviar** 🔒 |
| Apagarse | «deja de escucharme», «apágate», «duérmete una hora» |
| Plática larga | con un modelo que se baja una vez desde Ajustes, o con una IA externa si la conectas 🌐 |
| Acelerar | «por qué está lento mi teléfono», «optimiza mi teléfono», «qué apps no uso» ⚙️: dice qué lo frena, arregla lo que puede y abre la pantalla de lo demás |
| Con voz o por escrito | «desactiva la voz», «contéstame por escrito», «activa la voz»: sigue escuchando igual |
| Limpiar | «limpia mi teléfono», «busca archivos repetidos», «qué archivos pesan más»: se ven, se eligen, se confirman 🔒 y van a la papelera de Android |
| Revisar apps | «revisa si tengo virus»: señala apps con permisos fuertes o de fuera de una tienda, con el motivo. No es un antivirus |
| Audio a texto | «transcribe el último audio», «graba la clase»: por párrafos, se corrige, se copia y se guarda. También desde «Compartir» de WhatsApp |
| Subtítulos | «ponle subtítulos al último video»: se corrigen texto y tiempos, se elige cómo se ven, y sale el SRT o el video con ellos puestos |
| Fotos | «quítale el fondo a la última foto», «comprime las últimas 10 fotos a menos de 500 kb», «convierte la foto logo a png». Siempre en una copia |
| Varias a la vez | «prende la linterna y sube el volumen» |
| Enseñarle | «cuando diga modo cine, baja el volumen y silencia el teléfono»; repite lo que entendió antes de guardarlo |
| Documentos | «elimina la página 3 del pdf contrato», «hazme una presentación sobre volcanes», «escanea un documento», «revisa la ortografía»: ver [Documentos](#documentos) |
| Guías | «¿cómo uso…?» y el botón Guía: pasos, ejemplos y un botón para probar |

🔒 Pide permiso, por voz o en pantalla: llamadas, mensajes, y borrar notas o recuerdos. Lo demás lo hace sin preguntar. Con el teléfono bloqueado no lee ni toca lo privado.

⚙️ Necesita un permiso opcional que se activa en Ajustes › Permisos opcionales. Sin él, Bark dice cuál falta.

### Encima de otras apps

Como el asistente de Google, pero con Bark: aparece sobre la app que estés usando con un contorno azul, pregunta «¿Qué necesitas?» y le hablas o le escribes. Tiene dos puertas y basta con una:

| | Asistente digital (recomendado) | Accesibilidad › «Bark: asistente en pantalla» |
|---|---|---|
| Se activa en | Ajustes › Asistente en pantalla, o Apps predeterminadas › Asistente digital | Ajustes › Accesibilidad |
| Sale con | el botón de encendido o deslizando desde una esquina, según el teléfono; y al decir «Bark» | el botón de accesibilidad o las dos teclas de volumen; y al decir «Bark» |
| Qué ve | el texto y una captura que Android le presta, solo al abrirse | lo mismo, solo mientras está abierto |
| Además | | desliza y toca botones por ti, preguntando antes |

- **Con lo que se ve:** «lee el código QR», «léeme la pantalla», «copia el texto de la pantalla», «copia el código de verificación», «abre el enlace», «llama a ese número», «anota esto». Los códigos y enlaces **se enseñan con su sitio y sus señales raras** y tú decides si se abren.
- **Con internet:** «abre YouTube en el navegador», «abre la página del SAT», «busca recetas de mole». Van al navegador predeterminado.
- **Se queda en el teléfono.** La captura vive en memoria mientras Bark está abierto y se descarta al cerrarlo. Resumir, traducir o explicar la pantalla usa la IA externa y pregunta cada vez 🌐 🔒. Nunca lee campos de contraseña.
- **No ve** las pantallas que se protegen (bancos, video con derechos, incógnito): Android entrega negro y Bark lo dice.
- Se puede apagar por partes: que salga al despertar, que salude con voz, que vea la pantalla.

El código está en `encima/`. Los códigos se leen con [ZXing](https://github.com/zxing/zxing) (Apache-2.0).

### Permisos opcionales

| Permiso | Para qué | Qué ve |
|---|---|---|
| Accesibilidad «Bark: botones del teléfono» | cerrar recientes, inicio, atrás, bloquear, captura | No recibe eventos. Al cerrar todo busca solo el botón de «cerrar todo» en la pantalla de recientes |
| Accesibilidad «Bark: asistente en pantalla» | salir encima de otras apps, deslizar y tocar | El texto y una captura de la pantalla, solo mientras está abierto encima |
| Acceso a notificaciones | borrarlas todas | Se conecta un momento, las borra y se desconecta. Nunca pide la lista ni el contenido |
| Mostrar sobre otras apps | abrir apps y música desde atrás | Nada; no dibuja encima |
| No molestar | silencio total | Nada |
| Modificar ajustes del sistema | brillo | Nada |
| Calendario | leer y agendar | Tus eventos. Sin él, «agenda…» abre tu calendario con todo escrito |
| Acceso al uso | «qué apps no uso» | Qué apps abres y cuándo, y cuánto pesa cada una. No sale del teléfono |
| Contactos | llamar y escribir por nombre | Nombres y números, solo al buscar uno |
| Fotos, videos y audios | Limpiar, y encontrar «el último audio» o uno por su nombre. Para elegirlos a mano no hace falta | Nombre, tamaño, carpeta y miniatura. El contenido solo se lee para comparar repetidos, en el teléfono |
| Acceso a todos los archivos | Limpiar también documentos, descargas e instaladores | Lo mismo, de esos archivos. Sin él, Limpiar solo ve fotos, videos y audios |

«Pestañas» son las apps recientes: es a lo que casi todos les dicen así en un teléfono. Las de Chrome no se pueden cerrar desde otra app; si pides esas, Bark abre Chrome y dice dónde tocar.

### Hacer que vaya más rápido

`limpieza/Diagnostico.kt` lee lo que Android deja leer: espacio, memoria y memoria extendida, temperatura, ahorro de batería, días sin reiniciar, qué apps tienen accesibilidad, animaciones, fondo animado, apps que arrancan solas y, con «Acceso al uso», las que no abres y la caché. También hace siempre la misma cuenta y la compara con la mejor vez en ese teléfono. Sin IA.

| Qué | Quién lo arregla |
|---|---|
| Memoria que ocupa Bark (el modelo de plática) | Bark lo suelta |
| Poca memoria libre | Bark cierra las apps recientes, con accesibilidad ⚙️ |
| Espacio, apps sin usar, caché | tú eliges; Bark enseña la lista y Android o Bark confirman |
| Ahorro de batería, animaciones, apps que arrancan solas, fondo animado, accesibilidad, reinicio | tú; Bark abre la pantalla |
| Calor | nadie: se le pasa al enfriarse |

Después de optimizar mide otra vez y dice cuánta memoria libre había y cuánta hay. Si no cambió, lo dice.

`limpieza/AvisoLimpieza.kt` revisa cada seis horas y avisa como mucho una vez por semana (cada tres días si casi no queda espacio), de 10 a 21 h y solo si hay algo que atender. Se cambia o se apaga en la pantalla de Limpiar y en la misma notificación.

### Frases parecidas

Si ninguna orden reconoce la frase, `Modulo.quiza` busca palabras que apunten a una herramienta, con los errores típicos del dictado. Si además se habla del teléfono, se hace; si es una palabra suelta, Bark pregunta.

### Oraciones largas

«Oye Bark, fíjate que ya me voy a dormir, ¿me puedes poner una alarma a las seis porque mañana tengo examen?» no necesita IA. `cerebro/Largas.kt` quita el relleno, busca dónde empieza la orden y dónde acaba, y se la da al enrutador. Si la frase solo cuenta algo («ayer puse una alarma y no sonó»), no hace nada con el teléfono: contesta o se la pasa a la IA.

Medido con frases escritas para esto, al estilo de México (`app/src/test/resources/largas_*.txt`, cada tercio con pláticas que parecen orden): la última tanda, probada antes de ajustar nada con ella, pasó de 37 a 74 aciertos de 81, con 3 pláticas tomadas por orden. Faltan frases dichas por personas.

### Tu día
La pantalla **Tu día** junta el calendario del teléfono (con permiso), tu plan, los recordatorios y las alarmas. Trae la línea del día, el mes con puntos y la lista de alarmas.

- «Organiza mi día» toma tus pendientes y lo que no tiene hora, y lo acomoda en los ratos libres. «Hazme un plan para mañana: gimnasio una hora, tarea y súper a las 5» usa lo que dices.
- Antes de guardar te lo enseña, y puedes decir «mueve tarea a las 7», «quita súper» o «agrega lavar la ropa». El reparto lo hace `dia/Plan.kt` con reglas, sin IA: lo que tiene hora se respeta y lo demás va en orden al primer hueco, de 8 a 21 h.
- Cada cosa avisa cuando toca, con el botón «Ya lo hice».

**Alarmas con sonido.** «Pon una alarma de lunes a viernes a las 6 con La Bikina». El sonido puede ser uno de Bark (`res/raw/b_*.ogg`, hechos con `herramientas/sonidos/alarmas.py`), un tono del teléfono, una canción o un archivo. Si no se puede tocar, suena el del teléfono. Suben de volumen poco a poco y, si nadie las apaga en diez minutos, insisten una vez.

Las alarmas sencillas siguen yendo al reloj del teléfono, porque ese suena aunque se reinicie y no lo desbloquees; las de Bark esperan al primer desbloqueo. Se cambia en Tu día › Alarmas.

### Limpiar

El espacio sale del índice de Android. Los repetidos se comparan por tamaño, luego por una parte y al final por el SHA-256 de todo el archivo, así que «iguales» quiere decir idénticos. Siempre queda sin marcar una copia, nada se borra sin enseñar la lista y confirmarla, y en Android 11 o más va a la papelera por 30 días.

Android no deja que una app vea ni cierre los procesos de otras, y Bark lo dice en vez de fingirlo.

### Música

`musica/Tocador.kt` pide la canción a la app elegida, de lo mejor a lo menos bueno: la búsqueda de Android (`MEDIA_PLAY_FROM_SEARCH`), su `MediaBrowserService`, abrir el archivo del teléfono que más se parece, su pantalla de búsqueda, o solo abrirla. Siempre dice cuál de esas pasó. Para que una app propia funcione bien con Bark basta con que acepte `android.media.action.MEDIA_PLAY_FROM_SEARCH` y lea el extra `query`.

`musica/Buscador.kt` compara primero el nombre y usa el artista para desempatar; aguanta errores del dictado («vikina»).

El audio de un video se copia sin convertir (AAC a `.m4a`, Opus a `.ogg`); solo se convierte lo que esos formatos no aceptan. No hay MP3: Android no trae con qué codificarlo y volver a comprimir empeora el sonido.

**No descarga de YouTube, Spotify ni parecidos**, porque sus condiciones no lo permiten. Los enlaces directos se bajan solo si el sitio contesta que es un audio.

### Conectores

`conectores/Mcp.kt` habla MCP por HTTP (2026-07-28, y la anterior con saludo y sesión). Los permisos se piden en la página del servicio con OAuth y PKCE (`conectores/Permiso.kt`) o con una clave, y se guardan cifrados.

- Los usa la IA externa, así que lo que lean pasa por ella.
- Lo que el servicio no marca como «solo lectura» se pregunta antes, con los datos a la vista.
- Después de leer algo que escribió otra persona, cualquier cambio se pregunta, y lo leído en un servicio no se lleva a otro sin permiso.
- Tu calendario y tus contactos no se le mandan a la IA: los dice Bark.

### Audio, video y fotos

Todo pasa dentro del teléfono, y lo que sale es una copia en la carpeta **Bark** de Música, Películas, Imágenes o Documentos.

- **Audio a texto** usa el mismo dictado que ya trae Bark. Corta el audio en los silencios, así que no hay límite de duración, y guarda cada minuto: si se cancela o se apaga el teléfono, sigue donde se quedó. En 25 minutos de voces reales latinoamericanas ([FLEURS](https://huggingface.co/datasets/google/fleurs), CC BY 4.0) falló 6.3 de cada 100 palabras. Lo que más se le escapa son los nombres propios; si se oye lejos y con ruido puede fallar una de cada tres. Solo entiende español y no separa quién habla.
- **Grabar** suelta la escucha de «Bark» mientras dura, porque Android solo le da el micrófono a uno, y recuerda pedir permiso a la gente.
- **Subtítulos**: el video sale en H.264 de 1080p como máximo, con el sonido original.
- **Quitar el fondo** separa lo que está al frente. Lo que quede mal se repasa con el dedo. Le cuesta el pelo suelto, el vidrio y las fotos sin un sujeto claro.
- **Lo largo** corre de uno en uno en un servicio con notificación, avance y «Cancelar», y espera cuando le hablas a Bark. Android 15 permite unas 6 horas al día de este trabajo con la app cerrada; si se acaban, avisa y se retoma con un toque.

### La IA externa

Es opcional y está apagada. En Ajustes › IA externa se elige Gemini, OpenAI o cualquier servidor compatible y se pega la clave, que se cifra con una llave guardada en el Android Keystore y solo se manda a ese servicio.

- Entra **solo cuando Bark no entendió**, o cuando le dices «pregúntale a la IA…».
- Recibe lo que escribiste o dijiste, los últimos mensajes de esa plática y, si lo activas aparte, tus recuerdos. Nunca audio, notas ni pendientes.
- Puede pedir las mismas órdenes que tú. Las que piden permiso lo siguen pidiendo, y lo que la IA lea en un archivo o una página no cuenta como orden tuya.

### Qué sale a internet

Solo lo marcado con 🌐, y solo cuando se pide: el texto de la pregunta (una ciudad, un tema), nunca audio, notas ni nombre. Se apaga en Ajustes › Datos en vivo. Ninguna fuente pide clave ni cuenta:

| Dato | Fuente | Condiciones |
|---|---|---|
| Clima, aire | [Open-Meteo](https://open-meteo.com/en/terms) (aire: CAMS) | uso no comercial, menos de 10,000 consultas al día, CC BY 4.0 |
| Monedas | [ExchangeRate-API](https://www.exchangerate-api.com/docs/free) abierta | con crédito, un dato al día, sin redistribuir |
| Cripto | [CoinGecko](https://www.coingecko.com/) público | pocas consultas por minuto, con crédito |
| Noticias | Google Noticias (RSS) | lector personal no comercial |
| Sismos | [USGS](https://earthquake.usgs.gov/fdsnws/event/1/) | dominio público |
| Artículos | [Wikipedia](https://es.wikipedia.org/) | CC BY-SA, con crédito |

Si Bark llega a venderse, clima, noticias y cripto necesitarían un plan de pago u otra fuente.

## Documentos

El botón **Documentos**, «Abrir con» de cualquier app o una orden («cambia la página 6 a la posición 5 del pdf contrato») abren el editor. Todo pasa en el teléfono; el motor es propio (`app/src/main/assets/documentos/js/`) y corre en un WebView sin red.

| Archivo | Qué deja hacer | Qué no |
|---|---|---|
| Word (.docx, .docm, .dotx) | texto, letra, tamaño, color, estilos, listas, tablas, imágenes (mover, recortar, girar, tamaño), portada, ver la hoja y tocarla para escribir, PDF | las macros se conservan y nunca se ejecutan; objetos raros se ven como recuadro y se conservan |
| PowerPoint (.pptx, .ppsx, .pptm) | textos, imágenes y figuras, orden de diapositivas, presentar con puntero, pluma y videos, PDF | no reproduce animaciones ni transiciones, pero las conserva |
| Excel (.xlsx, .xlsm, .csv, .tsv) | celdas, fórmulas comunes, formato, filas y columnas, hojas, impresión | gráficas y tablas dinámicas se conservan sin editarse |
| PDF | tocar cualquier párrafo, foto o dibujo que ya traía para moverlo, cambiar su tamaño, girarlo, duplicarlo, borrarlo o escribirlo de nuevo; páginas (mover, borrar, girar, duplicar, extraer, dividir, unir), escribir encima, imágenes, firma con el dedo, formularios, marca de agua, contraseña, comprimir, buscable, presentar, pasar a Word | ver «Qué no se puede en un PDF»; al pasar a Word, las tablas solo se reconocen en hojas escaneadas |
| Texto (.txt, .md, .json, código…) | todo, respetando su codificación | |
| Viejos y libres (.doc, .xls, .ppt, .rtf, .odt, .ods, .odp) | se pasan a una copia moderna y se editan ahí | parte del diseño puede cambiar; se avisa al abrir |
| Fotos | se vuelven PDF derecho, con copiar texto | |

### Editar un PDF tocándolo

Un PDF no guarda párrafos: guarda órdenes como «dibuja estas letras aquí». `objetos.js` recorre esas órdenes, junta los renglones en párrafos y encuentra las fotos y los dibujos, también los que vienen empacados dentro de otros. Para mover algo se quita su orden y se vuelve a escribir igual en el lugar nuevo: la letra y la foto son las del archivo, no una copia. Al escribir en un párrafo se vuelve a partir en renglones con su mismo ancho, alineación y negritas.

**Qué no se puede en un PDF**

- **Letras que no trae:** casi todos los PDF guardan solo las letras que usan. Si escribes una que falta, esa parte del párrafo sale con una letra muy parecida, y Bark lo avisa.
- **Hojas escaneadas:** son una foto. Se lee su texto en el teléfono, con su letra, tamaño, color y alineación, y al cambiar un párrafo se tapa el de la foto y se escribe encima; el fondo se imita con un color parejo. La letra es la más parecida de las que trae Bark, y con fotos borrosas o a mano se equivoca.
- **Lo demás no se recorre solo.** Si un párrafo crece y se encima con lo de abajo, Bark ofrece bajarlo; no pasa texto a la hoja siguiente.
- **Con protección que no deja cambiarlo, o con partes dañadas:** solo se ven.
- **Tablas, encabezados y pies** son texto y líneas sueltas: se mueven por piezas. Los degradados y fondos de hoja completa no se eligen.
- **Una firma digital** deja de valer en la copia si cambias algo. El original no se toca.

### Texto que viene en imagen

`leido_pdf.js` y `leido_word.js` leen la hoja con Tesseract (sin red), y `letras.js` mide cada renglón contra las letras que trae Bark para saber tipo, tamaño, negrita, cursiva, color, alineación y párrafos. En Word, una hoja en imagen se cambia por párrafos, tablas y dibujos de verdad.

### Archivos pesados

No hay tope de tamaño: el límite es el espacio y la memoria del teléfono. Desde 24 MB el archivo se queda en el almacenamiento (`disco.js`): de un Word, Excel o PowerPoint se lee el índice y lo que es texto, y cada foto o video solo cuando se enseña; de un PDF, cada página al llegar a ella. Al guardar, Android pega lo que no cambió directo del original. Un PDF pesado se edita con sus fotos afuera de la memoria (`ligero.js`) y lo nuevo se agrega al final. Comprimir, dividir o ponerle contraseña sí lo cargan completo.

### Presentar

Con PowerPoint y PDF. No se ve nada más: ni barras, ni avisos, ni burbujas de otras apps. Toque a la derecha o deslizar a la izquierda, siguiente; al revés, regresa; con dos dedos se acerca. Dejar el dedo presionado (o clic derecho) abre el menú: puntero, pluma, marcador, borrador, notas, pantalla negra e ir a otra. Las orillas son del gesto de atrás. Lo escrito vive mientras presentas y no cambia el archivo.

- **Guardar:** hace una copia en Documentos › Bark. Cambiar el original pide permiso y antes guarda cómo estaba: hasta 30 versiones por 30 días en «Versiones anteriores».
- **Lo que no cambias no se toca:** las partes del archivo que no editaste se copian byte por byte.
- **Sin IA y sin internet:** abrir, editar, órdenes de páginas, ortografía (español de México e inglés), portadas, plantillas, escanear, leer en voz alta, imprimir.
- **Con tu IA** (la de Ajustes › IA externa) 🌐: escribir documentos sobre un tema, buscar errores, resumir, preguntar y modo estudio. Antes de mandar el contenido se pregunta cada vez.
- **Con Wikipedia** 🌐: arma un documento o presentación sobre un tema, con su fuente.
- **Portadas:** son un Word de una hoja donde lo que cambia va entre llaves, `{Materia}`. Se guardan con nombre y etiquetas, y se ponen en un Word o un PDF.

El texto de un documento es información, no órdenes. Pruebas: `bash herramientas/probar_documentos.sh` con un emulador o teléfono conectado. Licencias en `app/src/main/assets/documentos/LICENCIAS.txt`.

## Modelos

| Parte | Modelo | Tamaño | Licencia |
|---|---|---|---|
| Palabra «Bark» | propio | 0.6 MB | la de este repositorio |
| Voz / silencio | Silero VAD | 0.6 MB | MIT |
| Dictado | NVIDIA FastConformer CTC es, int8 | 132 MB | CC BY 4.0 |
| Voz | Supertonic 3, int8 (voz M3, la misma de la PC) | 145 MB | OpenRAIL-M |
| Fondo de fotos | U²-Net chico (u2netp) | 4.6 MB | Apache 2.0 |
| Plática (opcional) | Qwen3 1.7B (sugerido), Qwen3.5 0.8B o 2B, Q4_K_M | 0.5 a 1.3 GB | Apache 2.0 |

Todos menos el de plática vienen dentro del APK. Corren con [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0) y [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT), y el modelo de plática con [llama.cpp](https://github.com/ggml-org/llama.cpp) (MIT) en un proceso aparte.

### Qué esperar de la plática

Un modelo que cabe en un teléfono es chico: sirve para charlar y explicar cosas sencillas, pero **inventa datos** (al probarlo se equivocó con Benito Juárez). Por eso entra al final. Si él deduce una acción fácil de deshacer (volumen, linterna, música, abrir una app), Bark la hace; si es otra y no se parece a lo que dijiste, pregunta antes. `herramientas/probar_cerebro.py` compara los modelos con la misma personalidad de la app.

## Compilar

Necesitas Android Studio y Python 3.

```bash
cd android
python herramientas/preparar.py     # baja librerías y modelos (unos 380 MB) y comprueba su SHA-256
```

Abre la carpeta `android/` en Android Studio y ejecuta `app`, o desde la terminal:

```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # pruebas de comprensión y del detector
```

Para el emulador agrega `--emulador` a `preparar.py` y `-Pemulador` a `gradlew`; `herramientas/probar_emulador.sh` corre la prueba de punta a punta. En el emulador no hay modelo de plática, porque llama.cpp solo publica la versión arm64.

### Agregar una herramienta

Cada función grande vive en su paquete y se registra con un `object` que implementa `cerebro/Modulos.kt › Modulo`, más una línea en `Modulos.TODOS`. Ahí declara:

- `entender(t)`: qué frases son suyas. Se pregunta antes que las órdenes de siempre, así que debe ser estricto. Devuelve `Orden.Propia` (con `pide = true` si borra, manda o cambia algo) u `Orden.Preguntar` si falta un dato.
- `ejemplos`: una frase por función. Las aprende la IA y sirven para «¿quisiste decir…?». Una prueba revisa que se entiendan.
- `guias`: cómo se usa, con pasos y un botón para probar. Salen en «Guía» y con «¿cómo uso…?».
- `frases`: lo que contesta siempre igual, para grabarlo con la voz de Bark.
- `hacer(taller, orden)`: lo hace y dice lo que de verdad pasó. `taller.abrir(…)` abre pantallas, `taller.avisar(…)` avisa al terminar algo largo y `taller.ia` es la IA externa.

La IA externa se usa con `IA(ctx).pedir(Pedido(texto, sistema, archivos), cancelacion) { parte -> }`, siempre fuera del hilo de la pantalla y revisando antes `IA(ctx).lista`. Los errores (`ErrorIA`) ya traen un mensaje en español que se puede mostrar. La clave nunca pasa por ahí. Para mandar a la persona a conectarla: `AjustesActivity` con el extra `ir = "ia"`.

### Cambiar lo que contesta

Edita `app/src/main/assets/respuestas.txt` o `voz/Guion.kt`, corre las pruebas (dejan la lista en `app/build/guion.tsv`) y graba con `herramientas/voces/grabar.py`. Lo que no esté grabado igual se dice, solo que tarda más.

## Lo que Android no deja

- **Volver a escuchar solo después de reiniciar.** Desde Android 14 el micrófono se toma con la app a la vista. La excepción es el asistente predeterminado; si Bark no lo es, deja una notificación para volver con un toque.
- **Abrir apps desde atrás**, salvo que Bark sea el asistente predeterminado o tenga «Mostrar sobre otras apps». Xiaomi pide además «ventanas emergentes en segundo plano». Si falta, deja una notificación.
- **Oír mientras otra app usa el micrófono** (llamadas, notas de voz): Android le entrega silencio.
- **Escuchar con el chip de bajo consumo** que usan «Ok Google» y Alexa: solo es para apps del fabricante. Bark usa el procesador y gasta más.
- **Cambiar Wi-Fi, Bluetooth, datos o modo avión**, o apagar el teléfono sin que lo confirmes.
- **Cerrar una app por su nombre.** «Cierra Spotify» la pausa y te saca de ella.
- **Dar permisos especiales a una app instalada desde un archivo** sin un paso más: en la información de Bark, los tres puntos y «Permitir ajustes restringidos».
- **Vivir en paz en Xiaomi, Redmi y POCO**: hay que darle inicio automático y batería sin restricciones. En Ajustes › Que no me cierren están los pasos.

## Estructura

```
android/app/src/main/kotlin/mx/digipyme/bark/
├── audio/      micrófono, detector de «Bark», dictado
├── voz/        frases grabadas, voz generada y la de Android
├── ia/         IA externa y su clave cifrada
├── musica/     biblioteca, reproductor, app preferida, audio de videos, enlaces
├── conectores/ calendario, contactos y servicios por MCP
├── medios/     audio a texto, subtítulos y fotos
├── limpieza/   espacio, repetidos, papelera y revisión de apps
├── cerebro/    enrutador, respuestas, datos en vivo, cuentas, modelo local
├── acciones/   lo que hace en el teléfono
├── datos/      notas, pendientes, recuerdos (SQLite)
├── encima/     Bark sobre otras apps, códigos QR y páginas
├── servicio/   servicio en primer plano, avisos, asistente, permisos opcionales
└── ui/         núcleo animado, pantalla principal, ajustes
```

## Actualizaciones

Ajustes › Actualizaciones, o «actualízate». Bark pide `bark.json` del último Release, compara los trozos con su propio APK, baja solo los que no tiene (de la 0.9.0 a la 0.10.0 habrían sido 11 MB de 292) y arma el APK idéntico dentro del instalador de Android, después de revisar su SHA-256. Android rechaza cualquier APK con otra firma. Una vez al día revisa si hay versión nueva y solo avisa; se puede apagar. No manda nada de la persona.

Para sacar una versión: subir `versionCode` y `versionName`, escribir `assets/novedades.txt`, compilar y firmar con la llave de siempre, correr `python3 herramientas/publicar.py Bark-X.Y.Z.apk salida/` y subir los dos archivos de `salida/` a un Release llamado `vX.Y.Z`. La llave nunca va en el repo. Si se pierde, los teléfonos no aceptan más actualizaciones.
