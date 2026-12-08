package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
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
 * Valida parámetros de consulta para HU-05 (GET /maintenance) y HU-07 (GET /maintenance/my_orders)
 * y traduce el resultado paginado del dominio al contrato HTTP en snake_case.
 */
@Component
public class OrderQueryWebMapper {

    private static final String INVALID_REQUEST_MESSAGE =
            "Estructura de solicitud inválida o campos requeridos ausentes";
    private static final String FIELD_TECHNICIAN_ID = "technician_id";
    private static final String KEY_BY_STATUS = "by_status";
    private static final String KEY_BY_TYPE = "by_type";
    private static final String KEY_AVG_REPAIR_HOURS = "avg_repair_hours";

    public OrderFilter toMyOrdersFilter(String technicianId,
                                        String tecnicoId,
                                        String status,
                                        String estado,
                                        int page,
                                        int size) {
        UUID parsedTechnicianId = resolveTechnicianId(technicianId, tecnicoId);
        MaintenanceStatus parsedStatus = resolveTechnicianStatus(status, estado);
        validatePage(page, size);

        return new OrderFilter(parsedStatus, null, null, parsedTechnicianId, page, size);
    }

    /**
     * HU-05 (GET /maintenance): todos los filtros son opcionales y se combinan entre sí.
     * Los valores de estado y tipo se aceptan en español o en inglés, sin importar mayúsculas.
     */
    public OrderFilter toOrdersFilter(String estado,
                                      String tipoMantenimiento,
                                      String vehiculoId,
                                      String tecnicoId,
                                      int page,
                                      int size) {
        MaintenanceStatus parsedStatus = estado == null ? null : parseStatus(estado);
        MaintenanceType parsedType = tipoMantenimiento == null ? null : parseMaintenanceType(tipoMantenimiento);
        UUID parsedVehicleId = vehiculoId == null ? null : UuidValidator.parseUuidV4(vehiculoId, "vehiculo_id");
        UUID parsedTechnicianId = tecnicoId == null ? null : UuidValidator.parseUuidV4(tecnicoId, "tecnico_id");
        validatePage(page, size);

        return new OrderFilter(parsedStatus, parsedType, parsedVehicleId, parsedTechnicianId, page, size);
    }

    private static void validatePage(int page, int size) {
        if (page < 1) {
            throw new InvalidRequestException("page", "RANGO_INVALIDO", INVALID_REQUEST_MESSAGE);
        }
        if (size < 1 || size > 100) {
            throw new InvalidRequestException("size", "RANGO_INVALIDO", INVALID_REQUEST_MESSAGE);
        }
    }

    private static MaintenanceStatus parseStatus(String value) {
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "PROGRAMADO_PENDIENTE", "SCHEDULED_PENDING" -> MaintenanceStatus.SCHEDULED_PENDING;
            case "EN_PROCESO", "IN_PROGRESS" -> MaintenanceStatus.IN_PROGRESS;
            case "COMPLETADO", "COMPLETED" -> MaintenanceStatus.COMPLETED;
            default -> throw new InvalidRequestException("estado", "VALOR_NO_PERMITIDO", INVALID_REQUEST_MESSAGE);
        };
    }

    private static MaintenanceType parseMaintenanceType(String value) {
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "PREVENTIVO", "PREVENTIVE" -> MaintenanceType.PREVENTIVE;
            case "CORRECTIVO", "CORRECTIVE" -> MaintenanceType.CORRECTIVE;
            default -> throw new InvalidRequestException("tipo_mantenimiento", "VALOR_NO_PERMITIDO",
                    INVALID_REQUEST_MESSAGE);
        };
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
            throw new InvalidRequestException(FIELD_TECHNICIAN_ID, "CONFLICTO_PARAMETROS", INVALID_REQUEST_MESSAGE);
        }
        String rawValue = technicianId != null ? technicianId : tecnicoId;
        String fieldName = (technicianId == null && tecnicoId != null) ? "tecnico_id" : FIELD_TECHNICIAN_ID;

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
                order.getVehiclePlate(),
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
        if (rawSummary.containsKey(KEY_BY_STATUS) && rawSummary.get(KEY_BY_STATUS) != null) {
            normalized.put(KEY_BY_STATUS, rawSummary.get(KEY_BY_STATUS));
        }
        if (rawSummary.containsKey(KEY_BY_TYPE) && rawSummary.get(KEY_BY_TYPE) != null) {
            normalized.put(KEY_BY_TYPE, rawSummary.get(KEY_BY_TYPE));
        }
        if (rawSummary.containsKey(KEY_AVG_REPAIR_HOURS)) {
            normalized.put(KEY_AVG_REPAIR_HOURS, rawSummary.get(KEY_AVG_REPAIR_HOURS));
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
        summary.put(KEY_BY_STATUS, byStatus);
        summary.put(KEY_BY_TYPE, byType);
        summary.put(KEY_AVG_REPAIR_HOURS, null);
        return summary;
    }
}