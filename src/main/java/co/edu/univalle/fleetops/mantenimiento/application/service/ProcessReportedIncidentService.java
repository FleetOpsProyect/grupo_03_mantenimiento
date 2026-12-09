package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.OutboxStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ProcessReportedIncidentUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.VehicleServiceClientPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * HU-04: Procesamiento de eventos de incidentes vehiculares para generar órdenes correctivas.
 */
@Service
public class ProcessReportedIncidentService implements ProcessReportedIncidentUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(ProcessReportedIncidentService.class);
    private static final ZoneId BOGOTA_ZONE = ZoneId.of("America/Bogota");
    private static final String VEHICLE_LOCK_STATUS = "EN_MANTENIMIENTO";
    private static final long PERSISTENCE_SLA_MS = 500L;

    private final OrderRepositoryPort orderRepositoryPort;
    private final VehicleServiceClientPort vehicleServiceClientPort;
    private final OutboxRepositoryPort outboxRepositoryPort;
    private final TechnicianAssignmentService assignmentService;

    public ProcessReportedIncidentService(
            OrderRepositoryPort orderRepositoryPort,
            VehicleServiceClientPort vehicleServiceClientPort,
            OutboxRepositoryPort outboxRepositoryPort,
            TechnicianAssignmentService assignmentService) {
        this.orderRepositoryPort = orderRepositoryPort;
        this.vehicleServiceClientPort = vehicleServiceClientPort;
        this.outboxRepositoryPort = outboxRepositoryPort;
        this.assignmentService = assignmentService;
    }

    @Override
    public void processIncident(UUID incidentId, UUID vehicleId, String description, String incidentType) {
        long startNanos = System.nanoTime();

        if (incidentId == null) {
            throw new BusinessRuleException("MISSING_INCIDENT_ID", "El campo incidente_id es obligatorio");
        }
        if (vehicleId == null) {
            throw new BusinessRuleException("MISSING_VEHICLE_ID", "El campo vehiculo_id es obligatorio");
        }

        if (orderRepositoryPort.existsByIncidentId(incidentId)) {
            LOG.info("Evento duplicado ignorado para incidente_id: {}", incidentId);
            return;
        }

        MaintenanceOrder orderToCreate = MaintenanceOrder.builder()
                .vehicleId(vehicleId)
                .vehiclePlate(findVehiclePlate(vehicleId))
                .incidentId(incidentId)
                .maintenanceType(MaintenanceType.CORRECTIVE)
                .status(MaintenanceStatus.SCHEDULED_PENDING)
                .origin(MaintenanceOrigin.INCIDENT)
                .description(resolveDescription(description, incidentType))
                .build();
        Optional<TechnicianAssignmentService.Assignment> assignment = assignmentService.assignOnCreation(orderToCreate);

        MaintenanceOrder savedOrder;
        try {
            savedOrder = orderRepositoryPort.save(orderToCreate);
        } catch (DataIntegrityViolationException ex) {
            if (orderRepositoryPort.existsByIncidentId(incidentId)) {
                LOG.info("Evento duplicado ignorado para incidente_id: {}", incidentId);
                return;
            }
            throw ex;
        }

        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        if (elapsedMs > PERSISTENCE_SLA_MS) {
            LOG.warn("Orden correctiva {} creada para incidente_id: {} en {} ms (supera umbral de {} ms)",
                    savedOrder.getId(), incidentId, elapsedMs, PERSISTENCE_SLA_MS);
        } else {
            LOG.info("Orden correctiva {} creada para incidente_id: {} y vehiculo_id: {} en {} ms",
                    savedOrder.getId(), incidentId, vehicleId, elapsedMs);
        }

        lockVehicleWithOutboxFallback(savedOrder.getId(), vehicleId);
        assignment.ifPresent(value -> storeAssignedEvent(savedOrder, value));
    }

    /**
     * No transaction here: the order already exists, so a failure is logged instead of propagated. A
     * redelivered incident would be skipped as a duplicate and the vehicle lock would be lost.
     */
    private void storeAssignedEvent(MaintenanceOrder savedOrder, TechnicianAssignmentService.Assignment assignment) {
        try {
            assignmentService.storeAssignedEvent(savedOrder, assignment, null);
        } catch (RuntimeException ex) {
            LOG.error("No se pudo registrar el evento de tecnico asignado para la orden {}: {}",
                    savedOrder.getId(), ex.getMessage(), ex);
        }
    }

    /**
     * Best effort: the plate is only informative (it travels in the completion event), so the
     * corrective order is still created when the Vehicles service cannot answer.
     */
    private String findVehiclePlate(UUID vehicleId) {
        try {
            return vehicleServiceClientPort.getVehicleById(vehicleId)
                    .map(VehicleServiceClientPort.VehicleSummary::plate)
                    .orElse(null);
        } catch (RuntimeException ex) {
            LOG.warn("No se pudo obtener la placa del vehiculo_id: {}; la orden se crea sin placa ({})",
                    vehicleId, ex.getMessage());
            return null;
        }
    }

    private void lockVehicleWithOutboxFallback(UUID orderId, UUID vehicleId) {
        boolean updated = false;
        String errorDetail = null;

        try {
            updated = vehicleServiceClientPort.updateVehicleStatus(vehicleId, orderId, VEHICLE_LOCK_STATUS);
        } catch (Exception ex) {
            errorDetail = ex.getMessage();
            LOG.error("Excepcion al bloquear el vehiculo {} en EN_MANTENIMIENTO tras crear orden {}: {}",
                    vehicleId, orderId, ex.getMessage(), ex);
        }

        if (!updated) {
            enqueuePendingVehicleLock(orderId, vehicleId, errorDetail);
        }
    }

    private void enqueuePendingVehicleLock(UUID orderId, UUID vehicleId, String errorDetail) {
        String destination = "/vehicles/" + vehicleId + "/status";
        String payload = "{\"status\":\"IN_MAINTENANCE\",\"maintenance_id\":\"" + orderId + "\"}";

        try {
            OutboxMessage fallbackTask = OutboxMessage.builder()
                    .id(UUID.randomUUID())
                    .aggregateId(orderId)
                    .aggregateType("MAINTENANCE_ORDER")
                    .eventType("VEHICLE_CALL")
                    .destination(destination)
                    .routingKey(destination)
                    .payload(payload)
                    .status(OutboxStatus.PENDING)
                    .retryCount(0)
                    .errorMessage(errorDetail)
                    .createdAt(LocalDateTime.now(BOGOTA_ZONE))
                    .build();
            outboxRepositoryPort.save(fallbackTask);
            LOG.warn("Bloqueo de vehiculo {} registrado en Outbox para reintento asincrono (orden {})",
                    vehicleId, orderId);
        } catch (Exception outboxEx) {
            LOG.error("No fue posible registrar en Outbox el bloqueo pendiente del vehiculo {} (orden {}): {}",
                    vehicleId, orderId, outboxEx.getMessage(), outboxEx);
        }
    }

    private String resolveDescription(String description, String incidentType) {
        if (description != null && !description.isBlank()) {
            return description.trim();
        }
        if (incidentType != null && !incidentType.isBlank()) {
            return "Mantenimiento correctivo generado por incidente: " + incidentType.trim();
        }
        return "Mantenimiento correctivo generado por reporte de incidente";
    }
}
