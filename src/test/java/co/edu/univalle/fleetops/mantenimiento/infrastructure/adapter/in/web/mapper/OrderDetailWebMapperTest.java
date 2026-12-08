package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLogAttachment;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.LogType;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderDetailResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderDetailWebMapperTest {

    private final OrderDetailWebMapper mapper = new OrderDetailWebMapper();

    @Test
    @DisplayName("parseUuidV4 acepta UUID v4 válido en minúsculas o mayúsculas")
    void shouldAcceptValidUuidV4() {
        UUID generated = UUID.randomUUID();
        assertEquals(generated, mapper.parseUuidV4(generated.toString()));
        assertEquals(generated, mapper.parseUuidV4(generated.toString().toUpperCase()));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "123-abc",
            "not-a-uuid",
            "550e8400-e29b-11d4-a716-446655440000", // UUID v1
            "550e8400-e29b-31d4-a716-446655440000", // UUID v3
            "550e8400-e29b-51d4-a716-446655440000", // UUID v5
            "550e8400-e29b-41d4-0716-446655440000"  // UUID v4 con variante inválida (0 en lugar de 8/9/a/b)
    })
    @DisplayName("parseUuidV4 rechaza cadenas malformadas y UUIDs que no son versión 4")
    void shouldRejectNonUuidV4(String rawId) {
        InvalidRequestException ex = assertThrows(InvalidRequestException.class,
                () -> mapper.parseUuidV4(rawId));

        assertEquals("id", ex.getField());
        assertEquals("FORMATO_INVALIDO", ex.getCode());
    }

    @Test
    @DisplayName("toDetailResponse retorna null si la orden es null")
    void shouldReturnNullWhenOrderIsNull() {
        assertNull(mapper.toDetailResponse(null));
    }

    @Test
    @DisplayName("toDetailResponse mapea orden completa con logs y adjuntos")
    void shouldMapFullOrderDetail() {
        UUID orderId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        UUID technicianId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();
        UUID attId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();

        MaintenanceLogAttachment attachment = MaintenanceLogAttachment.builder()
                .id(attId)
                .maintenanceLogId(logId)
                .fileUrl("https://cdn.fleetops.com/doc.pdf")
                .fileName("doc.pdf")
                .mimeType("application/pdf")
                .fileSizeBytes(5120L)
                .createdAt(now)
                .build();

        MaintenanceLog log = MaintenanceLog.builder()
                .id(logId)
                .orderId(orderId)
                .logType(LogType.REVISION)
                .notes("Inspección inicial")
                .costDelta(new BigDecimal("45000.00"))
                .authorType("TECHNICIAN")
                .authorId(technicianId.toString())
                .authorName("Ana Gómez")
                .registeredAt(now)
                .attachments(List.of(attachment))
                .build();

        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(orderId)
                .vehicleId(vehicleId)
                .vehiclePlate("ABC123")
                .technicianId(technicianId)
                .incidentId(incidentId)
                .maintenanceType(MaintenanceType.CORRECTIVE)
                .status(MaintenanceStatus.COMPLETED)
                .origin(MaintenanceOrigin.INCIDENT)
                .currentMileage(65000)
                .description("Reparación de suspensión")
                .reason(null)
                .assignedWorkshop("Taller Norte")
                .totalCost(new BigDecimal("45000.00"))
                .completedByType("TECHNICIAN")
                .completedById(technicianId.toString())
                .completedAt(now)
                .createdAt(now.minusHours(4))
                .updatedAt(now)
                .logs(List.of(log))
                .build();

        OrderDetailResponse response = mapper.toDetailResponse(order);

        assertNotNull(response);
        assertEquals(orderId, response.id());
        assertEquals(vehicleId, response.vehicleId());
        assertEquals("ABC123", response.vehiclePlate());
        assertEquals(technicianId, response.technicianId());
        assertEquals(incidentId, response.incidentId());
        assertEquals("CORRECTIVE", response.maintenanceType());
        assertEquals("COMPLETED", response.status());
        assertEquals("INCIDENT", response.origin());
        assertEquals(65000, response.currentMileage());
        assertEquals("Reparación de suspensión", response.description());
        assertEquals("Taller Norte", response.assignedWorkshop());
        assertEquals(new BigDecimal("45000.00"), response.totalCost());
        assertEquals(1, response.logs().size());
        assertEquals("REVISION", response.logs().get(0).logType());
        assertEquals(1, response.logs().get(0).attachments().size());
        assertEquals("doc.pdf", response.logs().get(0).attachments().get(0).fileName());
    }

    @Test
    @DisplayName("toDetailResponse maneja enums y colecciones nulas sin fallar")
    void shouldHandleNullFieldsAndCollections() {
        MaintenanceLog logWithoutAttachments = MaintenanceLog.builder()
                .id(UUID.randomUUID())
                .logType(null)
                .notes("Sin adjuntos")
                .attachments(null)
                .build();

        MaintenanceOrder orderWithNulls = MaintenanceOrder.builder()
                .id(UUID.randomUUID())
                .logs(null)
                .build();

        OrderDetailResponse emptyResp = mapper.toDetailResponse(orderWithNulls);
        assertNull(emptyResp.maintenanceType());
        assertNull(emptyResp.status());
        assertNull(emptyResp.origin());
        assertTrue(emptyResp.logs().isEmpty());

        orderWithNulls.setLogs(List.of(logWithoutAttachments));
        OrderDetailResponse logResp = mapper.toDetailResponse(orderWithNulls);
        assertEquals(1, logResp.logs().size());
        assertNull(logResp.logs().get(0).logType());
        assertTrue(logResp.logs().get(0).attachments().isEmpty());
    }
}
