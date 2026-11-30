package pe.sgp.clientes.dto;

/** dni es null para los clientes que no lo tienen (los anteriores a este campo y las empresas). */
public record ClienteResponse(Long id, String nombre, String telefono, String correo,
                              String direccion, String distrito, String dni) {
}