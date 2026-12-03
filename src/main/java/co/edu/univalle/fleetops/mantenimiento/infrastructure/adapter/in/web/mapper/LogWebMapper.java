package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLogAttachment;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.LogType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase.RegisterProgressCommand;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.LogResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderDetailResponse.AttachmentItem;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.RegisterLogRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Traduce entre el contrato HTTP de la bitácora (HU-09) y el dominio.
 * El contrato usa REVISION | AVANCE | NOVEDAD; el dominio usa el enum {@link LogType} en inglés.
 * Se aceptan ambas formas en la entrada y se responde con la del contrato.
 */
@Component
public class LogWebMapper {

    public RegisterProgressCommand toCommand(UUID orderId, RegisterLogRequest request) {
        List<MaintenanceLogAttachment> attachments = request.attachments() == null
                ? List.of()
                : request.attachments().stream().map(LogWebMapper::toAttachment).toList();
        return new RegisterProgressCommand(
                orderId,
                request.technicianId(),
                parseLogType(request.logType()),
                request.notes().trim(),
                request.costDelta(),
                attachments
        );
    }

    public LogResponse toResponse(MaintenanceLog log) {
        List<AttachmentItem> attachments = log.getAttachments() == null
                ? List.of()
                : log.getAttachments().stream().map(LogWebMapper::toAttachmentItem).toList();
        return new LogResponse(
                log.getId(),
                log.getOrderId(),
                toApiLogType(log.getLogType()),
                log.getNotes(),
                log.getCostDelta(),
                log.getAuthorType(),
                log.getAuthorId(),
                log.getAuthorName(),
                log.getRegisteredAt(),
                attachments
        );
    }

    static LogType parseLogType(String value) {
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "REVISION" -> LogType.REVISION;
            case "AVANCE", "PROGRESS" -> LogType.PROGRESS;
            case "NOVEDAD", "INCIDENT_UPDATE" -> LogType.INCIDENT_UPDATE;
            default -> throw new InvalidRequestException("log_type", "VALOR_NO_PERMITIDO",
                    "log_type debe ser REVISION, AVANCE o NOVEDAD");
        };
    }

    static String toApiLogType(LogType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case REVISION -> "REVISION";
            case PROGRESS -> "AVANCE";
            case INCIDENT_UPDATE -> "NOVEDAD";
            case TECHNICIAN_ASSIGNMENT -> "ASIGNACION_TECNICO";
        };
    }

    private static MaintenanceLogAttachment toAttachment(RegisterLogRequest.Attachment attachment) {
        return MaintenanceLogAttachment.builder()
                .fileUrl(attachment.fileUrl().trim())
                .fileName(attachment.fileName().trim())
                .mimeType(attachment.mimeType())
                .fileSizeBytes(attachment.fileSizeBytes())
                .build();
    }

    private static AttachmentItem toAttachmentItem(MaintenanceLogAttachment attachment) {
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
