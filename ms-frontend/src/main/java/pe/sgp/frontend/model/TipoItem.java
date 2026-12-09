package pe.sgp.frontend.model;

public enum TipoItem {
    MATERIAL("Material"),
    MANO_DE_OBRA("Servicio");

    private final String etiqueta;

    TipoItem(String etiqueta) { this.etiqueta = etiqueta; }

    public String getEtiqueta() { return etiqueta; }
}
