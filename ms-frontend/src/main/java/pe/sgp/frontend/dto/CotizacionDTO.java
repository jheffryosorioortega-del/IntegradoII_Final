package pe.sgp.frontend.dto;

import pe.sgp.frontend.model.CanalEnvio;
import pe.sgp.frontend.model.EstadoCotizacion;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Forma del JSON que devuelve ms-cotizaciones para el personal de SGP. "estado" es el estado efectivo
 *  (una cotización enviada cuyo plazo ya pasó llega como VENCIDA). Los precios incluyen IGV. */
public record CotizacionDTO(
        Long id, String codigo, int numeroVersion, String numero,
        Long solicitudId, String solicitudCodigo, String clienteNombre, String clienteTelefono,
        EstadoCotizacion estado, EstadoCotizacion estadoAlmacenado,
        String alcance, String exclusiones, String condiciones, String formaPago,
        int adelantoPorcentaje, BigDecimal adelantoMonto,
        List<ItemCotizacionDTO> items,
        BigDecimal subtotalMateriales, BigDecimal subtotalManoObra, BigDecimal total,
        BigDecimal baseImponible, BigDecimal igv,
        LocalDateTime fechaCreacion, LocalDateTime fechaEnvio, LocalDateTime fechaVencimiento, LocalDateTime fechaDecision,
        CanalEnvio canalEnvio, String tokenPublico, String motivoRechazo,
        boolean syncPendiente, Long minutosRestantes) {

    /** Se puede editar solo mientras es borrador. */
    public boolean esEditable() { return estado == EstadoCotizacion.BORRADOR; }

    /** El cliente todavía puede aceptarla: fue enviada y no venció. */
    public boolean esVigente() { return estado == EstadoCotizacion.ENVIADA; }

    /** Se puede crear una versión nueva cuando la actual ya salió y no fue aprobada. */
    public boolean admiteNuevaVersion() {
        return estado == EstadoCotizacion.ENVIADA || estado == EstadoCotizacion.RECHAZADA
                || estado == EstadoCotizacion.VENCIDA;
    }
}
