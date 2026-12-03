package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Respuesta 201 de POST /maintenance/{id}/logs: el avance registrado con sus adjuntos. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record LogResponse(
        UUID id,
        UUID orderId,
        String logType,
        String notes,
        BigDecimal costDelta,
        String authorType,
        String authorId,
        String authorName,
        LocalDateTime registeredAt,
        List<OrderDetailResponse.AttachmentItem> attachments
) {
}
