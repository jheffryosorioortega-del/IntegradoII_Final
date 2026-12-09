package pe.sgp.clientes.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import pe.sgp.clientes.dto.ClienteRequest;
import pe.sgp.clientes.model.Cliente;
import pe.sgp.clientes.repository.ClienteRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Reglas de duplicados por DNI y por teléfono (sin base de datos: el repositorio es un doble de Mockito). */
class ClienteServiceDniTest {

    private ClienteRepository repo;
    private ClienteService servicio;

    @BeforeEach
    void preparar() {
        repo = mock(ClienteRepository.class);
        servicio = new ClienteService(repo, mock(pe.sgp.clientes.client.SolicitudClient.class));
        when(repo.findFirstByDni(anyString())).thenReturn(Optional.empty());
        when(repo.findFirstByTelefono(anyString())).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static String anyString() { return org.mockito.ArgumentMatchers.anyString(); }

    private static ClienteRequest pedido(String dni, String telefono) {
        ClienteRequest r = new ClienteRequest();
        r.setNombre("Ana Torres");
        r.setTelefono(telefono);
        r.setDni(dni);
        return r;
    }

    private static Cliente existente(String dni, String telefono) {
        Cliente c = new Cliente();
        c.setNombre("Persona Existente");
        c.setTelefono(telefono);
        c.setDni(dni);
        return c;
    }

    @Test
    @DisplayName("Un DNI nuevo se guarda con el cliente")
    void dniNuevo() {
        assertThat(servicio.crear(pedido("45678912", "912345678")).dni()).isEqualTo("45678912");
        verify(repo).saveAndFlush(any(Cliente.class));
    }

    @Test
    @DisplayName("El mismo DNI no se puede registrar dos veces (409), aunque el teléfono sea distinto")
    void dniRepetido() {
        when(repo.findFirstByDni("45678912")).thenReturn(Optional.of(existente("45678912", "999111222")));
        assertThatThrownBy(() -> servicio.crear(pedido("45678912", "912345678")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("DNI")
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("El teléfono repetido sigue rechazándose (409) con su propio mensaje")
    void telefonoRepetido() {
        when(repo.findFirstByTelefono("912345678")).thenReturn(Optional.of(existente(null, "912345678")));
        assertThatThrownBy(() -> servicio.crear(pedido("45678912", "912345678")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("teléfono");
    }

    @Test
    @DisplayName("El DNI es opcional: varios clientes sin DNI conviven (los anteriores y las empresas)")
    void sinDni() {
        assertThat(servicio.crear(pedido(null, "912345678")).dni()).isNull();
        assertThat(servicio.crear(pedido("", "923456789")).dni()).isNull();
        assertThat(servicio.crear(pedido("   ", "934567890")).dni()).isNull();
        verify(repo, never()).findFirstByDni(anyString());          // sin DNI no hay nada que comparar
    }

    @Test
    @DisplayName("Dos pedidos simultáneos con el mismo DNI: la base de datos rechaza al segundo y se informa 409 con mensaje de DNI")
    void carreraPorDni() {
        doThrow(new DataIntegrityViolationException("x", new RuntimeException("duplicate key value violates unique constraint \"uk_cliente_dni\"")))
                .when(repo).saveAndFlush(any(Cliente.class));
        assertThatThrownBy(() -> servicio.crear(pedido("45678912", "912345678")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("DNI");
    }

    @Test
    @DisplayName("Si la restricción que choca es la del teléfono, el mensaje habla del teléfono")
    void carreraPorTelefono() {
        doThrow(new DataIntegrityViolationException("x", new RuntimeException("duplicate key value violates unique constraint \"uk_cliente_telefono\"")))
                .when(repo).saveAndFlush(any(Cliente.class));
        assertThatThrownBy(() -> servicio.crear(pedido("45678912", "912345678")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("teléfono");
    }

    @Test
    @DisplayName("Buscar por DNI devuelve al cliente registrado, o vacío")
    void buscarPorDni() {
        when(repo.findFirstByDni("45678912")).thenReturn(Optional.of(existente("45678912", "999111222")));
        assertThat(servicio.buscarPorDni("45678912")).hasValueSatisfying(c -> assertThat(c.telefono()).isEqualTo("999111222"));
        assertThat(servicio.buscarPorDni(" 11111111 ")).isEmpty();
    }
}
