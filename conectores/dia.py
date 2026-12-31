"""Tu día con palabras: «organiza mi día: tarea, gym y súper a las 5», «pon una alarma a las 6 con Campana», «recuérdame mañana a las 9…»."""

from __future__ import annotations

import os
import re
from datetime import date, datetime, time, timedelta

from conectores.registro import REGISTRO
from nucleo import dia as D

R = REGISTRO
R.conector("dia", "Tu día, alarmas y notas", "Acomoda tus pendientes en los ratos libres, junta calendario, plan, avisos y alarmas, y suena aunque Bark esté cerrado. Todo se queda en tu PC.")

_CU = r"hoy|manana|pasado manana|(?:el |este |el proximo )?(?:lunes|martes|miercoles|jueves|viernes|sabado|domingo)|el \d{1,2}(?: de [a-z]+)?"
_ORG = r"(?:organiza(?:me)?|planea(?:me)?|acomoda(?:me)?|arma(?:me)?|ordena(?:me)?|planifica(?:me)?|ayudame (?:a|con) (?:organizar|planear|acomodar|armar)|(?:quiero |necesito )?(?:organizar|planear|acomodar))"
_HAZ = rf"(?:hazme|haz|dame|crea|creame|quiero|necesito|preparame|{_ORG})"
_PLANEAR = re.compile(rf"(?:{_ORG} (?:mi|el|la|mis) (?:dia|tarde|manana|noche|tiempo|pendientes|cosas)|{_HAZ} (?:un |mi |el |una )?(?:plan|agenda|horario|itinerario)(?: (?:del|de|para (?:mi|el)|de mi) dia)?)(?: (?:de |para |del )?(?:el dia de |dia de )?({_CU}))?")
_LISTA = re.compile(rf"(?:{_HAZ} (?:un |mi |el )?(?:plan|agenda|horario)(?: (?:del|de|para (?:mi|el)|de mi) dia)?|{_ORG} (?:mi|el|la) (?:dia|tarde|manana))(?: (?:de |para |del )?(?:el dia de )?({_CU}))?(?: ?[:,] ?(?:que |y )?(?:(?:tengo que|quiero|necesito|debo|hay que) )?| (?:con|que incluya|y tengo que|tengo que|quiero|necesito|debo|hay que) )(.{{4,400}})")
_PLAN = r"(?:mi |el |al )?(?:plan(?: del dia)?|mi dia)"
_AGREGAR = (re.compile(rf"(?:agrega|agregame|anade|pon|ponme|mete|anota|apunta|suma) (?:a |en )?{_PLAN}(?: (?:de |para )?({_CU}))?[:,]? (?:que )?(.+)"), re.compile(rf"(?:agrega|agregame|anade|pon|ponme|mete|anota|apunta|suma) ()(.+?) (?:a|en) {_PLAN}(?: (?:de |para )?({_CU}))?( a las? .+| al medio ?dia)?"))
_LEER = re.compile(rf"(?:(?:cual es|que (?:dice|trae|hay en|sigue en|tiene)|leeme|lee|dime|como va|como esta) )(?:mi |el )?plan(?: del dia)?(?: (?:de |para )?({_CU}))?|(?:mi )?plan (?:de |para )({_CU})|que tengo planeado(?: (?:para )?({_CU}))?|como va mi dia|resume mi dia|resumen de mi dia|que sigue(?: en mi plan| hoy| en mi dia)?|que tengo (?:que hacer )?(hoy|manana)")
_ABRIR = re.compile(r"(?:abre|abreme|muestra|muestrame|ver|ensename|ve a) (?:mi (?:dia|plan|plan del dia)|tu dia|el plan(?: del dia)?)|mi dia|tu dia")
_MES = re.compile(r"(?:abre|abreme|muestrame|ver|ensename|ve a) (?:el|mi) (?:mes|calendario)(?: completo)?|mi mes")
_NOTAS = re.compile(r"(?:abre|abreme|ver|ve a|quiero ver) (?:mis |las )?notas|(?:ventana|pantalla) de (?:mis )?notas")
_PASAR = re.compile(rf"(?:pasa|mueve|cambia|deja|recorre) (?:lo de )?(.+?)(?: (?:de|en) {_PLAN})? (?:a|para) ({_CU})")
_HECHO = re.compile(rf"(?:ya (?:hice|termine|acabe)|marca|tacha|palomea) (?:lo de )?(.+?) (?:de|en) {_PLAN}(?: como hech[oa])?")
_QUITAR = re.compile(rf"(?:quita|borra|elimina|saca|cancela) (?:lo de )?(.+?) (?:de|del) {_PLAN}(?: (?:de |para )?({_CU}))?")
_VACIAR = re.compile(rf"(?:borra|vacia|limpia|elimina|quita)(?: todo)? {_PLAN}(?: (?:de |para )?({_CU}))?")
_MOVER = re.compile(rf"(?:mueve|cambia|pasa|recorre) (?:lo de )?(.+?)( (?:de|en) {_PLAN})? (?:a|para) (las? \d{{1,2}}\b.*|medio ?dia)")
_NO_MIO = re.compile(r"\d|\b(?:alarma|cancion|volumen|paginas?|diapositivas?|hojas?|fotos?|imagen|brillo|cita|junta|reunion|recordatorio|aviso|ventana|archivo|carpeta|texto|musica)\b")

_ALARMA = r"(?:la |el |mi |mis |las |una |esa |esta )?(?:alarmas?|despertador)"
_PON = re.compile(r"(?:pon|ponme|pone|poner|programa|crea|agrega|haz|hazme|quiero|necesito|activa|despiertame|levantame|una|otra|alarma)\b.*")
_CON = re.compile(r" (?:y )?(?:con|que suene|que toque|sonando|y ponle|ponle)(?: con| a)?(?: (?:(?:el|la|de|un|una) )?(?:cancion|rola|sonido|tono|musica|tema)(?: (?:de|del|llamad[oa]|que se llama))?)? (.{2,60})$")
_QUITA_A = re.compile(rf"(?:quita|cancela|borra|elimina|desactiva|apaga|deten) (todas )?{_ALARMA}(?: (?:de |para )?(las? \d.*|todas))?")
_CUALES = re.compile(r"(?:que|cuales|cuantas) alarmas (?:tengo|hay|son)(?: puestas| activas| manana)?|(?:abre|abreme|muestrame|ver|ensename|dime|lista) (?:mis |las )?alarmas|mis alarmas|a que hora (?:suena|es|tengo) (?:mi |la )alarma")
_SONIDO = re.compile(rf"(?:cambia(?:le)?|pon(?:le)?|elige|escoge|quiero (?:cambiar|elegir|ponerle)) (?:el |la |un |una |otro |otra )?(?:sonidos?|tonos?|cancion|musica)(?: (?:de|a|para) {_ALARMA})(?: (?:de |a )?(las? \d.*?))?(?: (?:a|por|con) (.{{2,60}}))?")
_LE = re.compile(rf"(?:pon(?:le)?|cambiale) a {_ALARMA} (?:el (?:sonido|tono)(?: de)?|la cancion(?: de)?|a|con)? ?((?!las? \d|de ).{{2,60}})")
_AVISA = re.compile(r"(?:recuerdame|avisame|recuerda|alertame|hazme acordar|pon(?:me)? un recordatorio|crea un recordatorio)\b[:,]? ?(.+)")


def _fecha(t: str) -> date | None:
    from conectores.productividad import interpretar_fecha
    return interpretar_fecha(t) if t else date.today()


def orden(mensaje: str, texto: str, original):
    """texto viene sin acentos y del mismo largo que mensaje."""
    if len(texto) > 460:
        return None
    dicho = lambda m, g: original(mensaje, texto, m, g) if m[g] else ""
    m = _LISTA.fullmatch(texto)
    if m:
        return "planear_dia", {"lista": dicho(m, 2), "fecha": m[1] or ""}
    if len(texto) > 180:
        return None
    if re.search(r"\balarmas?\b|\bdespertador\b|^despiertame|^levantame", texto):
        r = _alarmas(mensaje, texto, original)
        if r:
            return r
    if m := _PLANEAR.fullmatch(texto):
        return "planear_dia", {"fecha": m[1] or ""}
    if m := _VACIAR.fullmatch(texto):
        return "vaciar_plan", {"fecha": m[1] or ""}
    if m := _LEER.fullmatch(texto):
        return "leer_plan", {"fecha": next((g for g in m.groups() if g), "")}
    if _MES.fullmatch(texto):
        return "abrir_dia", {"que": "mes"}
    if _NOTAS.fullmatch(texto):
        return "abrir_dia", {"que": "notas"}
    if _ABRIR.fullmatch(texto):
        return "abrir_dia", {}
    if m := _HECHO.fullmatch(texto):
        return "tachar_del_plan", {"que": dicho(m, 1)}
    if m := _QUITAR.fullmatch(texto):
        return "quitar_del_plan", {"que": dicho(m, 1), "fecha": m[2] or ""}
    for r in _AGREGAR:
        if m := r.fullmatch(texto):
            que = dicho(m, 2) + (" " + m[4].strip() if r.groups > 3 and m[4] else "")
            return ("agregar_al_plan", {"texto": que, "fecha": m[1] or (m[3] if r.groups > 2 else "") or ""}) if len(que) > 1 else None
    if (m := _PASAR.fullmatch(texto)) and not _NO_MIO.search(m[1]) and _hay_plan(m[1]):
        return "mover_del_plan", {"que": dicho(m, 1), "a": m[2]}
    if (m := _MOVER.fullmatch(texto)) and (m[2] or not _NO_MIO.search(m[1]) and _hay_plan(m[1])):
        return "mover_del_plan", {"que": dicho(m, 1), "a": m[3]}
    if m := _AVISA.fullmatch(texto):
        if re.match(r"(?:en|dentro de) ", m[1]) or not D.sacar_hora(m[1]):  # «en 20 minutos» ya lo resuelve el temporizador
            return None
        return "recordar", {"que": dicho(m, 1)}
    return None


def _hay_plan(que: str) -> bool:
    hoy = date.today()
    return D.parecido([p for p in D.pasos(hoy, hoy + timedelta(days=7)) if not p.get("hecho")], que) is not None


def _alarmas(mensaje: str, texto: str, original):
    if _CUALES.fullmatch(texto):
        return "ver_alarmas", {}
    if m := _QUITA_A.fullmatch(texto):
        return "quitar_alarma", {"hora": "todas" if m[1] or m[2] == "todas" else m[2] or ""}
    if m := _SONIDO.fullmatch(texto):
        return "sonido_de_alarma", {"sonido": original(mensaje, texto, m, 2) if m[2] else "", "hora": m[1] or ""}
    if m := _LE.fullmatch(texto):
        return "sonido_de_alarma", {"sonido": original(mensaje, texto, m, 1), "hora": ""}
    if not _PON.fullmatch(texto) or re.search(r"volumen|silencio|\b(?:en|dentro de) (?:\d+|una?|media) (?:hora|min)", texto):
        return None
    resto, sonido = mensaje, ""
    cada = D.sacar_dias(resto)
    if cada:
        resto = cada[1]
    s = _CON.search(D.plano(resto))
    if s and not re.match(r"(?:el |mi )?(?:nombre|volumen)\b", s[1]):
        sonido, resto = resto[s.start(1):s.end(1)], resto[:s.start()]
        h2 = D.sacar_hora(sonido)  # «con Campana a las 6»: la hora iba después
        if h2:
            resto, sonido = resto + sonido[re.search(r"(?i)\s(?:a\s)?las?\s|\s\d", sonido).start():], h2[1]
    if not D.sacar_hora(resto):
        return ("poner_alarma", {"hora": ""}) if re.search(r"\balarma\b", texto) and re.match(r"(?:pon|ponme|crea|creame|programa|programame|quiero|necesito)(?: (?:una|otra|la|mi|nueva))* (?:alarma|despertador)", texto) and not re.fullmatch(r"(?:pon|activa) (?:la|el|mi) (?:alarma|despertador)", texto) else None
    n = re.search(r"\b(?:para|llamada|que diga) (?!las?\b|el\b|manana\b|hoy\b)(.+)$", D.plano(D.sacar_hora(resto)[1]))
    base = D.sacar_hora(resto)[1]
    fecha = re.search(rf"\b(?:(pasado )?manana|(?:el |este )?(?:lunes|martes|miercoles|jueves|viernes|sabado|domingo))\b", D.plano(base))
    return "poner_alarma", {"hora": resto, **({"dias": cada[0]} if cada else {}), **({"sonido": sonido.strip(" .")} if sonido else {}), **({"nombre": base[n.start(1):n.end(1)]} if n else {}), **({"fecha": fecha[0]} if fecha and not cada else {})}


def _pagina(que: str = "", **datos) -> None:
    from conectores import ventanas
    ventanas._pagina("dia" + (f"/{que}" if que else ""), **datos)


# ------------------------------------------------------------ el plan
@R.herramienta("dia", "Acomoda en los ratos libres lo que la persona tiene que hacer; lista separada con comas, o vacía para usar sus pendientes; lo enseña antes de guardarlo", alias=("organizar_dia", "hacer_plan"), palabras=("organiza", "plan", "dia", "horario", "acomoda"))
def planear_dia(lista: str = "", fecha: str = "") -> str:
    from conectores.productividad import PENDIENTES
    d = _fecha(fecha)
    if not d:
        return f"No entendí para cuándo: {fecha}."
    l = D.encargos(lista, datetime.now() if d == date.today() else None) if lista else [D.encargo(p["tarea"]) for p in PENDIENTES.leer() if not p.get("hecho")][:14]
    if not l:
        _pagina("organiza", fecha=d.isoformat())
        return "Dime qué quieres hacer, separado con comas, y lo acomodo."
    r = D.acomodar(l, D.ocupado(d), D.desde(d))
    _pagina("organiza", fecha=d.isoformat(), pasos=r)
    if all(e["desde"] < 0 for e in r):
        return "Ya no caben hoy. Ahí puedes pasarlos a mañana."
    return "Lo acomodé así: " + "; ".join(f"{D.a_la(e['desde'])}, {e['texto'][:1].lower() + e['texto'][1:]}" for e in r if e["desde"] >= 0) + ". Revísalo y toca Guardar."


@R.herramienta("dia", "Dice lo que hay en el día: calendario, plan y avisos", alias=("mi_dia",), palabras=("plan", "hoy", "dia", "sigue", "planeado"))
def leer_plan(fecha: str = "") -> str:
    d = _fecha(fecha)
    return D.leer(d) if d else f"No entendí para cuándo: {fecha}."


@R.herramienta("dia", "Abre la ventana de Tu día; que = mes, alarmas, notas o vacío", palabras=("dia", "calendario", "mes", "notas"))
def abrir_dia(que: str = "") -> str:
    _pagina(que if que in ("mes", "alarmas", "notas") else "")
    return {"mes": "Aquí está tu mes.", "alarmas": "Aquí están tus alarmas.", "notas": "Aquí están tus notas."}.get(que, "Aquí está tu día.")


@R.herramienta("dia", "Agrega una cosa al plan, con hora si la dijo", palabras=("agrega", "plan"))
def agregar_al_plan(texto: str, fecha: str = "") -> str:
    from nucleo import reloj
    d = _fecha(fecha)
    if not d:
        return f"No entendí para cuándo: {fecha}."
    e = D.acomodar([D.encargo(texto, datetime.now() if d == date.today() else None)], D.ocupado(d), D.desde(d))[0]
    D.guardar_pasos(d, [e])
    reloj.cambio()
    return "Listo, ya está en tu plan." if e["desde"] < 0 else f"Listo: {D.decir_dia(d)} {D.a_la(e['desde'])}, {e['texto'][:1].lower() + e['texto'][1:]}."


def _paso(que: str, d: date | None = None) -> dict | None:
    d = d or date.today()
    l = [p for p in D.pasos(d, d) if not p.get("hecho")]
    return D.parecido(l, que) or D.parecido([p for p in D.pasos(d, d + timedelta(days=7)) if not p.get("hecho")], que)


@R.herramienta("dia", "Marca como hecha una cosa del plan", palabras=("hecho", "plan", "tacha"))
def tachar_del_plan(que: str) -> str:
    from nucleo import reloj
    p = _paso(que)
    if not p:
        return "No lo encontré en tu plan."
    D.cambiar(D.PASOS, p["id"], hecho=True)
    reloj.cambio()
    return "Hecho. Uno menos."


@R.herramienta("dia", "Quita una cosa del plan", palabras=("quita", "plan"))
def quitar_del_plan(que: str, fecha: str = "") -> str:
    from nucleo import reloj
    p = _paso(que, _fecha(fecha))
    if not p:
        return "No lo encontré en tu plan."
    D.quitar(D.PASOS, p["id"])
    reloj.cambio()
    return f"Quité «{p['texto']}» de tu plan."


@R.herramienta("dia", "Mueve una cosa del plan a otra hora o a otro día", palabras=("mueve", "pasa", "plan"))
def mover_del_plan(que: str, a: str) -> str:
    from nucleo import reloj
    p = _paso(que)
    if not p:
        return "No lo encontré en tu plan."
    h = D.sacar_hora("a " + a)
    if h:
        D.cambiar(D.PASOS, p["id"], desde=h[0])
        dice = D.a_la(h[0])
    else:
        d = _fecha(a)
        if not d:
            return f"No entendí a cuándo: {a}."
        D.cambiar(D.PASOS, p["id"], dia=d.isoformat())
        dice = "para " + D.decir_dia(d)
    reloj.cambio()
    return f"Moví «{p['texto']}» {dice}."


@R.herramienta("dia", "Borra todo el plan de un día", palabras=("borra", "vacia", "plan"), sensible=True)
def vaciar_plan(fecha: str = "") -> str:
    from nucleo import reloj
    d = _fecha(fecha)
    if not d:
        return f"No entendí para cuándo: {fecha}."
    n = D.quitar(D.PASOS, *(p["id"] for p in D.pasos(d, d)))
    reloj.cambio()
    return f"Borré tu plan de {D.decir_dia(d)}." if n else "Ese día no tenía plan."


# ------------------------------------------------------------ alarmas y recordatorios
def buscar_sonido(dicho: str) -> tuple[str, str] | None:
    """«Campana» o una canción de su carpeta de Música → (sonido, nombre)."""
    from difflib import SequenceMatcher
    q = re.sub(r"^(?:la|el|una?) ", "", D.plano(dicho))
    for k, n in D.SONIDOS.items():
        if SequenceMatcher(None, k, q).ratio() > 0.85:
            return "bark:" + k, n
    from nucleo import limpieza
    mejor, ruta = 0.0, ""
    for c in limpieza.recorrer(v for k, v in limpieza.carpetas().items() if k in ("Música", "Descargas")):
        if c.ext in (".mp3", ".wav", ".wma", ".m4a"):
            n = re.sub(r"[_\W]+", " ", D.plano(os.path.splitext(c.nombre)[0])).strip()
            p = 0.95 if f" {q} " in f" {n} " else SequenceMatcher(None, n, q).ratio()
            if p > mejor:
                mejor, ruta = p, c.ruta
    return (ruta, os.path.splitext(os.path.basename(ruta))[0]) if mejor > 0.62 else None


@R.herramienta("dia", "Pone una alarma que suena aunque Bark esté cerrado. hora = «6:30 de la mañana»; dias = máscara de lunes=1 a domingo=64 si se repite; sonido = amanecer, campana, pulso, urgente o el nombre de una canción de su carpeta Música",
               alias=("alarma", "despertador"), palabras=("alarma", "despiertame", "despertador"))
def poner_alarma(hora: str, dias: int = 0, sonido: str = "", nombre: str = "", fecha: str = "") -> str:
    from nucleo import reloj
    d = _fecha(fecha) if fecha else None
    h = D.sacar_hora(hora if re.search(r"las?\s|\d", hora) else "a las " + hora, None if dias or d else datetime.now(), despertar=bool(dias or d) or bool(re.match(r"(?i)des|lev", hora)))
    if not h:
        _pagina("alarmas")
        return "¿A qué hora pongo la alarma? Ahí también la puedes elegir."
    m = h[0]
    if not dias and not d and not re.search(r"(?i)tarde|noche|mañana|manana|madrugada|\b[ap]\.? ?m\b|medio", hora):  # la próxima vez que den esa hora, sea de día o de noche
        n = datetime.now()
        ahora = n.hour * 60 + n.minute
        m = min(((m % 720 + x) for x in (0, 720)), key=lambda x: (x - ahora - 1) % 1440)
    s = buscar_sonido(sonido) if sonido else ("", "")
    a = D.poner_alarma(m, int(dias), nombre[:1].upper() + nombre[1:], *(s or ("", "")), fecha=d)
    reloj.cambio()
    cuando = D.decir_dias(a["dias"]).lower() if a["dias"] else D.decir_dia(date.fromisoformat(a["fecha"]))
    return f"Alarma puesta {cuando} {D.a_la(m)}" + (f", con {s[1]}." if s and s[1] else "." if s else ". No encontré esa canción, así que le puse el sonido normal.")


@R.herramienta("dia", "Abre las alarmas y dice cuándo suena la próxima", palabras=("alarmas",))
def ver_alarmas() -> str:
    n = datetime.now()
    l = sorted((c, a) for a in D.ALARMAS.leer() if (c := D.proxima(a, n)))if D.ALARMAS.leer() else []
    _pagina("alarmas")
    if not l:
        return "No tienes alarmas puestas."
    c = l[0][0]
    return f"{'Tienes una alarma' if len(l) == 1 else f'Tienes {len(l)} alarmas'}. La próxima suena {D.decir_dia(c.date())} {D.a_la(c.hour * 60 + c.minute)}."


@R.herramienta("dia", "Quita una alarma por su hora, o todas", palabras=("quita", "alarma", "cancela"))
def quitar_alarma(hora: str = "") -> str:
    from nucleo import reloj
    l = [a for a in D.ALARMAS.leer() if a.get("activa")]
    if not l:
        return "No tienes alarmas puestas."
    if hora == "todas":
        van = l
    elif hora:
        h = D.sacar_hora("a " + hora, None, despertar=True)
        van = D.buscar_alarma(l, h[0])[:1] if h else []
    else:
        van = l if len(l) == 1 else []
    if not van:
        _pagina("alarmas")
        return "Tienes varias. Apaga la que quieras ahí." if len(l) > 1 and not hora else "No encontré una alarma a esa hora."
    for a in van:
        D.cambiar(D.ALARMAS, a["id"], activa=False, luego=[])
    reloj.cambio()
    return "Quité la alarma." if len(van) == 1 else f"Quité tus {len(van)} alarmas."


@R.herramienta("dia", "Cambia el sonido de una alarma por uno de Bark o una canción de su carpeta Música", palabras=("sonido", "alarma", "tono"))
def sonido_de_alarma(sonido: str = "", hora: str = "") -> str:
    n = datetime.now()
    l = [a for a in D.ALARMAS.leer() if D.proxima(a, n)]
    h = D.sacar_hora("a " + hora, None, despertar=True) if hora else None
    l = sorted(D.buscar_alarma(l, h[0]) if h else l, key=lambda a: D.proxima(a, n))
    s = buscar_sonido(sonido) if sonido else None
    if not l or not s:
        _pagina("alarmas")
        return "Aquí están tus alarmas. Elige el sonido."
    D.cambiar(D.ALARMAS, l[0]["id"], sonido=s[0], dicho=s[1])
    return f"Listo, la alarma de las {D.hora(l[0]['minuto'])} suena con {s[1]}."


@R.herramienta("dia", "Recuerda algo en una fecha y hora: «mañana a las 9 llamar al banco». Avisa aunque Bark esté cerrado", palabras=("recuerdame", "avisame", "recordatorio"))
def recordar(que: str) -> str:
    from nucleo import reloj
    p = D.plano(que)
    f = re.search(rf"\b(?:para )?(pasado manana|(?<!la )manana(?! a primera)|hoy|(?:el |este |el proximo )(?:lunes|martes|miercoles|jueves|viernes|sabado|domingo)|el \d{{1,2}} de [a-z]+|\d{{1,2}}/\d{{1,2}})\b", re.sub(r"(?:de|en|por) la manana", lambda m: "x" * len(m[0]), p))
    d = _fecha(f[1]) if f else date.today()
    resto = (que[:f.start()] + que[f.end():]) if f else que
    h = D.sacar_hora(resto, datetime.now() if not f or d == date.today() else None)
    if not h or not d:
        return "¿A qué hora te aviso?"
    c = datetime.combine(d, time(h[0] // 60, h[0] % 60))
    if c <= datetime.now():
        c += timedelta(days=1)
    t = re.sub(r"(?i)^(?:que|de que|para|de|tengo que|hay que|[,. ])+\s*", "", h[1]).strip(" ,.")
    if not t:
        return "¿Qué te recuerdo?"
    D.poner_aviso(c, t[:1].upper() + t[1:])
    reloj.cambio()
    return f"Listo, te aviso {D.decir_dia(c.date())} {D.a_la(c.hour * 60 + c.minute)}: {t}."
