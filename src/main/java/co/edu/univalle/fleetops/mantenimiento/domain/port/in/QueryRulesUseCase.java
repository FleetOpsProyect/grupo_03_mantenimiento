package co.edu.univalle.fleetops.mantenimiento.domain.port.in;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceRule;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.RuleScope;

import java.util.List;

/** Complemento de HU-01: consulta de reglas de mantenimiento preventivo. */
public interface QueryRulesUseCase {

    /**
     * Reglas ordenadas de la más reciente a la más antigua.
     *
     * @param scope    alcance de la regla; null no filtra
     * @param isActive estado de la regla; null no filtra
     * @param page     página, empezando en 1
     */
    List<MaintenanceRule> listRules(RuleScope scope, Boolean isActive, int page, int size);
}
