package cl.duoc.worlddelivery_kafka_admin.api;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiErrors {
    public record ErrorBody(String message) {}

    @ExceptionHandler({
        MethodArgumentNotValidException.class,
        HandlerMethodValidationException.class,
        HttpMessageNotReadableException.class
    })
    ResponseEntity<ErrorBody> badRequest(Exception ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorBody("Solicitud invalida: verifica nombre del topico, particiones, replicas y configuraciones"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ErrorBody> status(ResponseStatusException ex) {
        String reason = ex.getReason() != null ? ex.getReason() : "Error procesando solicitud Kafka";
        return ResponseEntity.status(ex.getStatusCode()).body(new ErrorBody(reason));
    }
}
