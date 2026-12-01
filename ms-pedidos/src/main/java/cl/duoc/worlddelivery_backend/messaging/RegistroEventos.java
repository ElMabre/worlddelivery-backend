package cl.duoc.worlddelivery_backend.messaging;
import cl.duoc.worlddelivery_backend.config.MensajeriaProperties;
import cl.duoc.worlddelivery_backend.dto.PedidoResponse;
import cl.duoc.worlddelivery_backend.kafka.PedidoStreamEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
@Component
public class RegistroEventos {
    private final EventoPendienteRepository pendientes;
    private final MensajeriaProperties config;
    private final ObjectMapper json;
    private final ApplicationEventPublisher domainEvents;
    public RegistroEventos(EventoPendienteRepository pendientes, MensajeriaProperties config,
                           ObjectMapper json, ApplicationEventPublisher domainEvents) {
        this.pendientes=pendientes; this.config=config; this.json=json; this.domainEvents=domainEvents;
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void registrar(PedidoEvento.Tipo tipo, PedidoResponse pedido) {
        var evento=new PedidoEvento(UUID.randomUUID().toString(),tipo,Instant.now(),pedido);
        String payload=json.writeValueAsString(evento);
        String key=switch(tipo) {
            case CREADO -> config.createdKey();
            case ELIMINADO -> config.deletedKey();
            case MODIFICADO -> config.modifiedKey();
            case ESTADO_ACTUALIZADO -> config.statePrefix()+pedido.estado().claveEvento();
        };
        if (tipo==PedidoEvento.Tipo.CREADO) {
            pendientes.save(new EventoPendiente(evento.eventId(),config.directExchange(),key,payload));
        }
        pendientes.save(new EventoPendiente(evento.eventId(),config.topicExchange(),key,payload));
        domainEvents.publishEvent(PedidoStreamEvent.desde(evento.eventId(),tipo,evento.ocurridoEn(),pedido));
    }
}
