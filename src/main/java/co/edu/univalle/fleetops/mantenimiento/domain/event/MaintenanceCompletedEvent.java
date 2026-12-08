package co.edu.univalle.fleetops.mantenimiento.domain.event;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Event published when a maintenance order is completed (HU-08). The Vehicles service consumes it
 * to set the vehicle back to ACTIVE. Field names follow the contract agreed with that team.
 * The plate is optional: it is omitted for orders created before it was stored.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record MaintenanceCompletedEvent(
        UUID eventId,
        String eventType,
        String occurredAt,
        Data data
) {
    public static final String EVENT_TYPE = "maintenance_completed_event";
    public static final String SUBJECT = "mantenimiento.finalizado";
    public static final String EVENT_TYPE_ATTRIBUTE = "event_type";

    private static final ZoneId BOGOTA_ZONE = ZoneId.of("America/Bogota");

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Data(
            UUID maintenanceId,
            UUID vehicleId,
            String plate,
            String maintenanceType,
            UUID incidentId,
            String completedAt
    ) {
    }

    /**
     * Builds the event of a completed order. The incident id is only sent for corrective orders.
     */
    public static MaintenanceCompletedEvent of(MaintenanceOrder order, UUID eventId, Instant occurredAt) {
        if (order.getCompletedAt() == null) {
            throw new IllegalStateException("The order " + order.getId() + " has not been completed");
        }
        boolean corrective = order.getMaintenanceType() == MaintenanceType.CORRECTIVE;
        Data data = new Data(
                order.getId(),
                order.getVehicleId(),
                order.getVehiclePlate(),
                corrective ? "CORRECTIVO" : "PREVENTIVO",
                corrective ? order.getIncidentId() : null,
                order.getCompletedAt().atZone(BOGOTA_ZONE).toInstant().toString()
        );
        return new MaintenanceCompletedEvent(eventId, EVENT_TYPE, occurredAt.toString(), data);
    }
}
