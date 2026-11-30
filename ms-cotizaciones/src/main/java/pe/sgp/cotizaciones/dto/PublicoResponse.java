package pe.sgp.cotizaciones.dto;

import pe.sgp.cotizaciones.model.EstadoCotizacion;
import pe.sgp.cotizaciones.model.TipoItem;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Lo que ve el CLIENTE al abrir el enlace: solo lo necesario. No incluye ids internos, teléfono, enlace ni
 *  datos de otras cotizaciones. */
public record PublicoResponse(
        String numero, EstadoCotizacion estado, String clienteNombre, String solicitudCodigo,
        String alcance, String exclusiones, String condiciones, String formaPago,
        int adelantoPorcentaje, BigDecimal adelantoMonto,
        List<ItemPublico> items,
        BigDecimal subtotalMateriales, BigDecimal subtotalManoObra, BigDecimal total,
        BigDecimal baseImponible, BigDecimal igv,
        LocalDateTime fechaEnvio, LocalDateTime fechaVencimiento, LocalDateTime fechaDecision,
        Long minutosRestantes) {

    public record ItemPublico(int orden, TipoItem tipo, String descripcion, BigDecimal cantidad, String unidad,
                              BigDecimal precioUnitario, BigDecimal subtotal) { }
}
