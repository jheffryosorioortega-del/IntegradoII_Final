package pe.sgp.cotizaciones.dto;

import jakarta.validation.constraints.*;
import pe.sgp.cotizaciones.model.TipoItem;
import pe.sgp.cotizaciones.validation.Reglas;

import java.math.BigDecimal;

/** Una línea del detalle que envía el Coordinador. El subtotal NO se recibe: lo calcula siempre el servidor. */
public class ItemRequest {

    @NotNull(message = "Elige si es material o mano de obra")
    private TipoItem tipo;

    @NotBlank(message = "Describe el ítem")
    @Pattern(regexp = Reglas.DESCRIPCION_ITEM, message = Reglas.MSG_DESCRIPCION_ITEM)
    private String descripcion;

    /** Obligatoria para un MATERIAL; un SERVICIO no la lleva (el servicio la comprueba). */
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
        this.unidad = u == null || u.isEmpty() ? null : u;   // vacío = no dada
    }
    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(BigDecimal precioUnitario) { this.precioUnitario = precioUnitario; }
}
