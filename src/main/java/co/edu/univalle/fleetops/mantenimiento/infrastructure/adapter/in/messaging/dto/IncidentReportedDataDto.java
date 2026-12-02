package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.OffsetDateTime;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record IncidentReportedDataDto(
        @JsonProperty("incidente_id") @JsonAlias("incidentId") UUID incidentId,
        @JsonProperty("asignacion_id") @JsonAlias("assignmentId") UUID assignmentId,
        @JsonProperty("vehiculo_id") @JsonAlias("vehicleId") UUID vehicleId,
        @JsonProperty("conductor_id") @JsonAlias("driverId") UUID driverId,
        @JsonProperty("tipo_incidente") @JsonAlias("incidentType") String incidentType,
        @JsonProperty("descripcion") @JsonAlias("description") String description,
        @JsonProperty("fecha_reporte") @JsonAlias("reportedAt") OffsetDateTime reportedAt,
        @JsonProperty("requiere_asistencia") @JsonAlias("requiresAssistance") Boolean requiresAssistance
) {
}
