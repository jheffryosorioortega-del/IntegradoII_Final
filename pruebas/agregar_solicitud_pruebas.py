"""Pruebas reales de «Agregar solicitud» en el panel. Requiere los servicios en marcha.
Uso:  python agregar_solicitud_pruebas.py     (las claves se leen de .env y no se imprimen)
Crea datos de prueba con teléfonos 9633xxxxx y DNI 7778xxxx; bórralos después."""
import json, os, re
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


def sesion(correo):
    s = requests.Session(); s.headers.update(BROWSER)
    h = s.get(FE + "/login")
    s.post(FE + "/login", data={"username": correo, "password": PW, "_csrf": csrf(h.text)}, allow_redirects=False)
    return s


def token(correo):
    return requests.post(GW + "/api/usuarios/login", json={"correo": correo, "contrasena": PW}, headers={"X-SGP-Api-Key": API_KEY}, timeout=15).json()["token"]


ADMIN = {"X-SGP-Api-Key": API_KEY, "Authorization": "Bearer " + token("admin@sgp.local")}

sc = sesion("coordinador@sgp.local")
st = sesion("tecnico@sgp.local")

# ------------------------------------------------------------------ botones y acceso
cl = sc.get(FE + "/panel/clientes")
reg("A-01", "Clientes: botón «Agregar solicitud» al lado de «Nuevo cliente»", "Ambos botones visibles",
    f"HTTP {cl.status_code}; agregar: {'Agregar solicitud' in cl.text}; nuevo: {'Nuevo cliente' in cl.text}",
    cl.status_code == 200 and "Agregar solicitud" in cl.text and "Nuevo cliente" in cl.text and "/panel/solicitudes/nueva" in cl.text)
sl = sc.get(FE + "/panel/solicitudes")
reg("A-02", "Solicitudes: también tiene el botón «Agregar solicitud»", "Botón visible", f"{'Agregar solicitud' in sl.text}", "Agregar solicitud" in sl.text)
r = st.get(FE + "/panel/solicitudes/nueva")
reg("A-03", "El Técnico no puede abrir el formulario", "HTTP 403 amigable", f"HTTP {r.status_code}; amigable: {'No tienes permiso' in r.text}", r.status_code == 403 and "No tienes permiso" in r.text)
r = requests.get(FE + "/panel/solicitudes/nueva", headers=BROWSER, allow_redirects=False)
reg("A-04", "Sin sesión pide iniciar sesión", "Redirige a /login", f"HTTP {r.status_code}", r.status_code == 302 and r.headers.get("Location", "").endswith("/login"))
pag = sc.get(FE + "/panel/solicitudes/nueva")
reg("A-05", "El formulario trae todos los campos del portal (persona/empresa, DNI, servicio, prioridad, descripción, fotos)",
    "HTTP 200 con los campos", f"HTTP {pag.status_code}; " + ", ".join(f"{k}:{k_ in pag.text}" for k, k_ in [("dni", 'id="dni-consulta"'), ("empresa", 'id="tab-empresa"'), ("categoria", 'id="categoria"'), ("urgencia", 'id="urgencia"'), ("descripcion", 'id="descripcion"'), ("fotos", 'id="fotos"')]),
    pag.status_code == 200 and all(x in pag.text for x in ('id="dni-consulta"', 'id="tab-empresa"', 'id="categoria"', 'id="urgencia"', 'id="descripcion"', 'id="fotos"')))


# ------------------------------------------------------------------ registrar
def form(**kw):
    t = csrf(sc.get(FE + "/panel/solicitudes/nueva").text)
    d = dict(_csrf=t, tipoSolicitante="PERSONA", dni="77780001", nombre="Lucía Mendoza", telefono="963300001", correo="",
             direccion="Av. Primavera 880", distrito="Surco", categoria="BOMBAS", urgencia="ALTA",
             descripcion="La bomba de agua no presuriza y hace ruido fuerte", ruc="", razonSocial="", direccionFiscal="", cargo="")
    d.update(kw)
    return sc.post(FE + "/panel/solicitudes/nueva", data=d, allow_redirects=False)


antes = len(requests.get(GW + "/api/solicitudes", headers=ADMIN, timeout=15).json())
r = form()
loc = r.headers.get("Location", "")
m = re.search(r"/panel/solicitudes/(\d+)$", loc)
reg("A-06", "Registrar una solicitud para una persona nueva", "Guarda y abre su ficha", f"HTTP {r.status_code} → {loc.replace(FE, '')}", r.status_code == 302 and m is not None)
sid = m.group(1) if m else None
ficha = sc.get(FE + f"/panel/solicitudes/{sid}")
reg("A-07", "La ficha muestra el aviso, los datos y la etapa «Registrada»", "Aviso verde y datos correctos",
    f"aviso: {'registrada.' in ficha.text}; nombre: {'Lucía Mendoza' in ficha.text}; etapa: {'Registrada' in ficha.text}",
    "registrada." in ficha.text and "Lucía Mendoza" in ficha.text and "Registrada" in ficha.text)
h = requests.get(GW + f"/api/solicitudes/{sid}/historial", headers=ADMIN, timeout=15).json()
reg("A-08", "El historial dice QUIÉN la agregó (no «portal»)", "coordinador@sgp.local", f"usuarios: {[x['usuario'] for x in h]}", any(x["usuario"] == "coordinador@sgp.local" for x in h))
cli = requests.get(GW + "/api/clientes/buscar?dni=77780001", headers=ADMIN, timeout=15)
reg("A-09", "Se creó el cliente con su DNI", "HTTP 200", f"HTTP {cli.status_code}", cli.status_code == 200)

# misma persona, otro teléfono -> mismo cliente
n_antes = len(requests.get(GW + "/api/clientes", headers=ADMIN, timeout=15).json())
r = form(telefono="963300002")
n_desp = len(requests.get(GW + "/api/clientes", headers=ADMIN, timeout=15).json())
reg("A-10", "La misma persona (mismo DNI) con otro teléfono: no se duplica el cliente", "Guarda la solicitud y clientes no aumenta", f"HTTP {r.status_code}; clientes {n_antes}→{n_desp}", r.status_code == 302 and n_antes == n_desp)

# portal sigue anónimo
r = requests.post(GW + "/api/solicitudes", headers={"X-SGP-Api-Key": API_KEY}, json=dict(nombre="Visita Portal", telefono="963300050", correo="", direccion="Av. Lima 123", distrito="Lima", categoria="BOMBAS", descripcion="Solicitud enviada desde el portal público", urgencia="MEDIA"), timeout=15)
sp = r.json()
hp = requests.get(GW + f"/api/solicitudes/{sp['id']}/historial", headers=ADMIN, timeout=15).json()
reg("A-11", "Una solicitud del portal público sigue figurando como «portal»", "usuario portal", f"HTTP {r.status_code}; usuarios: {[x['usuario'] for x in hp]}", r.status_code == 201 and hp[0]["usuario"] == "portal")
r = requests.post(GW + "/api/solicitudes", headers={"X-SGP-Api-Key": API_KEY, "Authorization": "Bearer falso", "X-SGP-Usuario": "intruso@x.com"},
                  json=dict(nombre="Visita Falsa", telefono="963300051", correo="", direccion="Av. Lima 123", distrito="Lima", categoria="BOMBAS", descripcion="Intento de suplantar al personal", urgencia="MEDIA"), timeout=15)
hf = requests.get(GW + f"/api/solicitudes/{r.json()['id']}/historial", headers=ADMIN, timeout=15).json()
reg("A-12", "Nadie puede falsear quién la creó (token falso y cabecera inventada)", "figura «portal», no «intruso»", f"usuarios: {[x['usuario'] for x in hf]}", r.status_code == 201 and hf[0]["usuario"] == "portal")

# ------------------------------------------------------------------ validaciones y empresa
for id_, kw, esperado in [("A-13", dict(nombre="Pedro 123", dni="", telefono="963300060"), "solo admite letras"),
                          ("A-14", dict(telefono="abcdefghi", dni=""), "escribe solo números"),
                          ("A-15", dict(dni="1234567", telefono="963300061"), "8 números"),
                          ("A-16", dict(descripcion="corto", dni="", telefono="963300062"), "Describe el problema")]:
    r = form(**kw)
    reg(id_, f"Datos inválidos {list(kw.items())[0]}", "Se queda en el formulario con el mensaje", f"HTTP {r.status_code}; mensaje visible: {esperado in r.text}", r.status_code == 200 and esperado in r.text)
r = form(tipoSolicitante="EMPRESA", ruc="20123456789", razonSocial="Constructora Andina SAC", direccionFiscal="Av. Industrial 500", dni="", nombre="Rosa Medina",
         telefono="963300070", correo="compras@andina.pe", cargo="Jefa de compras")
reg("A-17", "Registrar una solicitud de EMPRESA (RUC y razón social)", "Guarda y abre su ficha", f"HTTP {r.status_code} → {r.headers.get('Location', '').replace(FE, '')}", r.status_code == 302)
r = sc.post(FE + "/panel/solicitudes/nueva", data=dict(tipoSolicitante="PERSONA", nombre="Sin Csrf", telefono="963300080", direccion="Av. Lima 123", categoria="BOMBAS", urgencia="MEDIA", descripcion="Prueba sin token csrf valido"), allow_redirects=False)
reg("A-18", "Sin token CSRF", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)

# prellenado desde un cliente
cid = cli.json()["id"]
pre = sc.get(FE + f"/panel/solicitudes/nueva?clienteId={cid}").text
reg("A-19", "Desde un cliente registrado el formulario viene con sus datos", "nombre, teléfono y DNI ya escritos", f"nombre: {'Lucía Mendoza' in pre}; dni: {'77780001' in pre}; teléfono: {'963300001' in pre}",
    "Lucía Mendoza" in pre and "77780001" in pre and "963300001" in pre)
lis = sc.get(FE + "/panel/clientes").text
reg("A-20", "Cada cliente tiene su botón «Nueva solicitud»", "enlace con clienteId", f"{f'clienteId={cid}' in lis}", f"clienteId={cid}" in lis)

json.dump(R, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "resultados_agregar_solicitud.json"), "w", encoding="utf8"), ensure_ascii=False, indent=1)
print("\nTOTAL", len(R), "| Aprobados", sum(1 for x in R if x["estado"] == "Aprobado"), "| Rechazados", sum(1 for x in R if x["estado"] != "Aprobado"))
