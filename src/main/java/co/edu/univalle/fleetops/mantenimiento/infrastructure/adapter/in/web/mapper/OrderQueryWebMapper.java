package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.OrderFilter;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.PagedOrdersResult;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderSummaryItem;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.PagedOrdersResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Valida parámetros de consulta para HU-07 (GET /maintenance/my_orders)
 * y traduce el resultado paginado del dominio al contrato HTTP en snake_case.
 */
@Component
public class OrderQueryWebMapper {

    private static final String INVALID_REQUEST_MESSAGE =
            "Estructura de solicitud inválida o campos requeridos ausentes";

    public OrderFilter toMyOrdersFilter(String technicianId,
                                        String tecnicoId,
                                        String status,
                                        String estado,
                                        int page,
                                        int size) {
        UUID parsedTechnicianId = resolveTechnicianId(technicianId, tecnicoId);
        MaintenanceStatus parsedStatus = resolveTechnicianStatus(status, estado);

        if (page < 1) {
            throw new InvalidRequestException("page", "RANGO_INVALIDO", INVALID_REQUEST_MESSAGE);
        }
        if (size < 1 || size > 100) {
            throw new InvalidRequestException("size", "RANGO_INVALIDO", INVALID_REQUEST_MESSAGE);
        }

        return new OrderFilter(parsedStatus, null, null, parsedTechnicianId, page, size);
    }

    public PagedOrdersResponse toPagedResponse(PagedOrdersResult result) {
        if (result == null) {
            return new PagedOrdersResponse(List.of(), 1, 20, 0L, defaultSummary());
        }

        List<OrderSummaryItem> items = result.content() == null
                ? List.of()
                : result.content().stream().map(this::toSummaryItem).toList();

        Map<String, Object> summary = normalizeSummary(result.summary());

        return new PagedOrdersResponse(
                items,
                result.page(),
                result.size(),
                result.totalElements(),
                summary
        );
    }

    private UUID resolveTechnicianId(String technicianId, String tecnicoId) {
        if (technicianId != null && tecnicoId != null && !technicianId.equals(tecnicoId)) {
            throw new InvalidRequestException("technician_id", "CONFLICTO_PARAMETROS", INVALID_REQUEST_MESSAGE);
        }
        String rawValue = technicianId != null ? technicianId : tecnicoId;
        String fieldName = technicianId != null ? "technician_id" : (tecnicoId != null ? "tecnico_id" : "technician_id");

        if (rawValue == null || rawValue.isBlank()) {
            throw new InvalidRequestException(fieldName, "CAMPO_REQUERIDO", INVALID_REQUEST_MESSAGE);
        }
        return UuidValidator.parseUuidV4(rawValue, fieldName);
    }

    private MaintenanceStatus resolveTechnicianStatus(String status, String estado) {
        if (status != null && estado != null && !status.equalsIgnoreCase(estado)) {
            throw new InvalidRequestException("status", "CONFLICTO_PARAMETROS", INVALID_REQUEST_MESSAGE);
        }
        if (status == null && estado == null) {
            return null;
        }
        String rawStatus = status != null ? status : estado;
        String fieldName = status != null ? "status" : "estado";

        if (rawStatus.isBlank()) {
            throw new InvalidRequestException(fieldName, "VALOR_NO_PERMITIDO", INVALID_REQUEST_MESSAGE);
        }

        String normalized = rawStatus.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "PROGRAMADO_PENDIENTE", "SCHEDULED_PENDING" -> MaintenanceStatus.SCHEDULED_PENDING;
            case "EN_PROCESO", "IN_PROGRESS" -> MaintenanceStatus.IN_PROGRESS;
            default -> throw new InvalidRequestException(fieldName, "VALOR_NO_PERMITIDO", INVALID_REQUEST_MESSAGE);
        };
    }

    private OrderSummaryItem toSummaryItem(MaintenanceOrder order) {
        return new OrderSummaryItem(
                order.getId(),
                order.getVehicleId(),
                order.getTechnicianId(),
                order.getIncidentId(),
                order.getMaintenanceType() != null ? order.getMaintenanceType().name() : null,
                order.getStatus() != null ? order.getStatus().name() : null,
                order.getOrigin() != null ? order.getOrigin().name() : null,
                order.getCurrentMileage(),
                order.getDescription(),
                order.getAssignedWorkshop(),
                order.getTotalCost(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getCompletedAt()
        );
    }

    private Map<String, Object> normalizeSummary(Map<String, Object> rawSummary) {
        Map<String, Object> normalized = defaultSummary();
        if (rawSummary == null) {
            return normalized;
        }
        if (rawSummary.containsKey("by_status") && rawSummary.get("by_status") != null) {
            normalized.put("by_status", rawSummary.get("by_status"));
        }
        if (rawSummary.containsKey("by_type") && rawSummary.get("by_type") != null) {
            normalized.put("by_type", rawSummary.get("by_type"));
        }
        if (rawSummary.containsKey("avg_repair_hours")) {
            normalized.put("avg_repair_hours", rawSummary.get("avg_repair_hours"));
        }
        return normalized;
    }

    private Map<String, Object> defaultSummary() {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        byStatus.put("PROGRAMADO_PENDIENTE", 0L);
        byStatus.put("EN_PROCESO", 0L);
        byStatus.put("COMPLETADO", 0L);

        Map<String, Long> byType = new LinkedHashMap<>();
        byType.put("PREVENTIVO", 0L);
        byType.put("CORRECTIVO", 0L);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("by_status", byStatus);
        summary.put("by_type", byType);
        summary.put("avg_repair_hours", null);
        return summary;
    }
}
