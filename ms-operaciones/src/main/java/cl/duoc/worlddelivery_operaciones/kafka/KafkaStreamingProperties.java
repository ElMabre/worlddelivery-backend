package cl.duoc.worlddelivery_operaciones.kafka;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.kafka")
public record KafkaStreamingProperties(
    boolean enabled,
    boolean autoStartup,
    @Min(1) int concurrency,
    @Min(1) int retryAttempts,
    @Min(100) long retryBackoffMs,
    @NotNull @Valid Topics topics,
    @NotNull @Valid Groups groups
) {
    public record Topics(
        @NotNull @Valid TopicSpec pedidosEventos,
        @NotNull @Valid TopicSpec pedidosAlertas,
        @NotNull @Valid TopicSpec pedidosDlt
    ) {}

    public record TopicSpec(
        @NotBlank String name,
        @Min(1) int partitions,
        @Min(1) int replicas,
        @Min(1) int minInsyncReplicas,
        @Min(60000) long retentionMs,
        @NotBlank String cleanupPolicy
    ) {}

    public record Groups(
        @NotBlank String analitica,
        @NotBlank String alertasMonitor,
        @NotBlank String alertasRegistro
    ) {}
}
