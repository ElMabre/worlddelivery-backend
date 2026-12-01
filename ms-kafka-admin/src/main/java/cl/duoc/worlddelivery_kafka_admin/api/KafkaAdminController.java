package cl.duoc.worlddelivery_kafka_admin.api;

import cl.duoc.worlddelivery_kafka_admin.api.KafkaDtos.*;
import cl.duoc.worlddelivery_kafka_admin.service.KafkaAdminService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/kafka")
public class KafkaAdminController {
    private final KafkaAdminService service;

    public KafkaAdminController(KafkaAdminService service) {
        this.service = service;
    }

    @GetMapping("/cluster")
    public ClusterSummary cluster() {
        return service.describeCluster();
    }

    @GetMapping("/topics")
    public List<TopicSummary> listTopics() {
        return service.listTopics();
    }

    @GetMapping("/topics/{name}")
    public TopicSummary getTopic(@PathVariable @Pattern(regexp = KafkaDtos.TOPIC_PATTERN) String name) {
        return service.describeTopic(name);
    }

    @PostMapping("/topics")
    @ResponseStatus(HttpStatus.CREATED)
    public TopicSummary createTopic(@Valid @RequestBody CreateTopicRequest request) {
        return service.createTopic(request);
    }

    @PatchMapping("/topics/{name}/config")
    public TopicSummary updateTopicConfig(@PathVariable @Pattern(regexp = KafkaDtos.TOPIC_PATTERN) String name,
                                          @Valid @RequestBody UpdateTopicConfigRequest request) {
        return service.updateTopicConfig(name, request);
    }

    @DeleteMapping("/topics/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTopic(@PathVariable @Pattern(regexp = KafkaDtos.TOPIC_PATTERN) String name) {
        service.deleteTopic(name);
    }

    @GetMapping("/consumer-groups")
    public List<ConsumerGroupInfo> listConsumerGroups() {
        return service.listConsumerGroups();
    }

    @GetMapping("/consumer-groups/{groupId}")
    public ConsumerGroupInfo getConsumerGroup(@PathVariable @Pattern(regexp = KafkaDtos.GROUP_PATTERN) String groupId) {
        return service.describeConsumerGroup(groupId);
    }

    @PostMapping("/topics/{name}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public PublishReceipt publishMessage(@PathVariable @Pattern(regexp = KafkaDtos.TOPIC_PATTERN) String name,
                                         @Valid @RequestBody PublishMessageRequest request) {
        return service.publishMessage(name, request);
    }

    @GetMapping("/streaming/resumen")
    public Map<String, Object> streamingResumen() {
        return service.streamingSnapshot();
    }
}
