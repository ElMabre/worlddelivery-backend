package cl.duoc.worlddelivery_operaciones.kafka;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
public class RegistroAlertasListener {
    private static final Logger log = LoggerFactory.getLogger(RegistroAlertasListener.class);

    private final KafkaPayloadParser parser;
    private final RegistroAlertasService service;

    public RegistroAlertasListener(KafkaPayloadParser parser, RegistroAlertasService service) {
        this.parser = parser;
        this.service = service;
    }

    @KafkaListener(
        id = "kafka-registro-alertas",
        topics = "${app.kafka.topics.pedidos-alertas.name}",
        groupId = "${app.kafka.groups.alertas-registro}",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onAlert(ConsumerRecord<String, String> record, Acknowledgment acknowledgment) {
        log.debug("KAFKA_CONSUMO group=registro-alertas topic={} partition={} offset={} key={}",
            record.topic(), record.partition(), record.offset(), record.key());
        var alerta = parser.parseAndValidate(record.value(), AlertaOperacionalEvent.class);
        service.registrar(alerta, record.partition(), record.offset());
        acknowledgment.acknowledge();
    }
}
