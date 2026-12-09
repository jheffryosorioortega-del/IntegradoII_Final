package pe.sgp.clientes.dto;

/** dni es null para los clientes que no lo tienen (los anteriores a ese campo y las empresas).
 *  archivado: el cliente no sale en la lista del panel, pero conserva su historial y se puede restaurar. */
public record ClienteResponse(Long id, String nombre, String telefono, String correo,
                              String direccion, String distrito, String dni, boolean archivado) {

    /** Cliente activo (lo que devolvía esta API antes de poder archivar). */
    public ClienteResponse(Long id, String nombre, String telefono, String correo,
                           String direccion, String distrito, String dni) {
        this(id, nombre, telefono, correo, direccion, distrito, dni, false);
    }
}
