package pe.sgp.frontend.dto;

import jakarta.validation.constraints.*;
import pe.sgp.frontend.model.TipoItem;
import pe.sgp.frontend.validation.Reglas;

import java.math.BigDecimal;

/** Una fila del detalle de la cotización en el formulario. Mismas reglas que en ms-cotizaciones
 *  (allí está la validación que cuenta). El subtotal no se envía: lo calcula siempre el servidor. */
public class ItemForm {

    @NotNull(message = "Elige si es material o mano de obra")
    private TipoItem tipo = TipoItem.MATERIAL;

    @NotBlank(message = "Describe el ítem")
    @Pattern(regexp = Reglas.DESCRIPCION_ITEM, message = Reglas.MSG_DESCRIPCION_ITEM)
    private String descripcion;

    @NotNull(message = "Indica la cantidad")
    @DecimalMin(value = "0.01", message = "La cantidad debe ser mayor que cero")
    @DecimalMax(value = "99999.99", message = "La cantidad es demasiado grande")
    @Digits(integer = 5, fraction = 2, message = "La cantidad admite hasta 2 decimales")
    private BigDecimal cantidad;

    @NotBlank(message = "Indica la unidad")
    @Pattern(regexp = Reglas.UNIDAD, message = Reglas.MSG_UNIDAD)
    private String unidad;

    @NotNull(message = "Indica el precio unitario")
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
    public void setUnidad(String unidad) { this.unidad = Reglas.limpiar(unidad); }
    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(BigDecimal precioUnitario) { this.precioUnitario = precioUnitario; }
}
