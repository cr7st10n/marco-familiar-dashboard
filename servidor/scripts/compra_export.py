#!/usr/bin/env python3
"""Listas de la familia (vía Home Assistant) → compra.json para el marco del salón («rutas.compra_json»).

Lo lanza familia-compra.timer cada minuto; nginx sirve el fichero en una ruta secreta (ver
despliegue/nginx-ejemplo.conf). Solo escribe si algo cambia y nunca mientras HA no esté arrancado del todo (se
queda el último fichero bueno). Solo lectura de HA.

- «items»: la lista de la compra (Bring!), formato antiguo que leen las versiones anteriores de la app.
- «coche»: modelo (de la configuración), batería, autonomía, si está enchufado o cargando y cuándo informó el coche
  por última vez; además cuentakilómetros, presión de las ruedas (bar) y si carga hasta el 100 %. Si el coche duerme
  y HA no da la batería, los últimos datos buenos con «dormido»: true y «dormido_desde».
- «moto»: moto eléctrica (de «moto» en la configuración; por defecto la integración de Silence): batería, autonomía,
  si carga, cuentakilómetros, si tiene la alarma puesta, estado (IDLE…) y cuándo informó. Sin ubicación. Si la nube
  de Silence falla, los últimos datos buenos con «sin_conexion»: true y «sin_conexion_desde».
- «frecuentes»: los 3 productos más pedidos que aún no están en la lista («rutas.compra_frecuentes», de
  compra_sync.py), sin los de «rutas.compra_ignorar».
- «casa»: termostato (temperatura, consigna, modo, humedad, pila), temperatura de las estancias (p. ej. sensores de
  los Echo), toldo (sacado en %; si «invertido», HA lo da al revés), la música que suena (o la última pausada) en un
  Echo, las zonas de la climatización («zonas», p. ej. Airzone) y el termo eléctrico («termo», p. ej. Ariston).
- «seguridad»: cerradura (estado, batería, si está crítica o cargando, con sensor la puerta, y «acciones»: si el marco
  puede bloquear / desbloquear / abrir) y alarma (estado de HA: disarmed, armed_away…; solo lectura), de «seguridad»
  en la configuración. Lo que falte, null.
- «cocina»: los electrodomésticos de «cocina.aparatos» (p. ej. Haier con la integración hOn), solo lectura: si están
  en marcha, cuándo acaban («fin») y lo que queda, fase y programa, puerta, temperaturas del frigorífico, si la placa
  está encendida o caliente y avisos (sal, abrillantador, puerta del frigorífico). «terminado_desde» marca cuándo acabó
  un programa (lo deduce de la publicación anterior) hasta que se abre la puerta o pasan «cocina.terminado_horas».
  Sin datos en HA todavía: «disponible»: false (el marco pone «pendiente de conectar»).
- «listas»: cada lista de «listas_marco» con nombre, color y elementos; las tareas de Todoist con su fecha
  («vence»), ordenadas: primero las que tienen fecha (las más próximas antes) y luego el resto.
- «trayecto»: de «trayecto» en la configuración (p. ej. casa → cole): en coche, minutos con tráfico de un sensor de
  Waze de HA más los fijos del parking; en bus, los próximos pasos en tiempo real por la parada (iBus de TMB, clave en
  secrets/tmb.json), cuánto dura el bus y el último tramo a pie.

Uso: python3 -I scripts/compra_export.py
"""
import json, os, sys, tempfile, urllib.parse, urllib.request
from datetime import datetime, timedelta, timezone

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import familia  # noqa: E402

CFG = familia.config()
HA = familia.ha_url()
OUT = familia.ruta("compra_json")
TOKEN = familia.ha_token()
BRING = familia.ha().get("compra_bring", "")
CASA = CFG.get("casa", {})


def ha_listo():
    """HA contesta y ya ha arrancado del todo («RUNNING»). Mientras se reinicia, sus entidades no existen o salen
    vacías: escribir entonces dejaría el marco sin coche, seguridad ni listas hasta la siguiente descarga."""
    try:
        req = urllib.request.Request(f"{HA}/api/config", headers={"Authorization": f"Bearer {TOKEN}"})
        return json.load(urllib.request.urlopen(req, timeout=10)).get("state") == "RUNNING"
    except Exception:
        return False


if not ha_listo():
    raise SystemExit(0)  # el marco sigue con el último compra.json bueno


def entidad(v):
    """«todo.algo» tal cual; «compra_bring», «tareas_todoist»… se buscan en «home_assistant»."""
    return v if "." in v else familia.entidad(v)


LISTS = [(entidad(l["entidad"]), l["nombre"], l.get("color", "#2E9E5B"))  # (entidad, nombre en el marco, color)
         for l in CFG.get("listas_marco", [])]


def items(entity):
    req = urllib.request.Request(f"{HA}/api/services/todo/get_items?return_response",
                                 data=json.dumps({"entity_id": entity, "status": "needs_action"}).encode(),
                                 headers={"Authorization": f"Bearer {TOKEN}", "Content-Type": "application/json"},
                                 method="POST")
    return json.load(urllib.request.urlopen(req, timeout=20))["service_response"][entity]["items"]


listas = []
compra = None
for entity, nombre, color in LISTS:
    try:
        its = [{"producto": i["summary"], "detalle": i.get("description") or "", "vence": i.get("due") or ""} for i in items(entity)]
    except Exception:
        continue  # una lista caída no tumba a las demás; el marco sigue con su copia
    its.sort(key=lambda x: (x["vence"] == "", x["vence"]))
    listas.append({"nombre": nombre, "color": color, "items": its})
    if entity == BRING and compra is None:
        compra = its
if compra is None:
    compra = next((l["items"] for l in listas if l["nombre"] == "Lista de la compra"), [])

def state(entity):
    req = urllib.request.Request(f"{HA}/api/states/{entity}", headers={"Authorization": f"Bearer {TOKEN}"})
    return json.load(urllib.request.urlopen(req, timeout=20))["state"]


def full(entity):
    req = urllib.request.Request(f"{HA}/api/states/{entity}", headers={"Authorization": f"Bearer {TOKEN}"})
    return json.load(urllib.request.urlopen(req, timeout=20))


RUEDAS =("delantero_izquierdo", "delantero_derecho", "trasero_izquierdo", "trasero_derecho")


def entidades_coche(car_cfg):
    """Entidades del coche en HA. Por defecto, las de la integración original (sensor.<prefijo>_nivel_de_bateria…);
    «coche.entidades» cambia cualquiera (p. ej. con Tesla Fleet) o la anula con null si el coche no la tiene."""
    car = car_cfg["prefijo_sensores"]
    ent = {"bateria": f"sensor.{car}_nivel_de_bateria", "autonomia": f"sensor.{car}_autonomia",
           "cargando": f"binary_sensor.{car}_cargando", "enchufe": f"binary_sensor.{car}_enchufe",
           "informado": f"sensor.{car}_ultima_actualizacion", "km": f"sensor.{car}_cuentakilometros",
           "cargar_100": f"switch.{car}_charge_to_full", "potencia": f"sensor.{car}_battery_power",
           **{f"rueda_{r}": f"sensor.{car}_presion_neumatico_{r}" for r in RUEDAS}}
    ent.update({k: v for k, v in (car_cfg.get("entidades") or {}).items() if not k.startswith("_")})
    return ent


def numero(v):
    return float(v) if v not in (None, "unknown", "unavailable", "") else None


# Presión de las ruedas a bar según la unidad de HA: kPa (integración original), psi (Tesla Fleet) o bar
A_BAR = {"kpa": 0.01, "psi": 0.0689476, "bar": 1.0}


def presion_bar(s):
    v = numero(s["state"])
    factor = A_BAR.get(str(s["attributes"].get("unit_of_measurement") or "kPa").lower(), 0.01)
    return round(v * factor, 1)


coche = None
try:
    car_cfg = CFG.get("coche") or {}
    ent = entidades_coche(car_cfg)
    num = lambda k: numero(state(ent[k]))
    # Imprescindibles: batería, autonomía, cargando y enchufe. «cargando» vale como binary_sensor («on») o como sensor
    # del estado de carga («charging»/«starting», Tesla Fleet).
    coche = {"modelo": car_cfg.get("modelo") or "",
             "bateria": num("bateria"), "autonomia_km": num("autonomia"),
             "cargando": state(ent["cargando"]) in ("on", "charging", "starting"),
             "enchufado": state(ent["enchufe"]) == "on", "informado": None}
    # El resto, cada uno por su lado: lo que el coche no tenga (null en «entidades» o error) no tumba lo demás.
    if ent.get("informado"):
        try:
            coche["informado"] = state(ent["informado"])
        except Exception:
            pass
    if ent.get("km"):
        try:
            coche["km"] = num("km")
        except Exception:
            pass
    try:
        if all(ent.get(f"rueda_{r}") for r in RUEDAS):
            coche["ruedas_bar"] = [presion_bar(full(ent[f"rueda_{r}"])) for r in RUEDAS]
    except Exception:
        pass
    if ent.get("cargar_100"):
        try:
            # Un interruptor («on») o un límite de carga en % (number de Tesla Fleet): al 100 % = cargar hasta el final
            v = state(ent["cargar_100"])
            coche["cargar_100"] = v == "on" or (numero(v) or 0) >= 100
            if numero(v) is not None:
                coche["limite"] = numero(v)  # hasta qué % cargará (para «80 % en 2 h 15 min»)
        except Exception:
            pass
    if ent.get("potencia"):
        try:
            p = full(ent["potencia"])
            potencia = numero(p["state"])  # 0 cuando la carga está en pausa
            if potencia is not None and p["attributes"].get("unit_of_measurement") == "kW":
                potencia *= 1000  # Tesla Fleet da kW; la integración original, W
            coche["potencia_kw"] = round(abs(potencia) / 1000, 1) if potencia and abs(potencia) >= 100 else None
        except Exception:
            pass
    # Solo mientras carga: la energía que lleva metida (kWh) y a qué hora estará lleno (sensor timestamp, ISO)
    if coche["cargando"]:
        if ent.get("energia_carga"):
            try:
                coche["energia_kwh"] = num("energia_carga")
            except Exception:
                pass
        if ent.get("fin_carga"):
            try:
                v = state(ent["fin_carga"])
                coche["fin_carga"] = v if v not in (None, "", "unknown", "unavailable") else None
            except Exception:
                pass
except Exception:
    coche = None  # sin coche, el resto del fichero sigue igual


# Moto eléctrica: por defecto, las entidades de la integración de Silence (HACS lorenzo-deluca/homeassistant-silence,
# sensor.silence_*); «moto.entidades» cambia cualquiera o la anula con null. La ubicación no se publica nunca.
MOTO_ENT = {"bateria": "sensor.silence_batterysoc", "autonomia": "sensor.silence_range",
            "cargando": "sensor.silence_charging", "km": "sensor.silence_odometer",
            "alarma": "sensor.silence_alarmactivated", "estado": "sensor.silence_status",
            "informado": "sensor.silence_lastreporttime"}
SI = ("1", "on", "true", "charging")


def moto_export(cfg):
    """{modelo, bateria, autonomia_km, cargando, km, alarma, estado, informado}; None sin «moto» o sin batería."""
    if not cfg:
        return None
    ent = {**MOTO_ENT, **{k: v for k, v in (cfg.get("entidades") or {}).items() if not k.startswith("_")}}

    def leer(k, conv=lambda v: v):
        try:
            v = state(ent[k]) if ent.get(k) else None
            return None if v in (None, "", "unknown", "unavailable") else conv(v)
        except Exception:
            return None

    m = {"modelo": cfg.get("modelo") or "Moto", "bateria": leer("bateria", float),
         "autonomia_km": leer("autonomia", float), "cargando": leer("cargando", lambda v: v.lower() in SI),
         "km": leer("km", float), "alarma": leer("alarma", lambda v: v.lower() in SI),
         "estado": leer("estado"), "informado": leer("informado")}
    return m if m["bateria"] is not None else None


moto = moto_export(CFG.get("moto"))


def anterior():
    """El compra.json que ya hay publicado ({} si no hay o está roto)."""
    try:
        return json.load(open(OUT))
    except (FileNotFoundError, ValueError):
        return {}


# Moto sin datos: la nube de Silence falla a ratos (más o menos una vez por hora) y HA deja los sensores en «unknown»
# hasta la siguiente consulta buena. Se publican los últimos datos buenos con «sin_conexion» y desde cuándo, en vez de
# quitar la moto del marco.
if moto is None and CFG.get("moto"):
    prev = anterior().get("moto") or {}
    if prev.get("bateria") is not None:
        moto = {**prev, "sin_conexion": True,
                "sin_conexion_desde": prev.get("sin_conexion_desde") or datetime.now(timezone.utc).isoformat(timespec="seconds")}


# Coche dormido: tras reiniciar HA (o al rato de dormirse), Tesla Fleet deja batería y autonomía en «unknown» hasta que
# el coche despierta, y nunca se le despierta desde aquí (cuesta dinero). Entonces se publican los últimos datos buenos
# con «dormido» y desde cuándo, en vez de dejar el marco sin coche.
if coche and coche.get("bateria") is None:
    prev = anterior().get("coche") or {}
    if prev.get("bateria") is not None:
        coche = {**prev, "dormido": True,
                 "dormido_desde": prev.get("dormido_desde") or datetime.now(timezone.utc).isoformat(timespec="seconds")}


def num_or_none(v):
    try:
        return float(v)
    except (TypeError, ValueError):
        return None


casa = {}
try:
    tc = CASA["termostato"]
    t = full(tc["entidad"])
    a = t["attributes"]
    casa["clima"] = {"nombre": tc.get("nombre", "Salón"), "temp": a.get("current_temperature"), "consigna": a.get("temperature"),
                     "modo": a.get("preset_mode") or "none", "estado": t["state"],
                     "humedad": num_or_none(state(tc["humedad"])) if tc.get("humedad") else None,
                     "pila": num_or_none(state(tc["pila"])) if tc.get("pila") else None}
except Exception:
    pass
estancias = []
for e in CASA.get("estancias", []):
    try:
        v = num_or_none(state(e["entidad"]))
        if v is not None:
            estancias.append({"nombre": e["nombre"], "temp": v})
    except Exception:
        pass
casa["estancias"] = estancias
try:
    tl = CASA["toldo"]
    c = full(tl["entidad"])
    pos = c["attributes"].get("current_position")
    # Algunos motores llegan invertidos a HA: «open 100» = recogido (compruébalo con el toldo recogido)
    sacado = None if pos is None else (100 - int(pos) if tl.get("invertido") else int(pos))
    casa["toldo"] = {"nombre": tl.get("nombre", "Toldo"), "sacado": sacado,
                     "disponible": c["state"] not in ("unavailable", "unknown")}
except Exception:
    pass


def zona(z, i=None):
    """Una zona de la climatización (climate.*, p. ej. de Airzone): temperatura, consigna (con sus límites y el paso),
    modo, qué hace ahora, humedad y la pila del termostato («bateria», si está). «id» es su posición en «casa.zonas»:
    con ella el marco la enciende, la apaga o le cambia la consigna (tareas_api, POST /casa/zona). Si la entidad aún no
    existe o no responde, solo el nombre (el marco la enseña «sin datos»)."""
    out = {"id": i, "nombre": z.get("nombre") or "Zona"}
    try:
        c = full(z["entidad"])
    except Exception:
        return out
    if c["state"] in ("unknown", "unavailable"):
        return out
    a = c["attributes"]
    out.update({"temp": num_or_none(a.get("current_temperature")), "consigna": num_or_none(a.get("temperature")),
                "modo": c["state"], "accion": a.get("hvac_action"), "humedad": num_or_none(a.get("current_humidity")),
                "min": num_or_none(a.get("min_temp")), "max": num_or_none(a.get("max_temp")),
                "paso": num_or_none(a.get("target_temp_step")) or 0.5})
    if z.get("bateria"):
        try:
            out["bateria"] = num_or_none(state(z["bateria"]))
        except Exception:
            pass
    return out


def termo(t):
    """El termo eléctrico (water_heater.*, p. ej. Ariston por la integración de HACS): temperatura del agua, la que se
    pide, modo (y si es el de Boost), límites para el − / + del marco y, si están configurados, las duchas que quedan,
    si está calentando y las próximas franjas de su programación («proximas_duchas»). Si la entidad aún no existe o no responde, «disponible»: false."""
    out = {"nombre": t.get("nombre") or "Termo", "disponible": False}
    try:
        w = full(t["entidad"])
    except Exception:
        return out
    if w["state"] in ("unknown", "unavailable"):
        return out
    a = w["attributes"]
    modo = a.get("operation_mode") or w["state"]
    out.update({"disponible": True, "temp": num_or_none(a.get("current_temperature")),
                "consigna": num_or_none(a.get("temperature")), "modo": modo,
                "boost": bool(t.get("modo_boost")) and modo == t.get("modo_boost"),
                "min": num_or_none(t.get("temp_min", a.get("min_temp"))), "max": num_or_none(t.get("temp_max", a.get("max_temp")))})
    for clave, conv in (("duchas", num_or_none), ("calentando", lambda v: v == "on")):
        try:
            v = state(t[clave]) if t.get(clave) else None
        except Exception:
            v = None
        out[clave] = None if v in (None, "unknown", "unavailable") else conv(v)
    # La programación del termo no se puede leer de Ariston: va en la configuración («programa») y se publican las
    # próximas franjas, solo con el termo en su modo programado (o en Boost, que vuelve a él)
    if t.get("programa") and modo in (t.get("modo_normal"), t.get("modo_boost")):
        out["proximas_duchas"] = proximas_duchas(t["programa"], datetime.now())
    return out


def proximas_duchas(programa, ahora, cuantas=3):
    """Las próximas franjas de la programación del termo: [{hora (ISO, hora local), duchas, temp}], la primera, la que
    aún no ha llegado. «programa»: [{dias: [1..7] (1 = lunes), hora: "HH:MM", duchas, temp}]."""
    out = []
    for d in range(8):
        dia = (ahora + timedelta(days=d)).date()
        for f in sorted(programa, key=lambda f: f["hora"]):
            if dia.isoweekday() not in f.get("dias", range(1, 8)):
                continue
            h, m = (int(x) for x in f["hora"].split(":"))
            cuando = datetime(dia.year, dia.month, dia.day, h, m)
            if cuando > ahora:
                out.append({"hora": cuando.isoformat(timespec="minutes"), "duchas": f.get("duchas"), "temp": f.get("temp")})
                if len(out) == cuantas:
                    return out
    return out


# Climatización por zonas y termo: con la configuración puesta, salen aunque HA aún no los tenga (el marco lo dice)
if CASA.get("zonas"):
    casa["zonas"] = [zona(z, i) for i, z in enumerate(CASA["zonas"])]
if CASA.get("termo", {}).get("entidad"):
    casa["termo"] = termo(CASA["termo"])
try:
    req = urllib.request.Request(f"{HA}/api/states", headers={"Authorization": f"Bearer {TOKEN}"})
    players = [p for p in json.load(urllib.request.urlopen(req, timeout=20))
               if familia.es_altavoz(p["entity_id"])
               and p["state"] in ("playing", "paused") and p["attributes"].get("media_title")]
    if players:
        p = sorted(players, key=lambda p: p["last_changed"], reverse=True)
        p = next((x for x in p if x["state"] == "playing"), p[0])
        a = p["attributes"]
        casa["musica"] = {"altavoz": a.get("friendly_name"), "entidad": p["entity_id"], "sonando": p["state"] == "playing",
                          "titulo": a.get("media_title"), "artista": a.get("media_artist") or "", "volumen": a.get("volume_level")}
except Exception:
    pass

# Habituales: lo más pedido (al menos 2 días distintos) que no esté ya en la lista, sin lo de la lista de ignorados (bromas a Alexa, errores)
frecuentes = []
try:
    _key = familia.clave_texto
    freq = json.load(open(familia.ruta("compra_frecuentes", "compra-frecuentes.json")))
    try:
        ignorar = {_key(l) for l in open(familia.ruta("compra_ignorar", "compra-ignorar.txt"), encoding="utf-8")
                   if l.strip() and not l.startswith("#")}
    except FileNotFoundError:
        ignorar = set()
    en_lista = {_key(i["producto"]) for i in compra}
    # Los 3 más pedidos que aún no están en la lista (lo que ya está no hace falta ofrecerlo)
    top = sorted(((k, v) for k, v in freq.items() if k not in ignorar and k not in en_lista and len(v["dias"]) >= 2),
                 key=lambda kv: (-len(kv[1]["dias"]), kv[1]["nombre"]))[:3]
    frecuentes = [{"producto": v["nombre"], "veces": len(v["dias"]), "en_lista": k in en_lista} for k, v in top]
except Exception:
    pass


def seguridad_export(cfg):
    """Cerradura (estado de HA, batería, puerta y si admite órdenes desde el marco) y alarma (solo lectura). Lo que no haya (null en la configuración, la
    entidad aún no existe o HA no responde) queda en None; sin «seguridad» en la configuración, None entero."""
    if not cfg:
        return None

    def leer(entidad, conv=lambda v: v):
        if not entidad:
            return None
        try:
            v = state(entidad)
        except Exception:
            return None
        return None if v in ("unknown", "unavailable") else conv(v)

    def on(v):
        return v == "on"

    out = {}
    c = cfg.get("cerradura")
    if c and c.get("entidad"):
        out["cerradura"] = {"nombre": c.get("nombre") or "Puerta", "estado": leer(c["entidad"]),
                            "bateria": leer(c.get("bateria"), numero), "bateria_critica": leer(c.get("bateria_critica"), on),
                            "cargando": leer(c.get("cargando"), on),
                            "puerta": leer(c.get("puerta"), lambda v: "abierta" if v == "on" else "cerrada"),
                            # El marco solo enseña los botones (bloquear, desbloquear, abrir con PIN) si se permiten
                            "acciones": c.get("acciones") is True}
    a = cfg.get("alarma")
    if a and a.get("entidad"):
        out["alarma"] = {"nombre": a.get("nombre") or "Alarma", "estado": leer(a["entidad"])}
    return out or None


seguridad = seguridad_export(CFG.get("seguridad"))


# --- Cocina ---------------------------------------------------------------------------------------------------------
SI_ON = ("on", "true", "1", "open", "opened", "yes")
LAVADO = ("lavavajillas", "secadora", "lavadora", "lavasecadora")


def colgado(ap, ent, crudo, ahora):
    """«En marcha» imposible: a veces hOn no avisa de que el programa ha terminado y HA se queda con «en marcha». Lo es
    si ya pasó el inicio («inicio») más la duración del programa («duracion», en minutos) y 15 min de margen, o si el
    estado de «en_marcha» lleva más de «max_horas_en_marcha» (6 por defecto) sin cambiar."""
    try:
        ini, dur = crudo("inicio"), num_or_none(crudo("duracion"))
        if ini and dur is not None and ahora > datetime.fromisoformat(ini) + timedelta(minutes=dur + 15):
            return True
    except (TypeError, ValueError):
        pass
    try:
        desde = full(ent["en_marcha"]).get("last_changed") if "en_marcha" in ent else None
        if desde and ahora - datetime.fromisoformat(desde) > timedelta(hours=float(ap.get("max_horas_en_marcha", 6))):
            return True
    except Exception:
        pass
    return False


def cocina_export(cfg):
    """Los electrodomésticos de «cocina.aparatos», solo lectura. Cada uno: id, tipo, nombre, modelo, «disponible» y lo
    que dé HA según su tipo; los que tienen programa (lavavajillas, secadora…) también «en_marcha», «fin» (hora de
    acabar, estable aunque HA redondee los minutos) y «terminado_desde». None sin «cocina» en la configuración."""
    if not cfg or not cfg.get("aparatos"):
        return None
    prev = {a.get("id"): a for a in (anterior().get("cocina") or []) if isinstance(a, dict)}
    ahora = datetime.now(timezone.utc).replace(microsecond=0)
    horas = float(cfg.get("terminado_horas", 3))
    out = []
    for ap in cfg["aparatos"]:
        if ap.get("id", "").startswith("_"):
            continue
        ent = {k: v for k, v in (ap.get("entidades") or {}).items() if v and not k.startswith("_")}

        def crudo(k):
            try:
                v = state(ent[k]) if k in ent else None
            except Exception:
                return None
            return None if v in (None, "", "unknown", "unavailable") else v

        def num(k):
            return num_or_none(crudo(k))

        def si(k):
            v = crudo(k)
            return None if v is None else str(v).lower() in SI_ON

        tipo = ap.get("tipo", "")
        a = {"id": ap.get("id") or tipo, "tipo": tipo, "nombre": ap.get("nombre") or tipo.capitalize(),
             "modelo": ap.get("modelo") or ""}
        valores = {"estado": crudo("estado"), "programa": crudo("programa"), "fase": crudo("fase"),
                   "restante_min": num("restante"), "puerta": si("puerta"),
                   "temp_nevera": num("temp_nevera"), "temp_congelador": num("temp_congelador"),
                   "encendida": si("encendida"), "caliente": si("caliente"), "temp": num("temp")}
        a.update({k: v for k, v in valores.items() if v is not None})
        a["disponible"] = any(v is not None for v in valores.values())
        avisos = []
        if si("sal"):
            avisos.append("🧂 Falta sal")
        if si("abrillantador"):
            avisos.append("💧 Falta abrillantador")
        if si("puerta_nevera"):
            avisos.append("🚪 Puerta de la nevera abierta")
        if si("puerta_congelador"):
            avisos.append("🚪 Puerta del congelador abierta")
        if avisos:
            a["avisos"] = avisos
        p = prev.get(a["id"]) or {}
        restante = a.get("restante_min")
        if "en_marcha" in ent:
            # Con entidad propia manda ella: hOn da minutos «restantes» (los del programa elegido) con la máquina parada.
            # «en_marcha_valores»: los estados que cuentan como en marcha (p. ej. el modo de hOn: 2, 3 y 4); sin ellos, on.
            v, valores = crudo("en_marcha"), [str(x) for x in ap.get("en_marcha_valores") or []]
            a["en_marcha"] = v is not None and (str(v) in valores if valores else str(v).lower() in SI_ON)
        else:
            a["en_marcha"] = bool(restante and restante > 0)
        if a["en_marcha"] and colgado(ap, ent, crudo, ahora):
            a["en_marcha"] = False
        if a["en_marcha"] and restante:
            fin = ahora + timedelta(minutes=restante)
            try:  # la de antes si apenas cambia: así compra.json no se reescribe cada minuto
                pf = datetime.fromisoformat(p["fin"]) if p.get("fin") else None
            except ValueError:
                pf = None
            a["fin"] = (pf if pf and abs((pf - fin).total_seconds()) <= 120 else fin).isoformat()
        elif tipo in LAVADO and a["disponible"]:
            # Acaba de terminar (en marcha en la publicación anterior) o ya lo estaba: hasta abrir la puerta o N horas
            desde = ahora.isoformat() if p.get("en_marcha") else p.get("terminado_desde")
            try:
                vigente = desde and ahora - datetime.fromisoformat(desde) < timedelta(hours=horas)
            except ValueError:
                vigente = False
            # Abrir la puerta después de acabar = alguien ya lo ha vaciado
            if vigente and not (a.get("puerta") and not p.get("en_marcha")):
                a["terminado_desde"] = desde
        out.append(a)
    return out


cocina = cocina_export(CFG.get("cocina"))


# --- Trayecto (p. ej. casa → cole) ----------------------------------------------------------------------------------
# Coche: el sensor de Waze Travel Time de HA (minutos con tráfico) más «parking_min» fijos (ir al parking y sacar el
# coche). Bus: los próximos pasos en tiempo real de la línea por la parada (iBus de TMB, secrets/tmb.json con app_id y
# app_key) y, cada media hora, cuánto dura el trayecto en bus y el último tramo a pie (planificador de TMB). Se publican
# horas, no minutos: el marco calcula «sal en…» y la hora de llegada al momento. Sin datos, lo que haya de antes.
def tmb(path, params=None):
    key = json.load(open(os.path.join(familia.ruta("secretos", "secrets"), "tmb.json")))
    q = urllib.parse.urlencode({**(params or {}), **key})
    with urllib.request.urlopen(f"https://api.tmb.cat/v1/{path}?{q}", timeout=20) as r:
        return json.load(r)


def trayecto_export(cfg):
    if not cfg:
        return None
    prev = anterior().get("trayecto") or {}
    ahora = datetime.now().astimezone()
    out = {"destino": cfg.get("destino", "Destino")}
    c = cfg.get("coche")
    if c:
        car = {"parking_min": c.get("parking_min", 0), "min": None, "ruta": None, "km": None}
        try:
            s = full(c["entidad"])
            v = numero(s.get("state"))
            if v is not None:
                a = s.get("attributes", {})
                car.update(min=round(v, 1), ruta=a.get("route"), km=round(numero(a.get("distance")) or 0, 1) or None)
        except Exception:
            pass
        if car["min"] is None and (prev.get("coche") or {}).get("min") is not None:
            car = {**prev["coche"], "parking_min": car["parking_min"]}
        out["coche"] = car
    b = cfg.get("bus")
    if b:
        pb = prev.get("bus") or {}
        bus = {"linea": b.get("linea"), "parada": b.get("parada_nombre"), "a_pie_min": b.get("a_pie_min", 0),
               "viaje_min": pb.get("viaje_min") or b.get("viaje_min"),
               "a_pie_final_min": pb.get("a_pie_final_min") or b.get("a_pie_final_min"),
               "plan_desde": pb.get("plan_desde"), "pasos": None}
        # Próximos buses de la línea y sentido en la parada
        try:
            d = tmb(f"itransit/bus/parades/{b['parada']}")
            pasos = []
            for par in d.get("parades", []):
                for lt in par.get("linies_trajectes", []):
                    if lt.get("nom_linia") == b.get("linea") and (b.get("sentido") is None or lt.get("id_sentit") == b["sentido"]):
                        pasos += [pb_["temps_arribada"] for pb_ in lt.get("propers_busos", []) if pb_.get("temps_arribada")]
            bus["pasos"] = [datetime.fromtimestamp(t / 1000, timezone.utc).astimezone().isoformat(timespec="seconds")
                            for t in sorted(pasos)]
        except Exception:
            # Sin respuesta: los pasos de antes que aún no han pasado
            bus["pasos"] = [t for t in (pb.get("pasos") or []) if datetime.fromisoformat(t) > ahora] or None
        # Duración del trayecto en bus y del último tramo a pie, cada media hora (cambia con el tráfico y la hora)
        try:
            viejo = not bus["plan_desde"] or ahora - datetime.fromisoformat(bus["plan_desde"]) > timedelta(minutes=30)
            if viejo and b.get("desde") and b.get("hasta"):
                plan = tmb("planner/plan", {"fromPlace": b["desde"], "toPlace": b["hasta"], "date": ahora.strftime("%m-%d-%Y"),
                                            "time": ahora.strftime("%I:%M%p").lower(), "mode": "TRANSIT,WALK",
                                            "arriveBy": "false", "numItineraries": 3})
                for it in plan.get("plan", {}).get("itineraries", []):
                    legs = it.get("legs", [])
                    buses = [l for l in legs if l.get("mode") == "BUS"]
                    if len(buses) == 1 and buses[0].get("routeShortName") in (None, b.get("linea")):
                        i = legs.index(buses[0])
                        bus["viaje_min"] = round(buses[0]["duration"] / 60)
                        bus["a_pie_final_min"] = round(sum(l["duration"] for l in legs[i + 1:]) / 60)
                        bus["plan_desde"] = ahora.isoformat(timespec="seconds")
                        break
        except Exception:
            pass
        out["bus"] = bus
    return out


trayecto = trayecto_export(CFG.get("trayecto"))

data = {"items": [{"producto": i["producto"], "detalle": i["detalle"]} for i in compra], "listas": listas, "coche": coche,
        "moto": moto, "casa": casa, "frecuentes": frecuentes, "seguridad": seguridad,
        "cocina": cocina, "trayecto": trayecto}
try:
    old = json.load(open(OUT))
    if {k: old.get(k) for k in data} == data:
        raise SystemExit(0)
except (FileNotFoundError, ValueError):
    pass
data["actualizado"] = datetime.now(timezone.utc).isoformat(timespec="seconds")
fd, tmp = tempfile.mkstemp(dir=os.path.dirname(OUT))
with os.fdopen(fd, "w") as f:
    json.dump(data, f, ensure_ascii=False)
os.chmod(tmp, 0o644)
os.replace(tmp, OUT)
