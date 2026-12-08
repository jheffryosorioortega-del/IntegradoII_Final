package pe.sgp.cotizaciones.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import pe.sgp.cotizaciones.calculo.CalculadoraMontos;
import pe.sgp.cotizaciones.calculo.CalculadoraMontos.Desglose;
import pe.sgp.cotizaciones.calculo.CalculadoraMontos.Linea;
import pe.sgp.cotizaciones.client.SolicitudClient;
import pe.sgp.cotizaciones.dto.*;
import pe.sgp.cotizaciones.model.*;
import pe.sgp.cotizaciones.repository.CotizacionRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Reglas de negocio de las cotizaciones (RF04).
 *
 *  Diseño importante: las llamadas HTTP a ms-solicitudes se hacen FUERA de las transacciones de base de datos,
 *  para no mantener una conexión abierta mientras se espera a otro servicio. Por eso el cambio de estado de la
 *  solicitud es "consistencia eventual": si ms-solicitudes no responde, la cotización igual se guarda, queda marcada
 *  como syncPendiente y se puede reintentar con sincronizar(). */
@Service
public class CotizacionService {

    private static final Logger LOG = LoggerFactory.getLogger(CotizacionService.class);
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Orden de los estados de una solicitud: la sincronización solo AVANZA, nunca retrocede una solicitud. */
    private static final List<String> ORDEN_SOLICITUD = List.of(
            "REGISTRADA", "PENDIENTE_EVALUACION", "COTIZADA", "APROBADA", "PROGRAMADA", "EN_EJECUCION", "CERRADA");
    private static final Set<String> SOLICITUD_NO_COTIZABLE = Set.of("PROGRAMADA", "EN_EJECUCION", "CERRADA");

    /** Unidad fija de los servicios (mano de obra). */
    static final String UNIDAD_SERVICIO = "serv";

    /** Tope razonable del total (cabe de sobra en NUMERIC(12,2)). */
    private static final BigDecimal TOTAL_MAXIMO = new BigDecimal("999999999.99");

    private final CotizacionRepository repo;
    private final SolicitudClient solicitudes;
    private final TransactionTemplate tx;
    private final Clock reloj;
    private final long vigenciaHoras;

    public CotizacionService(CotizacionRepository repo, SolicitudClient solicitudes, TransactionTemplate tx, Clock reloj,
                             @Value("${sgp.cotizaciones.vigencia-horas:72}") long vigenciaHoras) {
        this.repo = repo;
        this.solicitudes = solicitudes;
        this.tx = tx;
        this.reloj = reloj;
        this.vigenciaHoras = vigenciaHoras;
    }

    // ====================================================== operaciones ======================================================

    /** Crea un borrador (versión 1) para una solicitud existente. */
    public CotizacionResponse crear(CotizacionRequest req) {
        if (req.getSolicitudId() == null) {
            throw new DatoInvalidoException("solicitudId", "Indica la solicitud a cotizar.");
        }
        SolicitudDTO s = solicitudes.obtener(req.getSolicitudId())
                .orElseThrow(() -> noEncontrado("La solicitud no existe."));
        if (SOLICITUD_NO_COTIZABLE.contains(s.estado())) {
            throw conflicto("La solicitud ya está en estado " + s.estado() + " y no admite nuevas cotizaciones.");
        }
        try {
            return tx.execute(st -> {
                LocalDateTime ahora = ahora();
                for (Cotizacion e : repo.findBySolicitudIdAndEstadoIn(s.id(),
                        List.of(EstadoCotizacion.BORRADOR, EstadoCotizacion.ENVIADA, EstadoCotizacion.APROBADA))) {
                    EstadoCotizacion ef = efectivo(e, ahora);
                    if (ef == EstadoCotizacion.BORRADOR || ef == EstadoCotizacion.ENVIADA) {
                        throw conflicto("Ya hay una cotización en curso para esta solicitud (" + e.getNumero()
                                + "). Edítala o crea una nueva versión.");
                    }
                    if (ef == EstadoCotizacion.APROBADA) {
                        throw conflicto("Esta solicitud ya tiene una cotización aprobada (" + e.getNumero() + ").");
                    }
                    // Enviada pero con el plazo vencido: ya no está "en curso". Se guarda como VENCIDA para liberar el
                    // candado único de la solicitud y poder crear la nueva.
                    e.setEstado(EstadoCotizacion.VENCIDA);
                    repo.saveAndFlush(e);
                }
                Cotizacion c = new Cotizacion();
                c.setNumeroVersion(1);
                c.setSolicitudId(s.id());
                c.setSolicitudCodigo(s.codigo());
                c.setClienteNombre(s.clienteNombre());
                c.setClienteTelefono(s.clienteTelefono());
                c.setEstado(EstadoCotizacion.BORRADOR);
                c.setFechaCreacion(ahora);
                aplicarContenido(c, req);
                c = repo.saveAndFlush(c);   // si otro pedido simultáneo ya creó la cotización en curso, la base de datos lo rechaza aquí
                c.setCodigo(String.format("COT-%06d", c.getId()));   // el código usa el id, que solo se conoce al insertar
                return aResponse(repo.saveAndFlush(c), ahora);
            });
        } catch (DataIntegrityViolationException e) {
            if (esChoqueDeCotizacionEnCurso(e)) {
                throw conflicto("Ya hay una cotización en curso para esta solicitud. Recarga la página para verla.");
            }
            throw e;
        }
    }

    /** ¿La base de datos rechazó el INSERT por el candado único "una cotización en curso por solicitud"? */
    static boolean esChoqueDeCotizacionEnCurso(DataIntegrityViolationException e) {
        Throwable causa = e.getMostSpecificCause();
        String texto = (causa == null ? e.getMessage() : causa.getMessage());
        return texto != null && texto.toLowerCase().contains("uk_cotizacion_en_curso");
    }

    /** Edita un borrador. Una cotización ya enviada no se modifica: se crea una nueva versión. */
    public CotizacionResponse editar(Long id, CotizacionRequest req) {
        return tx.execute(st -> {
            Cotizacion c = cargar(id);
            if (c.getEstado() != EstadoCotizacion.BORRADOR) {
                throw conflicto("Solo se puede editar una cotización en borrador. Si ya la enviaste, crea una nueva versión.");
            }
            aplicarContenido(c, req);
            return aResponse(repo.saveAndFlush(c), ahora());
        });
    }

    /** Envía el borrador (fija vencimiento y genera el enlace público) o registra otro canal de una ya enviada vigente. */
    public CotizacionResponse enviar(Long id, CanalEnvio canal) {
        tx.execute(st -> {
            Cotizacion c = cargar(id);
            LocalDateTime ahora = ahora();
            if (c.getEstado() == EstadoCotizacion.BORRADOR) {
                c.setEstado(EstadoCotizacion.ENVIADA);
                c.setFechaEnvio(ahora);
                c.setFechaVencimiento(ahora.plusHours(vigenciaHoras));
                c.setTokenPublico(TokenPublico.generar());
                c.setCanalEnvio(canal);
            } else if (efectivo(c, ahora) == EstadoCotizacion.ENVIADA) {
                c.setCanalEnvio(canal);   // otro canal para la misma cotización: no se reinicia el plazo
            } else {
                throw conflicto("Solo se puede enviar una cotización en borrador, o una enviada que siga vigente.");
            }
            repo.saveAndFlush(c);
            return null;
        });
        return sincronizar(id);
    }

    public CotizacionResponse aprobar(Long id) {
        tx.execute(st -> {
            Cotizacion c = cargar(id);
            LocalDateTime ahora = ahora();
            exigirEnviadaVigente(c, ahora, "aprobar");
            c.setEstado(EstadoCotizacion.APROBADA);
            c.setFechaDecision(ahora);
            repo.saveAndFlush(c);
            return null;
        });
        return sincronizar(id);
    }

    public CotizacionResponse rechazar(Long id, String motivo) {
        return tx.execute(st -> {
            Cotizacion c = cargar(id);
            LocalDateTime ahora = ahora();
            exigirEnviadaVigente(c, ahora, "rechazar");
            c.setEstado(EstadoCotizacion.RECHAZADA);
            c.setFechaDecision(ahora);
            c.setMotivoRechazo(motivo == null || motivo.isBlank() ? null : motivo);
            return aResponse(repo.saveAndFlush(c), ahora);
        });
    }

    /** Copia la cotización como una versión nueva en borrador; la anterior queda REEMPLAZADA y se conserva el historial. */
    public CotizacionResponse nuevaVersion(Long id) {
        return tx.execute(st -> {
            Cotizacion actual = cargar(id);
            LocalDateTime ahora = ahora();
            switch (actual.getEstado()) {
                case BORRADOR -> throw conflicto("Esta cotización sigue en borrador: edítala directamente.");
                case APROBADA -> throw conflicto("Una cotización aprobada no se reemplaza.");
                case REEMPLAZADA -> throw conflicto("Ya existe una versión más reciente de esta cotización.");
                default -> { /* ENVIADA, RECHAZADA o VENCIDA: se puede reemplazar */ }
            }
            List<Cotizacion> versiones = repo.findByCodigoOrderByNumeroVersionAsc(actual.getCodigo());
            int ultima = versiones.get(versiones.size() - 1).getNumeroVersion();
            if (actual.getNumeroVersion() != ultima) {
                throw conflicto("Solo la última versión se puede reemplazar.");
            }
            Cotizacion n = new Cotizacion();
            n.setCodigo(actual.getCodigo());
            n.setNumeroVersion(ultima + 1);
            n.setSolicitudId(actual.getSolicitudId());
            n.setSolicitudCodigo(actual.getSolicitudCodigo());
            n.setClienteNombre(actual.getClienteNombre());
            n.setClienteTelefono(actual.getClienteTelefono());
            n.setEstado(EstadoCotizacion.BORRADOR);
            n.setFechaCreacion(ahora);
            n.setAlcance(actual.getAlcance());
            n.setExclusiones(actual.getExclusiones());
            n.setCondiciones(actual.getCondiciones());
            n.setFormaPago(actual.getFormaPago());
            n.setAdelantoPorcentaje(actual.getAdelantoPorcentaje());
            n.setSubtotalMateriales(actual.getSubtotalMateriales());
            n.setSubtotalManoObra(actual.getSubtotalManoObra());
            n.setTotal(actual.getTotal());
            List<ItemCotizacion> copia = new ArrayList<>();
            for (ItemCotizacion o : actual.getItems()) {
                ItemCotizacion it = new ItemCotizacion();
                it.setTipo(o.getTipo());
                it.setDescripcion(o.getDescripcion());
                it.setCantidad(o.getCantidad());
                it.setUnidad(o.getUnidad());
                it.setPrecioUnitario(o.getPrecioUnitario());
                it.setSubtotal(o.getSubtotal());
                copia.add(it);
            }
            n.reemplazarItems(copia);
            actual.setEstado(EstadoCotizacion.REEMPLAZADA);
            repo.saveAndFlush(actual);
            return aResponse(repo.saveAndFlush(n), ahora);
        });
    }

    /** Avisa a ms-solicitudes del estado de la cotización (ENVIADA -> COTIZADA, APROBADA -> APROBADA).
     *  Si no responde, no falla: marca la cotización como syncPendiente para reintentar. */
    public CotizacionResponse sincronizar(Long id) {
        record Datos(Long solicitudId, EstadoCotizacion estado) { }
        Datos d = tx.execute(st -> {
            Cotizacion c = cargar(id);
            return new Datos(c.getSolicitudId(), c.getEstado());
        });
        String destino = switch (d.estado()) {
            case ENVIADA -> "COTIZADA";
            case APROBADA -> "APROBADA";
            default -> null;
        };
        boolean pendiente = false;
        if (destino != null) {
            try {
                pendiente = !avanzarSolicitud(d.solicitudId(), destino);
            } catch (RuntimeException e) {
                LOG.warn("No se pudo actualizar la solicitud {} a {}: {}", d.solicitudId(), destino, e.getMessage());
                pendiente = true;
            }
        }
        boolean marca = pendiente;
        return tx.execute(st -> {
            Cotizacion c = cargar(id);
            c.setSyncPendiente(marca);
            return aResponse(repo.saveAndFlush(c), ahora());
        });
    }

    // ======================================================= consultas =======================================================

    public CotizacionResponse obtener(Long id) {
        return tx.execute(st -> aResponse(cargar(id), ahora()));
    }

    /** Lista cotizaciones (las más recientes primero). Por defecto oculta las versiones ya reemplazadas. */
    public List<CotizacionResponse> listar(Long solicitudId, EstadoCotizacion estado, boolean incluirReemplazadas) {
        return tx.execute(st -> {
            LocalDateTime ahora = ahora();
            return repo.findAllByOrderByFechaCreacionDesc().stream()
                    .filter(c -> solicitudId == null || solicitudId.equals(c.getSolicitudId()))
                    .map(c -> aResponse(c, ahora))
                    .filter(r -> estado == null || r.estado() == estado)
                    .filter(r -> incluirReemplazadas || estado == EstadoCotizacion.REEMPLAZADA
                            || r.estado() != EstadoCotizacion.REEMPLAZADA)
                    .toList();
        });
    }

    public List<CotizacionResponse> versiones(Long id) {
        return tx.execute(st -> {
            LocalDateTime ahora = ahora();
            return repo.findByCodigoOrderByNumeroVersionAsc(cargar(id).getCodigo()).stream()
                    .map(c -> aResponse(c, ahora)).toList();
        });
    }

    /** Vista del cliente. Un borrador nunca se muestra; un código con formato inválido ni siquiera llega a la base. */
    public PublicoResponse publica(String token) {
        if (!TokenPublico.tieneFormatoValido(token)) {
            throw noEncontrado("La cotización no existe.");
        }
        return tx.execute(st -> {
            Cotizacion c = repo.findByTokenPublico(token).orElseThrow(() -> noEncontrado("La cotización no existe."));
            if (c.getEstado() == EstadoCotizacion.BORRADOR) throw noEncontrado("La cotización no existe.");
            return aPublico(c, ahora());
        });
    }

    // ======================================================== internos =======================================================

    private LocalDateTime ahora() {
        return LocalDateTime.now(reloj);
    }

    private Cotizacion cargar(Long id) {
        return repo.findById(id).orElseThrow(() -> noEncontrado("Cotización no encontrada."));
    }

    /** Estado "efectivo": una cotización enviada cuyo plazo ya pasó está VENCIDA (no se guarda, se calcula). */
    private static EstadoCotizacion efectivo(Cotizacion c, LocalDateTime ahora) {
        if (c.getEstado() == EstadoCotizacion.ENVIADA && c.getFechaVencimiento() != null
                && ahora.isAfter(c.getFechaVencimiento())) {
            return EstadoCotizacion.VENCIDA;
        }
        return c.getEstado();
    }

    private void exigirEnviadaVigente(Cotizacion c, LocalDateTime ahora, String accion) {
        EstadoCotizacion ef = efectivo(c, ahora);
        if (ef == EstadoCotizacion.VENCIDA) {
            throw conflicto("La cotización venció el " + c.getFechaVencimiento().format(FECHA)
                    + ". Crea una nueva versión para poder " + accion + "la.");
        }
        if (ef != EstadoCotizacion.ENVIADA) {
            throw conflicto("Solo se puede " + accion + " una cotización enviada (estado actual: "
                    + ef.getEtiqueta() + ").");
        }
    }

    /** Copia los datos del pedido a la cotización y RECALCULA los montos: lo que diga el cliente HTTP sobre totales no cuenta. */
    private void aplicarContenido(Cotizacion c, CotizacionRequest req) {
        List<ItemCotizacion> items = new ArrayList<>();
        List<Linea> lineas = new ArrayList<>();
        for (int i = 0; i < req.getItems().size(); i++) {
            ItemRequest r = req.getItems().get(i);
            if (r == null) throw new DatoInvalidoException("items", "Hay una fila de ítem vacía.");
            ItemCotizacion it = new ItemCotizacion();
            it.setTipo(r.getTipo());
            it.setDescripcion(r.getDescripcion());
            if (r.getTipo() == TipoItem.MANO_DE_OBRA) {
                // Un SERVICIO se cobra por un monto total: no lleva cantidad ni precio unitario. Se guarda como 1 × monto, unidad "serv"
                // (así la base de datos y el cálculo no cambian) y las pantallas muestran "—" en esas dos columnas.
                if (r.getCantidad() != null && r.getCantidad().compareTo(BigDecimal.ONE) != 0) {
                    throw new DatoInvalidoException("items[" + i + "].cantidad", "Un servicio se cotiza por un monto total: no lleva cantidad.");
                }
                it.setCantidad(BigDecimal.ONE.setScale(2, RoundingMode.HALF_UP));
                it.setUnidad(UNIDAD_SERVICIO);
            } else {
                if (r.getCantidad() == null) throw new DatoInvalidoException("items[" + i + "].cantidad", "Indica la cantidad");
                if (r.getUnidad() == null) throw new DatoInvalidoException("items[" + i + "].unidad", "Indica la unidad");
                it.setCantidad(r.getCantidad().setScale(2, RoundingMode.HALF_UP));
                it.setUnidad(r.getUnidad());
            }
            it.setPrecioUnitario(r.getPrecioUnitario().setScale(2, RoundingMode.HALF_UP));
            it.setSubtotal(CalculadoraMontos.subtotalLinea(it.getCantidad(), it.getPrecioUnitario()));
            items.add(it);
            lineas.add(new Linea(it.getTipo(), it.getCantidad(), it.getPrecioUnitario()));
        }
        Desglose d = CalculadoraMontos.calcular(lineas);
        if (d.total().signum() <= 0) {
            throw new DatoInvalidoException("items", "El total de la cotización debe ser mayor que cero.");
        }
        if (d.total().compareTo(TOTAL_MAXIMO) > 0) {
            throw new DatoInvalidoException("items", "El total supera el máximo permitido (S/ 999 999 999,99).");
        }
        c.setAlcance(req.getAlcance());
        c.setExclusiones(vacioANulo(req.getExclusiones()));
        c.setCondiciones(vacioANulo(req.getCondiciones()));
        c.setFormaPago(vacioANulo(req.getFormaPago()));
        c.setAdelantoPorcentaje(req.getAdelantoPorcentaje());
        c.setSubtotalMateriales(d.subtotalMateriales());
        c.setSubtotalManoObra(d.subtotalManoObra());
        c.setTotal(d.total());
        c.reemplazarItems(items);
    }

    /** @return true si la solicitud quedó en el estado destino (o ya estaba más adelante); false si la solicitud no existe. */
    private boolean avanzarSolicitud(Long solicitudId, String destino) {
        Optional<SolicitudDTO> s = solicitudes.obtener(solicitudId);
        if (s.isEmpty()) return false;
        int actual = ORDEN_SOLICITUD.indexOf(s.get().estado());
        int meta = ORDEN_SOLICITUD.indexOf(destino);
        if (actual < 0 || meta < 0) return false;
        // ms-solicitudes solo permite avanzar UNA etapa a la vez (REGISTRADA → PENDIENTE_EVALUACION → COTIZADA → APROBADA),
        // así que se recorre el camino paso a paso. Si falla a mitad, la cotización queda "pendiente" y al reintentar
        // se continúa desde la etapa donde quedó la solicitud (nunca retrocede).
        for (int i = actual + 1; i <= meta; i++) {
            solicitudes.cambiarEstado(solicitudId, ORDEN_SOLICITUD.get(i));
        }
        return true;
    }

    private static String vacioANulo(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static ResponseStatusException noEncontrado(String mensaje) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, mensaje);
    }

    private static ResponseStatusException conflicto(String mensaje) {
        return new ResponseStatusException(HttpStatus.CONFLICT, mensaje);
    }

    private static Long minutosRestantes(Cotizacion c, EstadoCotizacion efectivo, LocalDateTime ahora) {
        if (efectivo != EstadoCotizacion.ENVIADA || c.getFechaVencimiento() == null) return null;
        return Math.max(0, Duration.between(ahora, c.getFechaVencimiento()).toMinutes());
    }

    private CotizacionResponse aResponse(Cotizacion c, LocalDateTime ahora) {
        EstadoCotizacion ef = efectivo(c, ahora);
        BigDecimal base = CalculadoraMontos.baseImponible(c.getTotal());
        List<ItemResponse> items = c.getItems().stream()
                .map(i -> new ItemResponse(i.getOrden(), i.getTipo(), i.getDescripcion(), i.getCantidad(),
                        i.getUnidad(), i.getPrecioUnitario(), i.getSubtotal()))
                .toList();
        return new CotizacionResponse(c.getId(), c.getCodigo(), c.getNumeroVersion(), c.getNumero(),
                c.getSolicitudId(), c.getSolicitudCodigo(), c.getClienteNombre(), c.getClienteTelefono(),
                ef, c.getEstado(), c.getAlcance(), c.getExclusiones(), c.getCondiciones(), c.getFormaPago(),
                c.getAdelantoPorcentaje(), CalculadoraMontos.adelanto(c.getTotal(), c.getAdelantoPorcentaje()),
                items, c.getSubtotalMateriales(), c.getSubtotalManoObra(), c.getTotal(), base, c.getTotal().subtract(base),
                c.getFechaCreacion(), c.getFechaEnvio(), c.getFechaVencimiento(), c.getFechaDecision(),
                c.getCanalEnvio(), c.getTokenPublico(), c.getMotivoRechazo(), c.isSyncPendiente(),
                minutosRestantes(c, ef, ahora));
    }

    private PublicoResponse aPublico(Cotizacion c, LocalDateTime ahora) {
        EstadoCotizacion ef = efectivo(c, ahora);
        BigDecimal base = CalculadoraMontos.baseImponible(c.getTotal());
        List<PublicoResponse.ItemPublico> items = c.getItems().stream()
                .map(i -> new PublicoResponse.ItemPublico(i.getOrden(), i.getTipo(), i.getDescripcion(), i.getCantidad(),
                        i.getUnidad(), i.getPrecioUnitario(), i.getSubtotal()))
                .toList();
        return new PublicoResponse(c.getNumero(), ef, c.getClienteNombre(), c.getSolicitudCodigo(),
                c.getAlcance(), c.getExclusiones(), c.getCondiciones(), c.getFormaPago(),
                c.getAdelantoPorcentaje(), CalculadoraMontos.adelanto(c.getTotal(), c.getAdelantoPorcentaje()),
                items, c.getSubtotalMateriales(), c.getSubtotalManoObra(), c.getTotal(), base, c.getTotal().subtract(base),
                c.getFechaEnvio(), c.getFechaVencimiento(), c.getFechaDecision(), minutosRestantes(c, ef, ahora));
    }
}
