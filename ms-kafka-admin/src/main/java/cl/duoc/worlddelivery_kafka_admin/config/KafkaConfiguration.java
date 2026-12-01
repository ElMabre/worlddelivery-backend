package cl.duoc.worlddelivery_kafka_admin.config;

import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(KafkaAdminProperties.class)
public class KafkaConfiguration {

    @Bean(destroyMethod = "close")
    public AdminClient kafkaAdminClient(
        @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers,
        @Value("${spring.kafka.admin.properties.request.timeout.ms:5000}") int requestTimeoutMs,
        @Value("${spring.kafka.admin.properties.default.api.timeout.ms:8000}") int apiTimeoutMs
    ) {
        Map<String, Object> props = new HashMap<>();
        props.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, requestTimeoutMs);
        props.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, apiTimeoutMs);
        return AdminClient.create(props);
    }

    @Bean
    public RestClient operacionesRestClient(KafkaAdminProperties props) {
        return RestClient.builder().baseUrl(props.operacionesUrl()).build();
    }
}
