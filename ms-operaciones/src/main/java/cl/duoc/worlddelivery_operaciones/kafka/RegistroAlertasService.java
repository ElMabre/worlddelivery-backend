package cl.duoc.worlddelivery_operaciones.kafka;

import cl.duoc.worlddelivery_operaciones.config.ProcesamientoProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
public class RegistroAlertasService {
    private static final Logger log = LoggerFactory.getLogger(RegistroAlertasService.class);
    private static final int MAX_ALERTAS = 30;

    public record AlertaRegistrada(
        String alertaId,
        String eventIdOrigen,
        Long pedidoId,
        String severidad,
        String tipoAlerta,
        String mensaje,
        String estadoPedido,
        int partition,
        long offset,
        Instant generadaEn,
        Instant registradaEn
    ) {}

    public record ResumenAlertas(
        long totalAlertas,
        Map<String, Long> porSeveridad,
        List<AlertaRegistrada> recientes
    ) {}

    private final ObjectMapper json;
    private final Path alertasFile;
    private final Set<String> seenIds = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> countBySeveridad = new LinkedHashMap<>();
    private final Deque<AlertaRegistrada> recientes = new ArrayDeque<>();
    private long totalAlertas = 0;

    public RegistroAlertasService(ProcesamientoProperties processing, ObjectMapper json) {
        this.json = json;
        this.alertasFile = Path.of(processing.storageDirectory()).toAbsolutePath().normalize()
            .resolve("kafka").resolve("alertas-recientes.json");
    }

    public synchronized boolean registrar(AlertaOperacionalEvent alerta, int partition, long offset) {
        if (!seenIds.add(alerta.alertaId())) {
            log.info("KAFKA_ALERTA_DUPLICADA alertaId={} pedidoId={}", alerta.alertaId(), alerta.pedidoId());
            return false;
        }
        totalAlertas++;
        countBySeveridad.merge(alerta.severidad(), 1L, Long::sum);
        recientes.addFirst(new AlertaRegistrada(
            alerta.alertaId(),
            alerta.eventIdOrigen(),
            alerta.pedidoId(),
            alerta.severidad(),
            alerta.tipoAlerta(),
            alerta.mensaje(),
            alerta.estadoPedido(),
            partition,
            offset,
            alerta.generadaEn(),
            Instant.now()
        ));
        while (recientes.size() > MAX_ALERTAS) {
            recientes.removeLast();
        }
        persistir();
        log.info("KAFKA_ALERTA_REGISTRADA total={} severidad={} tipo={} pedidoId={} partition={} offset={}",
            totalAlertas, alerta.severidad(), alerta.tipoAlerta(), alerta.pedidoId(), partition, offset);
        return true;
    }

    public synchronized ResumenAlertas obtenerResumen() {
        return new ResumenAlertas(totalAlertas, new LinkedHashMap<>(countBySeveridad), new ArrayList<>(recientes));
    }

    private void persistir() {
        try {
            Files.createDirectories(alertasFile.getParent());
            Files.write(alertasFile, json.writeValueAsBytes(obtenerResumen()));
        } catch (IOException ex) {
            log.warn("No se pudo persistir registro de alertas Kafka en {}: {}", alertasFile, ex.getMessage());
        }
    }
}
