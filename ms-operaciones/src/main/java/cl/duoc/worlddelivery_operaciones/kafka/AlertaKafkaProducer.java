package cl.duoc.worlddelivery_operaciones.kafka;

import cl.duoc.worlddelivery_operaciones.messaging.FalloRecuperable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class AlertaKafkaProducer {
    private static final Logger log = LoggerFactory.getLogger(AlertaKafkaProducer.class);
    static final long DEFAULT_SEND_TIMEOUT_MS = 10_000L;

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaStreamingProperties props;
    private final ObjectMapper json;
    private final long sendTimeoutMs;

    @Autowired
    public AlertaKafkaProducer(KafkaTemplate<String, String> kafkaTemplate,
                               KafkaStreamingProperties props,
                               ObjectMapper json) {
        this(kafkaTemplate, props, json, DEFAULT_SEND_TIMEOUT_MS);
    }

    public AlertaKafkaProducer(KafkaTemplate<String, String> kafkaTemplate,
                               KafkaStreamingProperties props,
                               ObjectMapper json,
                               long sendTimeoutMs) {
        this.kafkaTemplate = kafkaTemplate;
        this.props = props;
        this.json = json;
        this.sendTimeoutMs = sendTimeoutMs;
    }

    public void publicar(AlertaOperacionalEvent alerta) {
        String topic = props.topics().pedidosAlertas().name();
        String key = String.valueOf(alerta.pedidoId());
        String payload = json.writeValueAsString(alerta);
        try {
            var result = kafkaTemplate.send(topic, key, payload).get(sendTimeoutMs, TimeUnit.MILLISECONDS);
            if (result != null && result.getRecordMetadata() != null) {
                var meta = result.getRecordMetadata();
                log.info("KAFKA_ALERTA_PUBLICADA topic={} partition={} offset={} key={} tipoAlerta={} severidad={}",
                    meta.topic(), meta.partition(), meta.offset(), key, alerta.tipoAlerta(), alerta.severidad());
            } else {
                log.info("KAFKA_ALERTA_PUBLICADA topic={} key={} tipoAlerta={} severidad={}",
                    topic, key, alerta.tipoAlerta(), alerta.severidad());
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("KAFKA_ALERTA_ERROR topic={} key={} alertaId={} causa=interrumpido",
                topic, key, alerta.alertaId());
            throw new FalloRecuperable("Envío interrumpido al publicar alerta en " + topic, ex);
        } catch (TimeoutException ex) {
            log.error("KAFKA_ALERTA_ERROR topic={} key={} alertaId={} causa=timeout_{}ms",
                topic, key, alerta.alertaId(), sendTimeoutMs);
            throw new FalloRecuperable("Timeout esperando confirmación de Kafka en " + topic, ex);
        } catch (ExecutionException ex) {
            Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
            log.error("KAFKA_ALERTA_ERROR topic={} key={} alertaId={} causa={}",
                topic, key, alerta.alertaId(), causa.getMessage());
            throw new FalloRecuperable("Error de broker al publicar alerta en " + topic, causa);
        } catch (RuntimeException ex) {
            log.error("KAFKA_ALERTA_ERROR topic={} key={} alertaId={} causa={}",
                topic, key, alerta.alertaId(), ex.getMessage());
            throw new FalloRecuperable("Error inesperado al publicar alerta en " + topic, ex);
        }
    }
}
