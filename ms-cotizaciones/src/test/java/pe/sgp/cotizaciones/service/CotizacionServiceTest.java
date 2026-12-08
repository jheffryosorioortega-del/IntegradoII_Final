package pe.sgp.cotizaciones.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;
import pe.sgp.cotizaciones.client.SolicitudClient;
import pe.sgp.cotizaciones.dto.*;
import pe.sgp.cotizaciones.model.*;
import pe.sgp.cotizaciones.repository.CotizacionRepository;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Pruebas de las reglas de negocio del flujo de cotizaciones. No usan base de datos ni red:
 *  el repositorio es una versión en memoria y ms-solicitudes es un "doble" (Mockito).
 *  La hora está "congelada" y se avanza a mano para probar el vencimiento de 72 horas sin esperar. */
class CotizacionServiceTest {

    /** Reloj que se puede adelantar durante la prueba. */
    static class RelojMutable extends Clock {
        private Instant ahora;
        private final ZoneId zona;
        RelojMutable(Instant inicio, ZoneId zona) { this.ahora = inicio; this.zona = zona; }
        void avanzar(Duration d) { ahora = ahora.plus(d); }
        @Override public ZoneId getZone() { return zona; }
        @Override public Clock withZone(ZoneId z) { return new RelojMutable(ahora, z); }
        @Override public Instant instant() { return ahora; }
    }

    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private final Map<Long, Cotizacion> almacen = new LinkedHashMap<>();
    private long siguienteId = 1;

    private CotizacionRepository repo;
    private SolicitudClient solicitudes;
    private RelojMutable reloj;
    private CotizacionService servicio;

    @BeforeEach
    void preparar() {
        // 01/12/2026 10:00 hora de Lima
        reloj = new RelojMutable(LocalDateTime.of(2026, 12, 1, 10, 0).atZone(LIMA).toInstant(), LIMA);
        repo = mock(CotizacionRepository.class);
        solicitudes = mock(SolicitudClient.class);

        when(repo.saveAndFlush(any(Cotizacion.class))).thenAnswer(inv -> {
            Cotizacion c = inv.getArgument(0);
            if (c.getId() == null) {
                ReflectionTestUtils.setField(c, "id", siguienteId++);
                almacen.put(c.getId(), c);
            }
            return c;
        });
        when(repo.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(almacen.get(inv.<Long>getArgument(0))));
        when(repo.findByTokenPublico(anyString())).thenAnswer(inv -> almacen.values().stream()
                .filter(c -> inv.getArgument(0).equals(c.getTokenPublico())).findFirst());
        when(repo.findAllByOrderByFechaCreacionDesc()).thenAnswer(inv -> {
            List<Cotizacion> l = new ArrayList<>(almacen.values());
            Collections.reverse(l);
            return l;
        });
        when(repo.findByCodigoOrderByNumeroVersionAsc(anyString())).thenAnswer(inv -> almacen.values().stream()
                .filter(c -> inv.getArgument(0).equals(c.getCodigo()))
                .sorted(Comparator.comparingInt(Cotizacion::getNumeroVersion)).toList());
        when(repo.findBySolicitudIdAndEstadoIn(anyLong(), any())).thenAnswer(inv -> {
            Long sol = inv.getArgument(0);
            Collection<EstadoCotizacion> estados = inv.getArgument(1);
            return almacen.values().stream()
                    .filter(c -> sol.equals(c.getSolicitudId()) && estados.contains(c.getEstado())).toList();
        });

        solicitudDisponible("REGISTRADA");

        TransactionTemplate tx = new TransactionTemplate(mock(PlatformTransactionManager.class));
        servicio = new CotizacionService(repo, solicitudes, tx, reloj, 72);
    }

    /** Estado actual de la solicitud 1 en el "ms-solicitudes" simulado: cada cambiarEstado lo actualiza, como el real. */
    private String estadoSolicitud = "REGISTRADA";

    private void solicitudDisponible(String estado) {
        estadoSolicitud = estado;
        when(solicitudes.obtener(1L)).thenAnswer(inv -> Optional.of(
                new SolicitudDTO(1L, "SOL-000001", "María Quispe", "987654321", estadoSolicitud)));
        doAnswer(inv -> { estadoSolicitud = inv.getArgument(1); return null; })
                .when(solicitudes).cambiarEstado(anyLong(), anyString());
    }

    private static ItemRequest item(TipoItem tipo, String desc, String cant, String unidad, String precio) {
        ItemRequest i = new ItemRequest();
        i.setTipo(tipo);
        i.setDescripcion(desc);
        i.setCantidad(new BigDecimal(cant));
        i.setUnidad(unidad);
        i.setPrecioUnitario(new BigDecimal(precio));
        return i;
    }

    private static CotizacionRequest pedido() {
        CotizacionRequest r = new CotizacionRequest();
        r.setSolicitudId(1L);
        r.setAlcance("Cambio de bomba presurizadora y pruebas de funcionamiento");
        r.setAdelantoPorcentaje(50);
        r.setItems(new ArrayList<>(List.of(
                item(TipoItem.MATERIAL, "Bomba presurizadora 1 HP", "1", "und", "450.00"),
                item(TipoItem.MANO_DE_OBRA, "Instalación y pruebas", "1", "global", "150.00"))));
        return r;
    }

    private static HttpStatus estado(Throwable t) {
        return (HttpStatus) ((ResponseStatusException) t).getStatusCode();
    }

    // ================================================================ crear

    @Test
    @DisplayName("Crear: la solicitud no existe -> 404")
    void crear_solicitudInexistente() {
        when(solicitudes.obtener(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.crear(pedido()))
                .isInstanceOf(ResponseStatusException.class).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("Crear: una solicitud ya cerrada o en ejecución no admite cotizaciones -> 409")
    void crear_solicitudNoCotizable() {
        for (String e : new String[]{"CERRADA", "EN_EJECUCION", "PROGRAMADA"}) {
            solicitudDisponible(e);
            assertThatThrownBy(() -> servicio.crear(pedido()))
                    .isInstanceOf(ResponseStatusException.class).satisfies(x -> assertThat(estado(x)).isEqualTo(HttpStatus.CONFLICT));
        }
    }

    @Test
    @DisplayName("Crear: queda en borrador, con código COT-000001, versión 1 y los montos calculados por el servidor")
    void crear_ok() {
        CotizacionResponse r = servicio.crear(pedido());
        assertThat(r.estado()).isEqualTo(EstadoCotizacion.BORRADOR);
        assertThat(r.codigo()).isEqualTo("COT-000001");
        assertThat(r.numero()).isEqualTo("COT-000001-V1");
        assertThat(r.numeroVersion()).isEqualTo(1);
        assertThat(r.subtotalMateriales()).isEqualByComparingTo("450.00");
        assertThat(r.subtotalManoObra()).isEqualByComparingTo("150.00");
        assertThat(r.total()).isEqualByComparingTo("600.00");
        assertThat(r.baseImponible().add(r.igv())).isEqualByComparingTo("600.00");
        assertThat(r.adelantoMonto()).isEqualByComparingTo("300.00");
        assertThat(r.items()).hasSize(2);
        assertThat(r.items().get(0).subtotal()).isEqualByComparingTo("450.00");
        // copias de la solicitud (no hay clave foránea entre servicios)
        assertThat(r.solicitudCodigo()).isEqualTo("SOL-000001");
        assertThat(r.clienteNombre()).isEqualTo("María Quispe");
        assertThat(r.clienteTelefono()).isEqualTo("987654321");
        // un borrador todavía no tiene enlace público ni fechas de envío
        assertThat(r.tokenPublico()).isNull();
        assertThat(r.fechaVencimiento()).isNull();
    }

    @Test
    @DisplayName("Crear: si ya hay un borrador o una cotización vigente para la solicitud -> 409")
    void crear_yaEnCurso() {
        servicio.crear(pedido());
        assertThatThrownBy(() -> servicio.crear(pedido()))
                .isInstanceOf(ResponseStatusException.class).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("en curso");
    }

    @Test
    @DisplayName("Crear: un total en cero se rechaza (400)")
    void crear_totalCero() {
        CotizacionRequest r = pedido();
        r.setItems(new ArrayList<>(List.of(item(TipoItem.MATERIAL, "Cortesía", "1", "und", "0.00"))));
        assertThatThrownBy(() -> servicio.crear(r)).isInstanceOf(DatoInvalidoException.class).hasMessageContaining("mayor que cero");
    }

    @Test
    @DisplayName("Crear: un total que no cabe en la base de datos se rechaza (400), no se deja fallar con un error interno")
    void crear_totalEnorme() {
        CotizacionRequest r = pedido();
        r.setItems(new ArrayList<>(List.of(
                item(TipoItem.MATERIAL, "Uno", "99999.99", "und", "9999999.99"),
                item(TipoItem.MATERIAL, "Dos", "99999.99", "und", "9999999.99"))));
        assertThatThrownBy(() -> servicio.crear(r)).isInstanceOf(DatoInvalidoException.class).hasMessageContaining("máximo");
    }

    @Test
    @DisplayName("Crear: sin id de solicitud -> 400")
    void crear_sinSolicitud() {
        CotizacionRequest r = pedido();
        r.setSolicitudId(null);
        assertThatThrownBy(() -> servicio.crear(r)).isInstanceOf(DatoInvalidoException.class);
    }

    @Test
    @DisplayName("Crear: si otro pedido simultáneo gana la carrera, la base de datos lo rechaza y el resultado es 409 (no un error interno)")
    void crear_carreraPerdida() {
        doThrow(new org.springframework.dao.DataIntegrityViolationException(
                "no se pudo insertar", new RuntimeException("duplicate key value violates unique constraint \"uk_cotizacion_en_curso\"")))
                .when(repo).saveAndFlush(any(Cotizacion.class));
        assertThatThrownBy(() -> servicio.crear(pedido()))
                .isInstanceOf(ResponseStatusException.class).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("en curso");
    }

    @Test
    @DisplayName("Crear: un choque con otra restricción de la base de datos NO se disfraza de «ya hay una en curso»")
    void crear_otraRestriccionSePropaga() {
        doThrow(new org.springframework.dao.DataIntegrityViolationException(
                "no se pudo insertar", new RuntimeException("violates check constraint \"ck_cotizacion_montos\"")))
                .when(repo).saveAndFlush(any(Cotizacion.class));
        assertThatThrownBy(() -> servicio.crear(pedido())).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Crear: si la anterior fue enviada y ya venció, se puede crear una nueva y la vencida se guarda como VENCIDA")
    void crear_trasVencida() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        reloj.avanzar(Duration.ofHours(80));
        solicitudDisponible("COTIZADA");

        CotizacionResponse nueva = servicio.crear(pedido());
        assertThat(nueva.estado()).isEqualTo(EstadoCotizacion.BORRADOR);
        assertThat(almacen.get(id).getEstado()).isEqualTo(EstadoCotizacion.VENCIDA);      // guardada, ya no solo calculada
        assertThat(almacen.get(id).getSolicitudEnCurso()).isNull();                      // libera el candado de la solicitud
    }

    // ================================================================ servicios (mano de obra): solo monto

    private static ItemRequest servicio(String desc, String monto) {
        ItemRequest i = new ItemRequest();
        i.setTipo(TipoItem.MANO_DE_OBRA);
        i.setDescripcion(desc);
        i.setPrecioUnitario(new BigDecimal(monto));      // sin cantidad ni unidad: es el monto total del servicio
        return i;
    }

    @Test
    @DisplayName("Un servicio no lleva cantidad ni precio unitario: solo un monto. Se guarda como 1 × monto, unidad «serv»")
    void servicio_soloMonto() {
        CotizacionRequest r = pedido();
        r.setItems(new ArrayList<>(List.of(
                item(TipoItem.MATERIAL, "Cisterna nueva", "3", "und", "500.00"),
                servicio("Retiro e instalación de cisterna", "1000.00"))));
        CotizacionResponse c = servicio.crear(r);
        assertThat(c.total()).isEqualByComparingTo("2500.00");
        assertThat(c.subtotalMateriales()).isEqualByComparingTo("1500.00");
        assertThat(c.subtotalManoObra()).isEqualByComparingTo("1000.00");
        ItemResponse s = c.items().get(1);
        assertThat(s.tipo()).isEqualTo(TipoItem.MANO_DE_OBRA);
        assertThat(s.cantidad()).isEqualByComparingTo("1");
        assertThat(s.unidad()).isEqualTo("serv");
        assertThat(s.subtotal()).isEqualByComparingTo("1000.00");
    }

    @Test
    @DisplayName("Un servicio ignora la unidad que mande el cliente HTTP y siempre queda «serv»")
    void servicio_unidadSiempreServ() {
        CotizacionRequest r = pedido();
        ItemRequest s = servicio("Instalación", "200.00");
        s.setUnidad("global");
        s.setCantidad(BigDecimal.ONE);                    // 1 es válido (equivale a «sin cantidad»)
        r.setItems(new ArrayList<>(List.of(s)));
        assertThat(servicio.crear(r).items().get(0).unidad()).isEqualTo("serv");
    }

    @Test
    @DisplayName("Un servicio con cantidad distinta de 1 se rechaza (400): se cotiza por monto total, no por unidades")
    void servicio_conCantidadSeRechaza() {
        CotizacionRequest r = pedido();
        ItemRequest s = servicio("Instalación", "200.00");
        s.setCantidad(new BigDecimal("3"));
        r.setItems(new ArrayList<>(List.of(s)));
        assertThatThrownBy(() -> servicio.crear(r)).isInstanceOf(DatoInvalidoException.class)
                .hasMessageContaining("monto total")
                .satisfies(e -> assertThat(((DatoInvalidoException) e).getCampo()).isEqualTo("items[0].cantidad"));
    }

    @Test
    @DisplayName("Un MATERIAL sin cantidad o sin unidad sigue rechazándose, con el error en el campo correcto")
    void material_exigeCantidadYUnidad() {
        CotizacionRequest sinCantidad = pedido();
        ItemRequest m = item(TipoItem.MATERIAL, "Cisterna nueva", "1", "und", "500.00");
        m.setCantidad(null);
        sinCantidad.setItems(new ArrayList<>(List.of(m)));
        assertThatThrownBy(() -> servicio.crear(sinCantidad)).isInstanceOf(DatoInvalidoException.class)
                .satisfies(e -> assertThat(((DatoInvalidoException) e).getCampo()).isEqualTo("items[0].cantidad"));

        CotizacionRequest sinUnidad = pedido();
        ItemRequest m2 = item(TipoItem.MATERIAL, "Cisterna nueva", "1", "und", "500.00");
        m2.setUnidad("");
        sinUnidad.setItems(new ArrayList<>(List.of(m2)));
        assertThatThrownBy(() -> servicio.crear(sinUnidad)).isInstanceOf(DatoInvalidoException.class)
                .satisfies(e -> assertThat(((DatoInvalidoException) e).getCampo()).isEqualTo("items[0].unidad"));
    }

    @Test
    @DisplayName("Un servicio con monto en cero se rechaza igual que cualquier total en cero")
    void servicio_montoCero() {
        CotizacionRequest r = pedido();
        r.setItems(new ArrayList<>(List.of(servicio("Cortesía", "0.00"))));
        assertThatThrownBy(() -> servicio.crear(r)).isInstanceOf(DatoInvalidoException.class);
    }

    @Test
    @DisplayName("Al crear una versión nueva, los servicios se copian igual (1 × monto, «serv»)")
    void servicio_seCopiaEnNuevaVersion() {
        CotizacionRequest r = pedido();
        r.setItems(new ArrayList<>(List.of(servicio("Instalación", "300.00"))));
        Long id = servicio.crear(r).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        ItemResponse copia = servicio.nuevaVersion(id).items().get(0);
        assertThat(copia.unidad()).isEqualTo("serv");
        assertThat(copia.subtotal()).isEqualByComparingTo("300.00");
    }

    // ================================================================ editar

    @Test
    @DisplayName("Editar: un borrador se puede editar y los montos se recalculan")
    void editar_borrador() {
        Long id = servicio.crear(pedido()).id();
        CotizacionRequest cambio = pedido();
        cambio.setItems(new ArrayList<>(List.of(item(TipoItem.MATERIAL, "Tubo PVC", "10", "m", "12.50"))));
        CotizacionResponse r = servicio.editar(id, cambio);
        assertThat(r.total()).isEqualByComparingTo("125.00");
        assertThat(r.items()).hasSize(1);
    }

    @Test
    @DisplayName("Editar: una cotización ya enviada no se edita (hay que crear una versión nueva) -> 409")
    void editar_enviada() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.WHATSAPP);
        assertThatThrownBy(() -> servicio.editar(id, pedido()))
                .isInstanceOf(ResponseStatusException.class).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    // ================================================================ enviar

    @Test
    @DisplayName("Enviar: fija el vencimiento a 72 horas exactas, genera el enlace público y registra el canal")
    void enviar_fijaVencimiento() {
        Long id = servicio.crear(pedido()).id();
        CotizacionResponse r = servicio.enviar(id, CanalEnvio.WHATSAPP);
        assertThat(r.estado()).isEqualTo(EstadoCotizacion.ENVIADA);
        assertThat(r.fechaEnvio()).isEqualTo(LocalDateTime.of(2026, 12, 1, 10, 0));
        assertThat(r.fechaVencimiento()).isEqualTo(LocalDateTime.of(2026, 12, 4, 10, 0));
        assertThat(r.canalEnvio()).isEqualTo(CanalEnvio.WHATSAPP);
        assertThat(r.tokenPublico()).matches("[A-Za-z0-9_-]{43}");
        assertThat(r.minutosRestantes()).isEqualTo(72 * 60L);
    }

    @Test
    @DisplayName("Enviar: la solicitud pasa a COTIZADA, avanzando una etapa a la vez (así lo exige ms-solicitudes)")
    void enviar_actualizaSolicitud() {
        Long id = servicio.crear(pedido()).id();
        CotizacionResponse r = servicio.enviar(id, CanalEnvio.ENLACE);
        org.mockito.InOrder orden = inOrder(solicitudes);
        orden.verify(solicitudes).cambiarEstado(1L, "PENDIENTE_EVALUACION");
        orden.verify(solicitudes).cambiarEstado(1L, "COTIZADA");
        assertThat(estadoSolicitud).isEqualTo("COTIZADA");
        assertThat(r.syncPendiente()).isFalse();
    }

    @Test
    @DisplayName("Si la solicitud ya estaba en evaluación, solo da el paso que falta")
    void enviar_desdeEvaluacion() {
        Long id = servicio.crear(pedido()).id();
        solicitudDisponible("PENDIENTE_EVALUACION");
        servicio.enviar(id, CanalEnvio.ENLACE);
        verify(solicitudes, never()).cambiarEstado(1L, "PENDIENTE_EVALUACION");
        verify(solicitudes).cambiarEstado(1L, "COTIZADA");
    }

    @Test
    @DisplayName("Si falla a mitad del camino, queda pendiente y al reintentar continúa desde donde quedó (sin repetir pasos)")
    void sincronizacion_continuaDondeQuedo() {
        Long id = servicio.crear(pedido()).id();
        doThrow(new ResourceAccessException("se cayó")).when(solicitudes).cambiarEstado(1L, "COTIZADA");
        CotizacionResponse r = servicio.enviar(id, CanalEnvio.ENLACE);
        assertThat(r.syncPendiente()).isTrue();
        assertThat(estadoSolicitud).isEqualTo("PENDIENTE_EVALUACION");      // alcanzó el primer paso

        doAnswer(inv -> { estadoSolicitud = inv.getArgument(1); return null; })
                .when(solicitudes).cambiarEstado(1L, "COTIZADA");
        assertThat(servicio.sincronizar(id).syncPendiente()).isFalse();
        assertThat(estadoSolicitud).isEqualTo("COTIZADA");
        verify(solicitudes, times(1)).cambiarEstado(1L, "PENDIENTE_EVALUACION");   // no se repitió
    }

    @Test
    @DisplayName("Enviar por otro canal una cotización vigente: cambia el canal pero NO reinicia el plazo")
    void enviar_otroCanal() {
        Long id = servicio.crear(pedido()).id();
        CotizacionResponse primera = servicio.enviar(id, CanalEnvio.ENLACE);
        reloj.avanzar(Duration.ofHours(10));
        CotizacionResponse segunda = servicio.enviar(id, CanalEnvio.WHATSAPP);
        assertThat(segunda.canalEnvio()).isEqualTo(CanalEnvio.WHATSAPP);
        assertThat(segunda.fechaVencimiento()).isEqualTo(primera.fechaVencimiento());
        assertThat(segunda.tokenPublico()).isEqualTo(primera.tokenPublico());
    }

    @Test
    @DisplayName("Enviar: una cotización vencida ya no se puede reenviar -> 409")
    void enviar_vencida() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        reloj.avanzar(Duration.ofHours(73));
        assertThatThrownBy(() -> servicio.enviar(id, CanalEnvio.WHATSAPP))
                .isInstanceOf(ResponseStatusException.class).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    // ================================================================ vencimiento

    @Test
    @DisplayName("Vencimiento: pasadas las 72 horas la cotización se informa como VENCIDA (sin tarea programada)")
    void estadoEfectivo_vencida() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);

        reloj.avanzar(Duration.ofHours(71).plusMinutes(59));
        CotizacionResponse casi = servicio.obtener(id);
        assertThat(casi.estado()).isEqualTo(EstadoCotizacion.ENVIADA);
        assertThat(casi.minutosRestantes()).isEqualTo(1L);

        reloj.avanzar(Duration.ofMinutes(2));
        CotizacionResponse vencida = servicio.obtener(id);
        assertThat(vencida.estado()).isEqualTo(EstadoCotizacion.VENCIDA);
        assertThat(vencida.estadoAlmacenado()).isEqualTo(EstadoCotizacion.ENVIADA);
        assertThat(vencida.minutosRestantes()).isNull();
    }

    // ================================================================ aprobar / rechazar

    @Test
    @DisplayName("Aprobar: pasa a APROBADA, registra la fecha y la solicitud pasa a APROBADA")
    void aprobar_ok() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.PRESENCIAL);
        reloj.avanzar(Duration.ofHours(5));
        CotizacionResponse r = servicio.aprobar(id);
        assertThat(r.estado()).isEqualTo(EstadoCotizacion.APROBADA);
        assertThat(r.fechaDecision()).isEqualTo(LocalDateTime.of(2026, 12, 1, 15, 0));
        verify(solicitudes).cambiarEstado(1L, "COTIZADA");
        verify(solicitudes).cambiarEstado(eq(1L), eq("APROBADA"));
    }

    @Test
    @DisplayName("Aprobar: una cotización vencida no se puede aprobar -> 409 con el motivo")
    void aprobar_vencida() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        reloj.avanzar(Duration.ofHours(73));
        assertThatThrownBy(() -> servicio.aprobar(id))
                .isInstanceOf(ResponseStatusException.class).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("venció");
        verify(solicitudes, never()).cambiarEstado(1L, "APROBADA");
    }

    @Test
    @DisplayName("Aprobar: un borrador (aún no enviado) no se puede aprobar -> 409")
    void aprobar_borrador() {
        Long id = servicio.crear(pedido()).id();
        assertThatThrownBy(() -> servicio.aprobar(id))
                .isInstanceOf(ResponseStatusException.class).satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    @DisplayName("Aprobar dos veces: la segunda se rechaza -> 409")
    void aprobar_dosVeces() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        servicio.aprobar(id);
        assertThatThrownBy(() -> servicio.aprobar(id)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    @DisplayName("Rechazar: guarda el motivo y no cambia el estado de la solicitud")
    void rechazar_ok() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        CotizacionResponse r = servicio.rechazar(id, "El cliente encontró un precio menor");
        assertThat(r.estado()).isEqualTo(EstadoCotizacion.RECHAZADA);
        assertThat(r.motivoRechazo()).isEqualTo("El cliente encontró un precio menor");
        verify(solicitudes, never()).cambiarEstado(1L, "APROBADA");
    }

    @Test
    @DisplayName("Rechazar sin motivo es válido; rechazar una vencida no -> 409")
    void rechazar_casos() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        assertThat(servicio.rechazar(id, "   ").motivoRechazo()).isNull();

        solicitudDisponible("COTIZADA");
        Long id2 = servicio.nuevaVersion(id).id();
        servicio.enviar(id2, CanalEnvio.ENLACE);
        reloj.avanzar(Duration.ofHours(80));
        assertThatThrownBy(() -> servicio.rechazar(id2, null)).isInstanceOf(ResponseStatusException.class);
    }

    // ================================================================ sincronización con ms-solicitudes

    @Test
    @DisplayName("Si ms-solicitudes no responde, la cotización igual se guarda y queda marcada para reintentar")
    void sincronizacion_fallaYSeReintenta() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        doThrow(new ResourceAccessException("sin conexión")).when(solicitudes).cambiarEstado(1L, "APROBADA");

        CotizacionResponse r = servicio.aprobar(id);          // NO lanza error
        assertThat(r.estado()).isEqualTo(EstadoCotizacion.APROBADA);
        assertThat(r.syncPendiente()).isTrue();

        doNothing().when(solicitudes).cambiarEstado(1L, "APROBADA");
        assertThat(servicio.sincronizar(id).syncPendiente()).isFalse();
    }

    @Test
    @DisplayName("La sincronización nunca hace retroceder una solicitud (si ya está más adelante, no se toca)")
    void sincronizacion_noRetrocede() {
        solicitudDisponible("PROGRAMADA");
        // la solicitud ya está PROGRAMADA: no admite crear, así que se prepara la cotización antes y se cambia después
        solicitudDisponible("REGISTRADA");
        Long id = servicio.crear(pedido()).id();
        solicitudDisponible("PROGRAMADA");
        servicio.enviar(id, CanalEnvio.ENLACE);
        verify(solicitudes, never()).cambiarEstado(anyLong(), anyString());
    }

    @Test
    @DisplayName("Si la solicitud ya no existe al sincronizar, queda pendiente en vez de fallar")
    void sincronizacion_solicitudDesaparecida() {
        Long id = servicio.crear(pedido()).id();
        when(solicitudes.obtener(1L)).thenReturn(Optional.empty());
        assertThat(servicio.enviar(id, CanalEnvio.ENLACE).syncPendiente()).isTrue();
    }

    // ================================================================ nueva versión

    @Test
    @DisplayName("Nueva versión: copia el contenido en un borrador V2 y la anterior queda REEMPLAZADA (historial conservado)")
    void nuevaVersion_ok() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.WHATSAPP);
        CotizacionResponse v2 = servicio.nuevaVersion(id);
        assertThat(v2.numero()).isEqualTo("COT-000001-V2");
        assertThat(v2.estado()).isEqualTo(EstadoCotizacion.BORRADOR);
        assertThat(v2.total()).isEqualByComparingTo("600.00");
        assertThat(v2.items()).hasSize(2);
        assertThat(v2.tokenPublico()).isNull();                       // la V2 tiene su propio enlace al enviarse
        assertThat(servicio.obtener(id).estado()).isEqualTo(EstadoCotizacion.REEMPLAZADA);
        assertThat(servicio.versiones(id)).extracting(CotizacionResponse::numero)
                .containsExactly("COT-000001-V1", "COT-000001-V2");
    }

    @Test
    @DisplayName("Nueva versión: no se puede desde un borrador, una aprobada, una ya reemplazada ni una versión antigua -> 409")
    void nuevaVersion_noPermitida() {
        Long id = servicio.crear(pedido()).id();
        assertThatThrownBy(() -> servicio.nuevaVersion(id)).isInstanceOf(ResponseStatusException.class);   // borrador

        servicio.enviar(id, CanalEnvio.ENLACE);
        servicio.nuevaVersion(id);                                                                          // V2 (V1 -> reemplazada)
        assertThatThrownBy(() -> servicio.nuevaVersion(id)).isInstanceOf(ResponseStatusException.class);   // V1 ya reemplazada

        Long v2 = servicio.versiones(id).get(1).id();
        servicio.enviar(v2, CanalEnvio.ENLACE);
        servicio.aprobar(v2);
        assertThatThrownBy(() -> servicio.nuevaVersion(v2)).isInstanceOf(ResponseStatusException.class);   // aprobada
    }

    @Test
    @DisplayName("Nueva versión desde una cotización vencida o rechazada sí se permite")
    void nuevaVersion_desdeVencidaORechazada() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        reloj.avanzar(Duration.ofHours(100));
        assertThat(servicio.nuevaVersion(id).numeroVersion()).isEqualTo(2);

        solicitudDisponible("COTIZADA");
        Long v2 = servicio.versiones(id).get(1).id();
        servicio.enviar(v2, CanalEnvio.ENLACE);
        servicio.rechazar(v2, null);
        assertThat(servicio.nuevaVersion(v2).numeroVersion()).isEqualTo(3);
    }

    // ================================================================ vista pública

    @Test
    @DisplayName("Pública: un código con formato inválido responde 404 sin siquiera consultar la base de datos")
    void publica_formatoInvalido() {
        assertThatThrownBy(() -> servicio.publica("COT-000001")).isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.NOT_FOUND));
        verify(repo, never()).findByTokenPublico(anyString());
    }

    @Test
    @DisplayName("Pública: un código bien formado pero inexistente -> 404")
    void publica_inexistente() {
        assertThatThrownBy(() -> servicio.publica(TokenPublico.generar())).isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("Pública: la cotización enviada se ve con sus montos y el contador; el cliente ve su nombre pero no su teléfono")
    void publica_enviada() {
        Long id = servicio.crear(pedido()).id();
        String token = servicio.enviar(id, CanalEnvio.WHATSAPP).tokenPublico();
        reloj.avanzar(Duration.ofHours(24));
        PublicoResponse p = servicio.publica(token);
        assertThat(p.numero()).isEqualTo("COT-000001-V1");
        assertThat(p.estado()).isEqualTo(EstadoCotizacion.ENVIADA);
        assertThat(p.total()).isEqualByComparingTo("600.00");
        assertThat(p.items()).hasSize(2);
        assertThat(p.clienteNombre()).isEqualTo("María Quispe");
        assertThat(p.minutosRestantes()).isEqualTo(48 * 60L);
        assertThat(PublicoResponse.class.getRecordComponents()).extracting(c -> c.getName())
                .doesNotContain("clienteTelefono", "tokenPublico", "id", "solicitudId");
    }

    @Test
    @DisplayName("Pública: pasadas las 72 h se informa VENCIDA (la página no ofrece acciones)")
    void publica_vencida() {
        Long id = servicio.crear(pedido()).id();
        String token = servicio.enviar(id, CanalEnvio.ENLACE).tokenPublico();
        reloj.avanzar(Duration.ofHours(73));
        assertThat(servicio.publica(token).estado()).isEqualTo(EstadoCotizacion.VENCIDA);
    }

    // ================================================================ listado

    @Test
    @DisplayName("Listar: por defecto oculta las versiones reemplazadas y permite filtrar por solicitud y por estado")
    void listar_filtros() {
        Long id = servicio.crear(pedido()).id();
        servicio.enviar(id, CanalEnvio.ENLACE);
        servicio.nuevaVersion(id);

        assertThat(servicio.listar(null, null, false)).extracting(CotizacionResponse::numero).containsExactly("COT-000001-V2");
        assertThat(servicio.listar(null, null, true)).hasSize(2);
        assertThat(servicio.listar(null, EstadoCotizacion.REEMPLAZADA, false)).hasSize(1);
        assertThat(servicio.listar(99L, null, true)).isEmpty();
        assertThat(servicio.listar(1L, EstadoCotizacion.BORRADOR, false)).hasSize(1);
    }
}
