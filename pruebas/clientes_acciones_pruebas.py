"""Pruebas reales del menú de tres puntos de Clientes: ver, editar, ver historial y eliminar. Requiere los servicios en marcha.
Uso:  python clientes_acciones_pruebas.py     (las claves se leen de .env y no se imprimen)
Crea datos de prueba con teléfonos 9644xxxxx y DNI 7780xxxx; bórralos después."""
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


def token(correo):
    return requests.post(GW + "/api/usuarios/login", json={"correo": correo, "contrasena": PW}, headers={"X-SGP-Api-Key": API_KEY}, timeout=15).json()["token"]


def cab(correo):
    return {"X-SGP-Api-Key": API_KEY, "Authorization": "Bearer " + token(correo)}


ADMIN, COORD, TEC = cab("admin@sgp.local"), cab("coordinador@sgp.local"), cab("tecnico@sgp.local")


def sesion(correo):
    s = requests.Session(); s.headers.update(BROWSER)
    h = s.get(FE + "/login")
    s.post(FE + "/login", data={"username": correo, "password": PW, "_csrf": csrf(h.text)}, allow_redirects=False)
    return s


def cliente(**kw):
    d = dict(nombre="Ana Torres", telefono="964400001", dni="77800001", correo="", direccion="Av. Lima 123", distrito="Lima")
    d.update(kw)
    r = requests.post(GW + "/api/clientes", json=d, headers=ADMIN, timeout=15)
    assert r.status_code == 201, r.text
    return r.json()


a = cliente()                                                         # con DNI
b = cliente(nombre="Beto Ruiz", telefono="964400002", dni="77800002")  # con DNI, para chocar
v = cliente(nombre="Vieja Cliente", telefono="964400003", dni="")      # sin DNI (como los anteriores)
x = cliente(nombre="Borrable Pérez", telefono="964400004", dni="77800004")  # sin solicitudes -> se puede eliminar

sa = requests.post(GW + "/api/solicitudes", headers={"X-SGP-Api-Key": API_KEY}, timeout=20, json=dict(
    nombre="Ana Torres", telefono="964400001", dni="77800001", correo="", direccion="Av. Lima 123", distrito="Lima",
    categoria="BOMBAS", descripcion="La bomba de agua no presuriza y hace ruido", urgencia="MEDIA")).json()   # a.id tiene una solicitud
cot = requests.post(GW + "/api/cotizaciones", headers=ADMIN, timeout=15, json=dict(
    solicitudId=sa["id"], alcance="Cambio de bomba presurizadora y pruebas", adelantoPorcentaje=50,
    items=[dict(tipo="MATERIAL", descripcion="Bomba 1 HP", cantidad="1", unidad="und", precioUnitario="450.00")])).json()

sc, sad, st = sesion("coordinador@sgp.local"), sesion("admin@sgp.local"), sesion("tecnico@sgp.local")

# ------------------------------------------------------------------ el menú
lista_c = sc.get(FE + "/panel/clientes").text
lista_a = sad.get(FE + "/panel/clientes").text
menu = all(x_ in lista_c for x_ in ("Ver cliente", "Editar datos", "Ver historial", "three-dots-vertical"))
reg("M-01", "Clientes: cada fila tiene el menú de tres puntos con Ver cliente, Editar datos y Ver historial", "las tres opciones y el botón de los tres puntos",
    f"opciones: {menu}", menu and f"/panel/clientes/{a['id']}/editar" in lista_c)
reg("M-02", "«Eliminar cliente» aparece solo para el Administrador", "Administrador sí; Coordinador no",
    f"admin: {'Eliminar cliente' in lista_a}; coordinador: {'Eliminar cliente' in lista_c}", "Eliminar cliente" in lista_a and "Eliminar cliente" not in lista_c)
r = st.get(FE + "/panel/clientes")
reg("M-03", "El Técnico no entra a Clientes", "HTTP 403 amigable", f"HTTP {r.status_code}", r.status_code == 403 and "No tienes permiso" in r.text)

# ------------------------------------------------------------------ ver cliente / historial
ver = sc.get(FE + f"/panel/clientes/{a['id']}")
reg("V-01", "Ver cliente: datos, DNI y teléfono", "HTTP 200 con los datos", f"HTTP {ver.status_code}; nombre: {'Ana Torres' in ver.text}; dni: {'77800001' in ver.text}; teléfono: {'964400001' in ver.text}",
    ver.status_code == 200 and "Ana Torres" in ver.text and "77800001" in ver.text and "964400001" in ver.text)
reg("V-02", "Ver cliente: su historial muestra la solicitud y la cotización", "código de la solicitud y número de la cotización",
    f"solicitud {sa['codigo']}: {sa['codigo'] in ver.text}; cotización {cot.get('numero')}: {cot.get('numero') in ver.text}", sa["codigo"] in ver.text and cot.get("numero") in ver.text)
ver_v = sc.get(FE + f"/panel/clientes/{v['id']}")
reg("V-03", "Un cliente sin solicitudes lo dice, y uno sin DNI invita a completarlo", "mensajes claros",
    f"sin solicitudes: {'aún no tiene solicitudes' in ver_v.text}; sin DNI: {'Completar el DNI' in ver_v.text}", "aún no tiene solicitudes" in ver_v.text and "Completar el DNI" in ver_v.text)
r = sc.get(FE + "/panel/clientes/999999")
reg("V-04", "Ver un cliente que no existe", "HTTP 404 amigable (no un error técnico)", f"HTTP {r.status_code}; amigable: {'No encontramos' in r.text}", r.status_code == 404 and "No encontramos" in r.text)
r = st.get(FE + f"/panel/clientes/{a['id']}")
reg("V-05", "El Técnico no puede ver la ficha de un cliente", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = requests.get(FE + f"/panel/clientes/{a['id']}", headers=BROWSER, allow_redirects=False)
reg("V-06", "Sin sesión, la ficha pide iniciar sesión", "Redirige a /login", f"HTTP {r.status_code}", r.status_code == 302 and r.headers.get("Location", "").endswith("/login"))
reg("V-07", "Ver historial lleva a la sección de historial de la ficha", "enlace con #historial y la sección existe", f"enlace: {f'/panel/clientes/{a[chr(105)+chr(100)]}#historial' in lista_c}; sección: {'id=\"historial\"' in ver.text}",
    f"/panel/clientes/{a['id']}#historial" in lista_c and 'id="historial"' in ver.text)


# ------------------------------------------------------------------ editar
def editar(sess, cid, **kw):
    t = csrf(sess.get(FE + f"/panel/clientes/{cid}/editar").text)
    d = dict(_csrf=t, dni=kw.pop("dni_base", "77800001"), nombre="Ana Torres", telefono="964400001", correo="", direccion="Av. Lima 123", distrito="Lima")
    d.update(kw)
    return sess.post(FE + f"/panel/clientes/{cid}", data=d, allow_redirects=False)


pre = sc.get(FE + f"/panel/clientes/{a['id']}/editar").text
reg("E-01", "El formulario de edición viene con los datos del cliente", "HTTP 200 con nombre, DNI y teléfono", f"nombre: {'Ana Torres' in pre}; dni: {'77800001' in pre}; título: {'Editar datos' in pre}",
    "Ana Torres" in pre and "77800001" in pre and "Editar datos" in pre)
r = editar(sc, a["id"], nombre="Ana María Torres", distrito="Miraflores")
ficha = sc.get(FE + f"/panel/clientes/{a['id']}").text
reg("E-02", "Editar nombre y distrito", "Guarda, vuelve a la ficha con aviso y los datos nuevos", f"HTTP {r.status_code}; nuevo nombre: {'Ana María Torres' in ficha}; aviso: {'se guardaron' in ficha}",
    r.status_code == 302 and "Ana María Torres" in ficha and "Miraflores" in ficha and "se guardaron" in ficha)
r = editar(sc, a["id"], dni="77800002")
reg("E-03", "Usar el DNI de OTRA persona", "Se queda en el formulario con el aviso junto al DNI", f"HTTP {r.status_code}; aviso: {'ya está registrada' in r.text}", r.status_code == 200 and "ya está registrada" in r.text)
r = editar(sc, a["id"], telefono="964400002")
reg("E-04", "Usar el teléfono de otro cliente", "Aviso junto al teléfono", f"HTTP {r.status_code}; aviso: {'Ya existe un cliente con ese teléfono' in r.text}", r.status_code == 200 and "Ya existe un cliente con ese teléfono" in r.text)
r = editar(sc, a["id"], dni="")
reg("E-05", "Quitarle el DNI a quien ya lo tiene", "Se rechaza y explica por qué", f"HTTP {r.status_code}; mensaje: {'no puede quedarse sin' in r.text}", r.status_code == 200 and "no puede quedarse sin" in r.text)
for id_, malo in [("E-06", "1234567"), ("E-07", "abcdefgh"), ("E-08", "00000000")]:
    r = editar(sc, a["id"], dni=malo)
    reg(id_, f"Editar con un DNI inválido ('{malo}')", "Se queda en el formulario con error", f"HTTP {r.status_code}; error: {'8 números' in r.text}", r.status_code == 200 and "8 números" in r.text)
r = editar(sc, a["id"], nombre="Pedro 123")
reg("E-09", "Editar con un nombre con números", "Error del nombre", f"HTTP {r.status_code}; error: {'solo admite letras' in r.text}", r.status_code == 200 and "solo admite letras" in r.text)
r = editar(sc, v["id"], dni="77800003", nombre="Vieja Cliente", telefono="964400003")
reg("E-10", "Un cliente anterior (sin DNI) puede COMPLETAR su DNI", "Guarda y la ficha muestra el DNI", f"HTTP {r.status_code}; dni en la ficha: {'77800003' in sc.get(FE + f'/panel/clientes/{v[chr(105)+chr(100)]}').text}",
    r.status_code == 302 and "77800003" in sc.get(FE + f"/panel/clientes/{v['id']}").text)
r = editar(sc, v["id"], dni="77800001", nombre="Vieja Cliente", telefono="964400003")
reg("E-11", "...pero no puede completarlo con el DNI de otra persona", "Aviso de DNI ya registrado", f"HTTP {r.status_code}", r.status_code == 200 and "ya está registrada" in r.text)
r = st.get(FE + f"/panel/clientes/{a['id']}/editar")
reg("E-12", "El Técnico no puede editar", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = sc.post(FE + f"/panel/clientes/{a['id']}", data=dict(nombre="Sin Csrf", telefono="964400001"), allow_redirects=False)
reg("E-13", "Editar sin token CSRF", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = requests.put(GW + f"/api/clientes/{a['id']}", headers=TEC, json=dict(nombre="Hack", telefono="964400001", dni="77800001"), timeout=15)
reg("E-14", "API: el Técnico no puede editar clientes", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = requests.put(GW + f"/api/clientes/999999", headers=COORD, json=dict(nombre="Nadie Uno", telefono="964499999"), timeout=15)
reg("E-15", "API: editar un cliente que no existe", "HTTP 404", f"HTTP {r.status_code}", r.status_code == 404)

# ------------------------------------------------------------------ eliminar
r = sc.post(FE + f"/panel/clientes/{x['id']}/eliminar", data={"_csrf": csrf(sc.get(FE + '/panel/clientes').text)}, allow_redirects=False)
reg("X-01", "El Coordinador no puede eliminar", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = requests.delete(GW + f"/api/clientes/{x['id']}", headers=COORD, timeout=15)
reg("X-02", "API: el Coordinador no puede eliminar", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = sad.post(FE + f"/panel/clientes/{x['id']}/eliminar", data={}, allow_redirects=False)
reg("X-03", "Eliminar sin token CSRF", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
existe = requests.get(GW + f"/api/clientes/{x['id']}", headers=ADMIN, timeout=15).status_code
reg("X-04", "...y el cliente sigue existiendo", "HTTP 200", f"HTTP {existe}", existe == 200)

r = sad.post(FE + f"/panel/clientes/{a['id']}/eliminar", data={"_csrf": csrf(sad.get(FE + '/panel/clientes').text)}, allow_redirects=False)
ficha_a = sad.get(r.headers.get("Location", FE + f"/panel/clientes/{a['id']}")).text
reg("X-05", "Eliminar un cliente CON solicitudes: no se borra y se explica por qué", "Vuelve a su ficha con el aviso (1 solicitud, historial)",
    f"HTTP {r.status_code} → {r.headers.get('Location', '').replace(FE, '')}; aviso: {'1 solicitud' in ficha_a and 'historial' in ficha_a}",
    r.status_code == 302 and f"/panel/clientes/{a['id']}" in r.headers.get("Location", "") and "1 solicitud" in ficha_a and "historial" in ficha_a
    and "archivarlo" in ficha_a)
sigue = requests.get(GW + f"/api/clientes/{a['id']}", headers=ADMIN, timeout=15).status_code
reg("X-06", "...y el cliente con solicitudes sigue en la base", "HTTP 200", f"HTTP {sigue}", sigue == 200)
r = requests.delete(GW + f"/api/clientes/{a['id']}", headers=ADMIN, timeout=15)
reg("X-07", "API: borrar un cliente con solicitudes", "HTTP 409 con el motivo", f"HTTP {r.status_code}; {r.text[:90]}", r.status_code == 409 and "solicitud" in r.text)

r = sad.post(FE + f"/panel/clientes/{x['id']}/eliminar", data={"_csrf": csrf(sad.get(FE + '/panel/clientes').text)}, allow_redirects=False)
lista_despues = sad.get(FE + "/panel/clientes").text
gone = requests.get(GW + f"/api/clientes/{x['id']}", headers=ADMIN, timeout=15).status_code
reg("X-08", "Eliminar un cliente SIN solicitudes (Administrador)", "Se borra, vuelve al listado con el aviso", f"HTTP {r.status_code}; aviso: {'se eliminó' in lista_despues}; consulta posterior: HTTP {gone}",
    r.status_code == 302 and "se eliminó" in lista_despues and gone == 404 and "Borrable" not in lista_despues)
r = requests.delete(GW + f"/api/clientes/{x['id']}", headers=ADMIN, timeout=15)
reg("X-09", "Borrar lo que ya no existe", "HTTP 404", f"HTTP {r.status_code}", r.status_code == 404)
r = sad.get(FE + f"/panel/clientes/{x['id']}")
reg("X-10", "Abrir la ficha de un cliente ya eliminado", "HTTP 404 amigable", f"HTTP {r.status_code}", r.status_code == 404)

# ------------------------------------------------------------------ archivar / restaurar
def lista(sess, archivados=False):
    return sess.get(FE + "/panel/clientes" + ("?archivados=true" if archivados else "")).text


def accion(sess, cid, que):
    return sess.post(FE + f"/panel/clientes/{cid}/{que}", data={"_csrf": csrf(sess.get(FE + "/panel/clientes").text)}, allow_redirects=False)


z = cliente(nombre="Zoila Prado", telefono="964400005", dni="77800005")    # sin solicitudes
reg("A-01", "El menú de cada cliente activo tiene «Archivar cliente», y hay pestañas Activos / Archivados", "opción y pestañas presentes",
    f"archivar: {'Archivar cliente' in lista(sc)}; pestañas: {'Archivados' in lista(sc) and 'Activos' in lista(sc)}",
    "Archivar cliente" in lista(sc) and "Archivados" in lista(sc) and "Activos" in lista(sc))

r = accion(sc, a["id"], "archivar")                          # Ana TIENE solicitudes: archivar sí se puede
act, arc = lista(sc), lista(sc, True)
fila = f"/panel/clientes/{a['id']}/editar"          # la fila del cliente (el aviso también nombra a Ana, por eso no se busca el nombre)
reg("A-02", "Archivar un cliente CON solicitudes (Coordinador)", "Sale de Activos, aparece en Archivados con «Restaurar» y aviso",
    f"HTTP {r.status_code}; ya no en activos: {fila not in act}; en archivados: {fila in arc}; Restaurar: {'Restaurar' in arc}; aviso: {'se archivó' in act}",
    r.status_code == 302 and fila not in act and fila in arc and "Restaurar" in arc and "se archivó" in act)
ficha = sc.get(FE + f"/panel/clientes/{a['id']}").text
reg("A-03", "La ficha de un archivado dice «Archivado», conserva su historial y ofrece restaurar (sin «Nueva solicitud»)", "etiqueta, historial y botón Restaurar",
    f"Archivado: {'Archivado' in ficha}; solicitud: {sa['codigo'] in ficha}; Restaurar: {'Restaurar cliente' in ficha}; Nueva solicitud: {'Nueva solicitud' in ficha}",
    "Archivado" in ficha and sa["codigo"] in ficha and "Restaurar cliente" in ficha and "Nueva solicitud" not in ficha)
act_api = requests.get(GW + "/api/clientes", headers=ADMIN, timeout=15).json()
arc_api = requests.get(GW + "/api/clientes?archivados=true", headers=ADMIN, timeout=15).json()
reg("A-04", "API: /api/clientes devuelve solo activos y ?archivados=true solo archivados", "Ana solo en la segunda lista, con archivado=true",
    f"en activos: {any(c_['id'] == a['id'] for c_ in act_api)}; en archivados: {any(c_['id'] == a['id'] and c_['archivado'] for c_ in arc_api)}",
    not any(c_["id"] == a["id"] for c_ in act_api) and any(c_["id"] == a["id"] and c_["archivado"] for c_ in arc_api))
sin_cola = sc.get(FE + "/panel/solicitudes/nueva").text
reg("A-05", "«Agregar solicitud» no ofrece a los clientes archivados", "Ana no figura en el selector", f"figura: {'Ana María Torres' in sin_cola}", "Ana María Torres" not in sin_cola)

# DNI / teléfono de un archivado: no se puede registrar de nuevo, y el aviso dice por qué
t_ = sc.get(FE + "/panel/clientes/nuevo").text
r = sc.post(FE + "/panel/clientes", data=dict(_csrf=csrf(t_), dni="77800001", nombre="Ana Otra", telefono="964400099", correo="", direccion="Av. Lima 1", distrito="Lima"))
reg("A-06", "Registrar a otra persona con el DNI de un ARCHIVADO", "Rechaza y avisa que está archivado y dónde restaurarlo", f"HTTP {r.status_code}; aviso: {'archivado' in r.text and 'Archivados' in r.text}",
    r.status_code == 200 and "archivado" in r.text and "Archivados" in r.text)
r = sc.post(FE + "/panel/clientes", data=dict(_csrf=csrf(t_), dni="77800077", nombre="Ana Otra", telefono="964400001", correo="", direccion="Av. Lima 1", distrito="Lima"))
reg("A-07", "...y lo mismo con su teléfono", "Aviso junto al teléfono con la pista", f"HTTP {r.status_code}; aviso: {'archivado' in r.text and 'Archivados' in r.text}", r.status_code == 200 and "archivado" in r.text and "Archivados" in r.text)

r = accion(st, a["id"], "restaurar")
reg("A-08", "El Técnico no puede archivar ni restaurar (panel)", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = requests.put(GW + f"/api/clientes/{a['id']}/restaurar", headers=TEC, timeout=15)
r2 = requests.put(GW + f"/api/clientes/{z['id']}/archivar", headers=TEC, timeout=15)
reg("A-09", "API: el Técnico no puede archivar ni restaurar", "HTTP 403 y 403", f"HTTP {r.status_code} y {r2.status_code}", r.status_code == 403 and r2.status_code == 403)
r = sc.post(FE + f"/panel/clientes/{z['id']}/archivar", data={}, allow_redirects=False)
reg("A-10", "Archivar sin token CSRF", "HTTP 403", f"HTTP {r.status_code}", r.status_code == 403)
r = requests.put(GW + "/api/clientes/999999/archivar", headers=COORD, timeout=15)
reg("A-11", "API: archivar un cliente que no existe", "HTTP 404", f"HTTP {r.status_code}", r.status_code == 404)

# Una solicitud NUEVA de un archivado (por el portal, con su DNI) lo hace reaparecer solo
sb = requests.post(GW + "/api/solicitudes", headers={"X-SGP-Api-Key": API_KEY}, timeout=20, json=dict(
    nombre="Ana María Torres", telefono="964400001", dni="77800001", correo="", direccion="Av. Lima 123", distrito="Miraflores",
    categoria="BOMBAS", descripcion="Otra vez el ruido en la bomba de agua", urgencia="MEDIA"))
act2 = lista(sc)
reg("A-12", "Una solicitud nueva de un cliente archivado lo restaura solo (y no crea un cliente duplicado)", "Solicitud creada, Ana otra vez en Activos, mismo cliente",
    f"HTTP {sb.status_code}; mismo cliente: {sb.json().get('clienteId') == a['id']}; en activos: {fila in act2}",
    sb.status_code == 201 and sb.json().get("clienteId") == a["id"] and fila in act2)

# Restaurar desde el panel
accion(sc, z["id"], "archivar")
r = accion(sc, z["id"], "restaurar")
act3 = lista(sc)
fila_z = f"/panel/clientes/{z['id']}/editar"
reg("A-13", "Restaurar desde el panel (Archivados → Restaurar)", "Vuelve a Activos con aviso", f"HTTP {r.status_code}; en activos: {fila_z in act3}; aviso: {'volvió a la lista' in act3}",
    r.status_code == 302 and fila_z in act3 and "volvió a la lista" in act3)
r = accion(sc, z["id"], "restaurar")
reg("A-14", "Restaurar a quien ya está activo no da error", "HTTP 302 (sin error)", f"HTTP {r.status_code}", r.status_code == 302)

# Un archivado SIN solicitudes todavía se puede eliminar (solo el Administrador)
accion(sc, z["id"], "archivar")
r = sad.post(FE + f"/panel/clientes/{z['id']}/eliminar", data={"_csrf": csrf(sad.get(FE + '/panel/clientes?archivados=true').text)}, allow_redirects=False)
gone_z = requests.get(GW + f"/api/clientes/{z['id']}", headers=ADMIN, timeout=15).status_code
reg("A-15", "Un cliente archivado sin solicitudes se puede eliminar (Administrador)", "Se borra", f"HTTP {r.status_code}; consulta posterior: HTTP {gone_z}", r.status_code == 302 and gone_z == 404)

json.dump(R, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "resultados_clientes_acciones.json"), "w", encoding="utf8"), ensure_ascii=False, indent=1)
print("\nTOTAL", len(R), "| Aprobados", sum(1 for z in R if z["estado"] == "Aprobado"), "| Rechazados", sum(1 for z in R if z["estado"] != "Aprobado"))
