package cl.duoc.worlddelivery_operaciones.kafka;

public class PayloadInvalidoException extends RuntimeException {
    public PayloadInvalidoException(String message) {
        super(message);
    }

    public PayloadInvalidoException(String message, Throwable cause) {
        super(message, cause);
    }
}
