package pe.sgp.cotizaciones.dto;

import pe.sgp.cotizaciones.model.CanalEnvio;
import pe.sgp.cotizaciones.model.EstadoCotizacion;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Vista completa para el personal de SGP (incluye el enlace público y los datos del cliente).
 *  "estado" es el estado EFECTIVO: una cotización enviada cuyo plazo ya pasó se informa como VENCIDA.
 *  Los precios incluyen IGV; baseImponible e igv son el desglose informativo del total. */
public record CotizacionResponse(
        Long id, String codigo, int numeroVersion, String numero,
        Long solicitudId, String solicitudCodigo, String clienteNombre, String clienteTelefono,
        EstadoCotizacion estado, EstadoCotizacion estadoAlmacenado,
        String alcance, String exclusiones, String condiciones, String formaPago,
        int adelantoPorcentaje, BigDecimal adelantoMonto,
        List<ItemResponse> items,
        BigDecimal subtotalMateriales, BigDecimal subtotalManoObra, BigDecimal total,
        BigDecimal baseImponible, BigDecimal igv,
        LocalDateTime fechaCreacion, LocalDateTime fechaEnvio, LocalDateTime fechaVencimiento, LocalDateTime fechaDecision,
        CanalEnvio canalEnvio, String tokenPublico, String motivoRechazo,
        boolean syncPendiente, Long minutosRestantes) {
}
