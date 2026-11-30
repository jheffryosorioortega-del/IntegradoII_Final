package pe.sgp.cotizaciones.model;

/** Ciclo de vida de una cotización.
 *
 *  BORRADOR -> ENVIADA -> APROBADA | RECHAZADA | VENCIDA
 *  Cualquier cambio de alcance crea una nueva versión y la anterior queda REEMPLAZADA.
 *
 *  VENCIDA no se guarda: se calcula al consultar (ENVIADA cuya fecha de vencimiento ya pasó). */
public enum EstadoCotizacion {
    BORRADOR("Borrador"),
    ENVIADA("Enviada"),
    APROBADA("Aprobada"),
    RECHAZADA("Rechazada"),
    VENCIDA("Vencida"),
    REEMPLAZADA("Reemplazada");

    private final String etiqueta;

    EstadoCotizacion(String etiqueta) { this.etiqueta = etiqueta; }

    public String getEtiqueta() { return etiqueta; }
}
