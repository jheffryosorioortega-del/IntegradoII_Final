package pe.sgp.cotizaciones.calculo;

import pe.sgp.cotizaciones.model.TipoItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Cálculo de montos de una cotización. Clase "pura": no usa base de datos ni Spring, por eso se prueba
 *  fácilmente (ver CalculadoraMontosTest).
 *
 *  Reglas:
 *   - Todo el dinero se maneja con BigDecimal (decimal exacto). Nunca double: 0.1 + 0.2 no da 0.3 en binario.
 *   - Los precios YA INCLUYEN el IGV (18 %): el total es la suma directa de las líneas.
 *   - El desglose (base imponible e IGV) se calcula hacia atrás a partir del total, y el IGV se obtiene por
 *     resta, de modo que base + IGV siempre da exactamente el total, al céntimo.
 *   - El redondeo es HALF_UP a 2 decimales (el habitual en facturación). */
public final class CalculadoraMontos {

    private CalculadoraMontos() { }

    private static final int DECIMALES = 2;
    private static final RoundingMode REDONDEO = RoundingMode.HALF_UP;
    /** 1 + tasa del IGV (18 %). */
    private static final BigDecimal FACTOR_IGV = new BigDecimal("1.18");
    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    public record Linea(TipoItem tipo, BigDecimal cantidad, BigDecimal precioUnitario) { }

    public record Desglose(BigDecimal subtotalMateriales, BigDecimal subtotalManoObra, BigDecimal total,
                           BigDecimal baseImponible, BigDecimal igv) { }

    /** cantidad × precio, redondeado a 2 decimales. */
    public static BigDecimal subtotalLinea(BigDecimal cantidad, BigDecimal precioUnitario) {
        return cantidad.multiply(precioUnitario).setScale(DECIMALES, REDONDEO);
    }

    public static Desglose calcular(List<Linea> lineas) {
        if (lineas == null || lineas.isEmpty()) {
            throw new IllegalArgumentException("Una cotización necesita al menos un ítem.");
        }
        BigDecimal materiales = BigDecimal.ZERO.setScale(DECIMALES);
        BigDecimal manoObra = BigDecimal.ZERO.setScale(DECIMALES);
        for (Linea l : lineas) {
            BigDecimal sub = subtotalLinea(l.cantidad(), l.precioUnitario());
            if (l.tipo() == TipoItem.MATERIAL) materiales = materiales.add(sub);
            else manoObra = manoObra.add(sub);
        }
        BigDecimal total = materiales.add(manoObra);
        BigDecimal base = baseImponible(total);
        return new Desglose(materiales, manoObra, total, base, total.subtract(base));
    }

    /** Valor de venta sin IGV: total ÷ 1,18, redondeado a 2 decimales. */
    public static BigDecimal baseImponible(BigDecimal total) {
        return total.divide(FACTOR_IGV, DECIMALES, REDONDEO);
    }

    /** Monto del adelanto: total × porcentaje ÷ 100, redondeado a 2 decimales. */
    public static BigDecimal adelanto(BigDecimal total, int porcentaje) {
        return total.multiply(BigDecimal.valueOf(porcentaje)).divide(CIEN, DECIMALES, REDONDEO);
    }
}
