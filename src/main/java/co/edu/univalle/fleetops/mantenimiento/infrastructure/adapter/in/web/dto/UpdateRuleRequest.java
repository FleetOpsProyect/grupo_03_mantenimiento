package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de PUT /maintenance/rules/{id}. Aquí solo se valida la forma (400); los rangos de umbrales los
 * valida el dominio (422). Sin routine_description o is_active se conservan los valores actuales.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record UpdateRuleRequest(
        @NotNull Integer mileageIntervalKm,
        @NotNull Integer timeIntervalDays,
        @Size(max = 500) String routineDescription,
        Boolean isActive
) {
}
