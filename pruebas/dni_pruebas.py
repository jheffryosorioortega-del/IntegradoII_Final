"""Pruebas reales del DNI único de los clientes. Requiere los servicios en marcha.
Uso:  python dni_pruebas.py     (las claves se leen de .env y no se imprimen)
Crea clientes y solicitudes de prueba con teléfonos 9622xxxxx y DNI 7777xxxx; el script NO las borra (ver README_pruebas.md)."""
import json, os, re, threading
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
    return ""


API_KEY, PW = leer_env("SGP_API_KEY"), leer_env("SGP_SEED_PASSWORD")


def reg(id_, desc, esperado, obtenido, ok):
    R.append(dict(id=id_, caso=desc, esperado=esperado, obtenido=obtenido, estado="Aprobado" if ok else "Rechazado"))
    print(("OK   " if ok else "FALLA"), id_, desc, "->", obtenido)


def csrf(html):
    m = re.search(r'name="_csrf"\s+value="([^"]+)"', html) or re.search(r'value="([^"]+)"\s+name="_csrf"', html)
    return m.group(1) if m else None


def token(correo):
    return requests.post(GW + "/api/usuarios/login", json={"correo": correo, "contrasena": PW}, headers={"X-SGP-Api-Key": API_KEY}, timeout=15).json()["token"]


ADMIN = {"X-SGP-Api-Key": API_KEY, "Authorization": "Bearer " + token("admin@sgp.local")}
PUBLICO = {"X-SGP-Api-Key": API_KEY}


def cli(**kw):
    d = dict(nombre="Ana Torres", telefono="962200001", dni="77770001", correo="", direccion="Av. Lima 123", distrito="Lima")
    d.update(kw)
    return d


def campos(r):
    try:
        return r.json().get("errores", {})
    except Exception:
        return {}


# ============================================================ API de clientes (por el Gateway, saltándose la pantalla)
r = requests.post(GW + "/api/clientes", json=cli(), headers=ADMIN, timeout=15)
c1 = r.json() if r.status_code == 201 else {}
reg("D-01", "Crear un cliente con DNI", "HTTP 201 y el DNI queda guardado", f"HTTP {r.status_code}; dni {c1.get('dni')}", r.status_code == 201 and c1.get("dni") == "77770001")

r = requests.post(GW + "/api/clientes", json=cli(telefono="962200002", nombre="Otra Persona"), headers=ADMIN, timeout=15)
reg("D-02", "El MISMO DNI con otro teléfono y otro nombre", "HTTP 409 (ya está registrada)", f"HTTP {r.status_code}; {r.text[:80]}", r.status_code == 409 and "DNI" in r.text)

r = requests.post(GW + "/api/clientes", json=cli(dni="77770002"), headers=ADMIN, timeout=15)
reg("D-03", "El mismo teléfono con otro DNI", "HTTP 409 por teléfono (sigue protegido)", f"HTTP {r.status_code}; {r.text[:80]}", r.status_code == 409 and "teléfono" in r.text)

for id_, malo in [("D-04", "1234567"), ("D-05", "123456789"), ("D-06", "abcdefgh"), ("D-07", "00000000"), ("D-08", "1234 5678"), ("D-09", "<b>1234567")]:
    r = requests.post(GW + "/api/clientes", json=cli(telefono="962200009", dni=malo), headers=ADMIN, timeout=15)
    reg(id_, f"DNI inválido ('{malo}')", "HTTP 400 con error en «dni»", f"HTTP {r.status_code}; campos {list(campos(r).keys())}", r.status_code == 400 and "dni" in campos(r))

r = requests.post(GW + "/api/clientes", json=cli(telefono="962200003", dni=""), headers=ADMIN, timeout=15)
reg("D-10", "Cliente sin DNI (opcional, como los anteriores)", "HTTP 201 y dni vacío", f"HTTP {r.status_code}; dni {r.json().get('dni') if r.status_code == 201 else '-'}", r.status_code == 201 and r.json().get("dni") is None)
r = requests.post(GW + "/api/clientes", json=cli(telefono="962200004", dni=""), headers=ADMIN, timeout=15)
reg("D-11", "Varios clientes sin DNI conviven (NULL no choca)", "HTTP 201", f"HTTP {r.status_code}", r.status_code == 201)

r = requests.get(GW + "/api/clientes/buscar?dni=77770001", headers=ADMIN, timeout=15)
reg("D-12", "Buscar por DNI", "HTTP 200 con el cliente", f"HTTP {r.status_code}; {r.json().get('nombre') if r.status_code == 200 else ''}", r.status_code == 200 and r.json().get("telefono") == "962200001")
r = requests.get(GW + "/api/clientes/buscar?dni=77779999", headers=ADMIN, timeout=15)
reg("D-13", "Buscar un DNI que no existe", "HTTP 404", f"HTTP {r.status_code}", r.status_code == 404)
r = requests.get(GW + "/api/clientes/buscar", headers=ADMIN, timeout=15)
reg("D-14", "Buscar sin dato", "HTTP 400", f"HTTP {r.status_code}", r.status_code == 400)

# ============================================================ concurrencia: 10 pedidos a la vez con el mismo DNI nuevo
res = []
def crear(i):
    res.append(requests.post(GW + "/api/clientes", json=cli(nombre="Carrera Dni", telefono=f"96220010{i}", dni="77770099"), headers=ADMIN, timeout=20).status_code)
hilos = [threading.Thread(target=crear, args=(i,)) for i in range(10)]
[h.start() for h in hilos]; [h.join() for h in hilos]
n = sum(1 for c in requests.get(GW + "/api/clientes", headers=ADMIN, timeout=15).json() if c.get("dni") == "77770099")
reg("D-15", "10 registros simultáneos con el MISMO DNI (teléfonos distintos)", "uno solo se crea (201), el resto 409, ningún 5xx",
    f"códigos {sorted(res)}; clientes con ese DNI: {n}", res.count(201) == 1 and n == 1 and all(c in (201, 409) for c in res))

# ============================================================ portal: la solicitud reconoce a la persona por su DNI
def solicitud(**kw):
    d = dict(nombre="Ana Torres", telefono="962200050", dni="77770001", correo="", direccion="Av. Lima 123", distrito="Lima",
             categoria="BOMBAS", descripcion="La bomba de agua no presuriza y hace ruido", urgencia="MEDIA")
    d.update(kw)
    return requests.post(GW + "/api/solicitudes", json=d, headers=PUBLICO, timeout=20)

antes = len(requests.get(GW + "/api/clientes", headers=ADMIN, timeout=15).json())
r = solicitud()
s = r.json() if r.status_code == 201 else {}
despues = len(requests.get(GW + "/api/clientes", headers=ADMIN, timeout=15).json())
reg("D-16", "Solicitud del portal con un DNI ya registrado y OTRO teléfono: se asocia al cliente existente",
    "HTTP 201, mismo cliente y no se crea otro", f"HTTP {r.status_code}; clienteId {s.get('clienteId')} (esperado {c1.get('id')}); clientes {antes}→{despues}",
    r.status_code == 201 and s.get("clienteId") == c1.get("id") and antes == despues)

r = solicitud(dni="77770333", telefono="962200051", nombre="Persona Nueva")
s2 = r.json() if r.status_code == 201 else {}
cliente_nuevo = requests.get(GW + "/api/clientes/buscar?dni=77770333", headers=ADMIN, timeout=15)
reg("D-17", "Solicitud con un DNI nuevo: se crea el cliente guardando su DNI", "HTTP 201 y el cliente queda con ese DNI",
    f"HTTP {r.status_code}; buscar por dni → HTTP {cliente_nuevo.status_code}", r.status_code == 201 and cliente_nuevo.status_code == 200)

antes = len(requests.get(GW + "/api/clientes", headers=ADMIN, timeout=15).json())
r = solicitud(dni="", telefono="962200001")
despues = len(requests.get(GW + "/api/clientes", headers=ADMIN, timeout=15).json())
reg("D-18", "Solicitud sin DNI: sigue reconociendo por teléfono (comportamiento de siempre)", "HTTP 201 y no se crea otro cliente",
    f"HTTP {r.status_code}; clientes {antes}→{despues}", r.status_code == 201 and antes == despues)

r = solicitud(dni="1234567")
reg("D-19", "Solicitud con DNI inválido", "HTTP 400 con error en «dni»", f"HTTP {r.status_code}; campos {list(campos(r).keys())}", r.status_code == 400 and "dni" in campos(r))

# ============================================================ pantallas
def sesion(correo):
    s_ = requests.Session(); s_.headers.update(BROWSER)
    h = s_.get(FE + "/login")
    s_.post(FE + "/login", data={"username": correo, "password": PW, "_csrf": csrf(h.text)}, allow_redirects=False)
    return s_

sc = sesion("coordinador@sgp.local")

def form(**kw):
    t = csrf(sc.get(FE + "/panel/clientes/nuevo").text)
    d = dict(dni="77770200", nombre="Hugo Salas", telefono="962200200", correo="", direccion="Jr. Cusco 55", distrito="Breña", _csrf=t)
    d.update(kw)
    return sc.post(FE + "/panel/clientes", data=d, allow_redirects=False)

pag = sc.get(FE + "/panel/clientes/nuevo").text
campo = re.search(r'<input[^>]*id="dni-consulta"[^>]*>', pag)
campo = campo.group(0) if campo else ""
reg("F-01", "Pantalla Nuevo cliente: campo DNI con límites del navegador", "obligatorio, 8 caracteres, numérico, filtro de teclas y botón «Consultar DNI»",
    f"required: {'required' in campo}; maxlength=8: {'maxlength=\"8\"' in campo}; numeric: {'inputmode=\"numeric\"' in campo}; filtro: {'data-filtro=\"dni\"' in campo}; botón: {'id=\"consultar-dni\"' in pag}",
    all(x in campo for x in ('required', 'maxlength="8"', 'inputmode="numeric"', 'data-filtro="dni"')) and 'id="consultar-dni"' in pag)

r = form()
reg("F-02", "Nuevo cliente con un DNI nuevo", "Guarda y vuelve al listado", f"HTTP {r.status_code} → {r.headers.get('Location', '').replace(FE, '')}",
    r.status_code == 302 and r.headers.get("Location", "").endswith("/panel/clientes"))
r = form(telefono="962200201", nombre="Otro Nombre")
reg("F-03", "Registrar otra vez el MISMO DNI desde la pantalla", "Se queda en el formulario con el aviso junto al DNI y no crea nada",
    f"HTTP {r.status_code}; aviso de DNI visible: {'ya está registrada' in r.text}; marcado is-invalid: {'is-invalid' in r.text}",
    r.status_code == 200 and "ya está registrada" in r.text and "is-invalid" in r.text)
r = form(dni="77770201")
reg("F-04", "Mismo teléfono con otro DNI", "Aviso junto al teléfono", f"HTTP {r.status_code}; {'Ya existe un cliente con ese teléfono' in r.text}", r.status_code == 200 and "Ya existe un cliente con ese teléfono" in r.text)
for id_, malo in [("F-05", ""), ("F-06", "1234567"), ("F-07", "abcdefgh"), ("F-08", "00000000")]:
    r = form(dni=malo, telefono="962200299")
    reg(id_, f"Nuevo cliente con DNI '{malo}'", "Se queda en el formulario con error de DNI",
        f"HTTP {r.status_code}; mensaje visible: {'8 números' in r.text or 'obligatorio' in r.text}", r.status_code == 200 and ("8 números" in r.text or "obligatorio" in r.text))
lis = sc.get(FE + "/panel/clientes").text
reg("F-09", "El listado de clientes muestra la columna DNI", "Columna DNI con el número (y «—» en los anteriores)",
    f"encabezado: {'<th>DNI</th>' in lis}; 77770200: {'77770200' in lis}; sin DNI mostrado como —: {'—' in lis}", "<th>DNI</th>" in lis and "77770200" in lis and "—" in lis)
pc = requests.get(FE + "/contacto", headers=BROWSER).text
campo = re.search(r'<input[^>]*id="dni-consulta"[^>]*>', pc)
campo = campo.group(0) if campo else ""
reg("F-10", "Formulario público: el DNI ahora se envía con la solicitud (name=dni)", "campo con name=\"dni\" y filtro de teclas", f"name: {'name=\"dni\"' in campo}; filtro: {'data-filtro=\"dni\"' in campo}",
    'name="dni"' in campo and 'data-filtro="dni"' in campo)

json.dump(R, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "resultados_dni.json"), "w", encoding="utf8"), ensure_ascii=False, indent=1)
print("\nTOTAL", len(R), "| Aprobados", sum(1 for x in R if x["estado"] == "Aprobado"), "| Rechazados", sum(1 for x in R if x["estado"] != "Aprobado"))
