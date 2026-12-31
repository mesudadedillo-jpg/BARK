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
| **Abrir todo** | Word, Excel, PowerPoint, PDF, OpenDocument, texto, código, CSV, imágenes, audio, video, ZIP, EPUB y tipos de letra. Se abre en vista completa; el lápiz (Ctrl+E) trae las herramientas. |
| **Editar y crear** | Barra de herramientas arriba, formato, tablas, imágenes, firmas, páginas de PDF, diapositivas, fórmulas y portadas. Siempre guarda una copia, salvo que elijas cambiar el original, y entonces deja un respaldo. |
| **Imagen a PDF** | Varias fotos a la vez. Encuentra las orillas, endereza y aplana la hoja, quita sombras y deja el fondo blanco. Recorte a mano con lupa, ocho filtros, orden arrastrando, tamaño de hoja y texto que se puede buscar. |
| **Corrector** | Español e inglés, sin internet: corrige al escribir, revisa todo y sugiere cómo sigue la frase. |
| **IA que pide permiso** | Resume, corrige, completa o cambia el tono. Usa Ollama en tu PC; con una clave de Gemini u OpenAI pregunta antes de mandar cada texto. Te enseña el cambio antes de ponerlo. |
| **Respuestas y voces listas** | Lo común se contesta al instante, con frases ya grabadas. Puedes enseñarle respuestas tuyas. |
| **Siempre atento** | Espera a oír «Bark» sin transcribir ni mandar nada. |
| **Encima de tus programas** | **Ctrl + Alt + B** en cualquier programa: corrige o mejora lo que seleccionaste y lo pone por ti, lee en voz alta, resume, traduce, copia textos, enlaces, teléfonos y códigos, y lee códigos QR diciendo a dónde llevan. No lee contraseñas ni guarda lo que ve. |
| **Limpieza** | Qué ocupa el disco y qué frena la PC: repetidos, pesados, capturas, instaladores, temporales, cachés y programas que arrancan solos. Tú marcas y confirmas; tus archivos van a la Papelera. |
| **Tu día** | Dile o escribe lo que quieres hacer y lo acomoda alrededor de tus eventos: «organiza mi día: tarea, gimnasio y súper a las 5». Trae el mes, pendientes, notas y alarmas con cuatro sonidos o tu canción, que suenan aunque Bark esté cerrado. |
| **Spotify** | Una ventana chica para pausar, cambiar, buscar y poner canciones en tu Spotify. |

## Lo de Android que en Windows no aplica

- **Reproductor propio:** en la PC se maneja Spotify.
- **Linterna, vibrador y No molestar del teléfono:** la PC no los tiene.
- **Llamadas y contactos del teléfono:** Windows no deja que un programa marque por ti.
- **Permisos de Android y la burbuja del sistema:** en Windows su lugar lo ocupa la pastilla de Bark.

## Lo que sigue

- **1.2:** Tu día, alarmas y notas en ventanas como las del teléfono.
- **1.3:** audio a texto, subtítulos de lo que suena y tus fotos ordenadas.
