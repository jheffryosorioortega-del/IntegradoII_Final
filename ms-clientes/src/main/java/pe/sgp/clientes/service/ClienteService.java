package pe.sgp.clientes.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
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

    private final ClienteRepository clientes;

    public ClienteService(ClienteRepository clientes) {
        this.clientes = clientes;
    }

    @Transactional(readOnly = true)
    public List<ClienteResponse> listar() {
        return clientes.findAllByOrderByNombreAsc().stream().map(this::aResponse).toList();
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
        if (dni != null && clientes.findFirstByDni(dni).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_DNI_DUPLICADO);
        }
        if (clientes.findFirstByTelefono(req.getTelefono()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_DUPLICADO);
        }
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
                c.getDireccion(), c.getDistrito(), c.getDni());
    }
}