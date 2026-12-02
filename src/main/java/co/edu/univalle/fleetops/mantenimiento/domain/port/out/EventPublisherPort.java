package co.edu.univalle.fleetops.mantenimiento.domain.port.out;

import java.util.Map;

public interface EventPublisherPort {

    void publish(String destination, String subject, Object payload);

    /**
     * Publishes an already serialized event. FIFO topics use {@code groupId} to keep the order of
     * related events and {@code deduplicationId} to drop repeated deliveries.
     */
    void publish(OutboundEvent event);

    record OutboundEvent(
            String destination,
            String subject,
            String payloadJson,
            String groupId,
            String deduplicationId,
            Map<String, String> attributes
    ) {
        public OutboundEvent {
            attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        }
    }
}
