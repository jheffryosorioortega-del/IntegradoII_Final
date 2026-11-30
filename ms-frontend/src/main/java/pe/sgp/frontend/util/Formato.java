package pe.sgp.frontend.util;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Formato de montos, fechas y plazos para las pantallas. Se usa en las plantillas como ${@fmt.soles(x)}. */
@Component("fmt")
public class Formato implements EnlacesCotizacion.Formateador {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** 1234.5 -> "1,234.50" (siempre con 2 decimales). */
    public String monto(BigDecimal v) {
        if (v == null) return "—";
        NumberFormat nf = NumberFormat.getInstance(Locale.US);   // un formato nuevo por llamada: no es seguro entre hilos
        nf.setMinimumFractionDigits(2);
        nf.setMaximumFractionDigits(2);
        nf.setRoundingMode(RoundingMode.HALF_UP);
        return nf.format(v);
    }

    @Override
    public String soles(BigDecimal v) {
        return v == null ? "—" : "S/ " + monto(v);
    }

    /** Cantidad sin ceros de más: 2.00 -> "2", 2.50 -> "2.5". */
    public String cantidad(BigDecimal v) {
        if (v == null) return "";
        BigDecimal s = v.stripTrailingZeros();
        return (s.scale() < 0 ? s.setScale(0) : s).toPlainString();
    }

    @Override
    public String fecha(LocalDateTime f) {
        return f == null ? "—" : FECHA.format(f);
    }

    /** 3900 -> "2 d 17 h 0 min"; menos de una hora -> "45 min"; null o 0 -> "Vencida". */
    public String plazo(Long minutos) {
        if (minutos == null || minutos <= 0) return "Vencida";
        long d = minutos / 1440, h = (minutos % 1440) / 60, m = minutos % 60;
        if (d > 0) return d + " d " + h + " h " + m + " min";
        if (h > 0) return h + " h " + m + " min";
        return m + " min";
    }
}
