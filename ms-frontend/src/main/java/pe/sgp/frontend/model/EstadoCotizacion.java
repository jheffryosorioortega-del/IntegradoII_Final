package pe.sgp.frontend.model;

public enum EstadoCotizacion {
    BORRADOR("Borrador", "text-bg-secondary"),
    ENVIADA("Enviada", "text-bg-info"),
    APROBADA("Aprobada", "text-bg-success"),
    RECHAZADA("Rechazada", "text-bg-danger"),
    VENCIDA("Vencida", "text-bg-dark"),
    REEMPLAZADA("Reemplazada", "text-bg-light border");

    private final String etiqueta;
    /** Clase de Bootstrap (insignias sueltas). */
    private final String clase;

    EstadoCotizacion(String etiqueta, String clase) {
        this.etiqueta = etiqueta;
        this.clase = clase;
    }

    public String getEtiqueta() { return etiqueta; }
    public String getClase() { return clase; }

    /** Clase de la pastilla de color del panel (ver cotizaciones.css): co-borrador, co-enviada... */
    public String getCss() { return "co-" + name().toLowerCase(); }
}
