package pe.sgp.solicitudes.dto;

/** dni es null cuando la persona no lo dio (es opcional) o cuando es una empresa. */
public record ClienteCreateRequest(String nombre, String telefono, String correo,
                                   String direccion, String distrito, String dni) {
}