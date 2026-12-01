package cl.duoc.worlddelivery_kafka_admin.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.admin")
public record KafkaAdminProperties(
    @NotBlank String scope,
    @Min(1) int defaultPartitions,
    @Min(1) int defaultReplicas,
    @Min(1) int defaultMinInsyncReplicas,
    @Min(60000) long defaultRetentionMs,
    @NotBlank String operacionesUrl
) {}
