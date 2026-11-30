package pe.sgp.cotizaciones.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import pe.sgp.cotizaciones.model.Cotizacion;
import pe.sgp.cotizaciones.model.EstadoCotizacion;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CotizacionRepository extends JpaRepository<Cotizacion, Long> {

    // Los ítems se traen junto con la cotización (una sola consulta) para no hacer N consultas por cada fila.

    @Override
    @EntityGraph(attributePaths = "items")
    Optional<Cotizacion> findById(Long id);

    @EntityGraph(attributePaths = "items")
    Optional<Cotizacion> findByTokenPublico(String tokenPublico);

    @EntityGraph(attributePaths = "items")
    List<Cotizacion> findAllByOrderByFechaCreacionDesc();

    @EntityGraph(attributePaths = "items")
    List<Cotizacion> findByCodigoOrderByNumeroVersionAsc(String codigo);

    List<Cotizacion> findBySolicitudIdAndEstadoIn(Long solicitudId, Collection<EstadoCotizacion> estados);
}
