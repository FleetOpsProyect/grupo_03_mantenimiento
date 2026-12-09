package co.edu.univalle.fleetops.mantenimiento.domain.event;

import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;
import java.util.UUID;

/**
 * Event published when the fleet admin registers a technician. The component that owns the Cognito
 * user pool consumes it to create the user, so this service needs no permissions on the pool.
 * No password, group or username travels here: Cognito generates the temporary password and the
 * consumer always uses the technician group. Contract: see README, "Registro de técnicos y Cognito".
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TechnicianRegisteredEvent(
        UUID eventId,
        String eventType,
        String occurredAt,
        Data data
) {
    public static final String EVENT_TYPE = "maintenance_technician_registered_event";
    public static final String SUBJECT = "mantenimiento.tecnico.registrado";

    /** {@code phoneNumber} is serialized as null when the technician has none. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Data(UUID technicianId, String email, String name, String phoneNumber) {
    }

    public static TechnicianRegisteredEvent of(Technician technician, UUID eventId, Instant occurredAt) {
        Data data = new Data(technician.getId(), technician.getEmail(), technician.getName(),
                technician.getPhoneNumber());
        return new TechnicianRegisteredEvent(eventId, EVENT_TYPE, occurredAt.toString(), data);
    }
}
