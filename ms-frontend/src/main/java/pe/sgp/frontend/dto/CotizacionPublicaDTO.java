package pe.sgp.frontend.dto;

import pe.sgp.frontend.model.EstadoCotizacion;
import pe.sgp.frontend.model.TipoItem;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Lo que ve el CLIENTE al abrir su enlace. No incluye teléfono, identificadores internos ni el enlace mismo. */
public record CotizacionPublicaDTO(
        String numero, EstadoCotizacion estado, String clienteNombre, String solicitudCodigo,
        String alcance, String exclusiones, String condiciones, String formaPago,
        int adelantoPorcentaje, BigDecimal adelantoMonto,
        List<Item> items,
        BigDecimal subtotalMateriales, BigDecimal subtotalManoObra, BigDecimal total,
        BigDecimal baseImponible, BigDecimal igv,
        LocalDateTime fechaEnvio, LocalDateTime fechaVencimiento, LocalDateTime fechaDecision,
        Long minutosRestantes) {

    public record Item(int orden, TipoItem tipo, String descripcion, BigDecimal cantidad, String unidad,
                       BigDecimal precioUnitario, BigDecimal subtotal) { }
}
