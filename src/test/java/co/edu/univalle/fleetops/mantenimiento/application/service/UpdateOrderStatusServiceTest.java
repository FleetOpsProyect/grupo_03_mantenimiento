package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.event.MaintenanceCompletedEvent;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.InvalidStateTransitionException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.OutboxStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UpdateOrderStatusServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T20:00:00Z");

    @Mock
    private OrderRepositoryPort orderRepository;
    @Mock
    private OutboxRepositoryPort outboxRepository;
    @Mock
    private TechnicianRepositoryPort technicianRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private UpdateOrderStatusService service;

    private final UUID orderId = UUID.randomUUID();
    private final UUID vehicleId = UUID.randomUUID();
    private final UUID technicianId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        TechnicianAssignmentService assignmentService =
                new TechnicianAssignmentService(technicianRepository, outboxRepository, objectMapper, clock);
        service = new UpdateOrderStatusService(orderRepository, outboxRepository, technicianRepository,
                assignmentService, objectMapper, clock);
        when(orderRepository.save(any(MaintenanceOrder.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private MaintenanceOrder givenOrder(MaintenanceStatus status, MaintenanceType type, UUID technician, UUID incident) {
        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(orderId).vehicleId(vehicleId).status(status).maintenanceType(type)
                .origin(MaintenanceOrigin.MANUAL).technicianId(technician).incidentId(incident).build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        return order;
    }

    private OutboxMessage capturedOutbox() {
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("PROGRAMADO_PENDIENTE -> EN_PROCESO guarda la orden y no genera evento")
    void shouldStartPendingOrder() {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, MaintenanceType.PREVENTIVE, null, null);

        MaintenanceOrder result = service.updateStatus(orderId, MaintenanceStatus.IN_PROGRESS);

        assertThat(result.getStatus()).isEqualTo(MaintenanceStatus.IN_PROGRESS);
        verify(orderRepository).save(result);
        verify(outboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("EN_PROCESO -> COMPLETADO registra al técnico y guarda el evento en el outbox")
    void shouldCompleteOrderAndStoreEvent() throws Exception {
        givenOrder(MaintenanceStatus.IN_PROGRESS, MaintenanceType.PREVENTIVE, technicianId, null);

        MaintenanceOrder result = service.updateStatus(orderId, MaintenanceStatus.COMPLETED);

        assertThat(result.getStatus()).isEqualTo(MaintenanceStatus.COMPLETED);
        assertThat(result.getCompletedByType()).isEqualTo("TECHNICIAN");
        assertThat(result.getCompletedById()).isEqualTo(technicianId.toString());
        assertThat(result.getCompletedAt()).isNotNull();

        OutboxMessage outbox = capturedOutbox();
        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(outbox.getAggregateId()).isEqualTo(orderId);
        assertThat(outbox.getEventType()).isEqualTo(MaintenanceCompletedEvent.EVENT_TYPE);
        assertThat(outbox.getRoutingKey()).isEqualTo(MaintenanceCompletedEvent.SUBJECT);
        assertThat(outbox.getMessageGroupId()).isEqualTo(vehicleId.toString());
        assertThat(outbox.getDeduplicationId()).isEqualTo(outbox.getId().toString());

        JsonNode event = objectMapper.readTree(outbox.getPayload());
        assertThat(event.get("event_id").asText()).isEqualTo(outbox.getId().toString());
        assertThat(event.get("event_type").asText()).isEqualTo("maintenance_completed_event");
        assertThat(event.get("occurred_at").asText()).isEqualTo("2026-12-01T20:00:00Z");
        JsonNode data = event.get("data");
        assertThat(data.get("maintenance_id").asText()).isEqualTo(orderId.toString());
        assertThat(data.get("vehicle_id").asText()).isEqualTo(vehicleId.toString());
        assertThat(data.get("maintenance_type").asText()).isEqualTo("PREVENTIVO");
        assertThat(data.has("incident_id")).isFalse();
        assertThat(data.has("plate")).isFalse();
        // 20:00 UTC is 15:00 in Bogota; the event carries the UTC instant
        assertThat(data.get("completed_at").asText()).isEqualTo("2026-12-01T20:00:00Z");
    }

    @Test
    @DisplayName("Una orden correctiva incluye incident_id en el evento")
    void shouldIncludeIncidentIdForCorrectiveOrders() throws Exception {
        UUID incidentId = UUID.randomUUID();
        givenOrder(MaintenanceStatus.IN_PROGRESS, MaintenanceType.CORRECTIVE, technicianId, incidentId);

        service.updateStatus(orderId, MaintenanceStatus.COMPLETED);

        JsonNode data = objectMapper.readTree(capturedOutbox().getPayload()).get("data");
        assertThat(data.get("maintenance_type").asText()).isEqualTo("CORRECTIVO");
        assertThat(data.get("incident_id").asText()).isEqualTo(incidentId.toString());
    }

    @Test
    @DisplayName("Completar sin técnico asignado lanza 422 y no guarda nada")
    void shouldRequireTechnicianToComplete() {
        givenOrder(MaintenanceStatus.IN_PROGRESS, MaintenanceType.PREVENTIVE, null, null);

        assertThatThrownBy(() -> service.updateStatus(orderId, MaintenanceStatus.COMPLETED))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("La orden no tiene un técnico asignado");

        verify(orderRepository, never()).save(any());
        verify(outboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("PROGRAMADO_PENDIENTE -> COMPLETADO es un salto inválido")
    void shouldRejectCompletingPendingOrder() {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, MaintenanceType.PREVENTIVE, technicianId, null);

        assertThatThrownBy(() -> service.updateStatus(orderId, MaintenanceStatus.COMPLETED))
                .isInstanceOf(InvalidStateTransitionException.class);

        verify(orderRepository, never()).save(any());
        verify(outboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("Una orden completada no puede volver a EN_PROCESO")
    void shouldRejectRestartingCompletedOrder() {
        givenOrder(MaintenanceStatus.COMPLETED, MaintenanceType.PREVENTIVE, technicianId, null);

        assertThatThrownBy(() -> service.updateStatus(orderId, MaintenanceStatus.IN_PROGRESS))
                .isInstanceOf(InvalidStateTransitionException.class);
        verify(outboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("Completar dos veces no genera un segundo evento")
    void shouldRejectCompletingTwice() {
        givenOrder(MaintenanceStatus.COMPLETED, MaintenanceType.PREVENTIVE, technicianId, null);

        assertThatThrownBy(() -> service.updateStatus(orderId, MaintenanceStatus.COMPLETED))
                .isInstanceOf(InvalidStateTransitionException.class);
        verify(outboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("Solo se aceptan EN_PROCESO y COMPLETADO como destino")
    void shouldRejectOtherTargetStatuses() {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, MaintenanceType.PREVENTIVE, technicianId, null);

        assertThatThrownBy(() -> service.updateStatus(orderId, MaintenanceStatus.CANCELLED))
                .isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    @DisplayName("Una orden inexistente lanza 404")
    void shouldFailWhenOrderDoesNotExist() {
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateStatus(orderId, MaintenanceStatus.IN_PROGRESS))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("La orden de mantenimiento especificada no existe");
    }

    @Test
    @DisplayName("Asigna un técnico activo a la orden")
    void shouldAssignActiveTechnician() throws Exception {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, MaintenanceType.PREVENTIVE, null, null);
        when(technicianRepository.findById(technicianId))
                .thenReturn(Optional.of(Technician.builder().id(technicianId).isActive(true).build()));

        MaintenanceOrder result = service.assignTechnician(orderId, technicianId);

        assertThat(result.getTechnicianId()).isEqualTo(technicianId);
        verify(orderRepository).save(result);
        assertThat(objectMapper.readTree(capturedOutbox().getPayload()).get("data").get("previous_technician")
                .isNull()).isTrue();
    }

    @Test
    @DisplayName("Reassigning by the admin stores a MANUAL event with the previous technician")
    void shouldStoreManualAssignedEventOnReassignment() throws Exception {
        UUID previousId = UUID.randomUUID();
        givenOrder(MaintenanceStatus.IN_PROGRESS, MaintenanceType.CORRECTIVE, previousId, null);
        when(technicianRepository.findById(technicianId)).thenReturn(Optional.of(Technician.builder()
                .id(technicianId).name("Ana Gómez").email("ana@fleetops.test").isActive(true).build()));
        when(technicianRepository.findById(previousId)).thenReturn(Optional.of(Technician.builder()
                .id(previousId).name("Técnico Demo").email("tecnico.demo@fleetops.test").isActive(true).build()));

        service.assignTechnician(orderId, technicianId);

        OutboxMessage message = capturedOutbox();
        assertThat(message.getEventType()).isEqualTo("maintenance_technician_assigned_event");
        JsonNode data = objectMapper.readTree(message.getPayload()).get("data");
        assertThat(data.get("assignment_origin").asText()).isEqualTo("MANUAL");
        assertThat(data.get("status").asText()).isEqualTo("EN_PROCESO");
        assertThat(data.get("technician").get("email").asText()).isEqualTo("ana@fleetops.test");
        assertThat(data.get("previous_technician").get("id").asText()).isEqualTo(previousId.toString());
        assertThat(data.get("previous_technician").get("email").asText()).isEqualTo("tecnico.demo@fleetops.test");
    }

    @Test
    @DisplayName("Reassigning the same technician publishes no event")
    void shouldNotStoreEventWhenTechnicianIsUnchanged() {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, MaintenanceType.PREVENTIVE, technicianId, null);
        when(technicianRepository.findById(technicianId))
                .thenReturn(Optional.of(Technician.builder().id(technicianId).isActive(true).build()));

        MaintenanceOrder result = service.assignTechnician(orderId, technicianId);

        assertThat(result.getTechnicianId()).isEqualTo(technicianId);
        verify(outboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("Asignar un técnico inexistente lanza 404")
    void shouldRejectUnknownTechnician() {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, MaintenanceType.PREVENTIVE, null, null);
        when(technicianRepository.findById(technicianId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assignTechnician(orderId, technicianId))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("El técnico especificado no existe");
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Asignar un técnico inactivo lanza 422")
    void shouldRejectInactiveTechnician() {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, MaintenanceType.PREVENTIVE, null, null);
        when(technicianRepository.findById(technicianId))
                .thenReturn(Optional.of(Technician.builder().id(technicianId).isActive(false).build()));

        assertThatThrownBy(() -> service.assignTechnician(orderId, technicianId))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("El técnico especificado está inactivo");
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("No se asigna técnico a una orden completada")
    void shouldRejectAssignmentToCompletedOrder() {
        givenOrder(MaintenanceStatus.COMPLETED, MaintenanceType.PREVENTIVE, null, null);
        when(technicianRepository.findById(technicianId))
                .thenReturn(Optional.of(Technician.builder().id(technicianId).isActive(true).build()));

        assertThatThrownBy(() -> service.assignTechnician(orderId, technicianId))
                .isInstanceOf(InvalidStateTransitionException.class);
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("El técnico asignado puede cambiar el estado de su orden")
    void shouldLetAssignedTechnicianUpdateStatus() {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, MaintenanceType.PREVENTIVE, technicianId, null);

        MaintenanceOrder updated = service.updateStatus(orderId, MaintenanceStatus.IN_PROGRESS, technicianId);

        assertThat(updated.getStatus()).isEqualTo(MaintenanceStatus.IN_PROGRESS);
        verify(orderRepository).save(any());
    }

    @Test
    @DisplayName("Un técnico que no está asignado a la orden no puede cambiar su estado (422)")
    void shouldRejectStatusUpdateFromAnotherTechnician() {
        givenOrder(MaintenanceStatus.IN_PROGRESS, MaintenanceType.PREVENTIVE, technicianId, null);

        assertThatThrownBy(() -> service.updateStatus(orderId, MaintenanceStatus.COMPLETED, UUID.randomUUID()))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("errorCode").isEqualTo("TECHNICIAN_NOT_ASSIGNED");

        verify(orderRepository, never()).save(any());
        verify(outboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("Un técnico no puede iniciar una orden que no tiene técnico asignado (422)")
    void shouldRejectStatusUpdateOnUnassignedOrder() {
        givenOrder(MaintenanceStatus.SCHEDULED_PENDING, MaintenanceType.PREVENTIVE, null, null);

        assertThatThrownBy(() -> service.updateStatus(orderId, MaintenanceStatus.IN_PROGRESS, technicianId))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("errorCode").isEqualTo("TECHNICIAN_NOT_ASSIGNED");

        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("El evento de finalización incluye la placa guardada en la orden")
    void shouldIncludeVehiclePlateInCompletedEvent() throws Exception {
        givenOrder(MaintenanceStatus.IN_PROGRESS, MaintenanceType.PREVENTIVE, technicianId, null)
                .setVehiclePlate("ABC123");

        service.updateStatus(orderId, MaintenanceStatus.COMPLETED);

        JsonNode data = objectMapper.readTree(capturedOutbox().getPayload()).get("data");
        assertThat(data.get("plate").asText()).isEqualTo("ABC123");
    }
}
