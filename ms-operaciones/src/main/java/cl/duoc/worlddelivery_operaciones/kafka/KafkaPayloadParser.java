package cl.duoc.worlddelivery_operaciones.kafka;

import jakarta.validation.Validator;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class KafkaPayloadParser {
    private final ObjectMapper json;
    private final Validator validator;

    public KafkaPayloadParser(ObjectMapper json, Validator validator) {
        this.json = json;
        this.validator = validator;
    }

    public <T> T parseAndValidate(String payload, Class<T> type) {
        if (payload == null || payload.isBlank()) {
            throw new PayloadInvalidoException("Payload Kafka vacío o nulo");
        }
        T dto;
        try {
            dto = json.readValue(payload, type);
        } catch (JacksonException ex) {
            throw new PayloadInvalidoException("JSON inválido para " + type.getSimpleName() + ": " + ex.getOriginalMessage(), ex);
        }
        if (dto == null) {
            throw new PayloadInvalidoException("DTO deserializado nulo para " + type.getSimpleName());
        }
        var violations = validator.validate(dto);
        if (!violations.isEmpty()) {
            String detail = violations.stream()
                .map(v -> v.getPropertyPath() + " " + v.getMessage())
                .sorted()
                .collect(Collectors.joining(", "));
            throw new PayloadInvalidoException("Payload inválido (" + type.getSimpleName() + "): " + detail);
        }
        return dto;
    }
}
