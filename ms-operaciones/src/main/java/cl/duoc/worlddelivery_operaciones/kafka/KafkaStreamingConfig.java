package cl.duoc.worlddelivery_operaciones.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.TopicConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@EnableConfigurationProperties(KafkaStreamingProperties.class)
public class KafkaStreamingConfig {
    private static final Logger log = LoggerFactory.getLogger(KafkaStreamingConfig.class);

    @Bean
    public NewTopic pedidosEventosTopic(KafkaStreamingProperties props) {
        return buildTopic(props.topics().pedidosEventos());
    }

    @Bean
    public NewTopic pedidosAlertasTopic(KafkaStreamingProperties props) {
        return buildTopic(props.topics().pedidosAlertas());
    }

    @Bean
    public NewTopic pedidosDltTopic(KafkaStreamingProperties props) {
        return buildTopic(props.topics().pedidosDlt());
    }

    private NewTopic buildTopic(KafkaStreamingProperties.TopicSpec spec) {
        return TopicBuilder.name(spec.name())
            .partitions(spec.partitions())
            .replicas(spec.replicas())
            .config(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(spec.minInsyncReplicas()))
            .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(spec.retentionMs()))
            .config(TopicConfig.CLEANUP_POLICY_CONFIG, spec.cleanupPolicy())
            .build();
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate,
                                                 KafkaStreamingProperties props) {
        String dltTopic = props.topics().pedidosDlt().name();
        var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate, (record, ex) -> {
            log.error("KAFKA_DLT_DERIVADO topicOrigen={} partition={} offset={} key={} dlt={} causa={}",
                record.topic(), record.partition(), record.offset(), record.key(), dltTopic, ex.getMessage());
            return new TopicPartition(dltTopic, record.partition());
        });
        long maxRetries = Math.max(0, props.retryAttempts() - 1L);
        var errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(props.retryBackoffMs(), maxRetries));
        errorHandler.addNotRetryableExceptions(PayloadInvalidoException.class, IllegalArgumentException.class);
        errorHandler.setRetryListeners((record, ex, deliveryAttempt) ->
            log.warn("KAFKA_REINTENTO topic={} partition={} offset={} key={} intento={} causa={}",
                record.topic(), record.partition(), record.offset(), record.key(), deliveryAttempt, ex.getMessage())
        );
        return errorHandler;
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
        ConsumerFactory<String, String> consumerFactory,
        DefaultErrorHandler kafkaErrorHandler,
        KafkaStreamingProperties props
    ) {
        var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
        factory.setConsumerFactory(consumerFactory);
        factory.setConcurrency(props.concurrency());
        factory.setAutoStartup(props.autoStartup() && props.enabled());
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);
        factory.setCommonErrorHandler(kafkaErrorHandler);
        return factory;
    }
}
