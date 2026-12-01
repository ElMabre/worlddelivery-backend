package cl.duoc.worlddelivery_kafka_admin;

import cl.duoc.worlddelivery_kafka_admin.api.KafkaDtos.*;
import cl.duoc.worlddelivery_kafka_admin.config.SecurityConfig;
import cl.duoc.worlddelivery_kafka_admin.service.KafkaAdminService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.admin.AdminClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "app.security.issuer=https://issuer.example.test",
    "app.security.client-id=client-test",
    "spring.kafka.bootstrap-servers=localhost:9092",
    "app.cors.allowed-origins=https://front.example.test"
})
@AutoConfigureMockMvc
class KafkaAdminTests {
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean AdminClient adminClient;
    @MockitoBean KafkaAdminService service;

    private RequestPostProcessor admin() {
        return jwt().jwt(j -> j.claim("cognito:groups", List.of("Admin")))
            .authorities(new SimpleGrantedAuthority("SCOPE_resource-server-worlddelivery/admin"));
    }

    @Test
    void endpointsExigenAutenticacionYRolAdmin() throws Exception {
        var requests = List.of(
            get("/api/kafka/cluster"),
            get("/api/kafka/topics"),
            post("/api/kafka/topics"),
            patch("/api/kafka/topics/wd.pedidos.eventos/config"),
            delete("/api/kafka/topics/wd.demo"),
            get("/api/kafka/consumer-groups"),
            get("/api/kafka/streaming/resumen")
        );
        for (var req : requests) {
            mvc.perform(req).andExpect(status().isUnauthorized());
            mvc.perform(req.with(jwt().jwt(j -> j.claim("cognito:groups", List.of("Usuario")))
                .authorities(new SimpleGrantedAuthority("SCOPE_resource-server-worlddelivery/api-access"))))
                .andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    void tokenInvalidoRetorna401() throws Exception {
        when(decoder.decode("bad-token")).thenThrow(new BadJwtException("invalido"));
        mvc.perform(get("/api/kafka/topics").header("Authorization", "Bearer bad-token"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void creaActualizaYEliminaTopicosConValidacion() throws Exception {
        var created = new TopicSummary("wd.demo.streaming", 3, 3,
            Map.of("retention.ms", "604800000", "cleanup.policy", "delete", "min.insync.replicas", "2"),
            List.of(new PartitionDetail(0, 1, List.of(1, 2, 3), List.of(1, 2, 3))));
        when(service.createTopic(any())).thenReturn(created);
        when(service.updateTopicConfig(eq("wd.demo.streaming"), any())).thenReturn(created);

        mvc.perform(post("/api/kafka/topics").with(admin())
                .contentType("application/json")
                .content("{\"name\":\"wd.demo.streaming\",\"partitions\":3,\"replicationFactor\":3,\"retentionMs\":604800000,\"cleanupPolicy\":\"delete\",\"minInsyncReplicas\":2}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("wd.demo.streaming"))
            .andExpect(jsonPath("$.partitions").value(3))
            .andExpect(jsonPath("$.replicationFactor").value(3));

        mvc.perform(patch("/api/kafka/topics/wd.demo.streaming/config").with(admin())
                .contentType("application/json")
                .content("{\"retentionMs\":86400000,\"cleanupPolicy\":\"compact\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("wd.demo.streaming"));

        mvc.perform(delete("/api/kafka/topics/wd.demo.streaming").with(admin()))
            .andExpect(status().isNoContent());

        verify(service).deleteTopic("wd.demo.streaming");
    }

    @Test
    void rechazaNombresInternosYParametrosInvalidos() throws Exception {
        for (String body : new String[]{
            "{}",
            "{\"name\":\"__consumer_offsets\",\"partitions\":3,\"replicationFactor\":3}",
            "{\"name\":\"wd.demo\",\"partitions\":0,\"replicationFactor\":3}",
            "{\"name\":\"wd.demo\",\"partitions\":3,\"replicationFactor\":3,\"cleanupPolicy\":\"invalida\"}"
        }) {
            mvc.perform(post("/api/kafka/topics").with(admin())
                    .contentType("application/json").content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
        }
        verifyNoInteractions(service);
    }

    @Test
    void consultaConsumerGroupsConOffsetsYLag() throws Exception {
        var info = new ConsumerGroupInfo("cg-analitica-pedidos", "STABLE", 1, 3, 2L,
            List.of(new PartitionLag("wd.pedidos.eventos", 0, 10L, 12L, 2L, "consumer-1", "/127.0.0.1")));
        when(service.listConsumerGroups()).thenReturn(List.of(info));
        mvc.perform(get("/api/kafka/consumer-groups").with(admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].groupId").value("cg-analitica-pedidos"))
            .andExpect(jsonPath("$[0].totalLag").value(2))
            .andExpect(jsonPath("$[0].partitions[0].currentOffset").value(10))
            .andExpect(jsonPath("$[0].partitions[0].endOffset").value(12));
    }

    @Test
    void propagaErroresTraducidosYValidaCorsYJwt() throws Exception {
        when(service.describeTopic("wd.inexistente"))
            .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Recurso Kafka no encontrado"));
        mvc.perform(get("/api/kafka/topics/wd.inexistente").with(admin()))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("Recurso Kafka no encontrado"));

        mvc.perform(options("/api/kafka/topics").header("Origin", "https://front.example.test")
                .header("Access-Control-Request-Method", "PATCH")
                .header("Access-Control-Request-Headers", "Authorization,Content-Type"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "https://front.example.test"));

        var validator = SecurityConfig.validators("https://issuer.example.test", "client-test");
        var validJwt = Jwt.withTokenValue("tok").header("alg", "RS256")
            .issuer("https://issuer.example.test")
            .claim("token_use", "access").claim("client_id", "client-test")
            .issuedAt(Instant.now().minusSeconds(60)).expiresAt(Instant.now().plusSeconds(300)).build();
        assertThat(validator.validate(validJwt).hasErrors()).isFalse();
    }
}
