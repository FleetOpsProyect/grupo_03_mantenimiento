package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLogAttachment;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderDetailResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderDetailResponse.AttachmentItem;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderDetailResponse.LogItem;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Traduce el parámetro UUID v4 y el agregado {@link MaintenanceOrder} al contrato HTTP de HU-06.
 */
@Component
public class OrderDetailWebMapper {

    public UUID parseUuidV4(String rawId) {
        return UuidValidator.parseUuidV4(rawId, "id");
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
                order.getVehiclePlate(),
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
