package co.edu.univalle.fleetops.mantenimiento.domain.port.in;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceRule;

import java.util.UUID;

/**
 * Complemento de HU-01: edición de una regla de mantenimiento preventivo.
 * El alcance y su objetivo (categoría o vehículo) no se editan: para otro objetivo se crea otra regla.
 */
public interface UpdateRuleUseCase {

    /**
     * Cambios de una regla.
     *
     * @param routineDescription nueva descripción; null conserva la actual
     * @param isActive           nuevo estado; null conserva el actual
     */
    record RuleChanges(
            Integer mileageIntervalKm,
            Integer timeIntervalDays,
            String routineDescription,
            Boolean isActive
    ) {
    }

    MaintenanceRule updateRule(UUID ruleId, RuleChanges changes);
}
