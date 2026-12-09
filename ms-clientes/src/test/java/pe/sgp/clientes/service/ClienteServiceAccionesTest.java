package pe.sgp.clientes.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;
import pe.sgp.clientes.client.SolicitudClient;
import pe.sgp.clientes.dto.ClienteRequest;
import pe.sgp.clientes.model.Cliente;
import pe.sgp.clientes.repository.ClienteRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Ver, editar y eliminar un cliente (sin base de datos ni red: repositorio y ms-solicitudes son dobles de Mockito). */
class ClienteServiceAccionesTest {

    private ClienteRepository repo;
    private SolicitudClient solicitudes;
    private ClienteService servicio;
    private Cliente ana;

    @BeforeEach
    void preparar() {
        repo = mock(ClienteRepository.class);
        solicitudes = mock(SolicitudClient.class);
        servicio = new ClienteService(repo, solicitudes);
        ana = cliente(1L, "Ana Torres", "912345678", "45678912");
        when(repo.findById(1L)).thenReturn(Optional.of(ana));
        when(repo.findById(99L)).thenReturn(Optional.empty());
        when(repo.findFirstByDni(anyString())).thenReturn(Optional.empty());
        when(repo.findFirstByTelefono(anyString())).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static Cliente cliente(Long id, String nombre, String telefono, String dni) {
        Cliente c = new Cliente();
        ReflectionTestUtils.setField(c, "id", id);
        c.setNombre(nombre);
        c.setTelefono(telefono);
        c.setDni(dni);
        return c;
    }

    private static ClienteRequest pedido(String nombre, String telefono, String dni) {
        ClienteRequest r = new ClienteRequest();
        r.setNombre(nombre);
        r.setTelefono(telefono);
        r.setDni(dni);
        return r;
    }

    private static HttpStatus estado(Throwable t) { return (HttpStatus) ((ResponseStatusException) t).getStatusCode(); }

    // ------------------------------------------------------------------ ver
    @Test
    @DisplayName("Ver: devuelve el cliente, o 404 si no existe")
    void ver() {
        assertThat(servicio.obtener(1L).nombre()).isEqualTo("Ana Torres");
        assertThatThrownBy(() -> servicio.obtener(99L)).isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }

    // ------------------------------------------------------------------ editar
    @Test
    @DisplayName("Editar: cambia los datos y se queda guardando el mismo DNI y teléfono si no se tocan (no choca consigo mismo)")
    void editarSinChocarConsigoMismo() {
        when(repo.findFirstByDni("45678912")).thenReturn(Optional.of(ana));        // el DNI "ya existe" porque es el suyo
        when(repo.findFirstByTelefono("912345678")).thenReturn(Optional.of(ana));
        var r = servicio.editar(1L, pedido("Ana María Torres", "912345678", "45678912"));
        assertThat(r.nombre()).isEqualTo("Ana María Torres");
        assertThat(r.dni()).isEqualTo("45678912");
    }

    @Test
    @DisplayName("Editar: no se puede usar el DNI de OTRA persona (409), ni el teléfono de otro cliente (409)")
    void editarChocaConOtro() {
        Cliente otro = cliente(2L, "Otra Persona", "987654321", "11111111");
        when(repo.findFirstByDni("11111111")).thenReturn(Optional.of(otro));
        assertThatThrownBy(() -> servicio.editar(1L, pedido("Ana Torres", "912345678", "11111111")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("DNI")
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.CONFLICT));
        when(repo.findFirstByTelefono("987654321")).thenReturn(Optional.of(otro));
        assertThatThrownBy(() -> servicio.editar(1L, pedido("Ana Torres", "987654321", "45678912")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("teléfono");
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Editar: un cliente que ya tiene DNI no puede quedarse sin él (400)")
    void editarNoQuitaElDni() {
        assertThatThrownBy(() -> servicio.editar(1L, pedido("Ana Torres", "912345678", "")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    @DisplayName("Editar: un cliente anterior (sin DNI) puede completar su DNI")
    void editarCompletaElDni() {
        Cliente viejo = cliente(3L, "Cliente Antiguo", "955555555", null);
        when(repo.findById(3L)).thenReturn(Optional.of(viejo));
        assertThat(servicio.editar(3L, pedido("Cliente Antiguo", "955555555", "22222222")).dni()).isEqualTo("22222222");
        assertThat(servicio.editar(3L, pedido("Cliente Antiguo", "955555555", "22222222")).dni()).isEqualTo("22222222");
    }

    @Test
    @DisplayName("Editar un cliente que no existe: 404")
    void editarInexistente() {
        assertThatThrownBy(() -> servicio.editar(99L, pedido("Ana Torres", "912345678", "45678912")))
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }

    // ------------------------------------------------------------------ eliminar
    @Test
    @DisplayName("Eliminar: un cliente SIN solicitudes se borra")
    void eliminarSinSolicitudes() {
        when(solicitudes.cantidadDeSolicitudes(1L)).thenReturn(0);
        servicio.eliminar(1L);
        verify(repo).delete(ana);
    }

    @Test
    @DisplayName("Eliminar: un cliente CON solicitudes no se borra (409) y el mensaje dice cuántas tiene")
    void eliminarConSolicitudes() {
        when(solicitudes.cantidadDeSolicitudes(1L)).thenReturn(3);
        assertThatThrownBy(() -> servicio.eliminar(1L)).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("3 solicitudes").hasMessageContaining("historial")
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.CONFLICT));
        when(solicitudes.cantidadDeSolicitudes(1L)).thenReturn(1);
        assertThatThrownBy(() -> servicio.eliminar(1L)).hasMessageContaining("1 solicitud ");
        verify(repo, never()).delete(any());
    }

    @Test
    @DisplayName("Eliminar: si ms-solicitudes no responde NO se borra nada (503): ante la duda, se conserva")
    void eliminarSinPoderComprobar() {
        when(solicitudes.cantidadDeSolicitudes(1L)).thenThrow(new ResourceAccessException("sin conexión"));
        assertThatThrownBy(() -> servicio.eliminar(1L)).isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verify(repo, never()).delete(any());
    }

    @Test
    @DisplayName("Eliminar un cliente que no existe: 404 y ni siquiera se consulta a solicitudes")
    void eliminarInexistente() {
        assertThatThrownBy(() -> servicio.eliminar(99L)).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(solicitudes);
    }

    // ------------------------------------------------------------------ archivar / restaurar
    @Test
    @DisplayName("Archivar: el cliente queda archivado (sin borrar nada) y restaurar lo vuelve a mostrar; repetir no hace daño")
    void archivarYRestaurar() {
        when(repo.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
        assertThat(ana.isArchivado()).isFalse();
        assertThat(servicio.archivar(1L).archivado()).isTrue();
        assertThat(ana.isArchivado()).isTrue();
        assertThat(servicio.archivar(1L).archivado()).isTrue();             // repetirlo: sigue archivado, sin error
        assertThat(servicio.restaurar(1L).archivado()).isFalse();
        assertThat(ana.isArchivado()).isFalse();
        verify(repo, never()).delete(any());
        verifyNoInteractions(solicitudes);                                   // archivar no necesita consultar solicitudes
    }

    @Test
    @DisplayName("Archivar o restaurar un cliente que no existe: 404")
    void archivarInexistente() {
        assertThatThrownBy(() -> servicio.archivar(99L)).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> servicio.restaurar(99L)).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("Listar: pide solo los activos o solo los archivados al repositorio")
    void listarActivosYArchivados() {
        Cliente vieja = cliente(2L, "Vieja Cliente", "922222222", null);
        vieja.setArchivado(true);
        when(repo.findAllByArchivadoOrderByNombreAsc(false)).thenReturn(java.util.List.of(ana));
        when(repo.findAllByArchivadoOrderByNombreAsc(true)).thenReturn(java.util.List.of(vieja));
        assertThat(servicio.listar(false)).extracting("nombre").containsExactly("Ana Torres");
        assertThat(servicio.listar(true)).extracting("nombre").containsExactly("Vieja Cliente");
        assertThat(servicio.listar(true).get(0).archivado()).isTrue();
    }

    @Test
    @DisplayName("Crear con el DNI o teléfono de un cliente ARCHIVADO: 409 y el mensaje dice que está archivado y dónde restaurarlo")
    void duplicadoConArchivado() {
        ana.setArchivado(true);
        when(repo.findFirstByDni("45678912")).thenReturn(Optional.of(ana));
        assertThatThrownBy(() -> servicio.crear(pedido("Otra Persona", "933333333", "45678912")))
                .hasMessageContaining("DNI").hasMessageContaining("archivado").hasMessageContaining("Archivados")
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.CONFLICT));
        when(repo.findFirstByDni("45678912")).thenReturn(Optional.empty());
        when(repo.findFirstByTelefono("912345678")).thenReturn(Optional.of(ana));
        assertThatThrownBy(() -> servicio.crear(pedido("Otra Persona", "912345678", null)))
                .hasMessageContaining("teléfono").hasMessageContaining("archivado");
        // un cliente activo que choca NO lleva la pista del archivo
        ana.setArchivado(false);
        assertThatThrownBy(() -> servicio.crear(pedido("Otra Persona", "912345678", null)))
                .satisfies(e -> assertThat(((ResponseStatusException) e).getReason()).isEqualTo(ClienteService.MSG_DUPLICADO));
    }

    @Test
    @DisplayName("Eliminar un cliente con solicitudes sugiere archivarlo")
    void eliminarSugiereArchivar() {
        when(solicitudes.cantidadDeSolicitudes(1L)).thenReturn(2);
        assertThatThrownBy(() -> servicio.eliminar(1L)).hasMessageContaining("archivarlo");
    }
}