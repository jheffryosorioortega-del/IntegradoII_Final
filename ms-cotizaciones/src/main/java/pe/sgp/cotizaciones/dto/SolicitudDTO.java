package pe.sgp.cotizaciones.dto;

/** Forma del JSON que devuelve ms-solicitudes (copia del contrato; no se comparte la clase Java entre proyectos).
 *  El estado se lee como texto para no depender del enum de ese servicio. */
public record SolicitudDTO(Long id, String codigo, String clienteNombre, String clienteTelefono, String estado) {
}
