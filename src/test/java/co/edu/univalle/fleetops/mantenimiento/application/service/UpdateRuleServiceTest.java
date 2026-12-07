package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceRule;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.RuleScope;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.VehicleCategory;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateRuleUseCase.RuleChanges;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.RuleRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UpdateRuleServiceTest {

    @Mock
    private RuleRepositoryPort ruleRepository;

    private UpdateRuleService service;

    private final UUID ruleId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new UpdateRuleService(ruleRepository);
    }

    private MaintenanceRule givenRule(boolean active) {
        MaintenanceRule rule = MaintenanceRule.builder()
                .id(ruleId)
                .scope(RuleScope.CATEGORY)
                .category(VehicleCategory.CAMIONETA)
                .mileageIntervalKm(10000)
                .timeIntervalDays(180)
                .routineDescription("Cambio de aceite")
                .isActive(active)
                .build();
        when(ruleRepository.findById(ruleId)).thenReturn(Optional.of(rule));
        return rule;
    }

    private void givenSaveReturnsArgument() {
        when(ruleRepository.save(any(MaintenanceRule.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Actualiza los umbrales y la descripción de una regla")
    void shouldUpdateThresholdsAndDescription() {
        givenRule(true);
        givenSaveReturnsArgument();

        MaintenanceRule updated = service.updateRule(ruleId,
                new RuleChanges(8000, 90, "Cambio de aceite y frenos", null));

        assertThat(updated.getMileageIntervalKm()).isEqualTo(8000);
        assertThat(updated.getTimeIntervalDays()).isEqualTo(90);
        assertThat(updated.getRoutineDescription()).isEqualTo("Cambio de aceite y frenos");
        assertThat(updated.getIsActive()).isTrue();
        assertThat(updated.getScope()).isEqualTo(RuleScope.CATEGORY);
        assertThat(updated.getCategory()).isEqualTo(VehicleCategory.CAMIONETA);
    }

    @Test
    @DisplayName("Sin routine_description ni is_active conserva los valores actuales")
    void shouldKeepDescriptionAndStatusWhenOmitted() {
        givenRule(false);
        givenSaveReturnsArgument();

        MaintenanceRule updated = service.updateRule(ruleId, new RuleChanges(12000, 200, null, null));

        assertThat(updated.getRoutineDescription()).isEqualTo("Cambio de aceite");
        assertThat(updated.getIsActive()).isFalse();
        verify(ruleRepository, never()).findActiveRule(any(), any(), any());
    }

    @Test
    @DisplayName("Desactiva una regla sin comprobar otras reglas activas")
    void shouldDeactivateRule() {
        givenRule(true);
        givenSaveReturnsArgument();

        MaintenanceRule updated = service.updateRule(ruleId, new RuleChanges(10000, 180, null, false));

        assertThat(updated.getIsActive()).isFalse();
        verify(ruleRepository, never()).findActiveRule(any(), any(), any());
    }

    @Test
    @DisplayName("Reactivar una regla cuando ya hay otra activa para el mismo alcance responde 409")
    void shouldRejectReactivationWhenAnotherRuleIsActive() {
        givenRule(false);
        when(ruleRepository.findActiveRule(RuleScope.CATEGORY, VehicleCategory.CAMIONETA, null))
                .thenReturn(Optional.of(MaintenanceRule.builder().id(UUID.randomUUID()).build()));

        assertThatThrownBy(() -> service.updateRule(ruleId, new RuleChanges(10000, 180, null, true)))
                .isInstanceOf(ResourceConflictException.class)
                .extracting("errorCode").isEqualTo("RULE_ALREADY_EXISTS");

        verify(ruleRepository, never()).save(any());
    }

    @Test
    @DisplayName("Reactiva una regla cuando no hay otra activa para el mismo alcance")
    void shouldReactivateRule() {
        givenRule(false);
        givenSaveReturnsArgument();
        when(ruleRepository.findActiveRule(RuleScope.CATEGORY, VehicleCategory.CAMIONETA, null))
                .thenReturn(Optional.empty());

        assertThat(service.updateRule(ruleId, new RuleChanges(10000, 180, null, true)).getIsActive()).isTrue();
    }

    @Test
    @DisplayName("Umbrales fuera de rango responden 422 y no guardan nada")
    void shouldRejectInvalidThresholds() {
        givenRule(true);

        assertThatThrownBy(() -> service.updateRule(ruleId, new RuleChanges(500, 180, null, null)))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("errorCode").isEqualTo("INVALID_KM_THRESHOLD");

        verify(ruleRepository, never()).save(any());
    }

    @Test
    @DisplayName("Una regla que no existe responde 404")
    void shouldFailWhenRuleDoesNotExist() {
        when(ruleRepository.findById(ruleId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateRule(ruleId, new RuleChanges(10000, 180, null, null)))
                .isInstanceOf(EntityNotFoundException.class)
                .extracting("errorCode").isEqualTo("RULE_NOT_FOUND");
    }
}
