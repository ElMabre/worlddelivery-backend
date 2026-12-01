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
public class AnaliticaStreamingService {
    private static final Logger log = LoggerFactory.getLogger(AnaliticaStreamingService.class);
    private static final int MAX_RECENT = 25;

    public record EventoReciente(
        String eventId,
        String tipoEvento,
        Long pedidoId,
        String producto,
        String cliente,
        String estado,
        int partition,
        long offset,
        Instant procesadoEn
    ) {}

    public record ResumenAnalitica(
        long totalEventosProcesados,
        Map<String, Long> porTipoEvento,
        Map<String, Long> porEstadoPedido,
        Instant ultimoEventoEn,
        List<EventoReciente> eventosRecientes
    ) {}

    private final ObjectMapper json;
    private final Path snapshotFile;
    private final Set<String> processedIds = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> countByTipo = new LinkedHashMap<>();
    private final Map<String, Long> countByEstado = new LinkedHashMap<>();
    private final Deque<EventoReciente> recientes = new ArrayDeque<>();
    private long totalEventos = 0;
    private Instant ultimoEventoEn = null;

    public AnaliticaStreamingService(ProcesamientoProperties processing, ObjectMapper json) {
        this.json = json;
        this.snapshotFile = Path.of(processing.storageDirectory()).toAbsolutePath().normalize()
            .resolve("kafka").resolve("analitica-resumen.json");
    }

    public synchronized boolean registrarEvento(PedidoStreamEvent evento, int partition, long offset) {
        if (!processedIds.add(evento.eventId())) {
            log.info("KAFKA_ANALITICA_DUPLICADO eventId={} pedidoId={} partition={} offset={}",
                evento.eventId(), evento.pedidoId(), partition, offset);
            return false;
        }
        totalEventos++;
        countByTipo.merge(evento.tipoEvento(), 1L, Long::sum);
        countByEstado.merge(evento.estado(), 1L, Long::sum);
        ultimoEventoEn = Instant.now();

        recientes.addFirst(new EventoReciente(
            evento.eventId(),
            evento.tipoEvento(),
            evento.pedidoId(),
            evento.producto(),
            evento.cliente(),
            evento.estado(),
            partition,
            offset,
            ultimoEventoEn
        ));
        while (recientes.size() > MAX_RECENT) {
            recientes.removeLast();
        }
        persistirSnapshot();
        log.info("KAFKA_ANALITICA_ACTUALIZADA total={} tipo={} estado={} pedidoId={} partition={} offset={}",
            totalEventos, evento.tipoEvento(), evento.estado(), evento.pedidoId(), partition, offset);
        return true;
    }

    public synchronized ResumenAnalitica obtenerResumen() {
        return new ResumenAnalitica(
            totalEventos,
            new LinkedHashMap<>(countByTipo),
            new LinkedHashMap<>(countByEstado),
            ultimoEventoEn,
            new ArrayList<>(recientes)
        );
    }

    private void persistirSnapshot() {
        try {
            Files.createDirectories(snapshotFile.getParent());
            Files.write(snapshotFile, json.writeValueAsBytes(obtenerResumen()));
        } catch (IOException ex) {
            log.warn("No se pudo persistir snapshot de analítica Kafka en {}: {}", snapshotFile, ex.getMessage());
        }
    }
}
