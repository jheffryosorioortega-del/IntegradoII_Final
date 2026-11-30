package pe.sgp.cotizaciones.model;

/** Materiales y mano de obra siempre van separados (condición comercial de SGP). */
public enum TipoItem {
    MATERIAL("Material"),
    MANO_DE_OBRA("Mano de obra");

    private final String etiqueta;

    TipoItem(String etiqueta) { this.etiqueta = etiqueta; }

    public String getEtiqueta() { return etiqueta; }
}
