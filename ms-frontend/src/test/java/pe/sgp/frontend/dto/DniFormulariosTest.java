package pe.sgp.frontend.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** El DNI en los formularios: obligatorio en «Nuevo cliente» del panel y opcional en el formulario público. */
class DniFormulariosTest {

    private static Validator validador;

    @BeforeAll
    static void crear() {
        validador = Validation.buildDefaultValidatorFactory().getValidator();
    }

    private static Set<String> errores(Object formulario) {
        return validador.validate(formulario).stream().map(ConstraintViolation::getPropertyPath).map(Object::toString).collect(Collectors.toSet());
    }

    private static ClienteForm cliente(String dni) {
        ClienteForm f = new ClienteForm();
        f.setDni(dni);
        f.setNombre("Ana Torres");
        f.setTelefono("912345678");
        return f;
    }

    @Test
    @DisplayName("Nuevo cliente: el DNI es obligatorio y debe tener 8 dígitos")
    void panel() {
        assertThat(errores(cliente("45678912"))).doesNotContain("dni");
        for (String mal : new String[]{null, "", "  ", "1234567", "123456789", "abcdefgh", "1234 5678", "00000000", "<b>1234567"}) {
            assertThat(errores(cliente(mal))).as("dni '%s'", mal).contains("dni");
        }
    }

    @Test
    @DisplayName("Editar cliente: el DNI es opcional (los clientes anteriores aún no lo tienen), pero si se escribe debe ser válido")
    void edicion() {
        for (String ok : new String[]{null, "", "45678912"}) {
            ClienteEdicionForm f = new ClienteEdicionForm();
            f.setNombre("Ana Torres"); f.setTelefono("912345678"); f.setDni(ok);
            assertThat(errores(f)).as("dni '%s'", ok).doesNotContain("dni");
        }
        for (String mal : new String[]{"1234567", "abcdefgh", "00000000", "1234 5678"}) {
            ClienteEdicionForm f = new ClienteEdicionForm();
            f.setNombre("Ana Torres"); f.setTelefono("912345678"); f.setDni(mal);
            assertThat(errores(f)).as("dni '%s'", mal).contains("dni");
        }
        // el nombre y el teléfono siguen siendo obligatorios y con sus reglas
        ClienteEdicionForm f = new ClienteEdicionForm();
        f.setNombre("Juan123"); f.setTelefono("abc");
        assertThat(errores(f)).contains("nombre", "telefono");
    }

    @Test
    @DisplayName("Formulario público: el DNI es opcional, pero si se escribe debe ser válido")
    void portal() {
        for (String ok : new String[]{null, "", "45678912"}) {
            SolicitudPublicaForm f = new SolicitudPublicaForm();
            f.setDni(ok);
            assertThat(errores(f)).as("dni '%s'", ok).doesNotContain("dni");
        }
        for (String mal : new String[]{"1234567", "123456789", "abcdefgh", "00000000"}) {
            SolicitudPublicaForm f = new SolicitudPublicaForm();
            f.setDni(mal);
            assertThat(errores(f)).as("dni '%s'", mal).contains("dni");
        }
    }
}
