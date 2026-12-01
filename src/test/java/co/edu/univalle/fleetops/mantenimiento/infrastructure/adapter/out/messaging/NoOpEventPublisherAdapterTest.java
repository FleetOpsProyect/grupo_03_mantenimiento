package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.messaging;

import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort.OutboundEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NoOpEventPublisherAdapterTest {

    @Test
    @DisplayName("Debe ejecutar publish sin lanzar excepciones")
    void shouldPublishWithoutException() {
        NoOpEventPublisherAdapter adapter = new NoOpEventPublisherAdapter();
        assertDoesNotThrow(() -> adapter.publish("topic-arn", "subject", "payload"));
    }

    @Test
    @DisplayName("Rechaza un evento serializado para que el outbox no lo marque como enviado")
    void shouldRejectOutboundEvent() {
        NoOpEventPublisherAdapter adapter = new NoOpEventPublisherAdapter();
        assertThrows(IllegalStateException.class, () -> adapter.publish(new OutboundEvent(null, "subject", "{}", "g", "e", null)));
    }
}
