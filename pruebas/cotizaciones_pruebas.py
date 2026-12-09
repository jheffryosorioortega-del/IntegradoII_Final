"""Pruebas reales del módulo de cotizaciones (RF04) de sgp-microservicios (versión del equipo: JWT + clave de API).
Requiere los 6 servicios en marcha. Cada caso envía una petición real y compara lo obtenido con lo esperado.

Uso:  python cotizaciones_pruebas.py
Las claves (SGP_API_KEY y la contraseña de los usuarios iniciales, SGP_SEED_PASSWORD) se leen del archivo .env; no se imprimen."""
import json, os, re, sys, threading, urllib.parse
from datetime import datetime, timedelta
import requests

GW = "http://localhost:8080"
FE = "http://localhost:8090"
BROWSER = {"Accept": "text/html,*/*;q=0.8", "User-Agent": "Mozilla/5.0 (pruebas-SGP)"}
R = []


def leer_env(nombre):
    for ruta in (os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".env"), ".env"):
        if os.path.exists(ruta):
            for linea in open(ruta, encoding="utf8", errors="ignore"):
                if linea.startswith(nombre + "="):
                    return linea.split("=", 1)[1].strip()
    return os.environ.get(nombre, "")


API_KEY = leer_env("SGP_API_KEY")
PW = leer_env("SGP_SEED_PASSWORD")


def token_de(correo):
    r = requests.post(GW + "/api/usuarios/login", json={"correo": correo, "contrasena": PW}, headers={"X-SGP-Api-Key": API_KEY}, timeout=15)
    return r.json()["token"]


TOKEN_ADMIN = token_de("admin@sgp.local")
_original = requests.sessions.Session.request


def _con_credenciales(self, method, url, **kw):
    """Peticiones al Gateway: clave de API + sesión de Administrador, salvo que el caso pida otra cosa
    (cabecera con valor None = no enviarla). La página pública del cliente va SIN sesión: solo con la clave de API."""
    if str(url).startswith(GW):
        h = dict(kw.get("headers") or {})
        h.setdefault("X-SGP-Api-Key", API_KEY)
        if "/api/cotizaciones/publica/" in str(url):
            h.setdefault("Authorization", None)
        else:
            h.setdefault("Authorization", "Bearer " + TOKEN_ADMIN)
        kw["headers"] = h
    return _original(self, method, url, **kw)


requests.sessions.Session.request = _con_credenciales

def reg(id_, desc, esperado, obtenido, ok):
    R.append(dict(id=id_, caso=desc, esperado=esperado, obtenido=obtenido, estado="Aprobado" if ok else "Rechazado"))
    print(("OK   " if ok else "FALLA"), id_, desc, "->", obtenido)


def csrf(html):
    m = re.search(r'name="_csrf"\s+value="([^"]+)"', html) or re.search(r'value="([^"]+)"\s+name="_csrf"', html)
    return m.group(1) if m else None


def nueva_solicitud(tel, nombre="Rosa Medina"):
    r = requests.post(GW + "/api/solicitudes", timeout=15, json=dict(
        nombre=nombre, telefono=tel, correo="", direccion="Calle Los Pinos 210", distrito="San Borja",
        categoria="BOMBAS", descripcion="La bomba de agua no presuriza y hace ruido", urgencia="ALTA"))
    assert r.status_code == 201, r.text
    return r.json()


def estado_solicitud(sid):
    return requests.get(GW + f"/api/solicitudes/{sid}", timeout=15).json()["estado"]


def item(tipo="MATERIAL", desc="Bomba presurizadora 1 HP", cant="2", unidad="und", precio="150.00"):
    return dict(tipo=tipo, descripcion=desc, cantidad=cant, unidad=unidad, precioUnitario=precio)


def cuerpo(sid, **kw):
    d = dict(solicitudId=sid, alcance="Cambio de bomba presurizadora y pruebas de funcionamiento", exclusiones="Obras de albañilería",
             condiciones="Garantía de 6 meses en mano de obra", formaPago="Efectivo o Yape", adelantoPorcentaje=50,
             items=[item(), item("MANO_DE_OBRA", "Instalación y pruebas", "1", "global", "100.00")])
    d.update(kw)
    return d


def post(ruta, **kw):
    return requests.post(GW + ruta, timeout=15, **kw)


def campos(r):
    try:
        return r.json().get("errores", {})
    except Exception:
        return {}


# ====================================================================== 1. Validación del API
s1 = nueva_solicitud("961100001")
sid = s1["id"]

r = post("/api/cotizaciones", json=cuerpo(999999))
reg("C-01", "Crear sobre una solicitud que no existe", "HTTP 404", f"HTTP {r.status_code}", r.status_code == 404)

malos = [
    ("C-02", "alcance con etiqueta HTML", dict(alcance="Trabajo <script>alert(1)</script> en la azotea"), "alcance"),
    ("C-03", "alcance demasiado corto", dict(alcance="corto"), "alcance"),
    ("C-04", "sin ítems", dict(items=[]), "items"),
    ("C-05", "adelanto de 101 %", dict(adelantoPorcentaje=101), "adelantoPorcentaje"),
    ("C-06", "adelanto negativo", dict(adelantoPorcentaje=-5), "adelantoPorcentaje"),
    ("C-07", "cantidad en cero", dict(items=[item(cant="0")]), "items[0].cantidad"),
    ("C-08", "cantidad con 3 decimales", dict(items=[item(cant="1.234")]), "items[0].cantidad"),
    ("C-09", "precio negativo", dict(items=[item(precio="-1")]), "items[0].precioUnitario"),
    ("C-10", "precio con 3 decimales", dict(items=[item(precio="10.999")]), "items[0].precioUnitario"),
    ("C-11", "descripción de ítem con < >", dict(items=[item(desc="<b>Tubo</b>")]), "items[0].descripcion"),
    ("C-12", "descripción de ítem con plantilla {{7*7}}", dict(items=[item(desc="{{7*7}}")]), "items[0].descripcion"),
    ("C-13", "unidad con símbolos", dict(items=[item(unidad="<x>")]), "items[0].unidad"),
    ("C-14", "tipo de ítem inexistente", dict(items=[item(tipo="REGALO")]), None),
    ("C-15", "51 ítems", dict(items=[item(desc=f"Codo de media pulgada {i}") for i in range(51)]), "items"),
]
for id_, desc, kw, campo in malos:
    r = post("/api/cotizaciones", json=cuerpo(sid, **kw))
    e = campos(r)
    ok = r.status_code == 400 and (campo is None or campo in e)
    reg(id_, f"API cotizaciones: {desc}", f"HTTP 400" + (f" con error en «{campo}»" if campo else ""), f"HTTP {r.status_code}; campos: {list(e.keys())}", ok)

r = post("/api/cotizaciones", json=cuerpo(sid, items=[item(precio="0.00")]))
reg("C-16", "Total en cero (todo a precio 0)", "HTTP 400: el total debe ser mayor que cero", f"HTTP {r.status_code}; {r.text[:90]}", r.status_code == 400)
r = post("/api/cotizaciones", json=cuerpo(sid, items=[item(cant="99999.99", precio="9999999.99"), item(cant="99999.99", precio="9999999.99", desc="Otro lote")]))
reg("C-17", "Total que no cabe en la base de datos", "HTTP 400 (no un error interno 500)", f"HTTP {r.status_code}", r.status_code == 400)
r = post("/api/cotizaciones", data="no es json", headers={"Content-Type": "application/json"})
reg("C-18", "Cuerpo que no es JSON", "HTTP 400 (no 500)", f"HTTP {r.status_code}", r.status_code == 400)

# ====================================================================== 2. Cálculo y ciclo de vida
r = post("/api/cotizaciones", json=cuerpo(sid))
c = r.json() if r.status_code == 201 else {}
cid = c.get("id")
reg("C-19", "Crear cotización válida", "HTTP 201, BORRADOR, código COT-xxxxxx y versión 1",
    f"HTTP {r.status_code}; {c.get('numero')}; {c.get('estado')}", r.status_code == 201 and c.get("estado") == "BORRADOR"
    and re.fullmatch(r"COT-\d{6}-V1", c.get("numero", "")) is not None)
# 2 x 150 = 300 (materiales) + 100 (mano de obra) = 400 ; base = 400/1.18 = 338.98 ; igv = 61.02 ; adelanto 50 % = 200
vals = {k: float(c.get(k, -1)) for k in ("subtotalMateriales", "subtotalManoObra", "total", "baseImponible", "igv", "adelantoMonto")}
reg("C-20", "Montos calculados por el servidor (IGV incluido en el precio)",
    "materiales 300.00, mano de obra 100.00, total 400.00, base 338.98, IGV 61.02, adelanto 200.00",
    str(vals), vals == dict(subtotalMateriales=300.0, subtotalManoObra=100.0, total=400.0, baseImponible=338.98, igv=61.02, adelantoMonto=200.0))
reg("C-21", "Un borrador no tiene enlace público ni fechas de envío", "tokenPublico y fechaVencimiento vacíos",
    f"token: {c.get('tokenPublico')}; vence: {c.get('fechaVencimiento')}", c.get("tokenPublico") is None and c.get("fechaVencimiento") is None)
reg("C-22", "Se guardan copias del nombre y teléfono del cliente", "Rosa Medina / 961100001", f"{c.get('clienteNombre')} / {c.get('clienteTelefono')}",
    c.get("clienteNombre") == "Rosa Medina" and c.get("clienteTelefono") == "961100001")

r = post("/api/cotizaciones", json=cuerpo(sid))
reg("C-23", "Segunda cotización para la misma solicitud", "HTTP 409 (ya hay una en curso)", f"HTTP {r.status_code}; {r.text[:80]}", r.status_code == 409)

r = requests.put(GW + f"/api/cotizaciones/{cid}", json=cuerpo(sid, items=[item(cant="3", precio="19.99")]), timeout=15)
c2 = r.json() if r.status_code == 200 else {}
# 3 x 19.99 = 59.97 -> total 59.97
reg("C-24", "Editar un borrador recalcula los montos", "HTTP 200 y total 59.97", f"HTTP {r.status_code}; total {c2.get('total')}", r.status_code == 200 and float(c2.get("total", 0)) == 59.97)
requests.put(GW + f"/api/cotizaciones/{cid}", json=cuerpo(sid), timeout=15)

r = post(f"/api/cotizaciones/{cid}/aprobar")
reg("C-25", "Aprobar un borrador (aún no enviado)", "HTTP 409", f"HTTP {r.status_code}", r.status_code == 409)

r = post(f"/api/cotizaciones/{cid}/enviar", json={"canal": "OTRO"})
reg("C-26", "Enviar con un canal inexistente", "HTTP 400", f"HTTP {r.status_code}", r.status_code == 400)

t0 = datetime.now()
r = post(f"/api/cotizaciones/{cid}/enviar", json={"canal": "WHATSAPP"})
e = r.json() if r.status_code == 200 else {}
tok = e.get("tokenPublico")
try:
    dif = datetime.fromisoformat(e["fechaVencimiento"]) - datetime.fromisoformat(e["fechaEnvio"])
except Exception:
    dif = None
reg("C-27", "Enviar por WhatsApp: vigencia de 72 horas exactas y enlace de 43 caracteres",
    "ENVIADA, vence 72 h después del envío, token de 43 caracteres",
    f"HTTP {r.status_code}; {e.get('estado')}; diferencia {dif}; token de {len(tok or '')} caracteres",
    r.status_code == 200 and e.get("estado") == "ENVIADA" and dif == timedelta(hours=72) and re.fullmatch(r"[A-Za-z0-9_-]{43}", tok or "") is not None)
reg("C-28", "Al enviar, la solicitud pasa a COTIZADA", "COTIZADA", estado_solicitud(sid), estado_solicitud(sid) == "COTIZADA")

r = requests.put(GW + f"/api/cotizaciones/{cid}", json=cuerpo(sid), timeout=15)
reg("C-29", "Editar una cotización ya enviada", "HTTP 409", f"HTTP {r.status_code}", r.status_code == 409)

r = post(f"/api/cotizaciones/{cid}/enviar", json={"canal": "ENLACE"})
e2 = r.json() if r.status_code == 200 else {}
reg("C-30", "Reenviar por otro canal NO reinicia las 72 horas ni cambia el enlace",
    "mismo vencimiento y mismo token", f"mismo vencimiento: {e2.get('fechaVencimiento') == e.get('fechaVencimiento')}; mismo token: {e2.get('tokenPublico') == tok}; canal {e2.get('canalEnvio')}",
    r.status_code == 200 and e2.get("fechaVencimiento") == e.get("fechaVencimiento") and e2.get("tokenPublico") == tok and e2.get("canalEnvio") == "ENLACE")

# ====================================================================== 3. Vista pública (lo que ve el cliente)
r = requests.get(GW + f"/api/cotizaciones/publica/{tok}", timeout=15)
p = r.json() if r.status_code == 200 else {}
prohibidas = {"clienteTelefono", "tokenPublico", "id", "solicitudId", "estadoAlmacenado", "syncPendiente"}
reg("C-31", "Vista pública con el enlace: datos justos, sin teléfono ni identificadores internos",
    "HTTP 200 con montos y nombre; sin teléfono, id, token ni solicitudId", f"HTTP {r.status_code}; campos presentes prohibidos: {sorted(prohibidas & set(p.keys()))}; total {p.get('total')}",
    r.status_code == 200 and not (prohibidas & set(p.keys())) and float(p.get("total", 0)) == 400.0 and p.get("clienteNombre") == "Rosa Medina")
for id_, malo in [("C-32", "COT-000001"), ("C-33", "a" * 43), ("C-34", "..%2F..%2Fetc"), ("C-35", "a" * 44)]:
    r = requests.get(GW + f"/api/cotizaciones/publica/{malo}", timeout=15)
    # "..%2F" (barra codificada) lo corta el propio servidor web antes de llegar al código: 400 es igual de seguro que 404.
    reg(id_, f"Vista pública con código inválido ('{malo[:20]}')", "HTTP 404 (o 400 si el servidor lo corta antes)", f"HTTP {r.status_code}",
        r.status_code == 404 or (id_ == "C-34" and r.status_code == 400))

# ====================================================================== 4. Decisión del cliente
r = post(f"/api/cotizaciones/{cid}/aprobar")
a = r.json() if r.status_code == 200 else {}
reg("C-36", "Aprobar una cotización vigente", "HTTP 200, APROBADA, la solicitud pasa a APROBADA",
    f"HTTP {r.status_code}; {a.get('estado')}; solicitud: {estado_solicitud(sid)}; syncPendiente: {a.get('syncPendiente')}",
    r.status_code == 200 and a.get("estado") == "APROBADA" and estado_solicitud(sid) == "APROBADA" and a.get("syncPendiente") is False)
r = post(f"/api/cotizaciones/{cid}/aprobar")
reg("C-37", "Aprobar por segunda vez", "HTTP 409", f"HTTP {r.status_code}", r.status_code == 409)
r = post(f"/api/cotizaciones/{cid}/rechazar", json={"motivo": "x"})
reg("C-38", "Rechazar una cotización ya aprobada", "HTTP 409", f"HTTP {r.status_code}", r.status_code == 409)
r = post(f"/api/cotizaciones/{cid}/nueva-version")
reg("C-39", "Nueva versión de una cotización aprobada", "HTTP 409", f"HTTP {r.status_code}", r.status_code == 409)
r = post("/api/cotizaciones", json=cuerpo(sid))
reg("C-40", "Cotizar de nuevo una solicitud que ya tiene una aprobada", "HTTP 409", f"HTTP {r.status_code}", r.status_code == 409)

# ====================================================================== 5. Versiones y rechazo
s2 = nueva_solicitud("961100002", "Luis Gómez")
sid2 = s2["id"]
v1 = post("/api/cotizaciones", json=cuerpo(sid2)).json()
post(f"/api/cotizaciones/{v1['id']}/enviar", json={"canal": "ENLACE"})
r = post(f"/api/cotizaciones/{v1['id']}/nueva-version")
v2 = r.json() if r.status_code == 201 else {}
viejo = requests.get(GW + f"/api/cotizaciones/{v1['id']}", timeout=15).json()
reg("C-41", "Nueva versión: copia en borrador y la anterior queda REEMPLAZADA",
    "V2 en BORRADOR con los mismos ítems y total; V1 REEMPLAZADA", f"HTTP {r.status_code}; {v2.get('numero')} {v2.get('estado')} total {v2.get('total')}; V1: {viejo.get('estado')}",
    r.status_code == 201 and v2.get("numero") == v1["numero"].replace("-V1", "-V2") and v2.get("estado") == "BORRADOR"
    and float(v2.get("total", 0)) == 400.0 and len(v2.get("items", [])) == 2 and viejo.get("estado") == "REEMPLAZADA")
reg("C-42", "La V2 tiene su propio enlace (no hereda el de la V1)", "token vacío hasta enviarla", f"token V2: {v2.get('tokenPublico')}", v2.get("tokenPublico") is None)
r = requests.get(GW + f"/api/cotizaciones/publica/{viejo['tokenPublico']}", timeout=15)
reg("C-43", "El enlace de una versión reemplazada ya no engaña al cliente", "Se informa REEMPLAZADA (o 404), nunca vigente",
    f"HTTP {r.status_code}; estado: {r.json().get('estado') if r.status_code == 200 else '-'}", r.status_code == 404 or r.json().get("estado") == "REEMPLAZADA")
lista = requests.get(GW + f"/api/cotizaciones?solicitudId={sid2}", timeout=15).json()
lista_h = requests.get(GW + f"/api/cotizaciones?solicitudId={sid2}&incluirReemplazadas=true", timeout=15).json()
reg("C-44", "El listado oculta las versiones reemplazadas salvo que se pidan", "1 sin historial, 2 con historial", f"{len(lista)} y {len(lista_h)}", len(lista) == 1 and len(lista_h) == 2)
vers = requests.get(GW + f"/api/cotizaciones/{v2['id']}/versiones", timeout=15).json()
reg("C-45", "Historial de versiones en orden", "V1, V2", str([x['numero'][-2:] for x in vers]), [x["numero"][-2:] for x in vers] == ["V1", "V2"])
r = post(f"/api/cotizaciones/{v1['id']}/nueva-version")
reg("C-46", "Nueva versión desde una versión ya reemplazada", "HTTP 409", f"HTTP {r.status_code}", r.status_code == 409)

post(f"/api/cotizaciones/{v2['id']}/enviar", json={"canal": "PRESENCIAL"})
r = post(f"/api/cotizaciones/{v2['id']}/rechazar", json={"motivo": "Encontró un precio menor"})
rz = r.json() if r.status_code == 200 else {}
reg("C-47", "Rechazar con motivo", "HTTP 200, RECHAZADA y el motivo guardado", f"HTTP {r.status_code}; {rz.get('estado')}; motivo: {rz.get('motivoRechazo')}",
    r.status_code == 200 and rz.get("estado") == "RECHAZADA" and rz.get("motivoRechazo") == "Encontró un precio menor")
reg("C-48", "Rechazar NO cambia la solicitud (sigue COTIZADA)", "COTIZADA", estado_solicitud(sid2), estado_solicitud(sid2) == "COTIZADA")
r = post(f"/api/cotizaciones/{v2['id']}/rechazar", json={"motivo": "<script>x</script>"})
reg("C-49", "Motivo de rechazo con etiquetas HTML", "HTTP 400 o 409 (nunca se guarda)", f"HTTP {r.status_code}", r.status_code in (400, 409))
v3 = post(f"/api/cotizaciones/{v2['id']}/nueva-version")
reg("C-50", "Nueva versión desde una cotización rechazada", "HTTP 201 (V3)", f"HTTP {v3.status_code}; {v3.json().get('numero') if v3.status_code == 201 else ''}", v3.status_code == 201)

# ====================================================================== 6. Concurrencia
s3 = nueva_solicitud("961100003", "Marta Ríos")
res = []
def crear_a_la_vez():
    res.append(post("/api/cotizaciones", json=cuerpo(s3["id"])).status_code)
hilos = [threading.Thread(target=crear_a_la_vez) for _ in range(8)]
[h.start() for h in hilos]; [h.join() for h in hilos]
en_curso = [x for x in requests.get(GW + f"/api/cotizaciones?solicitudId={s3['id']}&incluirReemplazadas=true", timeout=15).json()]
reg("C-51", "8 cotizaciones simultáneas para la MISMA solicitud", "una sola creada (201), el resto 409, ningún 5xx",
    f"códigos: {sorted(res)}; cotizaciones guardadas: {len(en_curso)}", res.count(201) == 1 and len(en_curso) == 1 and all(c in (201, 409) for c in res))

s4 = nueva_solicitud("961100004", "Diego Paredes")
c4 = post("/api/cotizaciones", json=cuerpo(s4["id"])).json()
post(f"/api/cotizaciones/{c4['id']}/enviar", json={"canal": "ENLACE"})
res = []
def decidir(accion):
    res.append((accion, post(f"/api/cotizaciones/{c4['id']}/{accion}", json={"motivo": "x"} if accion == "rechazar" else None).status_code))
hilos = [threading.Thread(target=decidir, args=(a,)) for a in ["aprobar", "rechazar", "aprobar", "rechazar", "aprobar", "rechazar"]]
[h.start() for h in hilos]; [h.join() for h in hilos]
final = requests.get(GW + f"/api/cotizaciones/{c4['id']}", timeout=15).json()["estado"]
exitos = [x for x in res if x[1] == 200]
reg("C-52", "6 decisiones simultáneas (aprobar/rechazar) sobre la misma cotización", "exactamente una gana (200), el resto 409, sin 5xx y estado final coherente",
    f"resultados: {sorted(res)}; estado final: {final}", len(exitos) == 1 and all(x[1] in (200, 409) for x in res) and final in ("APROBADA", "RECHAZADA"))

# ====================================================================== 7. Pantallas (ms-frontend)
def sesion(correo):
    s = requests.Session(); s.headers.update(BROWSER)
    h = s.get(FE + "/login")
    s.post(FE + "/login", data={"username": correo, "password": PW, "_csrf": csrf(h.text)}, allow_redirects=False)
    return s

sc = sesion("coordinador@sgp.local")
s5 = nueva_solicitud("961100005", "Elena Cruz")
pag = sc.get(FE + f"/panel/cotizaciones/nueva?solicitudId={s5['id']}")
reg("F-01", "Pantalla Nueva cotización (Coordinador)", "HTTP 200 con el formulario y la solicitud", f"HTTP {pag.status_code}; muestra la solicitud: {s5['codigo'] in pag.text}; hay fila de ítem: {'data-fila' in pag.text}",
    pag.status_code == 200 and s5["codigo"] in pag.text and "data-fila" in pag.text)

def form(sol_id, **kw):
    d = {"_csrf": csrf(sc.get(FE + f"/panel/cotizaciones/nueva?solicitudId={sol_id}").text) or "", "solicitudId": sol_id,
         "alcance": "Cambio de la bomba y pruebas de presión en el tanque", "exclusiones": "", "condiciones": "", "formaPago": "Efectivo",
         "adelantoPorcentaje": "50", "items[0].tipo": "MATERIAL", "items[0].descripcion": "Bomba presurizadora 1 HP",
         "items[0].cantidad": "1", "items[0].unidad": "und", "items[0].precioUnitario": "450.00"}
    d.update(kw)
    return d

r = sc.post(FE + "/panel/cotizaciones", data=form(s5["id"], **{"items[0].cantidad": "abc"}), allow_redirects=False)
reg("F-02", "Formulario con cantidad 'abc'", "Se queda en el formulario con un mensaje claro (no un error técnico)",
    f"HTTP {r.status_code}; mensaje claro: {'Escribe un numero valido' in r.text}; Whitelabel: {'Whitelabel' in r.text}",
    r.status_code == 200 and "Escribe un numero valido" in r.text and "Whitelabel" not in r.text)
r = sc.post(FE + "/panel/cotizaciones", data=form(s5["id"], **{"items[0].descripcion": "<b>x</b>"}), allow_redirects=False)
n_antes = len(requests.get(GW + f"/api/cotizaciones?solicitudId={s5['id']}", timeout=15).json())
reg("F-03", "Formulario con descripción con etiquetas HTML", "Error visible junto al campo y nada se guarda", f"HTTP {r.status_code}; error visible: {'La descripción admite' in r.text}; cotizaciones: {n_antes}",
    r.status_code == 200 and "La descripción admite" in r.text and n_antes == 0)
r = sc.post(FE + "/panel/cotizaciones", data=form(s5["id"], **{"items[0].precioUnitario": "-5"}), allow_redirects=False)
reg("F-04", "Formulario con precio negativo", "Error visible", f"HTTP {r.status_code}; {'no puede ser negativo' in r.text}", r.status_code == 200 and "no puede ser negativo" in r.text)

r = sc.post(FE + "/panel/cotizaciones", data=form(s5["id"]), allow_redirects=False)
loc = r.headers.get("Location", "")
m = re.search(r"/panel/cotizaciones/(\d+)$", loc)
reg("F-05", "Formulario válido", "Guarda y abre el detalle de la cotización", f"HTTP {r.status_code} → {loc.replace(FE, '')}", r.status_code == 302 and m is not None)
fid = m.group(1) if m else None

det = sc.get(FE + f"/panel/cotizaciones/{fid}")
reg("F-06", "Detalle de un borrador", "Muestra montos con IGV y las 3 formas de hacerla llegar al cliente",
    f"HTTP {det.status_code}; total S/ 450.00: {'S/ 450.00' in det.text}; botón WhatsApp: {'Enviar por WhatsApp' in det.text}",
    det.status_code == 200 and "S/ 450.00" in det.text and "Enviar por WhatsApp" in det.text)

r = sc.post(FE + f"/panel/cotizaciones/{fid}/enviar", data={"canal": "WHATSAPP", "_csrf": csrf(det.text)}, allow_redirects=False)
det = sc.get(FE + f"/panel/cotizaciones/{fid}")
wa = re.search(r'href="(https://wa\.me/51961100005\?text=[^"]+)"', det.text)
reg("F-07", "Enviar por WhatsApp: aparece el botón con el mensaje listo", "Enlace https://wa.me/51<celular>?text=... con el enlace público dentro",
    f"HTTP {r.status_code}; enlace wa.me: {bool(wa)}", r.status_code == 302 and bool(wa))
texto = urllib.parse.unquote(wa.group(1).split("text=", 1)[1].replace("&amp;", "&")) if wa else ""
m2 = re.search(r"http://localhost:8090/cotizacion/([A-Za-z0-9_-]{43})", texto)
reg("F-08", "El mensaje de WhatsApp lleva el enlace con el código secreto (no el número COT-)", "URL /cotizacion/<43 caracteres> y total con IGV",
    f"enlace en el mensaje: {bool(m2)}; contiene 'S/ 450.00': {'S/ 450.00' in texto}", bool(m2) and "S/ 450.00" in texto)
ptok = m2.group(1) if m2 else "x"

pub = requests.get(FE + f"/cotizacion/{ptok}", headers=BROWSER, timeout=15)
reg("F-09", "Página del cliente (sin iniciar sesión)", "HTTP 200 con la cotización, el nombre y el total; sin teléfono",
    f"HTTP {pub.status_code}; nombre: {'Elena Cruz' in pub.text}; total: {'S/ 450.00' in pub.text}; muestra el teléfono: {'961100005' in pub.text}",
    pub.status_code == 200 and "Elena Cruz" in pub.text and "S/ 450.00" in pub.text and "961100005" not in pub.text)
reg("F-10", "La página del cliente no se indexa y no ofrece acciones", "X-Robots-Tag noindex; sin botones de aprobar/rechazar",
    f"X-Robots-Tag: {pub.headers.get('X-Robots-Tag')}; botones de decisión: {'El cliente aprobó' in pub.text}",
    "noindex" in (pub.headers.get("X-Robots-Tag") or "") and "El cliente aprobó" not in pub.text)
reg("F-11", "La página del cliente conserva las cabeceras de seguridad", "CSP con script-src 'self'", f"CSP: {'script-src' in (pub.headers.get('Content-Security-Policy') or '')}",
    "script-src 'self'" in (pub.headers.get("Content-Security-Policy") or ""))
for id_, malo in [("F-12", "a" * 43), ("F-13", "COT-000001"), ("F-14", "../../panel")]:
    r = requests.get(FE + f"/cotizacion/{urllib.parse.quote(malo, safe='')}", headers=BROWSER, timeout=15, allow_redirects=False)
    # "../../panel" lleva barras codificadas (%2F): el firewall de Spring Security las corta con 400 antes de llegar al código.
    cortado = id_ == "F-14" and r.status_code == 400 and "Whitelabel" not in r.text
    reg(id_, f"Página del cliente con código inválido ('{malo[:14]}')", "HTTP 404 con mensaje amigable (o 400 si el firewall lo corta antes)",
        f"HTTP {r.status_code}; amigable: {'No encontramos' in r.text}",
        cortado or (r.status_code == 404 and "No encontramos" in r.text and "Whitelabel" not in r.text))

lis = sc.get(FE + "/panel/cotizaciones")
reg("F-15", "Listado de cotizaciones", "HTTP 200 con la cotización y su estado", f"HTTP {lis.status_code}; aparece COT: {'COT-' in lis.text}", lis.status_code == 200 and "COT-" in lis.text)
sol = sc.get(FE + f"/panel/solicitudes/{s5['id']}")
reg("F-16", "Botón «Cotizar» en la ficha de la solicitud", "La ficha ofrece ver las cotizaciones (y crear una si es cotizable)",
    f"HTTP {sol.status_code}; enlace a cotizaciones: {'/panel/cotizaciones?solicitudId=' in sol.text}",
    sol.status_code == 200 and "/panel/cotizaciones?solicitudId=" in sol.text)
r = sc.get(FE + f"/panel/cotizaciones/nueva?solicitudId={s5['id']}", allow_redirects=False)
reg("F-17", "Abrir «Cotizar» de una solicitud que ya tiene una cotización", "Redirige a la cotización existente (no crea otra)", f"HTTP {r.status_code} → {r.headers.get('Location', '').replace(FE, '')}",
    r.status_code == 302 and r.headers.get("Location", "").endswith(f"/panel/cotizaciones/{fid}"))
r = sc.get(FE + f"/panel/cotizaciones/{fid}/editar", allow_redirects=False)
reg("F-18", "Editar una cotización enviada", "No se permite: vuelve al detalle", f"HTTP {r.status_code} → {r.headers.get('Location', '').replace(FE, '')}",
    r.status_code == 302 and r.headers.get("Location", "").endswith(f"/panel/cotizaciones/{fid}"))

r = sc.post(FE + f"/panel/cotizaciones/{fid}/aprobar", data={"_csrf": csrf(sc.get(FE + f"/panel/cotizaciones/{fid}").text)}, allow_redirects=False)
det = sc.get(FE + f"/panel/cotizaciones/{fid}")
reg("F-19", "El cliente aprobó: se registra la decisión", "Estado Aprobada y la solicitud pasa a Aprobada", f"HTTP {r.status_code}; solicitud: {estado_solicitud(s5['id'])}; 'Aprobada' en pantalla: {'Aprobada' in det.text}",
    r.status_code == 302 and estado_solicitud(s5["id"]) == "APROBADA" and "Aprobada" in det.text)
pub = requests.get(FE + f"/cotizacion/{ptok}", headers=BROWSER, timeout=15)
reg("F-20", "La página del cliente ahora indica que fue aprobada", "Mensaje de aprobada", f"'aprobada': {'aprobada' in pub.text}", "aprobada" in pub.text)

# CSRF y permisos
r = sc.post(FE + f"/panel/cotizaciones/{fid}/rechazar", data={"motivo": "x"}, allow_redirects=False)
reg("F-21", "Acción sin token CSRF", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
st = sesion("tecnico@sgp.local")
r = st.get(FE + "/panel/cotizaciones")
reg("F-22", "El Técnico no puede abrir Cotizaciones", "HTTP 403 con mensaje amigable", f"HTTP {r.status_code}; amigable: {'No tienes permiso' in r.text}", r.status_code == 403 and "No tienes permiso" in r.text)
r = requests.get(FE + "/panel/cotizaciones", headers=BROWSER, allow_redirects=False, timeout=15)
reg("F-23", "Sin iniciar sesión, Cotizaciones pide login", "Redirige a /login", f"HTTP {r.status_code} → {r.headers.get('Location', '').replace(FE, '')}", r.status_code == 302 and r.headers.get("Location", "").endswith("/login"))
r = requests.get(FE + f"/panel/cotizaciones/{fid}", headers=BROWSER, allow_redirects=False, timeout=15)
reg("F-24", "Sin iniciar sesión, el detalle interno (con teléfono y enlace) pide login", "Redirige a /login", f"HTTP {r.status_code}", r.status_code == 302)

# Archivos estáticos nuevos
r = requests.get(FE + "/js/cotizacion.js", timeout=15)
reg("F-25", "Recurso estático cotizacion.js", "HTTP 200", f"HTTP {r.status_code}; {len(r.content)} bytes", r.status_code == 200 and len(r.content) > 500)

# ====================================================================== 7B. Servicios (mano de obra): solo monto, sin cantidad ni precio unitario
s6 = nueva_solicitud("961100006", "Gloria Paz")
cuerpo_serv = cuerpo(s6["id"], items=[item("MATERIAL", "Cisterna nueva", "3", "und", "500.00"),
                                      dict(tipo="MANO_DE_OBRA", descripcion="Retiro e instalación de cisterna", precioUnitario="1000.00")])
r = post("/api/cotizaciones", json=cuerpo_serv)
cs = r.json() if r.status_code == 201 else {}
sv = (cs.get("items") or [{}, {}])[1]
reg("C-60", "Un servicio se crea solo con descripción y monto (sin cantidad ni unidad)",
    "HTTP 201; total 2500.00; el servicio queda como 1 × monto, unidad «serv»",
    f"HTTP {r.status_code}; total {cs.get('total')}; servicio: cantidad {sv.get('cantidad')}, unidad {sv.get('unidad')}, subtotal {sv.get('subtotal')}",
    r.status_code == 201 and float(cs.get("total", 0)) == 2500.0 and float(sv.get("cantidad", 0)) == 1.0 and sv.get("unidad") == "serv" and float(sv.get("subtotal", 0)) == 1000.0)
reg("C-61", "El desglose separa materiales y servicios", "materiales 1500.00 y servicios 1000.00",
    f"materiales {cs.get('subtotalMateriales')}; servicios {cs.get('subtotalManoObra')}", float(cs.get("subtotalMateriales", 0)) == 1500.0 and float(cs.get("subtotalManoObra", 0)) == 1000.0)
s7 = nueva_solicitud("961100007", "Raúl Díaz")
r = post("/api/cotizaciones", json=cuerpo(s7["id"], items=[dict(tipo="MANO_DE_OBRA", descripcion="Instalación", cantidad="3", precioUnitario="100.00")]))
reg("C-62", "Un servicio con cantidad 3 se rechaza", "HTTP 400 con error en «cantidad»", f"HTTP {r.status_code}; campos {list(campos(r).keys())}",
    r.status_code == 400 and "items[0].cantidad" in campos(r))
r = post("/api/cotizaciones", json=cuerpo(s7["id"], items=[dict(tipo="MATERIAL", descripcion="Cisterna nueva", unidad="und", precioUnitario="500.00")]))
reg("C-63", "Un MATERIAL sin cantidad se rechaza", "HTTP 400 con error en «cantidad»", f"HTTP {r.status_code}; campos {list(campos(r).keys())}",
    r.status_code == 400 and "items[0].cantidad" in campos(r))
r = post("/api/cotizaciones", json=cuerpo(s7["id"], items=[dict(tipo="MATERIAL", descripcion="Cisterna nueva", cantidad="1", precioUnitario="500.00")]))
reg("C-64", "Un MATERIAL sin unidad se rechaza", "HTTP 400 con error en «unidad»", f"HTTP {r.status_code}; campos {list(campos(r).keys())}",
    r.status_code == 400 and "items[0].unidad" in campos(r))
envio = post(f"/api/cotizaciones/{cs['id']}/enviar", json={"canal": "ENLACE"}).json()
pub = requests.get(GW + f"/api/cotizaciones/publica/{envio['tokenPublico']}", timeout=15).json()
ps = pub["items"][1]
reg("C-65", "La vista pública trae el servicio con la misma forma (1 × monto, «serv»)", "cantidad 1, unidad serv, subtotal 1000.00",
    f"cantidad {ps['cantidad']}, unidad {ps['unidad']}, subtotal {ps['subtotal']}", float(ps["cantidad"]) == 1.0 and ps["unidad"] == "serv" and float(ps["subtotal"]) == 1000.0)

# pantallas: así se ve el servicio (como en la observación del profesor)
sc2 = sesion("coordinador@sgp.local")
det = sc2.get(FE + f"/panel/cotizaciones/{cs['id']}").text
reg("F-30", "Detalle: el servicio se muestra como «Servicio», con «—» en cantidad y precio unitario y unidad «serv»",
    "pastilla Servicio, dos «—», «serv» y el monto 1,000.00",
    f"pastilla: {'tipo-servicio' in det and '>Servicio<' in det}; guiones: {det.count('>—<') >= 2}; serv: {'>serv<' in det}; monto: {'1,000.00' in det}; total al pie: {'sgp-total-detalle' in det and '2,500.00' in det}",
    "tipo-servicio" in det and ">Servicio<" in det and det.count(">—<") >= 2 and ">serv<" in det and "1,000.00" in det and "sgp-total-detalle" in det)
pubp = requests.get(FE + f"/cotizacion/{envio['tokenPublico']}", headers=BROWSER, timeout=15).text
reg("F-31", "Página del cliente: mismo formato (Servicio, «—», «serv»)", "pastilla Servicio y «serv»",
    f"pastilla: {'tipo-servicio' in pubp}; serv: {'>serv<' in pubp}; sin «Mano de obra»: {'Mano de obra' not in pubp}", "tipo-servicio" in pubp and ">serv<" in pubp and "Mano de obra" not in pubp)
t_form = csrf(sc2.get(FE + f"/panel/cotizaciones/nueva?solicitudId={s7['id']}").text)
r = sc2.post(FE + "/panel/cotizaciones", data={"_csrf": t_form, "solicitudId": s7["id"], "alcance": "Cambio de cisterna con retiro e instalación", "exclusiones": "", "condiciones": "", "formaPago": "Efectivo", "adelantoPorcentaje": "50",
             "items[0].tipo": "MATERIAL", "items[0].descripcion": "Cisterna nueva", "items[0].cantidad": "3", "items[0].unidad": "und", "items[0].precioUnitario": "500.00",
             "items[1].tipo": "MANO_DE_OBRA", "items[1].descripcion": "Retiro e instalación de cisterna", "items[1].precioUnitario": "1000.00"}, allow_redirects=False)
loc2 = r.headers.get("Location", "")
reg("F-32", "El formulario guarda un servicio enviando solo el monto (cantidad y unidad no viajan)", "Guarda y abre el detalle", f"HTTP {r.status_code} → {loc2.replace(FE, '')}",
    r.status_code == 302 and "/panel/cotizaciones/" in loc2)
if "/panel/cotizaciones/" in loc2:
    d2 = sc2.get(loc2).text
    reg("F-33", "Lo guardado desde el formulario suma bien", "Total S/ 2,500.00", f"{'2,500.00' in d2}", "2,500.00" in d2)
r = sc2.post(FE + "/panel/cotizaciones", data={"_csrf": t_form, "solicitudId": s6["id"], "alcance": "Cambio de cisterna con retiro e instalación", "adelantoPorcentaje": "50",
             "items[0].tipo": "MATERIAL", "items[0].descripcion": "Cisterna nueva", "items[0].precioUnitario": "500.00"}, allow_redirects=False)
reg("F-34", "El formulario con un MATERIAL sin cantidad ni unidad muestra el error junto al campo", "Se queda en el formulario con aviso",
    f"HTTP {r.status_code}; aviso de cantidad: {'cantidad' in r.text.lower()}", r.status_code == 200 and "cantidad" in r.text.lower())

# ====================================================================== 8. Seguridad del Gateway (clave de API + rol) y trazabilidad
r = requests.get(GW + "/api/cotizaciones", headers={"X-SGP-Api-Key": None})
reg("S-01", "Gateway sin clave de API", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = requests.get(GW + "/api/cotizaciones", headers={"Authorization": None})
reg("S-02", "Cotizaciones con clave de API pero sin sesión", "HTTP 401", f"HTTP {r.status_code}", r.status_code == 401)
r = requests.get(GW + "/api/cotizaciones", headers={"Authorization": "Bearer basura"})
reg("S-03", "Cotizaciones con un token falso", "HTTP 401", f"HTTP {r.status_code}", r.status_code == 401)
tec = "Bearer " + token_de("tecnico@sgp.local")
r = requests.get(GW + "/api/cotizaciones", headers={"Authorization": tec})
reg("S-04", "El Técnico no puede ver cotizaciones (montos y datos de clientes)", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = requests.post(GW + "/api/cotizaciones/1/aprobar", headers={"Authorization": tec})
reg("S-05", "El Técnico no puede aprobar una cotización", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
coord = "Bearer " + token_de("coordinador@sgp.local")
r = requests.get(GW + "/api/cotizaciones", headers={"Authorization": coord})
reg("S-06", "El Coordinador sí puede ver cotizaciones", "HTTP 200", f"HTTP {r.status_code}", r.status_code == 200)
r = requests.get(GW + f"/api/cotizaciones/publica/{tok}")
reg("S-07", "La página del cliente funciona solo con la clave de API (sin sesión)", "HTTP 200", f"HTTP {r.status_code}", r.status_code == 200)
r = requests.get(GW + f"/api/cotizaciones/publica/{tok}", headers={"X-SGP-Api-Key": None})
reg("S-08", "...pero sin la clave de API tampoco", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
h = requests.get(GW + f"/api/solicitudes/{sid}/historial").json()
quienes = {x.get("usuario") for x in h}
reg("S-09", "El historial de la solicitud muestra quién cambió su etapa (cotizaciones, por la aprobación y el envío)",
    "aparece el usuario «cotizaciones» y pasó por Pendiente de evaluación → Cotizada → Aprobada",
    f"usuarios: {sorted(quienes)}; descripciones: {[x.get('descripcion') for x in h][:6]}",
    "cotizaciones" in quienes and any("Pendiente de evaluación" in (x.get("descripcion") or "") for x in h) and any("Aprobada" in (x.get("descripcion") or "") for x in h))

json.dump(R, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "resultados_cotizaciones.json"), "w", encoding="utf8"), ensure_ascii=False, indent=1)
print("\nTOTAL", len(R), "| Aprobados", sum(1 for x in R if x["estado"] == "Aprobado"), "| Rechazados", sum(1 for x in R if x["estado"] != "Aprobado"))
