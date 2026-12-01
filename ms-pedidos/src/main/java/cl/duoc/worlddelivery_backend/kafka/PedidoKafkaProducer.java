package cl.duoc.worlddelivery_backend.kafka;

import cl.duoc.worlddelivery_backend.config.KafkaProducerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class PedidoKafkaProducer {
    private static final Logger log = LoggerFactory.getLogger(PedidoKafkaProducer.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final KafkaProducerProperties properties;

    public PedidoKafkaProducer(KafkaTemplate<String, Object> kafkaTemplate, KafkaProducerProperties properties) {
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void alConfirmarTransaccion(PedidoStreamEvent evento) {
        publicar(evento);
    }

    public void publicar(PedidoStreamEvent evento) {
        if (!properties.enabled()) {
            return;
        }
        if (evento == null || evento.pedidoId() == null) {
            log.warn("KAFKA_EVENTO_INVALIDO evento nulo o sin pedidoId");
            return;
        }
        String key = String.valueOf(evento.pedidoId());
        String topic = properties.pedidosTopic();
        try {
            kafkaTemplate.send(topic, key, evento).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("KAFKA_ENVIO_ERROR topic={} key={} eventId={} tipo={} causa={}",
                        topic, key, evento.eventId(), evento.tipoEvento(), ex.getMessage());
                } else if (result != null && result.getRecordMetadata() != null) {
                    var meta = result.getRecordMetadata();
                    log.info("KAFKA_EVENTO_PUBLICADO topic={} partition={} offset={} key={} eventId={} tipo={}",
                        meta.topic(), meta.partition(), meta.offset(), key, evento.eventId(), evento.tipoEvento());
                }
            });
        } catch (RuntimeException ex) {
            // Nunca interrumpir la transacción ya confirmada ni la integración con RabbitMQ
            log.error("KAFKA_PRODUCTOR_NO_DISPONIBLE topic={} key={} eventId={} causa={}",
                topic, key, evento.eventId(), ex.getMessage());
        }
    }
}
