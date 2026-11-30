package pe.sgp.cotizaciones.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TokenPublicoTest {

    @Test
    @DisplayName("El enlace público tiene 43 caracteres seguros para URL (256 bits)")
    void formato() {
        String t = TokenPublico.generar();
        assertThat(t).hasSize(43).matches("[A-Za-z0-9_-]{43}");
        assertThat(TokenPublico.tieneFormatoValido(t)).isTrue();
    }

    @Test
    @DisplayName("Los códigos no se repiten (10 000 generados, ninguno igual)")
    void sinRepetidos() {
        Set<String> vistos = new HashSet<>();
        for (int i = 0; i < 10_000; i++) vistos.add(TokenPublico.generar());
        assertThat(vistos).hasSize(10_000);
    }

    @Test
    @DisplayName("Códigos con forma inválida se descartan (el número COT-000123 no es un enlace válido)")
    void formatosInvalidos() {
        assertThat(TokenPublico.tieneFormatoValido(null)).isFalse();
        assertThat(TokenPublico.tieneFormatoValido("")).isFalse();
        assertThat(TokenPublico.tieneFormatoValido("COT-000123")).isFalse();
        assertThat(TokenPublico.tieneFormatoValido("a".repeat(42))).isFalse();
        assertThat(TokenPublico.tieneFormatoValido("a".repeat(44))).isFalse();
        assertThat(TokenPublico.tieneFormatoValido("a".repeat(42) + "!")).isFalse();
        assertThat(TokenPublico.tieneFormatoValido("../" + "a".repeat(40))).isFalse();
    }
}
