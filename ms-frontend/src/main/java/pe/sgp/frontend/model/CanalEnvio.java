package pe.sgp.frontend.model;

/** Por dónde se le hace llegar la cotización al cliente. */
public enum CanalEnvio {
    WHATSAPP("WhatsApp", "bi-whatsapp"),
    ENLACE("Enlace", "bi-link-45deg"),
    PRESENCIAL("En persona", "bi-person-check");

    private final String etiqueta;
    private final String icono;

    CanalEnvio(String etiqueta, String icono) {
        this.etiqueta = etiqueta;
        this.icono = icono;
    }

    public String getEtiqueta() { return etiqueta; }
    public String getIcono() { return icono; }
}
