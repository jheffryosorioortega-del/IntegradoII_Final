package pe.sgp.cotizaciones.controller;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;
import pe.sgp.cotizaciones.service.DatoInvalidoException;

import java.util.LinkedHashMap;
import java.util.Map;

/** Respuestas de error con un formato fijo: {"mensaje": "...", "errores": {"campo": "mensaje"}}.
 *  ms-frontend lee "errores" para pintar cada mensaje junto a su campo, y "mensaje" para los avisos generales. */
@RestControllerAdvice
public class ErroresApi {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> datosInvalidos(MethodArgumentNotValidException e) {
        Map<String, String> errores = new LinkedHashMap<>();
        for (FieldError fe : e.getBindingResult().getFieldErrors()) {
            errores.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("mensaje", "Hay datos que no son válidos.");
        cuerpo.put("errores", errores);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(cuerpo);
    }

    /** Regla de negocio incumplida en un campo concreto (por ejemplo, total en cero). */
    @ExceptionHandler(DatoInvalidoException.class)
    public ResponseEntity<Map<String, Object>> datoInvalido(DatoInvalidoException e) {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("mensaje", e.getMessage());
        cuerpo.put("errores", Map.of(e.getCampo(), e.getMessage()));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(cuerpo);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> cuerpoIlegible(HttpMessageNotReadableException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("mensaje", "El cuerpo de la petición no es válido."));
    }

    /** 404 y 409 con el mensaje en español (Spring, por defecto, no lo muestra). */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> estado(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("mensaje", e.getReason() == null ? "Error" : e.getReason()));
    }

    /** Dos personas modificaron a la vez la misma cotización: la segunda recibe un conflicto en vez de pisar el cambio. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> choque(ObjectOptimisticLockingFailureException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("mensaje", "La cotización fue modificada por otra persona. Recárgala e inténtalo de nuevo."));
    }

    /** Red de seguridad: cualquier otro choque con una restricción de la base de datos se informa como conflicto, no como error interno. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> restriccion(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("mensaje", "La operación choca con otra cotización existente. Recarga la página e inténtalo de nuevo."));
    }

    @ExceptionHandler(HttpClientErrorException.class)
    public ResponseEntity<Map<String, Object>> solicitudesRechazo(HttpClientErrorException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("mensaje", "El servicio de solicitudes rechazó la operación."));
    }

    /** ms-solicitudes no responde: se informa 503 en lugar de un error interno. */
    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<Map<String, Object>> solicitudesCaido(ResourceAccessException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("mensaje", "El servicio de solicitudes no está disponible en este momento."));
    }
}
