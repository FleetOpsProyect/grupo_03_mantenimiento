package co.edu.univalle.fleetops.mantenimiento.domain.port.in;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;

import java.util.UUID;

public interface UpdateOrderStatusUseCase {

    /**
     * Moves the order to IN_PROGRESS or COMPLETED without checking who acts on it (system callers).
     */
    MaintenanceOrder updateStatus(UUID orderId, MaintenanceStatus newStatus);

    /**
     * Moves the order to IN_PROGRESS or COMPLETED. Completing records the assigned technician as the
     * author and stores the maintenance completed event in the outbox.
     *
     * @param actingTechnicianId technician that requests the change; when present, it must be the
     *                           technician assigned to the order. Null skips the check.
     */
    MaintenanceOrder updateStatus(UUID orderId, MaintenanceStatus newStatus, UUID actingTechnicianId);

    MaintenanceOrder assignTechnician(UUID orderId, UUID technicianId);
}
