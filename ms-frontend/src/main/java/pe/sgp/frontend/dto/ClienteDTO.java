package pe.sgp.frontend.dto;

/** dni es null en los clientes anteriores a este dato y en las empresas.
 *  archivado: no sale en la lista de clientes activos, pero conserva su historial y se puede restaurar. */
public record ClienteDTO(Long id, String nombre, String telefono, String correo,
                         String direccion, String distrito, String dni, boolean archivado) {

    /** Cliente activo (lo anterior a poder archivar; también las pruebas que arman un cliente a mano). */
    public ClienteDTO(Long id, String nombre, String telefono, String correo, String direccion, String distrito, String dni) {
        this(id, nombre, telefono, correo, direccion, distrito, dni, false);
    }

    /** Sin DNI (clientes anteriores a este dato, empresas y pruebas que arman un cliente a mano). */
    public ClienteDTO(Long id, String nombre, String telefono, String correo, String direccion, String distrito) {
        this(id, nombre, telefono, correo, direccion, distrito, null, false);
    }
}
