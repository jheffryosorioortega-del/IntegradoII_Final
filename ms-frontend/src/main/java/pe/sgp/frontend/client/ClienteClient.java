package pe.sgp.frontend.client;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import pe.sgp.frontend.dto.ClienteDTO;
import pe.sgp.frontend.dto.ClienteEdicionForm;
import pe.sgp.frontend.dto.ClienteForm;

import java.util.List;
import java.util.Map;

/** Llama a ms-clientes, siempre a través del Gateway. */
@Component
public class ClienteClient {

    private final RestClient restClient;

    public ClienteClient(RestClient gatewayRestClient) {
        this.restClient = gatewayRestClient;
    }

    /** Los clientes activos (los archivados no salen). */
    public List<ClienteDTO> listar() {
        return listar(false);
    }

    /** Los clientes activos o, con archivados = true, solo los archivados. */
    public List<ClienteDTO> listar(boolean archivados) {
        List<ClienteDTO> lista = restClient.get()
                .uri("/api/clientes?archivados={a}", archivados)
                .retrieve()
                .body(new ParameterizedTypeReference<List<ClienteDTO>>() {});
        return lista == null ? List.of() : lista;
    }

    /** Archivar: deja de salir en la lista, pero conserva su historial. Se puede restaurar. */
    public ClienteDTO archivar(Long id) {
        return restClient.put().uri("/api/clientes/{id}/archivar", id).retrieve().body(ClienteDTO.class);
    }

    public ClienteDTO restaurar(Long id) {
        return restClient.put().uri("/api/clientes/{id}/restaurar", id).retrieve().body(ClienteDTO.class);
    }

    public ClienteDTO obtener(Long id) {
        return restClient.get().uri("/api/clientes/{id}", id).retrieve().body(ClienteDTO.class);
    }

    /** 409 si el DNI o el teléfono son de otro cliente; 400 si se intenta quitar un DNI que ya existía. */
    public ClienteDTO editar(Long id, ClienteEdicionForm form) {
        return restClient.put().uri("/api/clientes/{id}", id)
                .body(Map.of(
                        "dni", form.getDni() == null ? "" : form.getDni(),
                        "nombre", form.getNombre(),
                        "telefono", form.getTelefono(),
                        "correo", form.getCorreo() == null ? "" : form.getCorreo(),
                        "direccion", form.getDireccion() == null ? "" : form.getDireccion(),
                        "distrito", form.getDistrito() == null ? "" : form.getDistrito()))
                .retrieve().body(ClienteDTO.class);
    }

    /** 409 si el cliente tiene solicitudes (no se borra, para no perder el historial). */
    public void eliminar(Long id) {
        restClient.delete().uri("/api/clientes/{id}", id).retrieve().toBodilessEntity();
    }

    /** Lanza HttpClientErrorException.Conflict (409) si el DNI o el teléfono ya existen;
     *  el controlador la traduce en un error de formulario. */
    public ClienteDTO crear(ClienteForm form) {
        return restClient.post()
                .uri("/api/clientes")
                .body(Map.of(
                        "dni", form.getDni() == null ? "" : form.getDni(),
                        "nombre", form.getNombre(),
                        "telefono", form.getTelefono(),
                        "correo", form.getCorreo() == null ? "" : form.getCorreo(),
                        "direccion", form.getDireccion() == null ? "" : form.getDireccion(),
                        "distrito", form.getDistrito() == null ? "" : form.getDistrito()))
                .retrieve()
                .body(ClienteDTO.class);
    }
}
