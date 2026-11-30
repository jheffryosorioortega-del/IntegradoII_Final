package pe.sgp.cotizaciones.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import pe.sgp.cotizaciones.dto.SolicitudDTO;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;

/** Única puerta por la que ms-cotizaciones habla con ms-solicitudes (llamada directa, sin pasar por el Gateway).
 *  Si ms-solicitudes cambia de URL o de tecnología, solo se toca este archivo.
 *
 *  ms-solicitudes exige la clave compartida (X-SGP-Api-Key) incluso en llamadas directas. Además se identifica como
 *  "cotizaciones" en X-SGP-Usuario, para que el historial de la solicitud diga quién hizo el cambio de etapa. */
@Component
public class SolicitudClient {

    static final String USUARIO_EN_HISTORIAL = "cotizaciones";

    private final RestClient restClient;

    public SolicitudClient(RestClient.Builder builder, @Value("${sgp.solicitudes.url}") String baseUrl,
                           @Value("${SGP_API_KEY:}") String apiKey) {
        // Tiempos máximos: si ms-solicitudes no contesta, se falla rápido en vez de quedarse colgado.
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        fabrica.setReadTimeout(Duration.ofSeconds(5));
        RestClient.Builder b = builder.baseUrl(baseUrl).requestFactory(fabrica)
                .defaultHeader("X-SGP-Usuario", USUARIO_EN_HISTORIAL);
        if (!apiKey.isBlank()) b.defaultHeader("X-SGP-Api-Key", apiKey.trim());
        this.restClient = b.build();
    }

    /** Vacío si la solicitud no existe (404). Si el servicio no responde se lanza la excepción de conexión. */
    public Optional<SolicitudDTO> obtener(Long id) {
        try {
            return Optional.ofNullable(restClient.get().uri("/api/solicitudes/{id}", id).retrieve().body(SolicitudDTO.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    public void cambiarEstado(Long id, String estado) {
        restClient.put().uri("/api/solicitudes/{id}/estado?estado={estado}", id, estado)
                .retrieve().toBodilessEntity();
    }
}
