package pe.sgp.frontend.util;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.regex.Pattern;

/** Arma el enlace que se le envía al cliente y el botón de WhatsApp. Es lógica pura (sin Spring) para poder
 *  probarla sola. WhatsApp no necesita ninguna cuenta ni API: el enlace wa.me abre el chat con el mensaje listo
 *  y la persona del equipo solo pulsa "enviar". */
public final class EnlacesCotizacion {

    /** Celular peruano de 9 dígitos que empieza con 9. Los fijos no tienen WhatsApp, así que no se arma enlace. */
    private static final Pattern CELULAR = Pattern.compile("^9\\d{8}$");

    private EnlacesCotizacion() { }

    /** URL que abre el cliente: dirección pública + /cotizacion/ + código secreto (nunca el número COT-...). */
    public static String enlacePublico(String urlBase, String token) {
        String base = urlBase == null ? "" : urlBase.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/cotizacion/" + token;
    }

    /** Texto que viaja precargado en el chat de WhatsApp. */
    public static String mensaje(String clienteNombre, String numero, BigDecimal total,
                                 LocalDateTime vence, String enlace, Formateador f) {
        StringBuilder sb = new StringBuilder();
        sb.append("Hola ").append(clienteNombre == null || clienteNombre.isBlank() ? "" : clienteNombre.trim())
          .append(", le enviamos la cotización ").append(numero)
          .append(" de Servicios Generales Polanco por ").append(f.soles(total)).append(" (IGV incluido).");
        if (vence != null) sb.append(" Está vigente hasta el ").append(f.fecha(vence)).append(".");
        sb.append("\n\nPuede revisarla aquí:\n").append(enlace);
        return sb.toString();
    }

    /** https://wa.me/51987654321?text=... ; vacío si el teléfono no es un celular válido. */
    public static Optional<String> whatsapp(String telefono, String mensaje) {
        if (telefono == null || !CELULAR.matcher(telefono).matches()) return Optional.empty();
        // URLEncoder usa "+" para el espacio; en una URL de WhatsApp debe ir como %20.
        String texto = URLEncoder.encode(mensaje == null ? "" : mensaje, StandardCharsets.UTF_8).replace("+", "%20");
        return Optional.of("https://wa.me/51" + telefono + "?text=" + texto);
    }

    /** Lo mínimo que necesita este armador para dar formato (lo implementa Formato). */
    public interface Formateador {
        String soles(BigDecimal v);
        String fecha(LocalDateTime f);
    }
}
