package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.messaging;

import co.edu.univalle.fleetops.mantenimiento.AbstractIntegrationTest;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.PublishPendingOutboxUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateOrderStatusUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Publishes the maintenance completed event through the real SNS adapter to a FIFO topic emulated by
 * LocalStack, subscribed by a FIFO queue with raw delivery: the same setup the Vehicles team uses.
 */
class SnsFifoOutboxIntegrationTest extends AbstractIntegrationTest {

    @Container
    static final LocalStackContainer LOCALSTACK = new LocalStackContainer(DockerImageName.parse("localstack/localstack:4.4"))
            .withServices(LocalStackContainer.Service.SNS, LocalStackContainer.Service.SQS);

    private static Resources resources;

    @Autowired
    private EventPublisherPort eventPublisher;
    @Autowired
    private UpdateOrderStatusUseCase updateOrderStatus;
    @Autowired
    private PublishPendingOutboxUseCase relay;
    @Autowired
    private OrderRepositoryPort orderRepository;
    @Autowired
    private TechnicianRepositoryPort technicianRepository;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void awsProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.aws.sns.enabled", () -> "true");
        registry.add("spring.cloud.aws.endpoint", () -> LOCALSTACK.getEndpoint().toString());
        registry.add("spring.cloud.aws.region.static", LOCALSTACK::getRegion);
        registry.add("spring.cloud.aws.credentials.access-key", LOCALSTACK::getAccessKey);
        registry.add("spring.cloud.aws.credentials.secret-key", LOCALSTACK::getSecretKey);
        registry.add("aws.messaging.sns.topic-arn", () -> resources().topicArn());
    }

    private record Resources(String topicArn, String queueUrl, SqsClient sqs) {
    }

    private static synchronized Resources resources() {
        if (resources == null) {
            StaticCredentialsProvider credentials = StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(LOCALSTACK.getAccessKey(), LOCALSTACK.getSecretKey()));
            Region region = Region.of(LOCALSTACK.getRegion());
            SnsClient sns = SnsClient.builder().endpointOverride(LOCALSTACK.getEndpoint())
                    .credentialsProvider(credentials).region(region).build();
            SqsClient sqs = SqsClient.builder().endpointOverride(LOCALSTACK.getEndpoint())
                    .credentialsProvider(credentials).region(region).build();

            String topicArn = sns.createTopic(b -> b.name("fleetops-maintenance-events.fifo")
                    .attributes(Map.of("FifoTopic", "true"))).topicArn();
            String queueUrl = sqs.createQueue(b -> b.queueName("vehicles-maintenance.fifo")
                    .attributes(Map.of(QueueAttributeName.FIFO_QUEUE, "true"))).queueUrl();
            String queueArn = sqs.getQueueAttributes(b -> b.queueUrl(queueUrl)
                    .attributeNames(QueueAttributeName.QUEUE_ARN)).attributes().get(QueueAttributeName.QUEUE_ARN);
            sns.subscribe(b -> b.topicArn(topicArn).protocol("sqs").endpoint(queueArn)
                    .attributes(Map.of("RawMessageDelivery", "true")));
            resources = new Resources(topicArn, queueUrl, sqs);
        }
        return resources;
    }

    @BeforeEach
    void cleanUp() {
        jdbc.execute("TRUNCATE TABLE outbox_message, maintenance_order, technician CASCADE");
        // Drain instead of PurgeQueue, which SQS allows only once every 60 seconds
        List<Message> leftovers = receive(1);
        while (!leftovers.isEmpty()) {
            deleteAll(leftovers);
            leftovers = receive(1);
        }
    }

    private List<Message> receive(int waitSeconds) {
        return resources().sqs().receiveMessage(b -> b.queueUrl(resources().queueUrl())
                .maxNumberOfMessages(10)
                .waitTimeSeconds(waitSeconds)
                .messageSystemAttributeNames(MessageSystemAttributeName.ALL)
                .messageAttributeNames("All")).messages();
    }

    private void deleteAll(List<Message> messages) {
        messages.forEach(m -> resources().sqs().deleteMessage(b -> b.queueUrl(resources().queueUrl())
                .receiptHandle(m.receiptHandle())));
    }

    private UUID givenCompletedOrder(UUID vehicleId) {
        UUID technicianId = UUID.randomUUID();
        technicianRepository.save(Technician.builder().id(technicianId).name("Ana").email(technicianId + "@t.test")
                .isActive(true).createdAt(LocalDateTime.now()).updatedAt(LocalDateTime.now()).build());
        MaintenanceOrder order = orderRepository.save(MaintenanceOrder.builder()
                .vehicleId(vehicleId).maintenanceType(MaintenanceType.PREVENTIVE)
                .status(MaintenanceStatus.SCHEDULED_PENDING).origin(MaintenanceOrigin.MANUAL)
                .technicianId(technicianId).createdAt(LocalDateTime.now()).build());
        updateOrderStatus.updateStatus(order.getId(), MaintenanceStatus.IN_PROGRESS);
        updateOrderStatus.updateStatus(order.getId(), MaintenanceStatus.COMPLETED);
        return order.getId();
    }

    @Test
    @DisplayName("Con SNS habilitado se usa el adaptador real, no el NoOp")
    void shouldWireRealSnsAdapter() {
        assertThat(eventPublisher).isInstanceOf(SnsEventPublisherAdapter.class);
    }

    @Test
    @DisplayName("El relay entrega maintenance_completed_event a la cola FIFO con group id y event_type")
    void shouldDeliverCompletedEventToFifoQueue() throws Exception {
        UUID vehicleId = UUID.randomUUID();
        UUID orderId = givenCompletedOrder(vehicleId);

        relay.publishPendingMessages();

        List<Message> messages = receive(10);
        assertThat(messages).hasSize(1);
        Message message = messages.get(0);
        JsonNode body = objectMapper.readTree(message.body());
        assertThat(body.get("event_type").asText()).isEqualTo("maintenance_completed_event");
        assertThat(body.get("data").get("maintenance_id").asText()).isEqualTo(orderId.toString());
        assertThat(body.get("data").get("vehicle_id").asText()).isEqualTo(vehicleId.toString());
        assertThat(message.attributes().get(MessageSystemAttributeName.MESSAGE_GROUP_ID)).isEqualTo(vehicleId.toString());
        assertThat(message.messageAttributes().get("event_type").stringValue()).isEqualTo("maintenance_completed_event");

        assertThat(jdbc.queryForObject("SELECT status FROM outbox_message", String.class)).isEqualTo("SENT");
    }

    @Test
    @DisplayName("Si el relay reenvía el mismo evento, la deduplicación FIFO lo descarta")
    void shouldDropRepeatedDeliveryOfTheSameEvent() {
        givenCompletedOrder(UUID.randomUUID());
        relay.publishPendingMessages();
        List<Message> first = receive(10);
        assertThat(first).hasSize(1);
        deleteAll(first);

        // Simulates a crash after publishing but before marking the row as SENT
        jdbc.update("UPDATE outbox_message SET status = 'PENDING', sent_at = NULL");
        relay.publishPendingMessages();

        // SNS accepted the second publish (the row is SENT again) but the queue got nothing new
        assertThat(jdbc.queryForObject("SELECT status FROM outbox_message", String.class)).isEqualTo("SENT");
        assertThat(receive(3)).isEmpty();
    }
}
