package cl.duoc.worlddelivery_kafka_admin.service;

import cl.duoc.worlddelivery_kafka_admin.api.KafkaDtos.*;
import cl.duoc.worlddelivery_kafka_admin.config.KafkaAdminProperties;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.admin.*;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.errors.*;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Service
public class KafkaAdminService {
    private static final long TIMEOUT_SECONDS = 8L;
    private static final Set<String> TRACKED_CONFIGS = Set.of(
        TopicConfig.RETENTION_MS_CONFIG,
        TopicConfig.CLEANUP_POLICY_CONFIG,
        TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG
    );

    private final AdminClient admin;
    private final KafkaTemplate<String, String> producer;
    private final KafkaAdminProperties props;
    private final RestClient operacionesClient;

    public KafkaAdminService(AdminClient admin,
                             KafkaTemplate<String, String> producer,
                             KafkaAdminProperties props,
                             RestClient operacionesClient) {
        this.admin = admin;
        this.producer = producer;
        this.props = props;
        this.operacionesClient = operacionesClient;
    }

    public ClusterSummary describeCluster() {
        try {
            var cluster = admin.describeCluster();
            String id = cluster.clusterId().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            Node controller = cluster.controller().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            var nodes = cluster.nodes().get(TIMEOUT_SECONDS, TimeUnit.SECONDS).stream()
                .sorted(Comparator.comparingInt(Node::id))
                .map(n -> new BrokerNode(n.id(), n.host(), n.port()))
                .toList();
            return new ClusterSummary(id, controller != null ? controller.id() : -1, nodes);
        } catch (Exception ex) {
            throw translate(ex, "No fue posible consultar el estado del cluster Kafka");
        }
    }

    public List<TopicSummary> listTopics() {
        try {
            var names = admin.listTopics(new ListTopicsOptions().listInternal(false))
                .names().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (names.isEmpty()) {
                return List.of();
            }
            var sorted = names.stream().sorted().toList();
            return describeTopicBatch(sorted);
        } catch (Exception ex) {
            throw translate(ex, "No fue posible listar los topicos Kafka");
        }
    }

    public TopicSummary describeTopic(String name) {
        try {
            var list = describeTopicBatch(List.of(name));
            if (list.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Topico no encontrado: " + name);
            }
            return list.get(0);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw translate(ex, "No fue posible describir el topico " + name);
        }
    }

    public TopicSummary createTopic(CreateTopicRequest req) {
        int parts = req.partitions() != null ? req.partitions() : props.defaultPartitions();
        short reps = req.replicationFactor() != null ? req.replicationFactor() : (short) props.defaultReplicas();
        long retention = req.retentionMs() != null ? req.retentionMs() : props.defaultRetentionMs();
        String cleanup = req.cleanupPolicy() != null ? req.cleanupPolicy() : "delete";
        int minIsr = req.minInsyncReplicas() != null ? req.minInsyncReplicas() : Math.min(props.defaultMinInsyncReplicas(), reps);

        if (minIsr > reps) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "min.insync.replicas no puede superar el factor de replicacion");
        }
        var topic = new NewTopic(req.name(), parts, reps).configs(Map.of(
            TopicConfig.RETENTION_MS_CONFIG, String.valueOf(retention),
            TopicConfig.CLEANUP_POLICY_CONFIG, cleanup,
            TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(minIsr)
        ));
        try {
            admin.createTopics(List.of(topic)).all().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ex) {
            throw translate(ex, "No fue posible crear el topico " + req.name());
        }
        return describeTopicAfterCreate(req.name(), parts, reps, Map.of(
            TopicConfig.RETENTION_MS_CONFIG, String.valueOf(retention),
            TopicConfig.CLEANUP_POLICY_CONFIG, cleanup,
            TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(minIsr)
        ));
    }

    private TopicSummary describeTopicAfterCreate(String name, int parts, int reps, Map<String, String> expectedConfigs) {
        for (int attempt = 0; attempt < 6; attempt++) {
            try {
                return describeTopic(name);
            } catch (ResponseStatusException ex) {
                if (attempt < 5) {
                    try {
                        Thread.sleep(250);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        return new TopicSummary(name, parts, reps, expectedConfigs, List.of());
    }

    public TopicSummary updateTopicConfig(String name, UpdateTopicConfigRequest req) {
        var current = describeTopic(name);
        List<AlterConfigOp> ops = new ArrayList<>();
        if (req.retentionMs() != null) {
            ops.add(new AlterConfigOp(new ConfigEntry(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(req.retentionMs())), AlterConfigOp.OpType.SET));
        }
        if (req.cleanupPolicy() != null) {
            ops.add(new AlterConfigOp(new ConfigEntry(TopicConfig.CLEANUP_POLICY_CONFIG, req.cleanupPolicy()), AlterConfigOp.OpType.SET));
        }
        if (req.minInsyncReplicas() != null) {
            if (req.minInsyncReplicas() > current.replicationFactor()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "min.insync.replicas supera las replicas actuales del topico");
            }
            ops.add(new AlterConfigOp(new ConfigEntry(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(req.minInsyncReplicas())), AlterConfigOp.OpType.SET));
        }
        if (ops.isEmpty() && req.newPartitions() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debes enviar al menos un parametro de configuracion o particiones");
        }
        try {
            if (!ops.isEmpty()) {
                var resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
                admin.incrementalAlterConfigs(Map.of(resource, ops)).all().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            if (req.newPartitions() != null) {
                if (req.newPartitions() <= current.partitions()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "En Kafka solo se puede incrementar el numero de particiones");
                }
                admin.createPartitions(Map.of(name, NewPartitions.increaseTo(req.newPartitions())))
                    .all().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            return describeTopic(name);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw translate(ex, "No fue posible actualizar la configuracion del topico " + name);
        }
    }

    public void deleteTopic(String name) {
        try {
            admin.deleteTopics(List.of(name)).all().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ex) {
            throw translate(ex, "No fue posible eliminar el topico " + name);
        }
    }

    public List<ConsumerGroupInfo> listConsumerGroups() {
        try {
            var listings = admin.listConsumerGroups().all().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            var ids = listings.stream().map(ConsumerGroupListing::groupId).sorted().toList();
            if (ids.isEmpty()) {
                return List.of();
            }
            var descriptions = admin.describeConsumerGroups(ids).all().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            List<ConsumerGroupInfo> result = new ArrayList<>();
            for (String groupId : ids) {
                var desc = descriptions.get(groupId);
                if (desc != null) {
                    result.add(buildGroupInfo(desc));
                }
            }
            return result;
        } catch (Exception ex) {
            throw translate(ex, "No fue posible consultar los consumer groups");
        }
    }

    public ConsumerGroupInfo describeConsumerGroup(String groupId) {
        try {
            var descriptions = admin.describeConsumerGroups(List.of(groupId)).all().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            var desc = descriptions.get(groupId);
            if (desc == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Consumer group no encontrado: " + groupId);
            }
            return buildGroupInfo(desc);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw translate(ex, "No fue posible inspeccionar el consumer group " + groupId);
        }
    }

    public PublishReceipt publishMessage(String topic, PublishMessageRequest req) {
        describeTopic(topic);
        try {
            var sendResult = producer.send(topic, req.key(), req.payload()).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            var meta = sendResult.getRecordMetadata();
            return new PublishReceipt(meta.topic(), meta.partition(), meta.offset(), req.key());
        } catch (Exception ex) {
            throw translate(ex, "No fue posible publicar el mensaje en " + topic);
        }
    }

    public Map<String, Object> streamingSnapshot() {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> body = operacionesClient.get()
                .uri("/internal/streaming/resumen")
                .retrieve()
                .body(Map.class);
            return body != null ? body : Map.of();
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Resumen de streaming no disponible temporalmente");
        }
    }

    private List<TopicSummary> describeTopicBatch(List<String> names) throws Exception {
        var descriptions = admin.describeTopics(names).allTopicNames().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        var resources = names.stream().map(n -> new ConfigResource(ConfigResource.Type.TOPIC, n)).toList();
        var configs = admin.describeConfigs(resources).all().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        List<TopicSummary> out = new ArrayList<>();
        for (String name : names) {
            TopicDescription td = descriptions.get(name);
            if (td == null) continue;
            var partitions = td.partitions().stream()
                .sorted(Comparator.comparingInt(p -> p.partition()))
                .map(p -> new PartitionDetail(
                    p.partition(),
                    p.leader() != null ? p.leader().id() : -1,
                    p.replicas().stream().map(Node::id).toList(),
                    p.isr().stream().map(Node::id).toList()
                ))
                .toList();
            int rf = partitions.isEmpty() ? 0 : partitions.get(0).replicas().size();
            Map<String, String> filteredConfigs = new LinkedHashMap<>();
            Config cfg = configs.get(new ConfigResource(ConfigResource.Type.TOPIC, name));
            if (cfg != null) {
                for (String key : TRACKED_CONFIGS) {
                    ConfigEntry entry = cfg.get(key);
                    if (entry != null && entry.value() != null) {
                        filteredConfigs.put(key, entry.value());
                    }
                }
            }
            out.add(new TopicSummary(name, partitions.size(), rf, filteredConfigs, partitions));
        }
        return out;
    }

    private ConsumerGroupInfo buildGroupInfo(ConsumerGroupDescription desc) throws Exception {
        String groupId = desc.groupId();
        Map<TopicPartition, OffsetAndMetadata> committed = admin.listConsumerGroupOffsets(groupId)
            .partitionsToOffsetAndMetadata().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        Map<TopicPartition, String> memberByTp = new HashMap<>();
        Map<TopicPartition, String> hostByTp = new HashMap<>();
        Set<TopicPartition> allPartitions = new TreeSet<>(
            Comparator.comparing(TopicPartition::topic).thenComparingInt(TopicPartition::partition)
        );
        allPartitions.addAll(committed.keySet());

        for (MemberDescription member : desc.members()) {
            for (TopicPartition tp : member.assignment().topicPartitions()) {
                allPartitions.add(tp);
                memberByTp.put(tp, member.consumerId());
                hostByTp.put(tp, member.host());
            }
        }

        Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> endOffsets = Map.of();
        if (!allPartitions.isEmpty()) {
            Map<TopicPartition, OffsetSpec> offsetRequest = new HashMap<>();
            allPartitions.forEach(tp -> offsetRequest.put(tp, OffsetSpec.latest()));
            endOffsets = admin.listOffsets(offsetRequest).all().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }

        List<PartitionLag> lags = new ArrayList<>();
        long totalLag = 0;
        for (TopicPartition tp : allPartitions) {
            long current = committed.containsKey(tp) && committed.get(tp) != null ? committed.get(tp).offset() : 0L;
            long end = endOffsets.containsKey(tp) && endOffsets.get(tp) != null ? endOffsets.get(tp).offset() : current;
            long lag = Math.max(0L, end - current);
            totalLag += lag;
            lags.add(new PartitionLag(
                tp.topic(),
                tp.partition(),
                current,
                end,
                lag,
                memberByTp.getOrDefault(tp, "sin-asignar"),
                hostByTp.getOrDefault(tp, "-")
            ));
        }

        String state = desc.groupState() != null ? desc.groupState().toString() : "UNKNOWN";
        int coord = desc.coordinator() != null ? desc.coordinator().id() : -1;
        return new ConsumerGroupInfo(groupId, state, coord, desc.members().size(), totalLag, lags);
    }

    private ResponseStatusException translate(Exception ex, String fallback) {
        Throwable root = ex instanceof ExecutionException && ex.getCause() != null ? ex.getCause() : ex;
        if (root instanceof InterruptedException) {
            Thread.currentThread().interrupt();
            return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Operacion interrumpida en Kafka");
        }
        if (root instanceof UnknownTopicOrPartitionException || root instanceof GroupIdNotFoundException) {
            return new ResponseStatusException(HttpStatus.NOT_FOUND, "Recurso Kafka no encontrado");
        }
        if (root instanceof TopicExistsException) {
            return new ResponseStatusException(HttpStatus.CONFLICT, "El topico ya existe en el cluster");
        }
        if (root instanceof InvalidPartitionsException || root instanceof InvalidReplicationFactorException
            || root instanceof InvalidConfigurationException || root instanceof InvalidTopicException) {
            return new ResponseStatusException(HttpStatus.BAD_REQUEST, root.getMessage());
        }
        if (root instanceof TimeoutException || root instanceof org.apache.kafka.common.errors.TimeoutException) {
            return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Tiempo de espera agotado conectando al cluster Kafka");
        }
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, fallback);
    }
}
