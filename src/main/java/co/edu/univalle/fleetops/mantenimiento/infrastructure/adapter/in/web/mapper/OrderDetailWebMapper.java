package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLogAttachment;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderDetailResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderDetailResponse.AttachmentItem;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderDetailResponse.LogItem;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Traduce el parámetro UUID v4 y el agregado {@link MaintenanceOrder} al contrato HTTP de HU-06.
 */
@Component
public class OrderDetailWebMapper {

    private static final Pattern UUID_V4_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$"
    );
    private static final String INVALID_REQUEST_MESSAGE =
            "Estructura de solicitud inválida o campos requeridos ausentes";

    public UUID parseUuidV4(String rawId) {
        if (rawId == null || !UUID_V4_PATTERN.matcher(rawId).matches()) {
            throw new InvalidRequestException("id", "FORMATO_INVALIDO", INVALID_REQUEST_MESSAGE);
        }
        return UUID.fromString(rawId);
    }

    public OrderDetailResponse toDetailResponse(MaintenanceOrder order) {
        if (order == null) {
            return null;
        }

        List<LogItem> logItems = order.getLogs() == null
                ? List.of()
                : order.getLogs().stream().map(this::toLogItem).toList();

        return new OrderDetailResponse(
                order.getId(),
                order.getVehicleId(),
                order.getTechnicianId(),
                order.getIncidentId(),
                order.getMaintenanceType() != null ? order.getMaintenanceType().name() : null,
                order.getStatus() != null ? order.getStatus().name() : null,
                order.getOrigin() != null ? order.getOrigin().name() : null,
                order.getCurrentMileage(),
                order.getDescription(),
                order.getReason(),
                order.getAssignedWorkshop(),
                order.getTotalCost(),
                order.getCompletedByType(),
                order.getCompletedById(),
                order.getCompletedAt(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                logItems
        );
    }

    private LogItem toLogItem(MaintenanceLog log) {
        List<AttachmentItem> attachmentItems = log.getAttachments() == null
                ? List.of()
                : log.getAttachments().stream().map(this::toAttachmentItem).toList();

        return new LogItem(
                log.getId(),
                log.getLogType() != null ? log.getLogType().name() : null,
                log.getNotes(),
                log.getCostDelta(),
                log.getAuthorType(),
                log.getAuthorId(),
                log.getAuthorName(),
                log.getRegisteredAt(),
                attachmentItems
        );
    }

    private AttachmentItem toAttachmentItem(MaintenanceLogAttachment attachment) {
        return new AttachmentItem(
                attachment.getId(),
                attachment.getFileUrl(),
                attachment.getFileName(),
                attachment.getMimeType(),
                attachment.getFileSizeBytes(),
                attachment.getCreatedAt()
        );
    }
}
