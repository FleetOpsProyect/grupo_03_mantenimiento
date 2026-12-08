package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Respuesta completa de GET /maintenance/{id} (HU-06), en formato snake_case
 * según la matriz oficial de endpoints del módulo de Mantenimiento.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record OrderDetailResponse(
        UUID id,
        UUID vehicleId,
        String vehiclePlate,
        UUID technicianId,
        UUID incidentId,
        String maintenanceType,
        String status,
        String origin,
        Integer currentMileage,
        String description,
        String cancelReason,
        String assignedWorkshop,
        BigDecimal totalCost,
        String completedByType,
        String completedById,
        LocalDateTime completedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<LogItem> logs
) {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record LogItem(
            UUID id,
            String logType,
            String notes,
            BigDecimal costDelta,
            String authorType,
            String authorId,
            String authorName,
            LocalDateTime registeredAt,
            List<AttachmentItem> attachments
    ) {
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record AttachmentItem(
            UUID id,
            String fileUrl,
            String fileName,
            String mimeType,
            Long fileSizeBytes,
            LocalDateTime createdAt
    ) {
    }
}
