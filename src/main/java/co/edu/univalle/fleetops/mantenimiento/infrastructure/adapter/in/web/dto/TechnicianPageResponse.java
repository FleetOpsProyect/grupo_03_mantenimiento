package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import java.util.List;

/** Página de técnicos de GET /technicians. */
public record TechnicianPageResponse(
        List<TechnicianResponse> contenido,
        int page,
        int size
) {
}
