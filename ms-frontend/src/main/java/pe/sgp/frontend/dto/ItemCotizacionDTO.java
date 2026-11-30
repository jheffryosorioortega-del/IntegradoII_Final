package pe.sgp.frontend.dto;

import pe.sgp.frontend.model.TipoItem;

import java.math.BigDecimal;

/** Una línea del detalle, tal como la devuelve ms-cotizaciones (el subtotal ya viene calculado por el servidor). */
public record ItemCotizacionDTO(int orden, TipoItem tipo, String descripcion, BigDecimal cantidad, String unidad,
                                BigDecimal precioUnitario, BigDecimal subtotal) {
}
