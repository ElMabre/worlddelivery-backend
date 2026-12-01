package cl.duoc.worlddelivery_backend.kafka;

import cl.duoc.worlddelivery_backend.dto.PedidoResponse;
import cl.duoc.worlddelivery_backend.messaging.PedidoEvento;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.time.LocalDate;

public record PedidoStreamEvent(
    @NotBlank String eventId,
    @NotBlank String tipoEvento,
    @NotNull Instant ocurridoEn,
    @NotBlank String origen,
    @NotNull @Positive Long pedidoId,
    @NotBlank String producto,
    @NotBlank String cliente,
    @NotBlank String direccion,
    @NotNull LocalDate fechaEntrega,
    @NotBlank String estado
) {
    public static PedidoStreamEvent desde(String eventId, PedidoEvento.Tipo tipo, Instant ocurridoEn, PedidoResponse pedido) {
        return new PedidoStreamEvent(
            eventId,
            tipo.name(),
            ocurridoEn,
            "ms-pedidos",
            pedido.id(),
            pedido.producto(),
            pedido.cliente(),
            pedido.direccion(),
            pedido.fechaEntrega(),
            pedido.estado().etiqueta()
        );
    }
}
