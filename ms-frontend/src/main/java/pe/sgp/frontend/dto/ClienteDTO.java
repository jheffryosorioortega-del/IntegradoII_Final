package pe.sgp.frontend.dto;

/** dni es null en los clientes anteriores a este dato y en las empresas. */
public record ClienteDTO(Long id, String nombre, String telefono, String correo,
                         String direccion, String distrito, String dni) {

    /** Sin DNI (clientes anteriores a este dato, empresas y pruebas que arman un cliente a mano). */
    public ClienteDTO(Long id, String nombre, String telefono, String correo, String direccion, String distrito) {
        this(id, nombre, telefono, correo, direccion, distrito, null);
    }
}
