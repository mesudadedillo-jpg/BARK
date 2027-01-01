# Bark en la PC

## Instalar o actualizar

Abre PowerShell (menú Inicio, escribe «PowerShell») y pega:

```powershell
irm https://raw.githubusercontent.com/mesudadedillo-jpg/BARK/bark-pc/instalar.ps1 | iex
```

- Si ya tienes Bark lo encuentra y lo actualiza ahí mismo. Si no, lo instala en `%LOCALAPPDATA%\Bark`.
- Tu memoria, voces, modelos, claves (`.env`) y resultados no se tocan.
- Si habías cambiado algún archivo del programa, tu copia queda en `bd_memoria\escritorio\tus_cambios`.
- No pide permisos de administrador. Antes de instalar algo te pregunta.

Las versiones siguientes se instalan desde Bark: **Herramientas › Actualizaciones** baja solo lo que cambió, revisa cada archivo y lo instala al reiniciar. Si algo falla, regresa todo como estaba.

## Lo que ya hace

| | |
|---|---|
| **Voz que no se hace esperar** | Desde la 1.6 Bark dice la primera frase mientras piensa las demás, en lugar de esperar la respuesta completa. Trae 618 frases grabadas y guarda las que dice seguido, para no volver a hacerlas. |
| **Archivos** | Más de 50 cosas para hacerle a uno o a muchos archivos: unir, dividir, convertir, sacar texto e imágenes, comparar, girar, numerar, marca de agua, contraseña, bajar el peso, juntar y ordenar tablas, cambiar tamaño de fotos, collage, recortar video, ZIP, renombrar y leer en voz alta. También busca por lo que dicen tus archivos. El original no se toca; lo nuevo queda en Documentos › Bark. |
| **Más órdenes** | «Une mis últimos 3 PDF», «pasa el último Word a PDF», «¿cuántas páginas tiene mi último PDF?», «busca en mis archivos contrato de renta», «pon Chrome a la izquierda», «toma una captura», «modo oscuro», «apaga la compu en media hora», «¿cuánto es 850 menos el 20 por ciento?», «busca audífonos en Mercado Libre». Contestan sin pasar por la IA. La lista está en **Cómo se usa**. |
| **Abrir todo** | Word, Excel, PowerPoint, PDF, OpenDocument, texto, código, CSV, imágenes, audio, video, ZIP, EPUB y tipos de letra. Se abre en vista completa; el lápiz (Ctrl+E) trae las herramientas. |
| **Editar y crear** | Barra de herramientas arriba, formato, tablas, imágenes, firmas, páginas de PDF, diapositivas, fórmulas y portadas. Siempre guarda una copia, salvo que elijas cambiar el original, y entonces deja un respaldo. |
| **Editar el texto, aunque sea imagen** | Un clic en un PDF y escribes ahí mismo: letra, tamaño, negrita, color, alineación y renglones. Las hojas escaneadas y las imágenes con texto de PDF, Word y PowerPoint se reconocen solas, sin internet, y su texto queda escrito en el mismo lugar con su letra y su color. |
| **Presentar** | Diapositivas y PDF a pantalla completa de verdad, sin barras ni avisos (F5). Clic derecho: puntero rojo, pluma, marcador y borrador; lo que rayas no cambia el archivo. Flechas, clic o control de presentaciones para avanzar y Esc para salir. |
| **Sin tope de tamaño** | Abre, edita, presenta y guarda archivos de cualquier peso; el límite es la memoria de tu PC. Los textos enormes se abren por partes y se juntan al guardar. |
| **Imagen a PDF** | Varias fotos a la vez. Encuentra las orillas, endereza y aplana la hoja, quita sombras y deja el fondo blanco. Recorte a mano con lupa, ocho filtros, orden arrastrando, tamaño de hoja y texto que se puede buscar. |
| **Corrector** | Español e inglés, sin internet: corrige al escribir, revisa todo y sugiere cómo sigue la frase. |
| **IA que pide permiso** | Resume, corrige, completa o cambia el tono. Usa Ollama en tu PC; con una clave de Gemini u OpenAI pregunta antes de mandar cada texto. Te enseña el cambio antes de ponerlo. |
| **Respuestas y voces listas** | Lo común se contesta al instante, con frases ya grabadas. Puedes enseñarle respuestas tuyas. |
| **Siempre atento** | Espera a oír «Bark» sin transcribir ni mandar nada. |
| **Encima de tus programas** | **Ctrl + Alt + B** en cualquier programa: corrige o mejora lo que seleccionaste y lo pone por ti, lee en voz alta, resume, traduce, copia textos, enlaces, teléfonos y códigos, y lee códigos QR diciendo a dónde llevan. No lee contraseñas ni guarda lo que ve. |
| **Limpieza** | Qué ocupa el disco y qué frena la PC: repetidos, pesados, capturas, instaladores, temporales, cachés y programas que arrancan solos. Tú marcas y confirmas; tus archivos van a la Papelera. |
| **Tu día** | Dile o escribe lo que quieres hacer y lo acomoda alrededor de tus eventos: «organiza mi día: tarea, gimnasio y súper a las 5». Trae el mes, pendientes, notas y alarmas con cuatro sonidos o tu canción, que suenan aunque Bark esté cerrado. |
| **Audio, video y fotos** | «Transcribe el último audio»: clases, juntas y notas de voz a texto, sin internet, con sus minutos. «Ponle subtítulos al último video»: los corriges, eliges cómo se ven y sale un MP4 nuevo. «Quítale el fondo a la última foto», bajar el peso y cambiar el formato, una o muchas. El oído en español son 100 MB que se bajan una vez. |
| **Spotify** | Una ventana chica para pausar, cambiar, buscar y poner canciones en tu Spotify. |

## Lo de Android que en Windows no aplica

- **Reproductor propio:** en la PC se maneja Spotify.
- **Linterna, vibrador y No molestar del teléfono:** la PC no los tiene.
- **Llamadas y contactos del teléfono:** Windows no deja que un programa marque por ti.
- **Permisos de Android y la burbuja del sistema:** en Windows su lugar lo ocupa la pastilla de Bark.

## Modelos incluidos

- Separar el fondo de las fotos: U²-Netp (Apache-2.0), en `escritorio/datos/fondo.onnx`.
- Pasar voz a texto: NVIDIA FastConformer en español (CC BY 4.0). Se baja aparte.

## Aspecto

Todo sale de la guía de estilo de Bark: fondo negro, placas con dos esquinas cortadas, línea fina y cian para lo que se toca. El núcleo es lo único que brilla; se pone morado mientras Bark piensa.

- `escritorio/web/editor/estilo/variables.css`, `piezas.css` y `js/iconos.js` son copia de la guía: se cambian allá, no aquí.
- `escritorio/web/editor/estilo/placas.css` viste con eso las ventanas de la PC. La hoja de los documentos no se toca.
- La pastilla, los avisos y la alarma usan los mismos colores y la misma forma desde `nucleo/pantalla.py`.
