package cl.duoc.worlddelivery_operaciones.kafka;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/streaming")
public class StreamingSnapshotController {
    public record StreamingResumenResponse(
        AnaliticaStreamingService.ResumenAnalitica analitica,
        RegistroAlertasService.ResumenAlertas alertas
    ) {}

    private final AnaliticaStreamingService analiticaService;
    private final RegistroAlertasService alertasService;

    public StreamingSnapshotController(AnaliticaStreamingService analiticaService,
                                       RegistroAlertasService alertasService) {
        this.analiticaService = analiticaService;
        this.alertasService = alertasService;
    }

    @GetMapping("/resumen")
    public StreamingResumenResponse resumen() {
        return new StreamingResumenResponse(analiticaService.obtenerResumen(), alertasService.obtenerResumen());
    }
}
