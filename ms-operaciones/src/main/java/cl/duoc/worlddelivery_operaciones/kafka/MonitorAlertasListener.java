package cl.duoc.worlddelivery_operaciones.kafka;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
public class MonitorAlertasListener {
    private static final Logger log = LoggerFactory.getLogger(MonitorAlertasListener.class);

    private final KafkaPayloadParser parser;
    private final MonitorAlertasService service;

    public MonitorAlertasListener(KafkaPayloadParser parser, MonitorAlertasService service) {
        this.parser = parser;
        this.service = service;
    }

    @KafkaListener(
        id = "kafka-monitor-alertas",
        topics = "${app.kafka.topics.pedidos-eventos.name}",
        groupId = "${app.kafka.groups.alertas-monitor}",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onEvent(ConsumerRecord<String, String> record, Acknowledgment acknowledgment) {
        log.debug("KAFKA_CONSUMO group=monitor-alertas topic={} partition={} offset={} key={}",
            record.topic(), record.partition(), record.offset(), record.key());
        var evento = parser.parseAndValidate(record.value(), PedidoStreamEvent.class);
        service.evaluarYPublicar(evento);
        acknowledgment.acknowledge();
    }
}
