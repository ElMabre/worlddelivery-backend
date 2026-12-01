package cl.duoc.worlddelivery_operaciones.kafka;

import cl.duoc.worlddelivery_operaciones.config.ProcesamientoProperties;
import cl.duoc.worlddelivery_operaciones.messaging.FalloRecuperable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class MonitorAlertasService {
    private static final Logger log = LoggerFactory.getLogger(MonitorAlertasService.class);

    private final AlertaKafkaProducer alertaProducer;
    private final ProcesamientoProperties processing;

    public MonitorAlertasService(AlertaKafkaProducer alertaProducer, ProcesamientoProperties processing) {
        this.alertaProducer = alertaProducer;
        this.processing = processing;
    }

    public AlertaOperacionalEvent evaluarYPublicar(PedidoStreamEvent evento) {
        if (processing.demoFailureEnabled()
            && (evento.producto().contains("[ERROR-KAFKA]") || evento.direccion().contains("[ERROR-KAFKA]"))) {
            log.warn("KAFKA_FALLO_CONTROLADO eventId={} pedidoId={} producto={}",
                evento.eventId(), evento.pedidoId(), evento.producto());
            throw new FalloRecuperable("Fallo controlado [ERROR-KAFKA] para validación de reintentos y DLT");
        }

        String tipoAlerta;
        String severidad;
        String mensaje;

        boolean atrasado = evento.fechaEntrega().isBefore(LocalDate.now())
            && !"ENTREGADO".equalsIgnoreCase(evento.estado());

        if ("ELIMINADO".equalsIgnoreCase(evento.tipoEvento())) {
            tipoAlerta = "PEDIDO_DESACTIVADO";
            severidad = "ALTA";
            mensaje = "Pedido #" + evento.pedidoId() + " (" + evento.producto() + ") desactivado para " + evento.cliente();
        } else if (atrasado) {
            tipoAlerta = "PEDIDO_ATRASADO";
            severidad = "CRITICA";
            mensaje = "Pedido #" + evento.pedidoId() + " fuera de fecha objetivo (" + evento.fechaEntrega() + "), estado actual: " + evento.estado();
        } else if ("ENTREGADO".equalsIgnoreCase(evento.estado())) {
            tipoAlerta = "ENTREGA_COMPLETADA";
            severidad = "INFO";
            mensaje = "Entrega completada para pedido #" + evento.pedidoId() + " (" + evento.cliente() + ")";
        } else if ("ESTADO_ACTUALIZADO".equalsIgnoreCase(evento.tipoEvento())) {
            tipoAlerta = "CAMBIO_ESTADO";
            severidad = "MEDIA";
            mensaje = "Pedido #" + evento.pedidoId() + " avanzó a estado " + evento.estado();
        } else if ("MODIFICADO".equalsIgnoreCase(evento.tipoEvento())) {
            tipoAlerta = "PEDIDO_MODIFICADO";
            severidad = "MEDIA";
            mensaje = "Datos del pedido #" + evento.pedidoId() + " actualizados (" + evento.producto() + ")";
        } else {
            tipoAlerta = "NUEVO_PEDIDO";
            severidad = "INFO";
            mensaje = "Nuevo pedido #" + evento.pedidoId() + " registrado: " + evento.producto() + " para " + evento.cliente();
        }

        var alerta = new AlertaOperacionalEvent(
            UUID.randomUUID().toString(),
            evento.eventId(),
            evento.pedidoId(),
            severidad,
            tipoAlerta,
            mensaje,
            evento.estado(),
            Instant.now()
        );
        alertaProducer.publicar(alerta);
        return alerta;
    }
}
