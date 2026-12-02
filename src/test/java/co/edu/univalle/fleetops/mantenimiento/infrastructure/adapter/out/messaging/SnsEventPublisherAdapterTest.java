package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.messaging;

import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort.OutboundEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.awspring.cloud.sns.core.SnsNotification;
import io.awspring.cloud.sns.core.SnsTemplate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SnsEventPublisherAdapterTest {

    private static final String FIFO_TOPIC = "arn:aws:sns:us-east-2:000:events.fifo";
    private static final String STANDARD_TOPIC = "arn:aws:sns:us-east-1:000:default";

    @Mock
    private SnsTemplate snsTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private SnsEventPublisherAdapter adapter(String defaultTopic) {
        return new SnsEventPublisherAdapter(snsTemplate, objectMapper, defaultTopic);
    }

    @Test
    void publishUsesExplicitDestinationWhenProvided() {
        Object payload = "{\"event\":\"test\"}";

        adapter(STANDARD_TOPIC).publish("arn:aws:sns:us-east-1:000:custom", "mantenimiento.finalizado", payload);

        verify(snsTemplate).sendNotification("arn:aws:sns:us-east-1:000:custom", payload, "mantenimiento.finalizado");
    }

    @Test
    void publishFallsBackToDefaultTopicArnWhenDestinationIsBlank() {
        Object payload = "{\"event\":\"test\"}";

        adapter(STANDARD_TOPIC).publish("  ", "mantenimiento.finalizado", payload);

        verify(snsTemplate).sendNotification(STANDARD_TOPIC, payload, "mantenimiento.finalizado");
    }

    @Test
    void publishThrowsWhenDestinationAndDefaultAreMissing() {
        assertThrows(IllegalArgumentException.class,
                () -> adapter("").publish(null, "mantenimiento.finalizado", "{}"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishEventSendsJsonBodyWithFifoIdsAndAttributes() {
        OutboundEvent event = new OutboundEvent(null, "maintenance.completed", "{\"event_id\":\"e-1\",\"data\":{\"n\":1}}",
                "vehicle-1", "e-1", Map.of("event_type", "maintenance_completed_event"));

        adapter(FIFO_TOPIC).publish(event);

        ArgumentCaptor<SnsNotification<JsonNode>> captor = ArgumentCaptor.forClass(SnsNotification.class);
        verify(snsTemplate).sendNotification(eq(FIFO_TOPIC), captor.capture());
        SnsNotification<JsonNode> sent = captor.getValue();
        assertThat(sent.getPayload().get("event_id").asText()).isEqualTo("e-1");
        assertThat(sent.getPayload().get("data").get("n").asInt()).isEqualTo(1);
        assertThat(sent.getGroupId()).isEqualTo("vehicle-1");
        assertThat(sent.getDeduplicationId()).isEqualTo("e-1");
        assertThat(sent.getSubject()).isEqualTo("maintenance.completed");
        assertThat(sent.getHeaders()).containsEntry("event_type", "maintenance_completed_event");
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishEventOnStandardTopicOmitsFifoIds() {
        OutboundEvent event = new OutboundEvent(null, "s", "{}", "vehicle-1", "e-1", null);

        adapter(STANDARD_TOPIC).publish(event);

        ArgumentCaptor<SnsNotification<JsonNode>> captor = ArgumentCaptor.forClass(SnsNotification.class);
        verify(snsTemplate).sendNotification(eq(STANDARD_TOPIC), captor.capture());
        assertThat(captor.getValue().getGroupId()).isNull();
        assertThat(captor.getValue().getDeduplicationId()).isNull();
    }

    @Test
    void publishEventOnFifoTopicRequiresGroupAndDeduplicationIds() {
        OutboundEvent event = new OutboundEvent(null, "s", "{}", null, "e-1", null);

        assertThrows(IllegalArgumentException.class, () -> adapter(FIFO_TOPIC).publish(event));
        verify(snsTemplate, never()).sendNotification(any(String.class), any(SnsNotification.class));
    }

    @Test
    void publishEventRejectsInvalidJson() {
        OutboundEvent event = new OutboundEvent(null, "s", "not-json", "g", "e-1", null);

        assertThrows(IllegalArgumentException.class, () -> adapter(FIFO_TOPIC).publish(event));
    }
}
