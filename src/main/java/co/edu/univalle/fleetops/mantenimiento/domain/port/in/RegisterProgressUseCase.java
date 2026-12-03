package co.edu.univalle.fleetops.mantenimiento.domain.port.in;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLogAttachment;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.LogType;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** HU-09: registrar revisiones, avances o novedades en la bitácora de una orden. */
public interface RegisterProgressUseCase {

    /**
     * Datos del avance a registrar.
     *
     * @param technicianId autor del avance; si es null se usa el técnico asignado a la orden
     */
    record RegisterProgressCommand(
            UUID orderId,
            UUID technicianId,
            LogType logType,
            String notes,
            BigDecimal costDelta,
            List<MaintenanceLogAttachment> attachments
    ) {
    }

    MaintenanceLog registerProgress(RegisterProgressCommand command);
}
