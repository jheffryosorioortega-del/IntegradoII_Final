package pe.sgp.frontend.client;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import pe.sgp.frontend.dto.CotizacionDTO;
import pe.sgp.frontend.dto.CotizacionForm;
import pe.sgp.frontend.dto.CotizacionPublicaDTO;
import pe.sgp.frontend.model.CanalEnvio;
import pe.sgp.frontend.model.EstadoCotizacion;

import java.util.List;
import java.util.Map;

/** Llama a ms-cotizaciones, siempre a través del Gateway. */
@Component
public class CotizacionClient {

    private final RestClient restClient;

    public CotizacionClient(RestClient gatewayRestClient) {
        this.restClient = gatewayRestClient;
    }

    public List<CotizacionDTO> listar(Long solicitudId, EstadoCotizacion estado, boolean incluirReemplazadas) {
        List<CotizacionDTO> lista = restClient.get()
                .uri(b -> {
                    b.path("/api/cotizaciones");
                    if (solicitudId != null) b.queryParam("solicitudId", solicitudId);
                    if (estado != null) b.queryParam("estado", estado.name());
                    if (incluirReemplazadas) b.queryParam("incluirReemplazadas", true);
                    return b.build();
                })
                .retrieve().body(new ParameterizedTypeReference<List<CotizacionDTO>>() {});
        return lista == null ? List.of() : lista;
    }

    public CotizacionDTO obtener(Long id) {
        return restClient.get().uri("/api/cotizaciones/{id}", id).retrieve().body(CotizacionDTO.class);
    }

    public List<CotizacionDTO> versiones(Long id) {
        List<CotizacionDTO> lista = restClient.get().uri("/api/cotizaciones/{id}/versiones", id).retrieve()
                .body(new ParameterizedTypeReference<List<CotizacionDTO>>() {});
        return lista == null ? List.of() : lista;
    }

    /** Lo que ve el cliente con su enlace. El código va como variable de la URL, así se codifica solo. */
    public CotizacionPublicaDTO publica(String token) {
        return restClient.get().uri("/api/cotizaciones/publica/{token}", token).retrieve().body(CotizacionPublicaDTO.class);
    }

    public CotizacionDTO crear(CotizacionForm form) {
        return restClient.post().uri("/api/cotizaciones").body(form).retrieve().body(CotizacionDTO.class);
    }

    public CotizacionDTO editar(Long id, CotizacionForm form) {
        return restClient.put().uri("/api/cotizaciones/{id}", id).body(form).retrieve().body(CotizacionDTO.class);
    }

    public CotizacionDTO enviar(Long id, CanalEnvio canal) {
        return restClient.post().uri("/api/cotizaciones/{id}/enviar", id)
                .body(Map.of("canal", canal.name())).retrieve().body(CotizacionDTO.class);
    }

    public CotizacionDTO aprobar(Long id) {
        return restClient.post().uri("/api/cotizaciones/{id}/aprobar", id).retrieve().body(CotizacionDTO.class);
    }

    public CotizacionDTO rechazar(Long id, String motivo) {
        return restClient.post().uri("/api/cotizaciones/{id}/rechazar", id)
                .body(Map.of("motivo", motivo == null ? "" : motivo)).retrieve().body(CotizacionDTO.class);
    }

    public CotizacionDTO nuevaVersion(Long id) {
        return restClient.post().uri("/api/cotizaciones/{id}/nueva-version", id).retrieve().body(CotizacionDTO.class);
    }

    public CotizacionDTO sincronizar(Long id) {
        return restClient.post().uri("/api/cotizaciones/{id}/sincronizar", id).retrieve().body(CotizacionDTO.class);
    }
}
