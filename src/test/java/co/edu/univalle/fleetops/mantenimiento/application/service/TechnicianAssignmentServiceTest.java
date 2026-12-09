package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.application.service.TechnicianAssignmentService.Assignment;
import co.edu.univalle.fleetops.mantenimiento.domain.event.TechnicianAssignedEvent;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.OutboxStatus;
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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TechnicianAssignmentServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T20:15:00Z");

    @Mock
    private TechnicianRepositoryPort technicianRepository;
    @Mock
    private OutboxRepositoryPort outboxRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private TechnicianAssignmentService service;

    private final Technician demo = technician("Técnico Demo", "tecnico.demo@fleetops.test");
    private final Technician ana = technician("Ana Gómez", "ana@fleetops.test");

    @BeforeEach
    void setUp() {
        service = new TechnicianAssignmentService(technicianRepository, outboxRepository, objectMapper,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("A new order without technician gets the least loaded active one (AUTOMATIC)")
    void shouldAssignLeastLoadedTechnicianWhenOrderHasNone() {
        MaintenanceOrder order = preventiveOrder();
        when(technicianRepository.findLeastLoadedActive()).thenReturn(Optional.of(demo));

        Optional<Assignment> assignment = service.assignOnCreation(order);

        assertThat(order.getTechnicianId()).isEqualTo(demo.getId());
        assertThat(assignment).contains(new Assignment(demo, TechnicianAssignedEvent.AUTOMATIC));
    }

    @Test
    @DisplayName("Without active technicians the order stays unassigned")
    void shouldLeaveOrderUnassignedWhenNoActiveTechnician() {
        MaintenanceOrder order = preventiveOrder();
        when(technicianRepository.findLeastLoadedActive()).thenReturn(Optional.empty());

        assertThat(service.assignOnCreation(order)).isEmpty();
        assertThat(order.getTechnicianId()).isNull();
    }

    @Test
    @DisplayName("A technician chosen by the admin on creation is kept and reported as MANUAL")
    void shouldKeepTechnicianChosenOnCreation() {
        MaintenanceOrder order = preventiveOrder();
        order.setTechnicianId(ana.getId());
        when(technicianRepository.findById(ana.getId())).thenReturn(Optional.of(ana));

        Optional<Assignment> assignment = service.assignOnCreation(order);

        assertThat(order.getTechnicianId()).isEqualTo(ana.getId());
        assertThat(assignment).contains(new Assignment(ana, TechnicianAssignedEvent.MANUAL));
        verify(technicianRepository, never()).findLeastLoadedActive();
    }

    @Test
    @DisplayName("The assigned event is stored in the outbox with the agreed contract")
    void shouldStoreAssignedEventInOutbox() throws Exception {
        MaintenanceOrder order = preventiveOrder();
        order.setTechnicianId(demo.getId());

        service.storeAssignedEvent(order, new Assignment(demo, TechnicianAssignedEvent.AUTOMATIC), null);

        OutboxMessage message = storedMessage();
        assertThat(message.getEventType()).isEqualTo("maintenance_technician_assigned_event");
        assertThat(message.getRoutingKey()).isEqualTo("mantenimiento.tecnico.asignado");
        assertThat(message.getDestination()).isEqualTo("mantenimiento.tecnico.asignado");
        assertThat(message.getAggregateId()).isEqualTo(order.getId());
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(message.getRetryCount()).isZero();

        JsonNode json = objectMapper.readTree(message.getPayload());
        assertThat(json.get("event_id").asText()).isEqualTo(message.getId().toString());
        assertThat(json.get("event_type").asText()).isEqualTo("maintenance_technician_assigned_event");
        assertThat(json.get("occurred_at").asText()).isEqualTo("2026-12-08T20:15:00Z");
        JsonNode data = json.get("data");
        assertThat(data.get("maintenance_id").asText()).isEqualTo(order.getId().toString());
        assertThat(data.get("vehicle_id").asText()).isEqualTo(order.getVehicleId().toString());
        assertThat(data.get("plate").asText()).isEqualTo("ABC123");
        assertThat(data.get("maintenance_type").asText()).isEqualTo("PREVENTIVO");
        assertThat(data.get("status").asText()).isEqualTo("PROGRAMADO_PENDIENTE");
        assertThat(data.get("description").asText()).isEqualTo("Cambio de aceite y filtros");
        assertThat(data.get("reason").asText()).isEqualTo("KILOMETRAJE_SUPERADO");
        assertThat(data.get("assigned_workshop").isNull()).isTrue();
        assertThat(data.get("assignment_origin").asText()).isEqualTo("AUTOMATIC");
        assertThat(data.get("technician").get("id").asText()).isEqualTo(demo.getId().toString());
        assertThat(data.get("technician").get("name").asText()).isEqualTo("Técnico Demo");
        assertThat(data.get("technician").get("email").asText()).isEqualTo("tecnico.demo@fleetops.test");
        assertThat(data.has("previous_technician")).isTrue();
        assertThat(data.get("previous_technician").isNull()).isTrue();
    }

    @Test
    @DisplayName("A reassignment carries the previous technician and a null reason on corrective orders")
    void shouldIncludePreviousTechnicianOnReassignment() throws Exception {
        MaintenanceOrder order = preventiveOrder();
        order.setMaintenanceType(MaintenanceType.CORRECTIVE);
        order.setStatus(MaintenanceStatus.IN_PROGRESS);
        order.setReason("ignored");

        service.storeAssignedEvent(order, new Assignment(ana, TechnicianAssignedEvent.MANUAL), demo);

        JsonNode data = objectMapper.readTree(storedMessage().getPayload()).get("data");
        assertThat(data.get("maintenance_type").asText()).isEqualTo("CORRECTIVO");
        assertThat(data.get("status").asText()).isEqualTo("EN_PROCESO");
        assertThat(data.get("reason").isNull()).isTrue();
        assertThat(data.get("assignment_origin").asText()).isEqualTo("MANUAL");
        assertThat(data.get("technician").get("email").asText()).isEqualTo("ana@fleetops.test");
        assertThat(data.get("previous_technician").get("email").asText()).isEqualTo("tecnico.demo@fleetops.test");
    }

    private OutboxMessage storedMessage() {
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepository).save(captor.capture());
        return captor.getValue();
    }

    private static MaintenanceOrder preventiveOrder() {
        return MaintenanceOrder.builder()
                .id(UUID.randomUUID())
                .vehicleId(UUID.randomUUID())
                .vehiclePlate("ABC123")
                .maintenanceType(MaintenanceType.PREVENTIVE)
                .status(MaintenanceStatus.SCHEDULED_PENDING)
                .description("Cambio de aceite y filtros")
                .reason("KILOMETRAJE_SUPERADO")
                .build();
    }

    private static Technician technician(String name, String email) {
        return Technician.builder().id(UUID.randomUUID()).name(name).email(email).isActive(true).build();
    }
}
