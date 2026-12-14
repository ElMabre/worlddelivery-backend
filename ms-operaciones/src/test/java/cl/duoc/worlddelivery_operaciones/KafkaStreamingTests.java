package cl.duoc.worlddelivery_operaciones;

import cl.duoc.worlddelivery_operaciones.config.ProcesamientoProperties;
import cl.duoc.worlddelivery_operaciones.kafka.*;
import cl.duoc.worlddelivery_operaciones.messaging.FalloRecuperable;
import jakarta.validation.Validator;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.config.TopicConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
    "spring.rabbitmq.listener.simple.auto-startup=false",
    "spring.rabbitmq.dynamic=false",
    "app.topology.declare-on-startup=false",
    "spring.rabbitmq.username=test",
    "spring.rabbitmq.password=test",
    "app.kafka.auto-startup=false",
    "spring.kafka.admin.auto-create=false"
})
class KafkaStreamingTests {
    @Autowired NewTopic pedidosEventosTopic;
    @Autowired NewTopic pedidosAlertasTopic;
    @Autowired NewTopic pedidosDltTopic;
    @Autowired KafkaStreamingProperties props;
    @Autowired KafkaListenerEndpointRegistry kafkaRegistry;
    @Autowired ObjectMapper json;
    @Autowired Validator validator;
    @TempDir Path temporal;

    private PedidoStreamEvent evento(String tipo, String producto, LocalDate fecha, String estado) {
        return new PedidoStreamEvent(
            "evt-" + System.nanoTime(), tipo, Instant.parse("2026-11-27T15:00:00Z"),
            "ms-pedidos", 10L, producto, "Cliente Demo", "Av. Providencia 1234", fecha, estado
        );
    }

    @Test
    void declaraTopicosPrincipalesConTresParticionesYTresReplicas() {
        assertThat(pedidosEventosTopic.name()).isEqualTo("wd.pedidos.eventos");
        assertThat(pedidosEventosTopic.numPartitions()).isEqualTo(3);
        assertThat(pedidosEventosTopic.replicationFactor()).isEqualTo((short) 3);
        assertThat(pedidosEventosTopic.configs())
            .containsEntry(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, "2")
            .containsEntry(TopicConfig.CLEANUP_POLICY_CONFIG, "delete")
            .containsEntry(TopicConfig.RETENTION_MS_CONFIG, "604800000");

        assertThat(pedidosAlertasTopic.name()).isEqualTo("wd.pedidos.alertas");
        assertThat(pedidosAlertasTopic.numPartitions()).isEqualTo(3);
        assertThat(pedidosAlertasTopic.replicationFactor()).isEqualTo((short) 3);
        assertThat(pedidosAlertasTopic.configs())
            .containsEntry(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, "2")
            .containsEntry(TopicConfig.CLEANUP_POLICY_CONFIG, "compact,delete")
            .containsEntry(TopicConfig.RETENTION_MS_CONFIG, "2592000000");

        assertThat(pedidosDltTopic.name()).isEqualTo("wd.pedidos.eventos.dlt");
        assertThat(pedidosDltTopic.numPartitions()).isEqualTo(3);
        assertThat(pedidosDltTopic.replicationFactor()).isEqualTo((short) 3);
    }

    @Test
    void registraTresListenersKafkaConConsumerGroupsDiferenciados() {
        assertThat(kafkaRegistry.getListenerContainerIds())
            .containsExactlyInAnyOrder("kafka-analitica", "kafka-monitor-alertas", "kafka-registro-alertas");
        assertThat(props.groups().analitica()).isEqualTo("cg-analitica-pedidos");
        assertThat(props.groups().alertasMonitor()).isEqualTo("cg-monitor-alertas");
        assertThat(props.groups().alertasRegistro()).isEqualTo("cg-registro-alertas");
    }

    @Test
    void rechazaPayloadMalformadoOIncompleto() {
        var parser = new KafkaPayloadParser(json, validator);
        assertThatThrownBy(() -> parser.parseAndValidate("{invalido", PedidoStreamEvent.class))
            .isInstanceOf(PayloadInvalidoException.class);
        assertThatThrownBy(() -> parser.parseAndValidate("{}", PedidoStreamEvent.class))
            .isInstanceOf(PayloadInvalidoException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void flujoCompletoDeAnaliticaYAlertasEnTiempoReal() {
        var parser = new KafkaPayloadParser(json, validator);
        var proc = new ProcesamientoProperties(true, temporal.toString());
        var analitica = new AnaliticaStreamingService(proc, json);
        var registroAlertas = new RegistroAlertasService(proc, json);

        KafkaTemplate<String, String> template = mock(KafkaTemplate.class);
        when(template.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        var alertaProducer = new AlertaKafkaProducer(template, props, json);
        var monitor = new MonitorAlertasService(alertaProducer, proc);

        var ack = mock(Acknowledgment.class);
        var evt = evento("CREADO", "Laptop Gamer", LocalDate.now().minusDays(2), "PENDIENTE");
        var record = new ConsumerRecord<>("wd.pedidos.eventos", 1, 7L, "10", json.writeValueAsString(evt));

        new AnaliticaPedidosListener(parser, analitica).onEvent(record, ack);
        new MonitorAlertasListener(parser, monitor).onEvent(record, ack);

        assertThat(analitica.obtenerResumen().totalEventosProcesados()).isOne();
        assertThat(analitica.obtenerResumen().porTipoEvento()).containsEntry("CREADO", 1L);
        verify(template).send(eq("wd.pedidos.alertas"), eq("10"), contains("PEDIDO_ATRASADO"));

        var alerta = new AlertaOperacionalEvent("a-1", evt.eventId(), 10L, "CRITICA", "PEDIDO_ATRASADO",
            "Pedido atrasado", "PENDIENTE", Instant.now());
        var alertaRecord = new ConsumerRecord<>("wd.pedidos.alertas", 2, 3L, "10", json.writeValueAsString(alerta));
        new RegistroAlertasListener(parser, registroAlertas).onAlert(alertaRecord, ack);

        assertThat(registroAlertas.obtenerResumen().totalAlertas()).isOne();
        assertThat(registroAlertas.obtenerResumen().porSeveridad()).containsEntry("CRITICA", 1L);
        verify(ack, times(3)).acknowledge();
    }

    @Test
    @SuppressWarnings("unchecked")
    void marcaErrorKafkaDisparaFalloRecuperableParaReintentoYDlt() {
        KafkaTemplate<String, String> template = mock(KafkaTemplate.class);
        var monitor = new MonitorAlertasService(
            new AlertaKafkaProducer(template, props, json),
            new ProcesamientoProperties(true, temporal.toString())
        );
        var evt = evento("CREADO", "Paquete [ERROR-KAFKA]", LocalDate.now().plusDays(2), "PENDIENTE");
        assertThatThrownBy(() -> monitor.evaluarYPublicar(evt)).isInstanceOf(FalloRecuperable.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void monitorAlertasNoConfirmaOffsetSiFallaPublicacionEnKafka() {
        var parser = new KafkaPayloadParser(json, validator);
        KafkaTemplate<String, String> template = mock(KafkaTemplate.class);
        when(template.send(anyString(), anyString(), anyString()))
            .thenReturn(CompletableFuture.failedFuture(new RuntimeException("Broker no disponible")));

        var alertaProducer = new AlertaKafkaProducer(template, props, json);
        var monitor = new MonitorAlertasService(alertaProducer, new ProcesamientoProperties(true, temporal.toString()));
        var listener = new MonitorAlertasListener(parser, monitor);

        var ack = mock(Acknowledgment.class);
        var evt = evento("CREADO", "Paquete Normal", LocalDate.now().minusDays(1), "PENDIENTE");
        var record = new ConsumerRecord<>("wd.pedidos.eventos", 0, 12L, "10", json.writeValueAsString(evt));

        assertThatThrownBy(() -> listener.onEvent(record, ack))
            .isInstanceOf(FalloRecuperable.class)
            .hasMessageContaining("wd.pedidos.alertas");
        verify(ack, never()).acknowledge();
    }

    @Test
    @SuppressWarnings("unchecked")
    void monitorAlertasNoConfirmaOffsetSiVenceTimeoutDeConfirmacion() {
        var parser = new KafkaPayloadParser(json, validator);
        KafkaTemplate<String, String> template = mock(KafkaTemplate.class);
        when(template.send(anyString(), anyString(), anyString()))
            .thenReturn(new CompletableFuture<>());

        var alertaProducer = new AlertaKafkaProducer(template, props, json, 50L);
        var monitor = new MonitorAlertasService(alertaProducer, new ProcesamientoProperties(true, temporal.toString()));
        var listener = new MonitorAlertasListener(parser, monitor);

        var ack = mock(Acknowledgment.class);
        var evt = evento("ESTADO_ACTUALIZADO", "Paquete Express", LocalDate.now().plusDays(1), "EN TRANSITO");
        var record = new ConsumerRecord<>("wd.pedidos.eventos", 1, 5L, "10", json.writeValueAsString(evt));

        assertThatThrownBy(() -> listener.onEvent(record, ack))
            .isInstanceOf(FalloRecuperable.class)
            .hasMessageContaining("Timeout");
        verify(ack, never()).acknowledge();
    }
}
