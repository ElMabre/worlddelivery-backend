package cl.duoc.worlddelivery_operaciones.kafka;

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
) {}
