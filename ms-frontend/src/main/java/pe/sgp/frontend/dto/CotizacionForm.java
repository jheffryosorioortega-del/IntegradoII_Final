package pe.sgp.frontend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import pe.sgp.frontend.validation.Reglas;

import java.util.ArrayList;
import java.util.List;

/** Formulario de cotización (crear y editar). Misma forma que el JSON que espera ms-cotizaciones,
 *  por eso se envía tal cual. */
public class CotizacionForm {

    private Long solicitudId;

    @NotBlank(message = "Describe el alcance del trabajo")
    @Size(min = 10, max = 1000, message = "El alcance debe tener entre 10 y 1000 caracteres")
    @Pattern(regexp = Reglas.DESCRIPCION, message = Reglas.MSG_DESCRIPCION)
    private String alcance;

    @Size(max = 600, message = "Las exclusiones no pueden superar 600 caracteres")
    @Pattern(regexp = Reglas.DESCRIPCION, message = Reglas.MSG_DESCRIPCION)
    private String exclusiones;

    @Size(max = 600, message = "Las condiciones no pueden superar 600 caracteres")
    @Pattern(regexp = Reglas.DESCRIPCION, message = Reglas.MSG_DESCRIPCION)
    private String condiciones;

    @Size(max = 200, message = "La forma de pago no puede superar 200 caracteres")
    @Pattern(regexp = Reglas.DESCRIPCION, message = Reglas.MSG_DESCRIPCION)
    private String formaPago;

    @NotNull(message = "Indica el porcentaje de adelanto")
    @Min(value = 0, message = "El adelanto no puede ser negativo")
    @Max(value = 100, message = "El adelanto no puede superar 100 %")
    private Integer adelantoPorcentaje = 50;

    @NotEmpty(message = "Agrega al menos un ítem")
    @Size(max = 50, message = "Una cotización admite hasta 50 ítems")
    @Valid
    private List<ItemForm> items = new ArrayList<>();

    public Long getSolicitudId() { return solicitudId; }
    public void setSolicitudId(Long solicitudId) { this.solicitudId = solicitudId; }
    public String getAlcance() { return alcance; }
    public void setAlcance(String alcance) { this.alcance = Reglas.limpiar(alcance); }
    public String getExclusiones() { return exclusiones; }
    public void setExclusiones(String exclusiones) { this.exclusiones = Reglas.limpiar(exclusiones); }
    public String getCondiciones() { return condiciones; }
    public void setCondiciones(String condiciones) { this.condiciones = Reglas.limpiar(condiciones); }
    public String getFormaPago() { return formaPago; }
    public void setFormaPago(String formaPago) { this.formaPago = Reglas.limpiar(formaPago); }
    public Integer getAdelantoPorcentaje() { return adelantoPorcentaje; }
    public void setAdelantoPorcentaje(Integer adelantoPorcentaje) { this.adelantoPorcentaje = adelantoPorcentaje; }
    public List<ItemForm> getItems() { return items; }
    public void setItems(List<ItemForm> items) { this.items = items == null ? new ArrayList<>() : items; }
}
