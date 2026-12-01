package cl.duoc.worlddelivery_operaciones.kafka;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;

public record AlertaOperacionalEvent(
    @NotBlank String alertaId,
    @NotBlank String eventIdOrigen,
    @NotNull @Positive Long pedidoId,
    @NotBlank String severidad,
    @NotBlank String tipoAlerta,
    @NotBlank String mensaje,
    @NotBlank String estadoPedido,
    @NotNull Instant generadaEn
) {}
