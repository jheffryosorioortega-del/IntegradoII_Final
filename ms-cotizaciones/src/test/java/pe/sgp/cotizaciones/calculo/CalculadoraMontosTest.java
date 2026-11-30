package pe.sgp.cotizaciones.calculo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.sgp.cotizaciones.calculo.CalculadoraMontos.Desglose;
import pe.sgp.cotizaciones.calculo.CalculadoraMontos.Linea;
import pe.sgp.cotizaciones.model.TipoItem;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CalculadoraMontosTest {

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test
    @DisplayName("El subtotal de una línea es cantidad × precio, redondeado a 2 decimales (HALF_UP)")
    void subtotalDeLinea() {
        assertThat(CalculadoraMontos.subtotalLinea(bd("2"), bd("50.00"))).isEqualByComparingTo("100.00");
        // 2.5 × 19.99 = 49.975 -> se redondea hacia arriba
        assertThat(CalculadoraMontos.subtotalLinea(bd("2.5"), bd("19.99"))).isEqualByComparingTo("49.98");
        assertThat(CalculadoraMontos.subtotalLinea(bd("2.5"), bd("19.99")).scale()).isEqualTo(2);
    }

    @Test
    @DisplayName("Usa decimal exacto: 3 × 0.10 da exactamente 0.30 (con double daría 0.30000000000000004)")
    void decimalExacto() {
        assertThat(CalculadoraMontos.subtotalLinea(bd("3"), bd("0.10"))).isEqualByComparingTo("0.30");
        assertThat(0.1 * 3).isNotEqualTo(0.3); // la razón de no usar double
    }

    @Test
    @DisplayName("Separa materiales y mano de obra, y el total es la suma directa (los precios ya incluyen IGV)")
    void totalesPorTipo() {
        Desglose d = CalculadoraMontos.calcular(List.of(
                new Linea(TipoItem.MATERIAL, bd("2"), bd("50.00")),
                new Linea(TipoItem.MATERIAL, bd("1"), bd("30.50")),
                new Linea(TipoItem.MANO_DE_OBRA, bd("1"), bd("200.00"))));
        assertThat(d.subtotalMateriales()).isEqualByComparingTo("130.50");
        assertThat(d.subtotalManoObra()).isEqualByComparingTo("200.00");
        assertThat(d.total()).isEqualByComparingTo("330.50");
    }

    @Test
    @DisplayName("Desglose del IGV: base = total ÷ 1,18 y igv = total − base")
    void desgloseIgv() {
        Desglose d = CalculadoraMontos.calcular(List.of(
                new Linea(TipoItem.MATERIAL, bd("2"), bd("50.00")),
                new Linea(TipoItem.MANO_DE_OBRA, bd("1"), bd("200.00"))));
        assertThat(d.total()).isEqualByComparingTo("300.00");
        assertThat(d.baseImponible()).isEqualByComparingTo("254.24");   // 300 / 1.18 = 254.2372...
        assertThat(d.igv()).isEqualByComparingTo("45.76");
    }

    @Test
    @DisplayName("Base + IGV siempre da exactamente el total, para cualquier monto (sin descuadres de un céntimo)")
    void baseMasIgvCuadraSiempre() {
        for (int centimos = 1; centimos <= 200_000; centimos += 7) {
            BigDecimal total = BigDecimal.valueOf(centimos, 2);
            Desglose d = CalculadoraMontos.calcular(List.of(new Linea(TipoItem.MATERIAL, BigDecimal.ONE, total)));
            assertThat(d.baseImponible().add(d.igv()))
                    .as("total %s", total).isEqualByComparingTo(total);
            assertThat(d.igv().signum()).isGreaterThanOrEqualTo(0);
        }
    }

    @Test
    @DisplayName("Sin ítems no se puede calcular")
    void sinItems() {
        assertThatThrownBy(() -> CalculadoraMontos.calcular(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CalculadoraMontos.calcular(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("El adelanto es el porcentaje del total, redondeado a 2 decimales")
    void adelanto() {
        assertThat(CalculadoraMontos.adelanto(bd("1000.00"), 50)).isEqualByComparingTo("500.00");
        assertThat(CalculadoraMontos.adelanto(bd("333.33"), 30)).isEqualByComparingTo("100.00"); // 99.999
        assertThat(CalculadoraMontos.adelanto(bd("1000.00"), 0)).isEqualByComparingTo("0.00");
        assertThat(CalculadoraMontos.adelanto(bd("1000.00"), 100)).isEqualByComparingTo("1000.00");
    }
}
