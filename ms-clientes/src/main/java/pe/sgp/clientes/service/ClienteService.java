package pe.sgp.clientes.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClientException;
import pe.sgp.clientes.client.SolicitudClient;
import pe.sgp.clientes.dto.ClienteRequest;
import pe.sgp.clientes.dto.ClienteResponse;
import pe.sgp.clientes.model.Cliente;
import pe.sgp.clientes.repository.ClienteRepository;

import java.util.List;
import java.util.Optional;

@Service
public class ClienteService {

    static final String MSG_DUPLICADO = "Ya existe un cliente registrado con ese teléfono.";
    static final String MSG_DNI_DUPLICADO = "Ya existe un cliente registrado con ese DNI.";
    static final String MSG_DNI_OBLIGATORIO = "Un cliente que ya tiene DNI no puede quedarse sin él.";
    static final String PISTA_ARCHIVADO = " Ese cliente está archivado: restáuralo desde la pestaña «Archivados».";

    private final ClienteRepository clientes;
    private final SolicitudClient solicitudes;

    public ClienteService(ClienteRepository clientes, SolicitudClient solicitudes) {
        this.clientes = clientes;
        this.solicitudes = solicitudes;
    }

    @Transactional(readOnly = true)
    public ClienteResponse obtener(Long id) {
        return aResponse(cargar(id));
    }

    /** Edita los datos de un cliente. Las mismas reglas de duplicados que al crear, pero sin chocar consigo mismo.
     *  Un cliente que ya tiene DNI no puede quedarse sin él (el DNI es lo que evita registrar dos veces a la misma persona);
     *  uno que no lo tenía (los anteriores a ese dato) puede completarlo ahora. */
    @Transactional
    public ClienteResponse editar(Long id, ClienteRequest req) {
        Cliente c = cargar(id);
        String dni = vacioANulo(req.getDni());
        if (dni == null && c.getDni() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, MSG_DNI_OBLIGATORIO);
        }
        if (dni != null) {
            clientes.findFirstByDni(dni).filter(o -> !o.getId().equals(id)).ifPresent(o -> {
                throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_DNI_DUPLICADO + pista(o));
            });
        }
        clientes.findFirstByTelefono(req.getTelefono()).filter(o -> !o.getId().equals(id)).ifPresent(o -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_DUPLICADO + pista(o));
        });
        c.setNombre(req.getNombre());
        c.setTelefono(req.getTelefono());
        c.setDni(dni);
        c.setCorreo(vacioANulo(req.getCorreo()));
        c.setDireccion(vacioANulo(req.getDireccion()));
        c.setDistrito(vacioANulo(req.getDistrito()));
        try {
            return aResponse(clientes.saveAndFlush(c));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, esChoqueDeDni(e) ? MSG_DNI_DUPLICADO : MSG_DUPLICADO);
        }
    }

    /** Borra un cliente SOLO si no tiene solicitudes: las solicitudes guardan su id y una copia de su nombre y teléfono, y borrarlo
     *  dejaría el historial apuntando a alguien que ya no existe. Esa comprobación se hace aquí (no la puede hacer la base de datos:
     *  las solicitudes viven en otra base). Si no se puede comprobar (ms-solicitudes no responde) NO se borra: ante la duda, se conserva. */
    @Transactional
    public void eliminar(Long id) {
        Cliente c = cargar(id);
        int cantidad;
        try {
            cantidad = solicitudes.cantidadDeSolicitudes(id);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo comprobar si el cliente tiene solicitudes (el servicio de solicitudes no responde). No se borró nada.");
        }
        if (cantidad > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede eliminar a " + c.getNombre() + ": tiene " + cantidad
                    + (cantidad == 1 ? " solicitud" : " solicitudes") + " registrada" + (cantidad == 1 ? "" : "s")
                    + ". Se conserva para no perder el historial; puedes archivarlo para quitarlo de la lista.");
        }
        clientes.delete(c);
    }

    /** Archiva al cliente: deja de salir en la lista, pero conserva su historial, su DNI y su teléfono. Repetirlo no hace daño. */
    @Transactional
    public ClienteResponse archivar(Long id) {
        Cliente c = cargar(id);
        c.setArchivado(true);
        return aResponse(clientes.save(c));
    }

    /** Vuelve a mostrar a un cliente archivado. Repetirlo no hace daño. */
    @Transactional
    public ClienteResponse restaurar(Long id) {
        Cliente c = cargar(id);
        c.setArchivado(false);
        return aResponse(clientes.save(c));
    }

    /** Aviso extra cuando el DNI o teléfono que choca es de un cliente archivado (que ya no se ve en la lista). */
    private static String pista(Cliente existente) {
        return existente.isArchivado() ? PISTA_ARCHIVADO : "";
    }

    private Cliente cargar(Long id) {
        return clientes.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "El cliente no existe."));
    }

    /** Los clientes activos (los archivados no salen) o, con archivados = true, solo los archivados. */
    @Transactional(readOnly = true)
    public List<ClienteResponse> listar(boolean archivados) {
        return clientes.findAllByArchivadoOrderByNombreAsc(archivados).stream().map(this::aResponse).toList();
    }

    @Transactional(readOnly = true)
    public Optional<ClienteResponse> buscarPorTelefono(String telefono) {
        return clientes.findFirstByTelefono(telefono.trim()).map(this::aResponse);
    }

    /** El DNI identifica a la persona: lo usa ms-solicitudes para reconocer a un cliente que ya está registrado. */
    @Transactional(readOnly = true)
    public Optional<ClienteResponse> buscarPorDni(String dni) {
        return clientes.findFirstByDni(dni.trim()).map(this::aResponse);
    }

    /** Evita duplicados (CUS2, flujo alternativo): 409 si ya existe un cliente con ese DNI o con ese teléfono.
     *  Primero se consulta (mensaje claro) y además las restricciones UNIQUE de la base de datos
     *  cubren el caso de dos peticiones simultáneas con el mismo DNI o teléfono. */
    @Transactional
    public ClienteResponse crear(ClienteRequest req) {
        String dni = vacioANulo(req.getDni());
        if (dni != null) {
            clientes.findFirstByDni(dni).ifPresent(o -> {
                throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_DNI_DUPLICADO + pista(o));
            });
        }
        clientes.findFirstByTelefono(req.getTelefono()).ifPresent(o -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_DUPLICADO + pista(o));
        });
        Cliente c = new Cliente();
        c.setNombre(req.getNombre());
        c.setTelefono(req.getTelefono());
        c.setDni(dni);
        c.setCorreo(vacioANulo(req.getCorreo()));
        c.setDireccion(vacioANulo(req.getDireccion()));
        c.setDistrito(vacioANulo(req.getDistrito()));
        try {
            return aResponse(clientes.saveAndFlush(c));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, esChoqueDeDni(e) ? MSG_DNI_DUPLICADO : MSG_DUPLICADO);
        }
    }

    /** ¿La base de datos rechazó el INSERT por la restricción UNIQUE del DNI (y no por la del teléfono)? */
    static boolean esChoqueDeDni(DataIntegrityViolationException e) {
        Throwable causa = e.getMostSpecificCause();
        String texto = causa == null ? e.getMessage() : causa.getMessage();
        return texto != null && texto.toLowerCase().contains("uk_cliente_dni");
    }

    private static String vacioANulo(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private ClienteResponse aResponse(Cliente c) {
        return new ClienteResponse(c.getId(), c.getNombre(), c.getTelefono(), c.getCorreo(),
                c.getDireccion(), c.getDistrito(), c.getDni(), c.isArchivado());
    }
}