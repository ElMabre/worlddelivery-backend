package cl.duoc.worlddelivery_backend;

import cl.duoc.worlddelivery_backend.config.KafkaProducerProperties;
import cl.duoc.worlddelivery_backend.domain.EstadoPedido;
import cl.duoc.worlddelivery_backend.dto.PedidoResponse;
import cl.duoc.worlddelivery_backend.kafka.PedidoKafkaProducer;
import cl.duoc.worlddelivery_backend.kafka.PedidoStreamEvent;
import cl.duoc.worlddelivery_backend.messaging.PedidoEvento;
import java.time.Instant;
import java.time.LocalDate;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PedidoKafkaProducerTests {
    private PedidoStreamEvent eventoDemo() {
        var pedido = new PedidoResponse(42L, "Monitor 4K", "Cliente Demo", "Av. Providencia 1234",
            LocalDate.of(2026, 12, 10), EstadoPedido.EN_TRANSITO);
        return PedidoStreamEvent.desde("evt-42", PedidoEvento.Tipo.ESTADO_ACTUALIZADO, Instant.parse("2026-11-27T12:00:00Z"), pedido);
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishesTypedEventUsingOrderIdAsPartitionKey() {
        KafkaTemplate<String, Object> template = mock(KafkaTemplate.class);
        SendResult<String, Object> result = mock(SendResult.class);
        when(result.getRecordMetadata()).thenReturn(new RecordMetadata(new TopicPartition("wd.pedidos.eventos", 1), 0L, 5, 0L, 0, 0));
        when(template.send(eq("wd.pedidos.eventos"), eq("42"), any(PedidoStreamEvent.class)))
            .thenReturn(CompletableFuture.completedFuture(result));

        var producer = new PedidoKafkaProducer(template, new KafkaProducerProperties(true, "wd.pedidos.eventos", "wd.pedidos.alertas"));
        var evento = eventoDemo();
        producer.publicar(evento);

        verify(template).send("wd.pedidos.eventos", "42", evento);
    }

    @Test
    @SuppressWarnings("unchecked")
    void skipsPublishingWhenKafkaDisabled() {
        KafkaTemplate<String, Object> template = mock(KafkaTemplate.class);
        var producer = new PedidoKafkaProducer(template, new KafkaProducerProperties(false, "wd.pedidos.eventos", "wd.pedidos.alertas"));
        producer.publicar(eventoDemo());
        verifyNoInteractions(template);
    }

    @Test
    @SuppressWarnings("unchecked")
    void handlesBrokerExceptionWithoutBreakingCaller() {
        KafkaTemplate<String, Object> template = mock(KafkaTemplate.class);
        when(template.send(anyString(), anyString(), any())).thenThrow(new IllegalStateException("Kafka offline"));
        var producer = new PedidoKafkaProducer(template, new KafkaProducerProperties(true, "wd.pedidos.eventos", "wd.pedidos.alertas"));
        assertThatCode(() -> producer.publicar(eventoDemo())).doesNotThrowAnyException();
    }
}
