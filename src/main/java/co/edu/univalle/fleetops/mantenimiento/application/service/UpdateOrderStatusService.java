package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.event.MaintenanceCompletedEvent;
import co.edu.univalle.fleetops.mantenimiento.domain.event.TechnicianAssignedEvent;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.InvalidStateTransitionException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.OutboxStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateOrderStatusUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

/**
 * HU-08: starts and completes maintenance orders.
 *
 * <p>Completing an order never calls the Vehicles service. The order and the maintenance completed
 * event are saved in the same transaction (transactional outbox), and the outbox relay publishes the
 * event later. Either both are stored or neither is, so the event is never lost nor sent for an
 * order that was not completed.
 */
@Service
public class UpdateOrderStatusService implements UpdateOrderStatusUseCase {

    static final String COMPLETED_BY_TECHNICIAN = "TECHNICIAN";
    static final String AGGREGATE_TYPE = "MAINTENANCE_ORDER";

    private static final Logger LOG = LoggerFactory.getLogger(UpdateOrderStatusService.class);
    private static final ZoneId BOGOTA_ZONE = ZoneId.of("America/Bogota");

    private final OrderRepositoryPort orderRepository;
    private final OutboxRepositoryPort outboxRepository;
    private final TechnicianRepositoryPort technicianRepository;
    private final TechnicianAssignmentService assignmentService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public UpdateOrderStatusService(OrderRepositoryPort orderRepository,
                                    OutboxRepositoryPort outboxRepository,
                                    TechnicianRepositoryPort technicianRepository,
                                    TechnicianAssignmentService assignmentService,
                                    ObjectMapper objectMapper) {
        this(orderRepository, outboxRepository, technicianRepository, assignmentService, objectMapper,
                Clock.systemUTC());
    }

    UpdateOrderStatusService(OrderRepositoryPort orderRepository,
                             OutboxRepositoryPort outboxRepository,
                             TechnicianRepositoryPort technicianRepository,
                             TechnicianAssignmentService assignmentService,
                             ObjectMapper objectMapper,
                             Clock clock) {
        this.orderRepository = orderRepository;
        this.outboxRepository = outboxRepository;
        this.technicianRepository = technicianRepository;
        this.assignmentService = assignmentService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MaintenanceOrder updateStatus(UUID orderId, MaintenanceStatus newStatus) {
        // Annotated on its own: a call to the other overload from here would bypass the transactional proxy
        return updateStatus(orderId, newStatus, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MaintenanceOrder updateStatus(UUID orderId, MaintenanceStatus newStatus, UUID actingTechnicianId) {
        // The row lock makes concurrent requests wait, so an order cannot be completed twice
        MaintenanceOrder order = findOrderForUpdate(orderId);
        if (actingTechnicianId != null && !actingTechnicianId.equals(order.getTechnicianId())) {
            throw new BusinessRuleException("TECHNICIAN_NOT_ASSIGNED",
                    "La orden no está asignada al técnico autenticado");
        }

        switch (newStatus) {
            case IN_PROGRESS -> order.startProgress();
            case COMPLETED -> complete(order);
            default -> throw new InvalidStateTransitionException(
                    "Solo se puede cambiar el estado a EN_PROCESO o COMPLETADO");
        }
        order.setUpdatedAt(LocalDateTime.now(clock.withZone(BOGOTA_ZONE)));
        MaintenanceOrder saved = orderRepository.save(order);

        if (newStatus == MaintenanceStatus.COMPLETED) {
            storeCompletedEvent(saved);
        }
        LOG.info("Orden {} actualizada a {}", saved.getId(), saved.getStatus());
        return saved;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MaintenanceOrder assignTechnician(UUID orderId, UUID technicianId) {
        MaintenanceOrder order = findOrderForUpdate(orderId);
        Technician technician = technicianRepository.findById(technicianId)
                .orElseThrow(() -> new EntityNotFoundException("TECHNICIAN_NOT_FOUND",
                        "El técnico especificado no existe"));
        if (!Boolean.TRUE.equals(technician.getIsActive())) {
            throw new BusinessRuleException("TECHNICIAN_INACTIVE", "El técnico especificado está inactivo");
        }

        UUID previousTechnicianId = order.getTechnicianId();
        order.assignTechnician(technicianId);
        MaintenanceOrder saved = orderRepository.save(order);
        if (!technicianId.equals(previousTechnicianId)) {
            Technician previous = previousTechnicianId == null ? null
                    : technicianRepository.findById(previousTechnicianId).orElse(null);
            assignmentService.storeAssignedEvent(saved,
                    new TechnicianAssignmentService.Assignment(technician, TechnicianAssignedEvent.MANUAL), previous);
        }
        return saved;
    }

    private MaintenanceOrder findOrderForUpdate(UUID orderId) {
        return orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new EntityNotFoundException("ORDER_NOT_FOUND",
                        "La orden de mantenimiento especificada no existe"));
    }

    private void complete(MaintenanceOrder order) {
        if (order.getStatus() == MaintenanceStatus.IN_PROGRESS && order.getTechnicianId() == null) {
            throw new BusinessRuleException("TECHNICIAN_REQUIRED", "La orden no tiene un técnico asignado");
        }
        String technicianId = order.getTechnicianId() != null ? order.getTechnicianId().toString() : null;
        order.complete(COMPLETED_BY_TECHNICIAN, technicianId, order.getTotalCost());
        // complete() stamps the time with the system clock; keep it consistent with this service's clock
        order.setCompletedAt(LocalDateTime.now(clock.withZone(BOGOTA_ZONE)));
    }

    private void storeCompletedEvent(MaintenanceOrder order) {
        UUID eventId = UUID.randomUUID();
        Instant now = clock.instant();
        MaintenanceCompletedEvent event = MaintenanceCompletedEvent.of(order, eventId, now);

        outboxRepository.save(OutboxMessage.builder()
                .id(eventId)
                .aggregateType(AGGREGATE_TYPE)
                .aggregateId(order.getId())
                .eventType(MaintenanceCompletedEvent.EVENT_TYPE)
                .destination(MaintenanceCompletedEvent.SUBJECT)
                .routingKey(MaintenanceCompletedEvent.SUBJECT)
                .payload(toJson(event))
                .messageGroupId(order.getVehicleId().toString())
                .deduplicationId(eventId.toString())
                .status(OutboxStatus.PENDING)
                .retryCount(0)
                .createdAt(LocalDateTime.now(clock.withZone(BOGOTA_ZONE)))
                .build());
    }

    private String toJson(MaintenanceCompletedEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            // Rolls back the whole transaction: an order is never completed without its event
            throw new IllegalStateException("No se pudo serializar el evento de mantenimiento finalizado", ex);
        }
    }
}
