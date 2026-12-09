package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.event.TechnicianAssignedEvent;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.OutboxStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

/**
 * Picks the technician for new orders and records the assignment event for the Notifications
 * service. Shared by every order creation flow and by the admin reassignment.
 */
@Service
public class TechnicianAssignmentService {

    private static final Logger LOG = LoggerFactory.getLogger(TechnicianAssignmentService.class);
    private static final ZoneId BOGOTA_ZONE = ZoneId.of("America/Bogota");
    private static final String AGGREGATE_TYPE = "MAINTENANCE_ORDER";

    private final TechnicianRepositoryPort technicianRepository;
    private final OutboxRepositoryPort outboxRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public TechnicianAssignmentService(TechnicianRepositoryPort technicianRepository,
                                       OutboxRepositoryPort outboxRepository,
                                       ObjectMapper objectMapper) {
        this(technicianRepository, outboxRepository, objectMapper, Clock.systemUTC());
    }

    TechnicianAssignmentService(TechnicianRepositoryPort technicianRepository,
                                OutboxRepositoryPort outboxRepository,
                                ObjectMapper objectMapper,
                                Clock clock) {
        this.technicianRepository = technicianRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Keeps a technician already chosen by the admin (MANUAL); otherwise assigns the active technician
     * with the fewest open orders (AUTOMATIC). Without active technicians the order stays unassigned:
     * creating the order matters more than assigning it.
     */
    public Optional<Assignment> assignOnCreation(MaintenanceOrder order) {
        if (order.getTechnicianId() != null) {
            return technicianRepository.findById(order.getTechnicianId())
                    .map(technician -> new Assignment(technician, TechnicianAssignedEvent.MANUAL));
        }
        Optional<Technician> picked = technicianRepository.findLeastLoadedActive();
        if (picked.isEmpty()) {
            LOG.warn("No hay técnicos activos; la orden del vehículo {} queda sin asignar", order.getVehicleId());
            return Optional.empty();
        }
        order.setTechnicianId(picked.get().getId());
        return Optional.of(new Assignment(picked.get(), TechnicianAssignedEvent.AUTOMATIC));
    }

    /** Stores the event in the outbox, so it shares the caller's transaction when there is one. */
    public void storeAssignedEvent(MaintenanceOrder order, Assignment assignment, Technician previousTechnician) {
        UUID eventId = UUID.randomUUID();
        TechnicianAssignedEvent event = TechnicianAssignedEvent.of(order, assignment.technician(),
                previousTechnician, assignment.origin(), eventId, clock.instant());

        outboxRepository.save(OutboxMessage.builder()
                .id(eventId)
                .aggregateType(AGGREGATE_TYPE)
                .aggregateId(order.getId())
                .eventType(TechnicianAssignedEvent.EVENT_TYPE)
                .destination(TechnicianAssignedEvent.SUBJECT)
                .routingKey(TechnicianAssignedEvent.SUBJECT)
                .payload(toJson(event))
                .messageGroupId(order.getId().toString())
                .deduplicationId(eventId.toString())
                .status(OutboxStatus.PENDING)
                .retryCount(0)
                .createdAt(LocalDateTime.now(clock.withZone(BOGOTA_ZONE)))
                .build());
        LOG.info("Técnico {} asignado a la orden {} ({})", assignment.technician().getId(), order.getId(),
                assignment.origin());
    }

    private String toJson(TechnicianAssignedEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudo serializar el evento de técnico asignado", ex);
        }
    }

    public record Assignment(Technician technician, String origin) {
    }
}
