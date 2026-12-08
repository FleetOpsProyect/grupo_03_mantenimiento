package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Ítem resumido de una orden de mantenimiento en listados paginados (HU-05 / HU-07).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record OrderSummaryItem(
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
        String assignedWorkshop,
        BigDecimal totalCost,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime completedAt
) {
}
