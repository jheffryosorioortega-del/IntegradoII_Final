package pe.sgp.frontend.dto;

import jakarta.validation.constraints.*;
import pe.sgp.frontend.model.TipoItem;
import pe.sgp.frontend.validation.Reglas;

import java.math.BigDecimal;

/** Una fila del detalle de la cotización en el formulario. Mismas reglas que en ms-cotizaciones
 *  (allí está la validación que cuenta). El subtotal no se envía: lo calcula siempre el servidor. */
public class ItemForm {

    @NotNull(message = "Elige si es material o servicio")
    private TipoItem tipo = TipoItem.MATERIAL;

    @NotBlank(message = "Describe el ítem")
    @Pattern(regexp = Reglas.DESCRIPCION_ITEM, message = Reglas.MSG_DESCRIPCION_ITEM)
    private String descripcion;

    /** Obligatoria para un MATERIAL (lo comprueba ms-cotizaciones); un SERVICIO no lleva cantidad, solo un monto. */
    @DecimalMin(value = "0.01", message = "La cantidad debe ser mayor que cero")
    @DecimalMax(value = "99999.99", message = "La cantidad es demasiado grande")
    @Digits(integer = 5, fraction = 2, message = "La cantidad admite hasta 2 decimales")
    private BigDecimal cantidad;

    /** Obligatoria para un MATERIAL; un SERVICIO siempre usa «serv». */
    @Pattern(regexp = Reglas.UNIDAD, message = Reglas.MSG_UNIDAD)
    private String unidad;

    /** Precio por unidad si es material; MONTO TOTAL si es servicio. */
    @NotNull(message = "Indica el precio unitario (o el monto, si es un servicio)")
    @DecimalMin(value = "0.00", message = "El precio no puede ser negativo")
    @DecimalMax(value = "9999999.99", message = "El precio es demasiado grande")
    @Digits(integer = 7, fraction = 2, message = "El precio admite hasta 2 decimales")
    private BigDecimal precioUnitario;

    public TipoItem getTipo() { return tipo; }
    public void setTipo(TipoItem tipo) { this.tipo = tipo; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = Reglas.limpiar(descripcion); }
    public BigDecimal getCantidad() { return cantidad; }
    public void setCantidad(BigDecimal cantidad) { this.cantidad = cantidad; }
    public String getUnidad() { return unidad; }
    public void setUnidad(String unidad) {
        String u = Reglas.limpiar(unidad);
        this.unidad = u == null || u.isEmpty() ? null : u;
    }
    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(BigDecimal precioUnitario) { this.precioUnitario = precioUnitario; }
}
