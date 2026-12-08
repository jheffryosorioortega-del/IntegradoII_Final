package pe.sgp.cotizaciones.model;

/** Materiales y servicios (mano de obra) siempre van separados (condición comercial de SGP).
 *  El valor técnico MANO_DE_OBRA se conserva (así se guardó siempre en la base de datos); en pantalla se muestra como «Servicio»:
 *  un servicio NO lleva cantidad ni precio unitario, solo un monto total (se guarda como 1 × monto, unidad «serv»). */
public enum TipoItem {
    MATERIAL("Material"),
    MANO_DE_OBRA("Servicio");

    private final String etiqueta;

    TipoItem(String etiqueta) { this.etiqueta = etiqueta; }

    public String getEtiqueta() { return etiqueta; }
}
