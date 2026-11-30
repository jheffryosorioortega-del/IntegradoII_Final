package pe.sgp.frontend.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class FormatoTest {

    private final Formato f = new Formato();

    @Test
    @DisplayName("Los montos llevan separador de miles y siempre 2 decimales")
    void montos() {
        assertThat(f.soles(new BigDecimal("1234.5"))).isEqualTo("S/ 1,234.50");
        assertThat(f.soles(new BigDecimal("0"))).isEqualTo("S/ 0.00");
        assertThat(f.soles(new BigDecimal("999999999.99"))).isEqualTo("S/ 999,999,999.99");
        assertThat(f.monto(new BigDecimal("12"))).isEqualTo("12.00");
        assertThat(f.soles(null)).isEqualTo("—");
    }

    @Test
    @DisplayName("La cantidad no muestra ceros de más")
    void cantidades() {
        assertThat(f.cantidad(new BigDecimal("2.00"))).isEqualTo("2");
        assertThat(f.cantidad(new BigDecimal("2.50"))).isEqualTo("2.5");
        assertThat(f.cantidad(new BigDecimal("100"))).isEqualTo("100");
        assertThat(f.cantidad(new BigDecimal("1E+2"))).isEqualTo("100");
        assertThat(f.cantidad(null)).isEmpty();
    }

    @Test
    @DisplayName("Fechas en formato peruano dd/MM/yyyy HH:mm")
    void fechas() {
        assertThat(f.fecha(LocalDateTime.of(2026, 12, 4, 9, 5))).isEqualTo("04/12/2026 09:05");
        assertThat(f.fecha(null)).isEqualTo("—");
    }

    @Test
    @DisplayName("El plazo restante se escribe en días, horas y minutos")
    void plazos() {
        assertThat(f.plazo(72 * 60L)).isEqualTo("3 d 0 h 0 min");
        assertThat(f.plazo(1500L)).isEqualTo("1 d 1 h 0 min");
        assertThat(f.plazo(125L)).isEqualTo("2 h 5 min");
        assertThat(f.plazo(45L)).isEqualTo("45 min");
        assertThat(f.plazo(0L)).isEqualTo("Vencida");
        assertThat(f.plazo(null)).isEqualTo("Vencida");
    }
}
