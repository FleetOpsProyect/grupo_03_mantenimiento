package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.OffsetDateTime;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record IncidentReportedDataDto(
        @JsonProperty("incident_id") @JsonAlias({"incidente_id", "incidentId"}) UUID incidentId,
        @JsonProperty("assignment_id") @JsonAlias({"asignacion_id", "assignmentId"}) UUID assignmentId,
        @JsonProperty("vehicle_id") @JsonAlias({"vehiculo_id", "vehicleId"}) UUID vehicleId,
        @JsonProperty("driver_id") @JsonAlias({"conductor_id", "driverId"}) UUID driverId,
        @JsonProperty("severity") @JsonAlias({"tipo_incidente", "incidentType"}) String severity,
        @JsonProperty("description") @JsonAlias("descripcion") String description,
        @JsonProperty("reported_at") @JsonAlias({"fecha_reporte", "reportedAt"}) OffsetDateTime reportedAt,
        @JsonProperty("requiere_asistencia") @JsonAlias("requiresAssistance") Boolean requiresAssistance
) {
}
