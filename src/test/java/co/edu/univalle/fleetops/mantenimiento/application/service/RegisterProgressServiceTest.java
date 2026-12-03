package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLogAttachment;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.LogType;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase.RegisterProgressCommand;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.ProgressRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegisterProgressServiceTest {

    // 15:00 UTC = 10:00 en Bogotá
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-02T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private OrderRepositoryPort orderRepository;
    @Mock
    private ProgressRepositoryPort progressRepository;
    @Mock
    private TechnicianRepositoryPort technicianRepository;

    private RegisterProgressService service;
    private UUID orderId;
    private UUID technicianId;

    @BeforeEach
    void setUp() {
        service = new RegisterProgressService(orderRepository, progressRepository, technicianRepository, FIXED_CLOCK);
        orderId = UUID.randomUUID();
        technicianId = UUID.randomUUID();
    }

    private MaintenanceOrder givenOrder(MaintenanceStatus status, UUID assignedTechnician, BigDecimal totalCost) {
        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(orderId).status(status).technicianId(assignedTechnician).totalCost(totalCost).build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        return order;
    }

    private void givenTechnician(UUID id, boolean active) {
        when(technicianRepository.findById(id)).thenReturn(Optional.of(
                Technician.builder().id(id).name("Ana Técnica").isActive(active).build()));
    }

    private RegisterProgressCommand command(UUID requestedTechnician, BigDecimal cost) {
        return new RegisterProgressCommand(orderId, requestedTechnician, LogType.PROGRESS,
                "Se cambiaron las pastillas de freno", cost,
                List.of(MaintenanceLogAttachment.builder().fileUrl("https://files/foto.jpg").fileName("foto.jpg").build()));
    }

    @Test
    @DisplayName("Registra el avance con el técnico asignado como autor y suma el costo a la orden")
    void shouldRegisterProgressAndAccumulateCost() {
        MaintenanceOrder order = givenOrder(MaintenanceStatus.IN_PROGRESS, technicianId, new BigDecimal("100.00"));
        givenTechnician(technicianId, true);
        when(progressRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        MaintenanceLog saved = service.registerProgress(command(null, new BigDecimal("50.25")));

        assertEquals(orderId, saved.getOrderId());
        assertEquals(LogType.PROGRESS, saved.getLogType());
        assertEquals("TECHNICIAN", saved.getAuthorType());
        assertEquals(technicianId.toString(), saved.getAuthorId());
        assertEquals("Ana Técnica", saved.getAuthorName());
        assertEquals(LocalDateTime.of(2026, Month.DECEMBER, 2, 10, 0), saved.getRegisteredAt());
        assertEquals(1, saved.getAttachments().size());
        assertEquals(0, new BigDecimal("150.25").compareTo(order.getTotalCost()));

        // La orden se guarda antes que el log (ver comentario en el servicio)
        InOrder sequence = inOrder(orderRepository, progressRepository);
        sequence.verify(orderRepository).save(order);
        sequence.verify(progressRepository).save(saved);
    }

    @Test
    @DisplayName("Acepta tecnico_id cuando coincide con el asignado, o cuando la orden no tiene técnico")
    void shouldAcceptRequestedTechnician() {
        givenOrder(MaintenanceStatus.IN_PROGRESS, null, null);
        givenTechnician(technicianId, true);
        when(progressRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        MaintenanceLog saved = service.registerProgress(command(technicianId, null));

        assertEquals(technicianId.toString(), saved.getAuthorId());
        assertEquals(BigDecimal.ZERO, saved.getCostDelta());
    }

    @Test
    @DisplayName("404 si la orden no existe")
    void shouldFailWhenOrderNotFound() {
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.empty());

        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                () -> service.registerProgress(command(null, null)));

        assertEquals("ORDER_NOT_FOUND", ex.getErrorCode());
        verifyNoInteractions(progressRepository, technicianRepository);
    }

    @Test
    @DisplayName("409 si la orden no está EN_PROCESO, sin guardar nada")
    void shouldFailWhenOrderNotInProgress() {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, technicianId, null);

        ResourceConflictException ex = assertThrows(ResourceConflictException.class,
                () -> service.registerProgress(command(null, BigDecimal.TEN)));

        assertEquals("ORDER_NOT_IN_PROGRESS", ex.getErrorCode());
        verify(orderRepository, never()).save(any());
        verifyNoInteractions(progressRepository);
    }

    @Test
    @DisplayName("422 si tecnico_id no es el técnico asignado")
    void shouldFailWhenRequestedTechnicianIsNotAssigned() {
        givenOrder(MaintenanceStatus.IN_PROGRESS, technicianId, null);

        BusinessRuleException ex = assertThrows(BusinessRuleException.class,
                () -> service.registerProgress(command(UUID.randomUUID(), null)));

        assertEquals("TECHNICIAN_NOT_ASSIGNED", ex.getErrorCode());
        verifyNoInteractions(progressRepository);
    }

    @Test
    @DisplayName("422 si no hay técnico asignado ni tecnico_id")
    void shouldFailWhenNoAuthorAvailable() {
        givenOrder(MaintenanceStatus.IN_PROGRESS, null, null);

        BusinessRuleException ex = assertThrows(BusinessRuleException.class,
                () -> service.registerProgress(command(null, null)));

        assertEquals("TECHNICIAN_REQUIRED", ex.getErrorCode());
    }

    @Test
    @DisplayName("404 si el técnico no existe y 422 si está inactivo")
    void shouldValidateTechnician() {
        givenOrder(MaintenanceStatus.IN_PROGRESS, technicianId, null);
        when(technicianRepository.findById(technicianId)).thenReturn(Optional.empty());
        EntityNotFoundException notFound = assertThrows(EntityNotFoundException.class,
                () -> service.registerProgress(command(null, null)));
        assertEquals("TECHNICIAN_NOT_FOUND", notFound.getErrorCode());

        givenOrder(MaintenanceStatus.IN_PROGRESS, technicianId, null);
        givenTechnician(technicianId, false);
        BusinessRuleException inactive = assertThrows(BusinessRuleException.class,
                () -> service.registerProgress(command(null, null)));
        assertEquals("TECHNICIAN_INACTIVE", inactive.getErrorCode());

        verify(orderRepository, never()).save(any());
        verifyNoInteractions(progressRepository);
    }

    @Test
    @DisplayName("Sin adjuntos en el comando, el log se guarda con una lista vacía")
    void shouldHandleNullAttachments() {
        givenOrder(MaintenanceStatus.IN_PROGRESS, technicianId, null);
        givenTechnician(technicianId, true);
        when(progressRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.registerProgress(new RegisterProgressCommand(orderId, null, LogType.REVISION,
                "Revisión general del motor", null, null));

        ArgumentCaptor<MaintenanceLog> captor = ArgumentCaptor.forClass(MaintenanceLog.class);
        verify(progressRepository).save(captor.capture());
        assertEquals(0, captor.getValue().getAttachments().size());
    }
}
