package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.PublishPendingOutboxUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort.OutboundEvent;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.VehicleServiceClientPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Publishes the pending outbox messages.
 *
 * <p>The whole batch runs in one transaction: the rows are read with {@code FOR UPDATE SKIP LOCKED},
 * so a second instance running at the same time skips them instead of publishing them twice. A
 * failed message is retried later with backoff and marked FAILED after the maximum attempts.
 *
 * <p>Rows of type {@code VEHICLE_CALL} are not events: they are vehicle locks that MS Vehículos
 * rejected or did not answer when the order was created. They are retried as the same HTTP call
 * ({@code PUT /vehicles/{id}/status}) instead of being published to SNS.
 */
@Service
public class OutboxRelayService implements PublishPendingOutboxUseCase {

    static final String EVENT_TYPE_ATTRIBUTE = "event_type";
    static final String VEHICLE_CALL = "VEHICLE_CALL";

    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelayService.class);
    private static final String SNS_ARN_PREFIX = "arn:aws:sns:";
    private static final String DEFAULT_VEHICLE_STATUS = "IN_MAINTENANCE";
    private static final Pattern VEHICLE_STATUS_PATH = Pattern.compile("^/vehicles/([0-9a-fA-F-]{36})/status$");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final OutboxRepositoryPort outboxRepository;
    private final EventPublisherPort eventPublisher;
    private final VehicleServiceClientPort vehicleClient;
    private final int batchSize;

    public OutboxRelayService(OutboxRepositoryPort outboxRepository,
                              EventPublisherPort eventPublisher,
                              VehicleServiceClientPort vehicleClient,
                              @Value("${scheduler.outbox-relay.batch-size:50}") int batchSize) {
        this.outboxRepository = outboxRepository;
        this.eventPublisher = eventPublisher;
        this.vehicleClient = vehicleClient;
        this.batchSize = batchSize;
    }

    @Override
    @Transactional
    public void publishPendingMessages() {
        List<OutboxMessage> pending = outboxRepository.findPendingMessages(batchSize);
        if (pending.isEmpty()) {
            return;
        }
        int sent = 0;
        for (OutboxMessage message : pending) {
            if (publish(message)) {
                sent++;
            }
        }
        LOG.info("Outbox relay: {} de {} mensajes publicados", sent, pending.size());
    }

    private boolean publish(OutboxMessage message) {
        try {
            if (VEHICLE_CALL.equals(message.getEventType())) {
                retryVehicleLock(message);
            } else {
                eventPublisher.publish(toOutboundEvent(message));
            }
            outboxRepository.markAsSent(message.getId());
            LOG.info("Outbox message {} ({}) SENT", message.getId(), message.getEventType());
            return true;
        } catch (RuntimeException ex) {
            outboxRepository.markAsFailed(message.getId(), ex.getMessage());
            LOG.error("Outbox message {} ({}) no se pudo publicar (intento {}): {}", message.getId(),
                    message.getEventType(), attemptNumber(message), ex.getMessage());
            return false;
        }
    }

    private void retryVehicleLock(OutboxMessage message) {
        Matcher path = VEHICLE_STATUS_PATH.matcher(message.getDestination() != null ? message.getDestination() : "");
        if (!path.matches()) {
            throw new IllegalArgumentException("Destino de VEHICLE_CALL invalido: " + message.getDestination());
        }
        UUID vehicleId = UUID.fromString(path.group(1));
        if (!vehicleClient.updateVehicleStatus(vehicleId, message.getAggregateId(), vehicleStatus(message.getPayload()))) {
            throw new IllegalStateException("MS Vehiculos no confirmo el bloqueo del vehiculo " + vehicleId);
        }
    }

    private static String vehicleStatus(String payload) {
        if (payload == null || payload.isBlank()) {
            return DEFAULT_VEHICLE_STATUS;
        }
        try {
            JsonNode status = JSON.readTree(payload).get("status");
            return status != null && status.isTextual() && !status.asText().isBlank()
                    ? status.asText()
                    : DEFAULT_VEHICLE_STATUS;
        } catch (JsonProcessingException ex) {
            return DEFAULT_VEHICLE_STATUS;
        }
    }

    static OutboundEvent toOutboundEvent(OutboxMessage message) {
        // Older rows store the routing key as destination; only a real ARN overrides the default topic
        String destination = message.getDestination() != null && message.getDestination().startsWith(SNS_ARN_PREFIX)
                ? message.getDestination()
                : null;
        String subject = message.getRoutingKey() != null ? message.getRoutingKey() : message.getDestination();
        String groupId = firstNonBlank(message.getMessageGroupId(),
                message.getAggregateId() != null ? message.getAggregateId().toString() : null,
                message.getId().toString());
        String deduplicationId = firstNonBlank(message.getDeduplicationId(), message.getId().toString());
        Map<String, String> attributes = message.getEventType() != null
                ? Map.of(EVENT_TYPE_ATTRIBUTE, message.getEventType())
                : Map.of();
        return new OutboundEvent(destination, subject, message.getPayload(), groupId, deduplicationId, attributes);
    }

    private static int attemptNumber(OutboxMessage message) {
        return (message.getRetryCount() != null ? message.getRetryCount() : 0) + 1;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
