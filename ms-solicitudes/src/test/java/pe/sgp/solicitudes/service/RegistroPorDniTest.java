package pe.sgp.solicitudes.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.sgp.solicitudes.client.ClienteClient;
import pe.sgp.solicitudes.client.UsuarioClient;
import pe.sgp.solicitudes.dto.ClienteCreateRequest;
import pe.sgp.solicitudes.dto.ClienteDTO;
import pe.sgp.solicitudes.dto.SolicitudPublicaRequest;
import pe.sgp.solicitudes.dto.SolicitudResponse;
import pe.sgp.solicitudes.model.CategoriaServicio;
import pe.sgp.solicitudes.model.Solicitud;
import pe.sgp.solicitudes.model.SolicitudHistorial;
import pe.sgp.solicitudes.repository.FotoSolicitudRepository;
import pe.sgp.solicitudes.repository.SolicitudHistorialRepository;
import pe.sgp.solicitudes.repository.SolicitudRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Una persona registrada no se duplica: el DNI la identifica aunque cambie de teléfono. */
class RegistroPorDniTest {

    private ClienteClient clientes;
    private SolicitudHistorialRepository historial;
    private SolicitudService servicio;

    private static final ClienteDTO ANA = new ClienteDTO(7L, "Ana Torres", "912345678", null, "Av. Lima 123", "Lima", "45678912");

    @BeforeEach
    void preparar() {
        SolicitudRepository repo = mock(SolicitudRepository.class);
        historial = mock(SolicitudHistorialRepository.class);
        FotoSolicitudRepository fotos = mock(FotoSolicitudRepository.class);
        clientes = mock(ClienteClient.class);
        when(repo.saveAndFlush(any(Solicitud.class))).thenAnswer(inv -> {
            Solicitud s = inv.getArgument(0);
            if (s.getId() == null) ReflectionTestUtils.setField(s, "id", 1L);
            return s;
        });
        when(historial.save(any(SolicitudHistorial.class))).thenAnswer(inv -> inv.getArgument(0));
        when(fotos.countBySolicitudId(any())).thenReturn(0L);
        when(clientes.buscarPorDni(anyString())).thenReturn(Optional.empty());
        when(clientes.buscarPorTelefono(anyString())).thenReturn(Optional.empty());
        servicio = new SolicitudService(repo, historial, fotos, clientes, mock(UsuarioClient.class),
                new TransactionTemplate(mock(PlatformTransactionManager.class)));
    }

    private static SolicitudPublicaRequest pedido(String dni, String telefono, String tipo) {
        SolicitudPublicaRequest r = new SolicitudPublicaRequest();
        r.setNombre("Ana Torres");
        r.setTelefono(telefono);
        r.setDni(dni);
        r.setDireccion("Av. Lima 123");
        r.setCategoria(CategoriaServicio.BOMBAS);
        r.setDescripcion("La bomba de agua no presuriza");
        r.setTipoSolicitante(tipo);
        return r;
    }

    @Test
    @DisplayName("DNI ya registrado + teléfono distinto: la solicitud se asocia al cliente existente y NO se crea otro")
    void reconocePorDni() {
        when(clientes.buscarPorDni("45678912")).thenReturn(Optional.of(ANA));
        SolicitudResponse s = servicio.registrarDesdePortal(pedido("45678912", "987000111", "PERSONA"));
        assertThat(s.clienteId()).isEqualTo(7L);
        assertThat(s.clienteNombre()).isEqualTo("Ana Torres");
        verify(clientes, never()).crear(any());
        verify(clientes, never()).buscarPorTelefono(anyString());
    }

    @Test
    @DisplayName("DNI y teléfono desconocidos: se crea el cliente guardando su DNI")
    void creaConDni() {
        when(clientes.crear(any(ClienteCreateRequest.class))).thenReturn(ANA);
        servicio.registrarDesdePortal(pedido("45678912", "912345678", "PERSONA"));
        org.mockito.ArgumentCaptor<ClienteCreateRequest> c = org.mockito.ArgumentCaptor.forClass(ClienteCreateRequest.class);
        verify(clientes).crear(c.capture());
        assertThat(c.getValue().dni()).isEqualTo("45678912");
    }

    @Test
    @DisplayName("DNI nuevo pero el teléfono ya estaba registrado: se reutiliza ese cliente (comportamiento de siempre)")
    void sigueReconociendoPorTelefono() {
        when(clientes.buscarPorTelefono("912345678")).thenReturn(Optional.of(ANA));
        SolicitudResponse s = servicio.registrarDesdePortal(pedido("11223344", "912345678", "PERSONA"));
        assertThat(s.clienteId()).isEqualTo(7L);
        verify(clientes, never()).crear(any());
    }

    @Test
    @DisplayName("Un cliente ARCHIVADO que vuelve a pedir un servicio se restaura solo; uno activo no se toca")
    void restauraAlClienteArchivado() {
        ClienteDTO archivada = new ClienteDTO(7L, "Ana Torres", "912345678", null, "Av. Lima 123", "Lima", "45678912", true);
        when(clientes.buscarPorDni("45678912")).thenReturn(Optional.of(archivada));
        SolicitudResponse s = servicio.registrarDesdePortal(pedido("45678912", "912345678", "PERSONA"));
        assertThat(s.clienteId()).isEqualTo(7L);
        verify(clientes).restaurar(7L);
        verify(clientes, never()).crear(any());

        reset(clientes);
        when(clientes.buscarPorDni("45678912")).thenReturn(Optional.of(ANA));      // activa
        servicio.registrarDesdePortal(pedido("45678912", "912345678", "PERSONA"));
        verify(clientes, never()).restaurar(any());
    }

    @Test
    @DisplayName("Si no se puede restaurar al cliente archivado, la solicitud igual se registra")
    void siFallaRestaurarLaSolicitudSeRegistra() {
        ClienteDTO archivada = new ClienteDTO(7L, "Ana Torres", "912345678", null, "Av. Lima 123", "Lima", "45678912", true);
        when(clientes.buscarPorDni("45678912")).thenReturn(Optional.of(archivada));
        doThrow(new org.springframework.web.client.ResourceAccessException("sin conexión")).when(clientes).restaurar(7L);
        assertThat(servicio.registrarDesdePortal(pedido("45678912", "912345678", "PERSONA")).clienteId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("Sin DNI todo funciona como antes: se busca por teléfono y no se consulta por DNI")
    void sinDni() {
        when(clientes.buscarPorTelefono("912345678")).thenReturn(Optional.of(ANA));
        servicio.registrarDesdePortal(pedido(null, "912345678", "PERSONA"));
        servicio.registrarDesdePortal(pedido("", "912345678", "PERSONA"));
        verify(clientes, never()).buscarPorDni(anyString());
        verify(clientes, never()).crear(any());
    }

    @Test
    @DisplayName("En el historial figura quién registró la solicitud: «portal» si la envió el cliente, o el correo del personal que la agregó desde el panel")
    void historialDiceQuienLaCreo() {
        when(clientes.buscarPorTelefono("912345678")).thenReturn(Optional.of(ANA));
        servicio.registrarDesdePortal(pedido(null, "912345678", "PERSONA"));
        servicio.registrarDesdePortal(pedido(null, "912345678", "PERSONA"), "coordinador@sgp.local");
        servicio.registrarDesdePortal(pedido(null, "912345678", "PERSONA"), "  ");
        org.mockito.ArgumentCaptor<SolicitudHistorial> c = org.mockito.ArgumentCaptor.forClass(SolicitudHistorial.class);
        verify(historial, times(3)).save(c.capture());
        assertThat(c.getAllValues()).extracting(SolicitudHistorial::getUsuario).containsExactly("portal", "coordinador@sgp.local", "portal");
    }

    @Test
    @DisplayName("Una empresa no usa DNI (se identifica por RUC): aunque llegue uno, se ignora")
    void empresaIgnoraDni() {
        when(clientes.crear(any(ClienteCreateRequest.class))).thenReturn(ANA);
        servicio.registrarDesdePortal(pedido("45678912", "912345678", "EMPRESA"));
        verify(clientes, never()).buscarPorDni(anyString());
        org.mockito.ArgumentCaptor<ClienteCreateRequest> c = org.mockito.ArgumentCaptor.forClass(ClienteCreateRequest.class);
        verify(clientes).crear(c.capture());
        assertThat(c.getValue().dni()).isNull();
    }
}
