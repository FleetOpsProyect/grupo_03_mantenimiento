package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import java.util.List;

/** Página de reglas de GET /maintenance/rules. */
public record RulePageResponse(
        List<RuleResponse> contenido,
        int page,
        int size
) {
}
