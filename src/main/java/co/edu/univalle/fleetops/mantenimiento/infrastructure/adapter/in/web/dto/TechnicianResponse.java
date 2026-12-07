package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.LocalDateTime;
import java.util.UUID;

/** Respuesta con los datos de un técnico, en snake_case. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TechnicianResponse(
        UUID id,
        String name,
        String email,
        String phoneNumber,
        Boolean isActive,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
