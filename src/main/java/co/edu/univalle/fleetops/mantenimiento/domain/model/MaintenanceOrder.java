package co.edu.univalle.fleetops.mantenimiento.domain.model;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.InvalidStateTransitionException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaintenanceOrder {

    private static final ZoneId BOGOTA_ZONE = ZoneId.of("America/Bogota");

    private UUID id;
    private UUID vehicleId;
    /** Plate snapshot taken from the Vehicles service when the order is created; null for older orders. */
    private String vehiclePlate;
    private UUID technicianId;
    private UUID incidentId;
    private MaintenanceType maintenanceType;
    private MaintenanceStatus status;
    private MaintenanceOrigin origin;
    private Integer currentMileage;
    private String description;
    private String reason;
    private String assignedWorkshop;
    private BigDecimal totalCost;
    private String completedByType;
    private String completedById;
    private LocalDateTime completedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @Builder.Default
    private List<MaintenanceLog> logs = new ArrayList<>();

    public void assignTechnician(UUID newTechnicianId) {
        if (this.status == MaintenanceStatus.COMPLETED || this.status == MaintenanceStatus.CANCELLED) {
            throw new InvalidStateTransitionException("No se puede asignar técnico a una orden finalizada o cancelada");
        }
        this.technicianId = newTechnicianId;
        this.updatedAt = LocalDateTime.now(BOGOTA_ZONE);
    }

    public void startProgress() {
        if (this.status != MaintenanceStatus.SCHEDULED_PENDING) {
            throw new InvalidStateTransitionException("Solo se puede iniciar una orden en estado SCHEDULED_PENDING");
        }
        this.status = MaintenanceStatus.IN_PROGRESS;
        this.updatedAt = LocalDateTime.now(BOGOTA_ZONE);
    }

    public void complete(String completedByType, String completedById, BigDecimal computedTotalCost) {
        if (this.status != MaintenanceStatus.IN_PROGRESS) {
            throw new InvalidStateTransitionException(
                    "Solo se puede completar una orden que esté EN_PROCESO (IN_PROGRESS)");
        }
        if (completedByType == null || completedByType.isBlank() || completedById == null || completedById.isBlank()) {
            throw new InvalidStateTransitionException(
                    "Se requiere el tipo y el identificador de quien completa la orden");
        }
        LocalDateTime now = LocalDateTime.now(BOGOTA_ZONE);
        this.status = MaintenanceStatus.COMPLETED;
        this.completedByType = completedByType;
        this.completedById = completedById;
        this.completedAt = now;
        this.totalCost = (computedTotalCost != null) ? computedTotalCost : BigDecimal.ZERO;
        this.updatedAt = now;
    }

    /**
     * HU-09: incorpora un avance a la bitácora de la orden. Solo se permite con la orden EN_PROCESO, y el
     * costo del avance se suma al costo total, que es el que HU-08 congela al completar la orden.
     * No agrega el log a {@link #logs}: el caso de uso lo persiste por separado con su propio repositorio.
     */
    public void recordLog(MaintenanceLog log) {
        if (this.status != MaintenanceStatus.IN_PROGRESS) {
            throw new ResourceConflictException("ORDER_NOT_IN_PROGRESS",
                    "Solo se pueden registrar avances en una orden EN_PROCESO");
        }
        BigDecimal cost = log.getCostDelta() != null ? log.getCostDelta() : BigDecimal.ZERO;
        if (cost.signum() < 0) {
            throw new BusinessRuleException("INVALID_COST", "El costo del avance no puede ser negativo");
        }
        log.setOrderId(this.id);
        log.setCostDelta(cost);
        this.totalCost = (this.totalCost != null ? this.totalCost : BigDecimal.ZERO).add(cost);
        this.updatedAt = LocalDateTime.now(BOGOTA_ZONE);
    }

    public void cancel(String cancelReason) {
        if (this.status == MaintenanceStatus.COMPLETED) {
            throw new InvalidStateTransitionException("No se puede cancelar una orden ya COMPLETADA");
        }
        this.status = MaintenanceStatus.CANCELLED;
        this.reason = cancelReason;
        this.updatedAt = LocalDateTime.now(BOGOTA_ZONE);
    }
}