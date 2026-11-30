package pe.sgp.cotizaciones.dto;

import pe.sgp.cotizaciones.model.TipoItem;

import java.math.BigDecimal;

public record ItemResponse(int orden, TipoItem tipo, String descripcion, BigDecimal cantidad, String unidad,
                           BigDecimal precioUnitario, BigDecimal subtotal) {
}
