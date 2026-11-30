package pe.sgp.clientes.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ClienteRequestDniTest {

    private static Validator validador;

    @BeforeAll
    static void crear() {
        validador = Validation.buildDefaultValidatorFactory().getValidator();
    }

    private static Set<String> camposConError(String dni) {
        ClienteRequest r = new ClienteRequest();
        r.setNombre("Ana Torres");
        r.setTelefono("912345678");
        r.setDni(dni);
        return validador.validate(r).stream().map(ConstraintViolation::getPropertyPath).map(Object::toString).collect(Collectors.toSet());
    }

    @Test
    @DisplayName("DNI válido (8 dígitos) o vacío: sin errores")
    void validos() {
        for (String ok : new String[]{"45678912", "12345678", "00000001", null, "", "  "}) {
            assertThat(camposConError(ok)).as("dni '%s'", ok).doesNotContain("dni");
        }
    }

    @Test
    @DisplayName("DNI con letras, de otra longitud, con símbolos o todo ceros: se rechaza")
    void invalidos() {
        for (String mal : new String[]{"1234567", "123456789", "abcdefgh", "1234567a", "1234 5678", "+4567891", "00000000", "<b>12345", "45678912;"}) {
            assertThat(camposConError(mal)).as("dni '%s'", mal).contains("dni");
        }
    }
}
