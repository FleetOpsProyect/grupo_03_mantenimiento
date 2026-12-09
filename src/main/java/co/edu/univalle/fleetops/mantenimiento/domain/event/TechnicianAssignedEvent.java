package co.edu.univalle.fleetops.mantenimiento.domain.event;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;
import java.util.UUID;

/**
 * Event published every time an order gets a technician, automatically on creation or when the
 * fleet admin changes it. The Notifications service consumes it to email the technicians.
 * Contract agreed with Notifications: see README, "Asignación de técnico y evento para Notificaciones".
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TechnicianAssignedEvent(
        UUID eventId,
        String eventType,
        String occurredAt,
        Data data
) {
    public static final String EVENT_TYPE = "maintenance_technician_assigned_event";
    public static final String SUBJECT = "mantenimiento.tecnico.asignado";

    public static final String AUTOMATIC = "AUTOMATIC";
    public static final String MANUAL = "MANUAL";

    /** Nullable fields are always serialized (as null) so consumers see a stable shape. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Data(
            UUID maintenanceId,
            UUID vehicleId,
            String plate,
            String maintenanceType,
            String status,
            String description,
            String reason,
            String assignedWorkshop,
            String assignmentOrigin,
            TechnicianInfo technician,
            TechnicianInfo previousTechnician
    ) {
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record TechnicianInfo(UUID id, String name, String email) {

        static TechnicianInfo of(Technician technician) {
            return technician == null ? null
                    : new TechnicianInfo(technician.getId(), technician.getName(), technician.getEmail());
        }
    }

    public static TechnicianAssignedEvent of(MaintenanceOrder order, Technician technician,
                                             Technician previousTechnician, String assignmentOrigin,
                                             UUID eventId, Instant occurredAt) {
        boolean preventive = order.getMaintenanceType() == MaintenanceType.PREVENTIVE;
        Data data = new Data(
                order.getId(),
                order.getVehicleId(),
                order.getVehiclePlate(),
                preventive ? "PREVENTIVO" : "CORRECTIVO",
                order.getStatus() == MaintenanceStatus.IN_PROGRESS ? "EN_PROCESO" : "PROGRAMADO_PENDIENTE",
                order.getDescription(),
                // On preventive orders the reason is the threshold that was exceeded
                preventive ? order.getReason() : null,
                order.getAssignedWorkshop(),
                assignmentOrigin,
                TechnicianInfo.of(technician),
                TechnicianInfo.of(previousTechnician)
        );
        return new TechnicianAssignedEvent(eventId, EVENT_TYPE, occurredAt.toString(), data);
    }
}
