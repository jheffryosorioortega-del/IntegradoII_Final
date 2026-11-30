package pe.sgp.cotizaciones.service;

/** Un dato no cumple una regla de negocio (por ejemplo, un total en cero). Se informa como HTTP 400, indicando el campo. */
public class DatoInvalidoException extends RuntimeException {

    private final String campo;

    public DatoInvalidoException(String campo, String mensaje) {
        super(mensaje);
        this.campo = campo;
    }

    public String getCampo() { return campo; }
}
