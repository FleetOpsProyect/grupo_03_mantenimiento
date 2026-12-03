package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.util.List;
import java.util.Map;

/**
 * Respuesta paginada estándar para consultas de órdenes de mantenimiento (HU-05 / HU-07).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PagedOrdersResponse(
        List<OrderSummaryItem> contenido,
        int page,
        int size,
        long total,
        Map<String, Object> resumen
) {
}
