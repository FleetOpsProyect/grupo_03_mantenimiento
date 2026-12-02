package co.edu.univalle.fleetops.mantenimiento.domain.port.in;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;

import java.util.UUID;

public interface UpdateOrderStatusUseCase {

    /**
     * Moves the order to IN_PROGRESS or COMPLETED. Completing records the assigned technician as the
     * author and stores the maintenance completed event in the outbox.
     */
    MaintenanceOrder updateStatus(UUID orderId, MaintenanceStatus newStatus);

    MaintenanceOrder assignTechnician(UUID orderId, UUID technicianId);
}
