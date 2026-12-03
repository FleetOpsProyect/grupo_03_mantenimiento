package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLogAttachment;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.LogType;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.ProgressRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.Month;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetOrderDetailServiceTest {

    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2026, Month.NOVEMBER, 18, 10, 0);

    @Mock
    private OrderRepositoryPort orderRepository;

    @Mock
    private ProgressRepositoryPort progressRepository;

    private GetOrderDetailService service;

    @BeforeEach
    void setUp() {
        service = new GetOrderDetailService(orderRepository, progressRepository);
    }

    @Test
    @DisplayName("HU-06: retorna la orden con sus intervenciones de bitácora y adjuntos en orden cronológico")
    void shouldReturnOrderWithLogsAndAttachments() {
        UUID orderId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();

        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(orderId)
                .vehicleId(UUID.randomUUID())
                .technicianId(UUID.randomUUID())
                .maintenanceType(MaintenanceType.PREVENTIVE)
                .status(MaintenanceStatus.IN_PROGRESS)
                .origin(MaintenanceOrigin.SCHEDULER)
                .currentMileage(25000)
                .description("Revisión preventiva 25.000 km")
                .totalCost(new BigDecimal("150000.00"))
                .createdAt(FIXED_TIME.minusDays(1))
                .updatedAt(FIXED_TIME)
                .build();

        MaintenanceLogAttachment attachment = MaintenanceLogAttachment.builder()
                .id(attachmentId)
                .maintenanceLogId(logId)
                .fileUrl("https://storage.fleetops.com/frenos.jpg")
                .fileName("frenos.jpg")
                .mimeType("image/jpeg")
                .fileSizeBytes(102400L)
                .createdAt(FIXED_TIME)
                .build();

        MaintenanceLog log = MaintenanceLog.builder()
                .id(logId)
                .orderId(orderId)
                .logType(LogType.PROGRESS)
                .notes("Cambio de pastillas delanteras")
                .costDelta(new BigDecimal("150000.00"))
                .authorType("TECHNICIAN")
                .authorId("tec-1")
                .authorName("Carlos Ruiz")
                .registeredAt(FIXED_TIME)
                .attachments(List.of(attachment))
                .build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(progressRepository.findByOrderId(orderId)).thenReturn(List.of(log));

        MaintenanceOrder result = service.getOrderDetail(orderId);

        assertNotNull(result);
        assertEquals(orderId, result.getId());
        assertEquals(1, result.getLogs().size());
        assertEquals(logId, result.getLogs().get(0).getId());
        assertEquals(1, result.getLogs().get(0).getAttachments().size());
        assertEquals("frenos.jpg", result.getLogs().get(0).getAttachments().get(0).getFileName());

        verify(orderRepository).findById(orderId);
        verify(progressRepository).findByOrderId(orderId);
    }

    @Test
    @DisplayName("HU-06: asigna lista vacía de bitácora si el repositorio retorna null o vacío")
    void shouldHandleNullOrEmptyLogs() {
        UUID orderId = UUID.randomUUID();
        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(orderId)
                .vehicleId(UUID.randomUUID())
                .maintenanceType(MaintenanceType.CORRECTIVE)
                .status(MaintenanceStatus.SCHEDULED_PENDING)
                .origin(MaintenanceOrigin.INCIDENT)
                .build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(progressRepository.findByOrderId(orderId)).thenReturn(null);

        MaintenanceOrder result = service.getOrderDetail(orderId);

        assertNotNull(result.getLogs());
        assertTrue(result.getLogs().isEmpty());
    }

    @Test
    @DisplayName("HU-06 CA-3: lanza EntityNotFoundException (MAINTENANCE_NOT_FOUND) si la orden no existe")
    void shouldThrowEntityNotFoundWhenOrderDoesNotExist() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                () -> service.getOrderDetail(orderId));

        assertEquals("MAINTENANCE_NOT_FOUND", ex.getErrorCode());
        assertEquals("La orden de mantenimiento especificada no existe", ex.getMessage());
        verifyNoInteractions(progressRepository);
    }

    @Test
    @DisplayName("HU-06 CA-5: propaga excepciones de acceso a datos para ser traducidas a 503")
    void shouldPropagateDataAccessException() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findById(orderId)).thenThrow(new QueryTimeoutException("Timeout en PostgreSQL"));

        assertThrows(QueryTimeoutException.class, () -> service.getOrderDetail(orderId));
        verifyNoInteractions(progressRepository);
    }
}