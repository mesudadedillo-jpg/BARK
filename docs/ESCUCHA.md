# Cómo te escucha Bark, y cuánto acierta

Cuatro filtros, del más barato al más caro. Cada uno solo trabaja si el anterior avisa:

1. **Volumen.** En silencio no se calcula nada.
2. **Detector de «Bark».** Una red pequeña revisa el sonido cada 80 ms.
3. **¿Hay voz humana?** Descarta golpes, ladridos y ruido (Silero VAD).
4. **Relectura.** El transcriptor revisa esos dos segundos y descarta «barco», «parque», «marca»…

Mientras espera, el audio vive en 2.4 segundos de RAM que se sobrescriben solos. No se guarda en disco,
no se transcribe entero y no sale de tu PC.

## Mediciones

Hechas en Linux con audio de prueba, **no con tu micrófono ni con tu voz**. Los «Bark» son voces
sintéticas que el detector no conocía, y dejé fuera las que ni el transcriptor reconocía como «Bark»; con
una voz real puede ser algo menos. Los despertares de más se midieron con personas reales leyendo.

| Le hablas | Te oye |
|---|---|
| «Oye Bark, abre…» de corrido, cuarto tranquilo | 91 % |
| «Oye Bark, abre…» con ruido (10 dB) | 86 % |
| «Bark» solo, cuarto tranquilo | 92 % |
| «Bark» solo, bajito o de lejos | 88 % |
| «Bark» solo, con ruido (10 dB) | 79 % |
| «Bark» solo, con mucho ruido (5 dB) | 68 % |

| Suena alrededor | Despierta sin querer |
|---|---|
| Español leído en voz alta, 107 min | 1 vez |
| Inglés leído en voz alta, 32 min | 9 veces |
| Ruidos de casa y calle, 25 min | 4 veces |
| Lista de palabras parecidas a «Bark» (barco, bar, marca, parque…), 27 min | 16 veces |

El inglés es su punto débil: con videos o series en inglés usa sensibilidad baja o apaga el micrófono
con un clic. Los audios de ruido son difíciles a propósito (perros, golpes, tos, uno tras otro).

Consumo: 2 a 3 % de un núcleo con alguien hablando sin parar; casi nada en silencio.

El oído que transcribe tu orden se equivocó en 4.7 % de las palabras en 60 grabaciones reales en español
(Whisper base: 9.9 % en 40 de ellas) y tarda unas 25 veces menos que lo que dura la frase.

## Ajustes en `.env`

| Si… | Pon |
|---|---|
| despierta sin querer | `BARK_ATENTO_SENSIBILIDAD=baja` |
| no te oye de lejos o con ruido | `BARK_ATENTO_SENSIBILIDAD=alta` |
| sigue escuchando de más después de contestar | `BARK_ATENTO_SEGUIMIENTO=0` |
| el tono molesta | `BARK_AVISO_SONORO=0` |

Decir **«Oye Bark»** funciona mejor que «Bark» solo cuando hay ruido.

## Cómo se entrenó

Unas 5 horas de voz sintética en español (Piper, Kokoro y Supertonic, más de 800 voces) con 5,600 «Bark»,
solos y dentro de frases, y palabras parecidas a propósito; 3 horas de voces reales publicadas en otros
idiomas, y ruidos de ESC-50. A todo se le agregó eco, ruido y distintos volúmenes. Tu voz no se usó.
