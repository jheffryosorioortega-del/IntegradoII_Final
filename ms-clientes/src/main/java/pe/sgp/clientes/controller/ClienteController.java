package pe.sgp.clientes.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.sgp.clientes.dto.ClienteRequest;
import pe.sgp.clientes.dto.ClienteResponse;
import pe.sgp.clientes.service.ClienteService;

import java.util.List;

/** API REST de ms-clientes. La consumen ms-frontend (panel de clientes) y
 *  ms-solicitudes (para reutilizar o crear un cliente al registrar una solicitud). */
@RestController
@RequestMapping("/api/clientes")
public class ClienteController {

    private final ClienteService clienteService;

    public ClienteController(ClienteService clienteService) {
        this.clienteService = clienteService;
    }

    /** Por defecto solo los clientes activos; con ?archivados=true, solo los archivados. */
    @GetMapping
    public List<ClienteResponse> listar(@RequestParam(defaultValue = "false") boolean archivados) {
        return clienteService.listar(archivados);
    }

    /** Busca por teléfono o por DNI (uno de los dos). 404 si no hay nadie con ese dato; 400 si no se manda ninguno. */
    @GetMapping("/buscar")
    public ResponseEntity<ClienteResponse> buscar(@RequestParam(required = false) String telefono,
                                                  @RequestParam(required = false) String dni) {
        boolean hayDni = dni != null && !dni.isBlank();
        boolean hayTelefono = telefono != null && !telefono.isBlank();
        if (!hayDni && !hayTelefono) {
            return ResponseEntity.badRequest().build();
        }
        return (hayDni ? clienteService.buscarPorDni(dni) : clienteService.buscarPorTelefono(telefono))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}")
    public ClienteResponse obtener(@PathVariable Long id) {
        return clienteService.obtener(id);
    }

    @PutMapping("/{id}")
    public ClienteResponse editar(@PathVariable Long id, @Valid @RequestBody ClienteRequest request) {
        return clienteService.editar(id, request);
    }

    /** Solo si el cliente no tiene solicitudes (409 en otro caso). Lo permite únicamente el Administrador (regla del Gateway). */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminar(@PathVariable Long id) {
        clienteService.eliminar(id);
    }

    /** Archivar: deja de salir en la lista, conserva el historial. Administrador y Coordinador (se puede deshacer). */
    @PutMapping("/{id}/archivar")
    public ClienteResponse archivar(@PathVariable Long id) {
        return clienteService.archivar(id);
    }

    @PutMapping("/{id}/restaurar")
    public ClienteResponse restaurar(@PathVariable Long id) {
        return clienteService.restaurar(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClienteResponse crear(@Valid @RequestBody ClienteRequest request) {
        return clienteService.crear(request);
    }
}
