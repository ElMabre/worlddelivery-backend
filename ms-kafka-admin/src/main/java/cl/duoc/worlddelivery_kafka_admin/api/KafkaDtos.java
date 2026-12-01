package cl.duoc.worlddelivery_kafka_admin.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

public final class KafkaDtos {
    private KafkaDtos() {}

    public static final String TOPIC_PATTERN = "(?!__)[A-Za-z0-9][A-Za-z0-9._-]{0,127}";
    public static final String GROUP_PATTERN = "[A-Za-z0-9][A-Za-z0-9._-]{0,127}";
    public static final String CLEANUP_PATTERN = "delete|compact|compact,delete";

    public record CreateTopicRequest(
        @NotBlank @Pattern(regexp = TOPIC_PATTERN) String name,
        @Min(1) @Max(12) Integer partitions,
        @Min(1) @Max(3) Short replicationFactor,
        @Min(60000) Long retentionMs,
        @Pattern(regexp = CLEANUP_PATTERN) String cleanupPolicy,
        @Min(1) @Max(3) Integer minInsyncReplicas
    ) {}

    public record UpdateTopicConfigRequest(
        @Min(60000) Long retentionMs,
        @Pattern(regexp = CLEANUP_PATTERN) String cleanupPolicy,
        @Min(1) @Max(3) Integer minInsyncReplicas,
        @Min(1) @Max(24) Integer newPartitions
    ) {}

    public record PublishMessageRequest(
        @NotBlank @Size(max = 128) String key,
        @NotBlank @Size(max = 8192) String payload
    ) {}

    public record BrokerNode(int id, String host, int port) {}

    public record ClusterSummary(String clusterId, int controllerId, List<BrokerNode> brokers) {}

    public record PartitionDetail(int partition, int leader, List<Integer> replicas, List<Integer> isr) {}

    public record TopicSummary(
        String name,
        int partitions,
        int replicationFactor,
        Map<String, String> configs,
        List<PartitionDetail> partitionDetails
    ) {}

    public record PartitionLag(
        String topic,
        int partition,
        long currentOffset,
        long endOffset,
        long lag,
        String memberId,
        String host
    ) {}

    public record ConsumerGroupInfo(
        String groupId,
        String state,
        int coordinatorId,
        int memberCount,
        long totalLag,
        List<PartitionLag> partitions
    ) {}

    public record PublishReceipt(String topic, int partition, long offset, String key) {}
}
