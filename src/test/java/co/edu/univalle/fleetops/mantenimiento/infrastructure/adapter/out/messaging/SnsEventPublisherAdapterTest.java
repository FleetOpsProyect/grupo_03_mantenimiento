package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.messaging;

import io.awspring.cloud.sns.core.SnsNotification;
import io.awspring.cloud.sns.core.SnsTemplate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SnsEventPublisherAdapterTest {

    @Mock
    private SnsTemplate snsTemplate;

    @Test
    void publishUsesExplicitDestinationWhenProvided() {
        SnsEventPublisherAdapter adapter = new SnsEventPublisherAdapter(snsTemplate, "arn:aws:sns:us-east-1:000:default");
        Object payload = "{\"event\":\"test\"}";

        adapter.publish("arn:aws:sns:us-east-1:000:custom", "mantenimiento.finalizado", payload);

        verify(snsTemplate).sendNotification("arn:aws:sns:us-east-1:000:custom", payload, "mantenimiento.finalizado");
    }

    @Test
    void publishFallsBackToDefaultTopicArnWhenDestinationIsBlank() {
        SnsEventPublisherAdapter adapter = new SnsEventPublisherAdapter(snsTemplate, "arn:aws:sns:us-east-1:000:default");
        Object payload = "{\"event\":\"test\"}";

        adapter.publish("  ", "mantenimiento.finalizado", payload);

        verify(snsTemplate).sendNotification("arn:aws:sns:us-east-1:000:default", payload, "mantenimiento.finalizado");
    }

    @Test
    void publishThrowsWhenDestinationAndDefaultAreMissing() {
        SnsEventPublisherAdapter adapter = new SnsEventPublisherAdapter(snsTemplate, "");

        assertThrows(IllegalArgumentException.class,
                () -> adapter.publish(null, "mantenimiento.finalizado", "{}"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishToFifoTopicIncludesGroupIdAndDeduplicationId() {
        String fifoTopic = "arn:aws:sns:us-east-2:375903341296:fleetops-maintenance-events.fifo";
        SnsEventPublisherAdapter adapter = new SnsEventPublisherAdapter(snsTemplate, fifoTopic);
        Object payload = "{\"event\":\"preventive\"}";

        adapter.publish(null, "mantenimiento.preventivo.requerido", payload);

        ArgumentCaptor<SnsNotification<Object>> captor = ArgumentCaptor.forClass(SnsNotification.class);
        verify(snsTemplate).sendNotification(eq(fifoTopic), captor.capture());
        assertEquals(payload, captor.getValue().getPayload());
        assertEquals("mantenimiento.preventivo.requerido", captor.getValue().getSubject());
        assertEquals("mantenimiento.preventivo.requerido", captor.getValue().getGroupId());
        assertNotNull(captor.getValue().getDeduplicationId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishToFifoTopicUsesDefaultGroupIdWhenSubjectIsBlank() {
        String fifoTopic = "arn:aws:sns:us-east-2:375903341296:fleetops-maintenance-events.fifo";
        SnsEventPublisherAdapter adapter = new SnsEventPublisherAdapter(snsTemplate, fifoTopic);

        adapter.publish(fifoTopic, "   ", "{}");

        ArgumentCaptor<SnsNotification<Object>> captor = ArgumentCaptor.forClass(SnsNotification.class);
        verify(snsTemplate).sendNotification(eq(fifoTopic), captor.capture());
        assertEquals("fleetops-maintenance", captor.getValue().getGroupId());
        assertNotNull(captor.getValue().getDeduplicationId());
    }
}
