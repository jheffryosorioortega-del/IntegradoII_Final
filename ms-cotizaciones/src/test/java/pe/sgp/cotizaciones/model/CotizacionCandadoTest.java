package pe.sgp.cotizaciones.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** El "candado" solicitud_en_curso (columna UNIQUE) debe estar lleno solo mientras la cotización está en curso. */
class CotizacionCandadoTest {

    private static Cotizacion con(Long solicitudId, EstadoCotizacion estado) {
        Cotizacion c = new Cotizacion();
        c.setSolicitudId(solicitudId);
        c.setEstado(estado);
        return c;
    }

    @Test
    @DisplayName("Borrador, enviada y aprobada reservan la solicitud")
    void estadosEnCurso() {
        for (EstadoCotizacion e : new EstadoCotizacion[]{EstadoCotizacion.BORRADOR, EstadoCotizacion.ENVIADA, EstadoCotizacion.APROBADA}) {
            assertThat(con(7L, e).getSolicitudEnCurso()).as("estado %s", e).isEqualTo(7L);
        }
    }

    @Test
    @DisplayName("Rechazada, vencida y reemplazada liberan la solicitud")
    void estadosCerrados() {
        for (EstadoCotizacion e : new EstadoCotizacion[]{EstadoCotizacion.RECHAZADA, EstadoCotizacion.VENCIDA, EstadoCotizacion.REEMPLAZADA}) {
            assertThat(con(7L, e).getSolicitudEnCurso()).as("estado %s", e).isNull();
        }
    }

    @Test
    @DisplayName("Al cambiar de estado el candado se pone y se quita solo")
    void sigueAlEstado() {
        Cotizacion c = con(9L, EstadoCotizacion.BORRADOR);
        assertThat(c.getSolicitudEnCurso()).isEqualTo(9L);
        c.setEstado(EstadoCotizacion.ENVIADA);
        assertThat(c.getSolicitudEnCurso()).isEqualTo(9L);
        c.setEstado(EstadoCotizacion.REEMPLAZADA);
        assertThat(c.getSolicitudEnCurso()).isNull();
    }

    @Test
    @DisplayName("Una cotización nueva (borrador por defecto) reserva la solicitud en cuanto se le asigna")
    void nuevaCotizacion() {
        Cotizacion c = new Cotizacion();
        assertThat(c.getSolicitudEnCurso()).isNull();   // aún sin solicitud
        c.setSolicitudId(5L);
        assertThat(c.getSolicitudEnCurso()).isEqualTo(5L);
    }
}
