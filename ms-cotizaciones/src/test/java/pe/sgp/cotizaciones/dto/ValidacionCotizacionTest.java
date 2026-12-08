package pe.sgp.cotizaciones.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.sgp.cotizaciones.model.TipoItem;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ValidacionCotizacionTest {

    private static Validator validador;

    @BeforeAll
    static void crearValidador() {
        validador = Validation.buildDefaultValidatorFactory().getValidator();
    }

    private static ItemRequest item(TipoItem tipo, String desc, String cant, String unidad, String precio) {
        ItemRequest i = new ItemRequest();
        i.setTipo(tipo);
        i.setDescripcion(desc);
        i.setCantidad(cant == null ? null : new BigDecimal(cant));
        i.setUnidad(unidad);
        i.setPrecioUnitario(precio == null ? null : new BigDecimal(precio));
        return i;
    }

    private static CotizacionRequest valida() {
        CotizacionRequest r = new CotizacionRequest();
        r.setSolicitudId(1L);
        r.setAlcance("Cambio de bomba de agua y revisión de la presurización");
        r.setAdelantoPorcentaje(50);
        r.setItems(new ArrayList<>(List.of(
                item(TipoItem.MATERIAL, "Bomba presurizadora 1 HP", "1", "und", "450.00"),
                item(TipoItem.MANO_DE_OBRA, "Instalación y pruebas", "1", "global", "120.00"))));
        return r;
    }

    private static Set<String> campos(CotizacionRequest r) {
        return validador.validate(r).stream().map(ConstraintViolation::getPropertyPath).map(Object::toString)
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("Una cotización correcta no tiene errores")
    void valida_sinErrores() {
        assertThat(validador.validate(valida())).isEmpty();
    }

    @Test
    @DisplayName("Alcance vacío, muy corto o con < > se rechaza")
    void alcance() {
        CotizacionRequest r = valida();
        r.setAlcance("corto");
        assertThat(campos(r)).contains("alcance");
        r.setAlcance("   ");
        assertThat(campos(r)).contains("alcance");
        r.setAlcance("Trabajo <script>alert(1)</script> en la azotea");
        assertThat(campos(r)).contains("alcance");
    }

    @Test
    @DisplayName("Sin ítems, o con más de 50, se rechaza")
    void cantidadDeItems() {
        CotizacionRequest r = valida();
        r.setItems(new ArrayList<>());
        assertThat(campos(r)).contains("items");

        List<ItemRequest> muchos = new ArrayList<>();
        for (int i = 0; i < 51; i++) muchos.add(item(TipoItem.MATERIAL, "Codo de 1/2 pulgada", "1", "und", "2.50"));
        r.setItems(muchos);
        assertThat(campos(r)).contains("items");
    }

    @Test
    @DisplayName("Cantidad cero o negativa, o con 3 decimales, se rechaza")
    void cantidad() {
        for (String mala : new String[]{"0", "0.00", "-1", "1.234", "100000"}) {
            CotizacionRequest r = valida();
            r.getItems().set(0, item(TipoItem.MATERIAL, "Tubo PVC de 2 pulgadas", mala, "m", "10.00"));
            assertThat(campos(r)).as("cantidad %s", mala).contains("items[0].cantidad");
        }
    }

    @Test
    @DisplayName("Precio negativo o con 3 decimales se rechaza; precio 0 se permite (ítem sin costo)")
    void precio() {
        for (String malo : new String[]{"-0.01", "10.999", "10000000.00"}) {
            CotizacionRequest r = valida();
            r.getItems().set(0, item(TipoItem.MATERIAL, "Tubo PVC de 2 pulgadas", "1", "m", malo));
            assertThat(campos(r)).as("precio %s", malo).contains("items[0].precioUnitario");
        }
        CotizacionRequest r = valida();
        r.getItems().set(0, item(TipoItem.MATERIAL, "Cortesía: sellador", "1", "und", "0.00"));
        assertThat(campos(r)).doesNotContain("items[0].precioUnitario");
    }

    @Test
    @DisplayName("La descripción del ítem no admite etiquetas HTML ni símbolos peligrosos")
    void descripcionItem() {
        for (String mala : new String[]{"<b>Tubo</b>", "ab", "Tubo \"PVC\"", "{{7*7}}", "Tubo $(rm)", "-Tubo", "a".repeat(121)}) {
            CotizacionRequest r = valida();
            r.getItems().set(0, item(TipoItem.MATERIAL, mala, "1", "m", "10.00"));
            assertThat(campos(r)).as("descripción '%s'", mala).contains("items[0].descripcion");
        }
        // con puntuación habitual de una lista de materiales sí se admite
        CotizacionRequest r = valida();
        r.getItems().set(0, item(TipoItem.MATERIAL, "Tubería (agua) #3 - 20% extra, 1/2 pulg.", "1", "und", "1.00"));
        assertThat(campos(r)).doesNotContain("items[0].descripcion");
    }

    @Test
    @DisplayName("Un servicio solo necesita descripción y monto (sin cantidad ni unidad) y la validación de formato lo acepta")
    void servicioSinCantidadNiUnidad() {
        CotizacionRequest r = valida();
        r.getItems().set(1, item(TipoItem.MANO_DE_OBRA, "Retiro e instalación de cisterna", null, null, "1000.00"));
        assertThat(campos(r)).isEmpty();
        // el monto sí es obligatorio y no puede ser negativo
        r.getItems().set(1, item(TipoItem.MANO_DE_OBRA, "Retiro e instalación de cisterna", null, null, null));
        assertThat(campos(r)).contains("items[1].precioUnitario");
        r.getItems().set(1, item(TipoItem.MANO_DE_OBRA, "Retiro e instalación de cisterna", null, null, "-5"));
        assertThat(campos(r)).contains("items[1].precioUnitario");
    }

    @Test
    @DisplayName("Unidad con símbolos raros o demasiado larga se rechaza")
    void unidad() {
        for (String mala : new String[]{"<x>", "a".repeat(21), "m;"}) {
            CotizacionRequest r = valida();
            r.getItems().set(0, item(TipoItem.MATERIAL, "Tubo PVC de 2 pulgadas", "1", mala, "10.00"));
            assertThat(campos(r)).as("unidad '%s'", mala).contains("items[0].unidad");
        }
    }

    @Test
    @DisplayName("El adelanto debe estar entre 0 y 100 y es obligatorio")
    void adelanto() {
        CotizacionRequest r = valida();
        r.setAdelantoPorcentaje(101);
        assertThat(campos(r)).contains("adelantoPorcentaje");
        r.setAdelantoPorcentaje(-1);
        assertThat(campos(r)).contains("adelantoPorcentaje");
        r.setAdelantoPorcentaje(null);
        assertThat(campos(r)).contains("adelantoPorcentaje");
        r.setAdelantoPorcentaje(0);
        assertThat(campos(r)).doesNotContain("adelantoPorcentaje");
        r.setAdelantoPorcentaje(100);
        assertThat(campos(r)).doesNotContain("adelantoPorcentaje");
    }

    @Test
    @DisplayName("Los textos libres se normalizan (espacios repetidos y caracteres de control) antes de validar")
    void normalizacion() {
        CotizacionRequest r = valida();
        r.setAlcance("  Cambio   de bomba \n\t de agua   y revisión  ");
        assertThat(r.getAlcance()).isEqualTo("Cambio de bomba de agua y revisión");
        ItemRequest i = item(TipoItem.MATERIAL, "  Tubo   PVC  ", "1", "  m ", "1.00");
        assertThat(i.getDescripcion()).isEqualTo("Tubo PVC");
        assertThat(i.getUnidad()).isEqualTo("m");
    }

    @Test
    @DisplayName("El rechazo admite un motivo opcional, sin < > y de hasta 300 caracteres")
    void motivoRechazo() {
        RechazoRequest r = new RechazoRequest();
        assertThat(validador.validate(r)).isEmpty();
        r.setMotivo("El cliente consiguió un precio menor");
        assertThat(validador.validate(r)).isEmpty();
        r.setMotivo("<script>x</script>");
        assertThat(validador.validate(r)).isNotEmpty();
        r.setMotivo("a".repeat(301));
        assertThat(validador.validate(r)).isNotEmpty();
    }
}
