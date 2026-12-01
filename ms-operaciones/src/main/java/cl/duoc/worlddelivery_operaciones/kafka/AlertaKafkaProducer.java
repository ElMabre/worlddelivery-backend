package cl.duoc.worlddelivery_operaciones.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class AlertaKafkaProducer {
    private static final Logger log = LoggerFactory.getLogger(AlertaKafkaProducer.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaStreamingProperties props;
    private final ObjectMapper json;

    public AlertaKafkaProducer(KafkaTemplate<String, String> kafkaTemplate,
                               KafkaStreamingProperties props,
                               ObjectMapper json) {
        this.kafkaTemplate = kafkaTemplate;
        this.props = props;
        this.json = json;
    }

    public void publicar(AlertaOperacionalEvent alerta) {
        String topic = props.topics().pedidosAlertas().name();
        String key = String.valueOf(alerta.pedidoId());
        String payload = json.writeValueAsString(alerta);
        kafkaTemplate.send(topic, key, payload).whenComplete((result, ex) -> {
            if (ex != null) {
                log.error("KAFKA_ALERTA_ERROR topic={} key={} alertaId={} causa={}",
                    topic, key, alerta.alertaId(), ex.getMessage());
            } else if (result != null && result.getRecordMetadata() != null) {
                var meta = result.getRecordMetadata();
                log.info("KAFKA_ALERTA_PUBLICADA topic={} partition={} offset={} key={} tipoAlerta={} severidad={}",
                    meta.topic(), meta.partition(), meta.offset(), key, alerta.tipoAlerta(), alerta.severidad());
            }
        });
    }
}
