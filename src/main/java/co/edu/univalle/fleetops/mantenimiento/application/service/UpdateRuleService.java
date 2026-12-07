package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceRule;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateRuleUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.RuleRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Complemento de HU-01: edición de reglas de mantenimiento preventivo.
 *
 * <p>Aplica las mismas reglas de negocio que el registro: umbrales dentro de rango (422) y una sola
 * regla activa por alcance y objetivo (409).
 */
@Service
public class UpdateRuleService implements UpdateRuleUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(UpdateRuleService.class);

    private final RuleRepositoryPort ruleRepository;

    public UpdateRuleService(RuleRepositoryPort ruleRepository) {
        this.ruleRepository = ruleRepository;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MaintenanceRule updateRule(UUID ruleId, RuleChanges changes) {
        MaintenanceRule rule = ruleRepository.findById(ruleId)
                .orElseThrow(() -> new EntityNotFoundException("RULE_NOT_FOUND",
                        "La regla especificada no existe"));
        boolean wasActive = Boolean.TRUE.equals(rule.getIsActive());

        rule.setMileageIntervalKm(changes.mileageIntervalKm());
        rule.setTimeIntervalDays(changes.timeIntervalDays());
        if (changes.routineDescription() != null) {
            rule.setRoutineDescription(changes.routineDescription());
        }
        if (changes.isActive() != null) {
            rule.setIsActive(changes.isActive());
        }
        rule.validate();

        // Reactivating a rule must not leave two active rules for the same target. If a concurrent
        // request wins the race, the partial unique index rejects the second one (409).
        if (!wasActive && Boolean.TRUE.equals(rule.getIsActive())
                && ruleRepository.findActiveRule(rule.getScope(), rule.getCategory(), rule.getVehicleId())
                .filter(active -> !active.getId().equals(ruleId))
                .isPresent()) {
            throw new ResourceConflictException("RULE_ALREADY_EXISTS",
                    "Ya existe una regla activa para el alcance especificado");
        }

        MaintenanceRule saved = ruleRepository.save(rule);
        LOG.info("Regla de mantenimiento actualizada: id={}, activa={}", saved.getId(), saved.getIsActive());
        return saved;
    }
}
