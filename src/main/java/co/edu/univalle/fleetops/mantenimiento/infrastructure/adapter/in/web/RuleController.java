package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceRule;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryRulesUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterRuleUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateRuleUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.RegisterRuleRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.RulePageResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.RuleResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.UpdateRuleRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.RuleWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.UuidValidator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Adaptador de entrada REST para las reglas de mantenimiento preventivo (HU-01).
 * La consulta y la edición son un complemento de HU-01.
 */
@RestController
@RequestMapping("/maintenance/rules")
@Tag(name = "Reglas preventivas", description = "HU-01: parametrización de reglas de inspección preventiva")
public class RuleController {

    private static final String INVALID_REQUEST_MESSAGE =
            "Estructura de solicitud inválida o campos requeridos ausentes";
    private static final String RANGE_ERROR_CODE = "RANGO_INVALIDO";
    private static final int MAX_PAGE_SIZE = 100;

    private final RegisterRuleUseCase registerRuleUseCase;
    private final QueryRulesUseCase queryRulesUseCase;
    private final UpdateRuleUseCase updateRuleUseCase;
    private final RuleWebMapper mapper;

    public RuleController(RegisterRuleUseCase registerRuleUseCase,
                          QueryRulesUseCase queryRulesUseCase,
                          UpdateRuleUseCase updateRuleUseCase,
                          RuleWebMapper mapper) {
        this.registerRuleUseCase = registerRuleUseCase;
        this.queryRulesUseCase = queryRulesUseCase;
        this.updateRuleUseCase = updateRuleUseCase;
        this.mapper = mapper;
    }

    @PostMapping
    @Operation(summary = "Registrar una regla de mantenimiento preventivo (GLOBAL, CATEGORIA o VEHICULO)")
    public ResponseEntity<RuleResponse> registerRule(@Valid @RequestBody RegisterRuleRequest request) {
        MaintenanceRule created = registerRuleUseCase.registerRule(mapper.toDomain(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(created));
    }

    @GetMapping
    @Operation(summary = "Listar reglas de mantenimiento preventivo (complemento de HU-01)",
            description = "Consulta paginada, de la regla más reciente a la más antigua. Filtros opcionales: "
                    + "scope_type (GLOBAL, CATEGORIA o VEHICULO) e is_active.")
    public ResponseEntity<RulePageResponse> listRules(
            @RequestParam(name = "scope_type", required = false) String scopeType,
            @RequestParam(name = "is_active", required = false) Boolean isActive,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        if (page < 1) {
            throw new InvalidRequestException("page", RANGE_ERROR_CODE, INVALID_REQUEST_MESSAGE);
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("size", RANGE_ERROR_CODE, INVALID_REQUEST_MESSAGE);
        }
        List<MaintenanceRule> rules = queryRulesUseCase.listRules(
                mapper.toScopeFilter(scopeType), isActive, page, size);
        return ResponseEntity.ok(mapper.toPageResponse(rules, page, size));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Editar una regla de mantenimiento preventivo (complemento de HU-01)",
            description = "Actualiza los umbrales y, opcionalmente, la descripción y el estado. El alcance y su "
                    + "objetivo no se editan. Reactivar una regla falla con 409 si ya hay otra activa para el "
                    + "mismo alcance.")
    public ResponseEntity<RuleResponse> updateRule(@PathVariable("id") String id,
                                                   @Valid @RequestBody UpdateRuleRequest request) {
        UUID ruleId = UuidValidator.parseUuidV4(id, "id");
        MaintenanceRule updated = updateRuleUseCase.updateRule(ruleId, mapper.toChanges(request));
        return ResponseEntity.ok(mapper.toResponse(updated));
    }
}
