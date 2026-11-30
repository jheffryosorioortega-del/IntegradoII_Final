package pe.sgp.cotizaciones.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import pe.sgp.cotizaciones.dto.*;
import pe.sgp.cotizaciones.model.EstadoCotizacion;
import pe.sgp.cotizaciones.service.CotizacionService;

import java.util.List;

/** API REST de ms-cotizaciones. La consume ms-frontend, siempre a través del Gateway. */
@RestController
@RequestMapping("/api/cotizaciones")
public class CotizacionController {

    private final CotizacionService servicio;

    public CotizacionController(CotizacionService servicio) {
        this.servicio = servicio;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CotizacionResponse crear(@Valid @RequestBody CotizacionRequest request) {
        return servicio.crear(request);
    }

    @GetMapping
    public List<CotizacionResponse> listar(@RequestParam(required = false) Long solicitudId,
                                           @RequestParam(required = false) EstadoCotizacion estado,
                                           @RequestParam(defaultValue = "false") boolean incluirReemplazadas) {
        return servicio.listar(solicitudId, estado, incluirReemplazadas);
    }

    /** Vista pública (la que abre el cliente con el enlace). Solo devuelve lo que el cliente debe ver. */
    @GetMapping("/publica/{token}")
    public PublicoResponse publica(@PathVariable String token) {
        return servicio.publica(token);
    }

    @GetMapping("/{id}")
    public CotizacionResponse obtener(@PathVariable Long id) {
        return servicio.obtener(id);
    }

    @GetMapping("/{id}/versiones")
    public List<CotizacionResponse> versiones(@PathVariable Long id) {
        return servicio.versiones(id);
    }

    @PutMapping("/{id}")
    public CotizacionResponse editar(@PathVariable Long id, @Valid @RequestBody CotizacionRequest request) {
        return servicio.editar(id, request);
    }

    @PostMapping("/{id}/enviar")
    public CotizacionResponse enviar(@PathVariable Long id, @Valid @RequestBody EnvioRequest request) {
        return servicio.enviar(id, request.getCanal());
    }

    @PostMapping("/{id}/aprobar")
    public CotizacionResponse aprobar(@PathVariable Long id) {
        return servicio.aprobar(id);
    }

    @PostMapping("/{id}/rechazar")
    public CotizacionResponse rechazar(@PathVariable Long id, @Valid @RequestBody(required = false) RechazoRequest request) {
        return servicio.rechazar(id, request == null ? null : request.getMotivo());
    }

    @PostMapping("/{id}/nueva-version")
    @ResponseStatus(HttpStatus.CREATED)
    public CotizacionResponse nuevaVersion(@PathVariable Long id) {
        return servicio.nuevaVersion(id);
    }

    @PostMapping("/{id}/sincronizar")
    public CotizacionResponse sincronizar(@PathVariable Long id) {
        return servicio.sincronizar(id);
    }
}
