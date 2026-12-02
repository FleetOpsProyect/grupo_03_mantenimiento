package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.messaging;

import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.awspring.cloud.sns.core.SnsNotification;
import io.awspring.cloud.sns.core.SnsTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Outbound adapter that publishes domain events to AWS SNS.
 *
 * <p>It is created by {@code MessagingConfig} instead of component scanning: the SnsTemplate comes
 * from an auto-configuration that Spring processes after the application's own beans, so a
 * {@code @ConditionalOnBean(SnsTemplate.class)} on a component never matched.
 */
public class SnsEventPublisherAdapter implements EventPublisherPort {

    private static final Logger LOG = LoggerFactory.getLogger(SnsEventPublisherAdapter.class);
    private static final String FIFO_SUFFIX = ".fifo";

    private final SnsTemplate snsTemplate;
    private final ObjectMapper objectMapper;
    private final String defaultTopicArn;

    public SnsEventPublisherAdapter(SnsTemplate snsTemplate, ObjectMapper objectMapper, String defaultTopicArn) {
        this.snsTemplate = snsTemplate;
        this.objectMapper = objectMapper;
        this.defaultTopicArn = defaultTopicArn;
    }

    @Override
    public void publish(String destination, String subject, Object payload) {
        String targetTopic = resolveTopic(destination);
        snsTemplate.sendNotification(targetTopic, payload, subject);
        LOG.debug("Event published to SNS topic={} with subject={}", targetTopic, subject);
    }

    @Override
    public void publish(OutboundEvent event) {
        String targetTopic = resolveTopic(event.destination());
        // The template serializes the payload with Jackson: a JsonNode keeps the stored JSON as-is,
        // while a String would be sent as a quoted JSON string.
        SnsNotification.Builder<JsonNode> notification = SnsNotification.builder(readJson(event.payloadJson()));
        if (event.subject() != null && !event.subject().isBlank()) {
            notification.subject(event.subject());
        }
        event.attributes().forEach(notification::header);
        if (targetTopic.endsWith(FIFO_SUFFIX)) {
            if (isBlank(event.groupId()) || isBlank(event.deduplicationId())) {
                throw new IllegalArgumentException("FIFO topics require a message group id and a deduplication id");
            }
            notification.groupId(event.groupId()).deduplicationId(event.deduplicationId());
        }
        snsTemplate.sendNotification(targetTopic, notification.build());
        LOG.info("Event {} published to SNS topic={} subject={}", event.deduplicationId(), targetTopic, event.subject());
    }

    private String resolveTopic(String destination) {
        String targetTopic = !isBlank(destination) ? destination : defaultTopicArn;
        if (isBlank(targetTopic)) {
            throw new IllegalArgumentException("SNS topic ARN or name must be provided to publish events");
        }
        return targetTopic;
    }

    private JsonNode readJson(String payloadJson) {
        try {
            return objectMapper.readTree(payloadJson);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("The event payload is not valid JSON", ex);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
