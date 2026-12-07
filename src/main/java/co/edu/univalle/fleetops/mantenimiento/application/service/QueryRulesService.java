package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceRule;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.RuleScope;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryRulesUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.RuleRepositoryPort;
import org.springframework.stereotype.Service;

import java.util.List;

/** Complemento de HU-01: consulta de reglas de mantenimiento preventivo. */
@Service
public class QueryRulesService implements QueryRulesUseCase {

    private final RuleRepositoryPort ruleRepository;

    public QueryRulesService(RuleRepositoryPort ruleRepository) {
        this.ruleRepository = ruleRepository;
    }

    @Override
    public List<MaintenanceRule> listRules(RuleScope scope, Boolean isActive, int page, int size) {
        return ruleRepository.findAll(scope, isActive, page, size);
    }
}
