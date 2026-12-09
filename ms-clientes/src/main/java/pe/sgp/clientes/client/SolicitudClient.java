package pe.sgp.clientes.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Única puerta por la que ms-clientes pregunta algo a ms-solicitudes (llamada directa, sin Gateway, con la clave compartida).
 *  Solo sirve para una cosa: saber si un cliente ya tiene solicitudes antes de permitir borrarlo. Las tablas viven en bases
 *  distintas y no hay clave foránea entre ellas, así que esa comprobación NO la puede hacer la base de datos. */
@Component
public class SolicitudClient {

    private final RestClient restClient;

    public SolicitudClient(RestClient.Builder builder, @Value("${sgp.solicitudes.url}") String baseUrl,
                           @Value("${SGP_API_KEY:}") String apiKey) {
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        fabrica.setReadTimeout(Duration.ofSeconds(5));
        builder.baseUrl(baseUrl).requestFactory(fabrica);
        if (!apiKey.isBlank()) builder.defaultHeader("X-SGP-Api-Key", apiKey.trim());
        this.restClient = builder.build();
    }

    /** Cuántas solicitudes tiene el cliente (de cualquier etapa, también las cerradas). Si ms-solicitudes no responde, lanza la excepción de conexión. */
    public int cantidadDeSolicitudes(Long clienteId) {
        List<Map<String, Object>> lista = restClient.get().uri("/api/solicitudes?clienteId={id}", clienteId)
                .retrieve().body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
        return lista == null ? 0 : lista.size();
    }
}
