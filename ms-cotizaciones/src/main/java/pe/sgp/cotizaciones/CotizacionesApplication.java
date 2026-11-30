package pe.sgp.cotizaciones;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.ZoneId;

@SpringBootApplication
public class CotizacionesApplication {

    public static void main(String[] args) {
        SpringApplication.run(CotizacionesApplication.class, args);
    }

    /** Reloj único de la aplicación (hora de Lima). Se inyecta en vez de llamar a LocalDateTime.now() directamente,
     *  así las pruebas pueden "congelar" la hora y comprobar el vencimiento de 72 horas sin esperar. */
    @Bean
    public Clock reloj() {
        return Clock.system(ZoneId.of("America/Lima"));
    }

    @Bean
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }
}
