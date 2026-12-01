package cl.duoc.worlddelivery_backend.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.kafka")
public record KafkaProducerProperties(
    boolean enabled,
    @NotBlank String pedidosTopic,
    @NotBlank String alertasTopic
) {}
