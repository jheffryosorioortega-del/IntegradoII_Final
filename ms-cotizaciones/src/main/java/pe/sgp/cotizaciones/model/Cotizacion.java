package pe.sgp.cotizaciones.model;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Cabecera de la cotización. Vive solo en la base de datos de ms-cotizaciones.
 *  El esquema real lo define Flyway (db/migration); las anotaciones deben coincidir con él.
 *
 *  solicitudId es solo un número de referencia (sin clave foránea: la solicitud está en la base de otro servicio);
 *  por eso se guardan copias del código de la solicitud y de los datos del cliente. */
@Entity
public class Cotizacion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** COT-000123. Todas las versiones de una misma cotización comparten el código. */
    @Column(length = 20)
    private String codigo;

    @Column(name = "numero_version", nullable = false)
    private int numeroVersion = 1;

    @Column(name = "solicitud_id", nullable = false)
    private Long solicitudId;

    /** Candado contra duplicados: vale el id de la solicitud mientras esta cotización está EN CURSO (borrador, enviada
     *  o aprobada) y queda vacío en cualquier otro estado. Como la columna es UNIQUE, la base de datos misma impide
     *  que dos pedidos simultáneos creen dos cotizaciones en curso para la misma solicitud (la revisión previa en
     *  el código no basta: ambos pedidos podrían revisar a la vez y pasar). Se mantiene sola en los setters. */
    @Column(name = "solicitud_en_curso")
    private Long solicitudEnCurso;

    @Column(name = "solicitud_codigo", nullable = false, length = 20)
    private String solicitudCodigo;

    @Column(name = "cliente_nombre", nullable = false, length = 60)
    private String clienteNombre;

    @Column(name = "cliente_telefono", nullable = false, length = 9)
    private String clienteTelefono;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 15)
    private EstadoCotizacion estado = EstadoCotizacion.BORRADOR;

    @Column(nullable = false, length = 1000)
    private String alcance;

    @Column(length = 600)
    private String exclusiones;

    @Column(length = 600)
    private String condiciones;

    @Column(name = "forma_pago", length = 200)
    private String formaPago;

    @Column(name = "adelanto_porcentaje", nullable = false)
    private int adelantoPorcentaje;

    @Column(name = "subtotal_materiales", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotalMateriales = BigDecimal.ZERO;

    @Column(name = "subtotal_mano_obra", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotalManoObra = BigDecimal.ZERO;

    /** Total con IGV incluido. */
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_envio")
    private LocalDateTime fechaEnvio;

    @Column(name = "fecha_vencimiento")
    private LocalDateTime fechaVencimiento;

    @Column(name = "fecha_decision")
    private LocalDateTime fechaDecision;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "canal_envio", length = 15)
    private CanalEnvio canalEnvio;

    /** Código largo y aleatorio del enlace público. Se genera recién al enviar. */
    @Column(name = "token_publico", unique = true, length = 64)
    private String tokenPublico;

    @Column(name = "motivo_rechazo", length = 300)
    private String motivoRechazo;

    /** true si no se pudo avisar a ms-solicitudes del cambio de estado (se reintenta con "sincronizar"). */
    @Column(name = "sync_pendiente", nullable = false)
    private boolean syncPendiente;

    /** Control de concurrencia: si dos personas modifican a la vez la misma cotización, la segunda recibe un conflicto. */
    @Version
    @Column(name = "version_fila")
    private Long versionFila;

    @OneToMany(mappedBy = "cotizacion", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orden ASC")
    private List<ItemCotizacion> items = new ArrayList<>();

    private void actualizarSolicitudEnCurso() {
        boolean enCurso = estado == EstadoCotizacion.BORRADOR || estado == EstadoCotizacion.ENVIADA
                || estado == EstadoCotizacion.APROBADA;
        this.solicitudEnCurso = enCurso ? solicitudId : null;
    }

    /** COT-000123-V2 */
    public String getNumero() {
        return codigo == null ? null : codigo + "-V" + numeroVersion;
    }

    /** Reemplaza todos los ítems por los nuevos, numerándolos en orden. */
    public void reemplazarItems(List<ItemCotizacion> nuevos) {
        items.clear();
        int n = 1;
        for (ItemCotizacion it : nuevos) {
            it.setCotizacion(this);
            it.setOrden(n++);
            items.add(it);
        }
    }

    public Long getId() { return id; }
    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }
    public int getNumeroVersion() { return numeroVersion; }
    public void setNumeroVersion(int numeroVersion) { this.numeroVersion = numeroVersion; }
    public Long getSolicitudId() { return solicitudId; }
    public void setSolicitudId(Long solicitudId) { this.solicitudId = solicitudId; actualizarSolicitudEnCurso(); }
    public Long getSolicitudEnCurso() { return solicitudEnCurso; }
    public String getSolicitudCodigo() { return solicitudCodigo; }
    public void setSolicitudCodigo(String solicitudCodigo) { this.solicitudCodigo = solicitudCodigo; }
    public String getClienteNombre() { return clienteNombre; }
    public void setClienteNombre(String clienteNombre) { this.clienteNombre = clienteNombre; }
    public String getClienteTelefono() { return clienteTelefono; }
    public void setClienteTelefono(String clienteTelefono) { this.clienteTelefono = clienteTelefono; }
    public EstadoCotizacion getEstado() { return estado; }
    public void setEstado(EstadoCotizacion estado) { this.estado = estado; actualizarSolicitudEnCurso(); }
    public String getAlcance() { return alcance; }
    public void setAlcance(String alcance) { this.alcance = alcance; }
    public String getExclusiones() { return exclusiones; }
    public void setExclusiones(String exclusiones) { this.exclusiones = exclusiones; }
    public String getCondiciones() { return condiciones; }
    public void setCondiciones(String condiciones) { this.condiciones = condiciones; }
    public String getFormaPago() { return formaPago; }
    public void setFormaPago(String formaPago) { this.formaPago = formaPago; }
    public int getAdelantoPorcentaje() { return adelantoPorcentaje; }
    public void setAdelantoPorcentaje(int adelantoPorcentaje) { this.adelantoPorcentaje = adelantoPorcentaje; }
    public BigDecimal getSubtotalMateriales() { return subtotalMateriales; }
    public void setSubtotalMateriales(BigDecimal subtotalMateriales) { this.subtotalMateriales = subtotalMateriales; }
    public BigDecimal getSubtotalManoObra() { return subtotalManoObra; }
    public void setSubtotalManoObra(BigDecimal subtotalManoObra) { this.subtotalManoObra = subtotalManoObra; }
    public BigDecimal getTotal() { return total; }
    public void setTotal(BigDecimal total) { this.total = total; }
    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }
    public LocalDateTime getFechaEnvio() { return fechaEnvio; }
    public void setFechaEnvio(LocalDateTime fechaEnvio) { this.fechaEnvio = fechaEnvio; }
    public LocalDateTime getFechaVencimiento() { return fechaVencimiento; }
    public void setFechaVencimiento(LocalDateTime fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }
    public LocalDateTime getFechaDecision() { return fechaDecision; }
    public void setFechaDecision(LocalDateTime fechaDecision) { this.fechaDecision = fechaDecision; }
    public CanalEnvio getCanalEnvio() { return canalEnvio; }
    public void setCanalEnvio(CanalEnvio canalEnvio) { this.canalEnvio = canalEnvio; }
    public String getTokenPublico() { return tokenPublico; }
    public void setTokenPublico(String tokenPublico) { this.tokenPublico = tokenPublico; }
    public String getMotivoRechazo() { return motivoRechazo; }
    public void setMotivoRechazo(String motivoRechazo) { this.motivoRechazo = motivoRechazo; }
    public boolean isSyncPendiente() { return syncPendiente; }
    public void setSyncPendiente(boolean syncPendiente) { this.syncPendiente = syncPendiente; }
    public Long getVersionFila() { return versionFila; }
    public List<ItemCotizacion> getItems() { return items; }
}
