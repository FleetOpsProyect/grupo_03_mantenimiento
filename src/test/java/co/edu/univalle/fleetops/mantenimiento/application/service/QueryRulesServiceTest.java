package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceRule;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.RuleScope;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.RuleRepositoryPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QueryRulesServiceTest {

    @Mock
    private RuleRepositoryPort ruleRepository;

    @Test
    @DisplayName("Lista las reglas con los filtros y la paginación recibidos")
    void shouldListRulesWithFilters() {
        List<MaintenanceRule> rules = List.of(MaintenanceRule.builder().scope(RuleScope.GLOBAL).build());
        when(ruleRepository.findAll(RuleScope.GLOBAL, true, 2, 10)).thenReturn(rules);

        assertThat(new QueryRulesService(ruleRepository).listRules(RuleScope.GLOBAL, true, 2, 10))
                .isEqualTo(rules);
    }
}
