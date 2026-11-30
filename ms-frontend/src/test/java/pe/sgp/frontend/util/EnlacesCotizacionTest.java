package pe.sgp.frontend.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class EnlacesCotizacionTest {

    private final Formato fmt = new Formato();

    @Test
    @DisplayName("El enlace público usa la dirección base y el código secreto, sin dobles barras")
    void enlacePublico() {
        assertThat(EnlacesCotizacion.enlacePublico("http://localhost:8090", "abc")).isEqualTo("http://localhost:8090/cotizacion/abc");
        assertThat(EnlacesCotizacion.enlacePublico("https://sgp.pe/", "abc")).isEqualTo("https://sgp.pe/cotizacion/abc");
        assertThat(EnlacesCotizacion.enlacePublico(" https://sgp.pe// ", "abc")).isEqualTo("https://sgp.pe/cotizacion/abc");
    }

    @Test
    @DisplayName("WhatsApp: solo se arma el enlace con un celular de 9 dígitos que empieza con 9 (se antepone +51)")
    void whatsappSoloCelulares() {
        assertThat(EnlacesCotizacion.whatsapp("987654321", "Hola")).hasValueSatisfying(u -> assertThat(u).startsWith("https://wa.me/51987654321?text="));
        for (String no : new String[]{null, "", "12345678", "887654321", "9876543210", "98765432", "+51987654321", "987 654 321", "abc654321"}) {
            assertThat(EnlacesCotizacion.whatsapp(no, "Hola")).as("teléfono '%s'", no).isEmpty();
        }
    }

    @Test
    @DisplayName("WhatsApp: el mensaje viaja codificado (tildes, saltos de línea, &, #, ?) y se recupera idéntico")
    void whatsappCodificaElMensaje() {
        String mensaje = "Hola María, cotización COT-000001-V1 por S/ 1,234.50 (IGV incluido) & más? #1\n\nVéala aquí:\nhttp://localhost:8090/cotizacion/abc_DEF-123";
        String url = EnlacesCotizacion.whatsapp("987654321", mensaje).orElseThrow();

        assertThat(url).doesNotContain(" ").doesNotContain("\n").doesNotContain("+");
        URI uri = URI.create(url);                                   // es una URL válida
        assertThat(uri.getRawQuery()).startsWith("text=");
        String devuelto = URLDecoder.decode(uri.getRawQuery().substring("text=".length()), StandardCharsets.UTF_8);
        assertThat(devuelto).isEqualTo(mensaje);
        // un "&" o "#" sin codificar cortaría el mensaje: no deben aparecer crudos
        assertThat(uri.getRawQuery().substring(5)).doesNotContain("&").doesNotContain("#");
    }

    @Test
    @DisplayName("El mensaje al cliente incluye número, total con IGV, vigencia y el enlace al final")
    void mensajeAlCliente() {
        String enlace = "http://localhost:8090/cotizacion/abc";
        String m = EnlacesCotizacion.mensaje("María Quispe", "COT-000007-V2", new BigDecimal("600.00"),
                LocalDateTime.of(2026, 12, 4, 10, 0), enlace, fmt);
        assertThat(m).contains("Hola María Quispe").contains("COT-000007-V2").contains("S/ 600.00")
                .contains("IGV incluido").contains("04/12/2026 10:00").endsWith(enlace);
    }

    @Test
    @DisplayName("El mensaje funciona aunque falten el nombre o la fecha de vencimiento")
    void mensajeSinDatosOpcionales() {
        String m = EnlacesCotizacion.mensaje(null, "COT-000001-V1", new BigDecimal("10"), null, "http://x/cotizacion/a", fmt);
        assertThat(m).startsWith("Hola ,").doesNotContain("null").doesNotContain("vigente hasta");
    }
}
