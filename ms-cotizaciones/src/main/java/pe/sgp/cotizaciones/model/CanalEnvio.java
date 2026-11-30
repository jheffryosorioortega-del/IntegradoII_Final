package pe.sgp.cotizaciones.model;

/** Por dónde se le hizo llegar la cotización al cliente (queda registrado para tener trazabilidad). */
public enum CanalEnvio {
    WHATSAPP("WhatsApp"),
    ENLACE("Enlace copiado"),
    PRESENCIAL("En persona");

    private final String etiqueta;

    CanalEnvio(String etiqueta) { this.etiqueta = etiqueta; }

    public String getEtiqueta() { return etiqueta; }
}
