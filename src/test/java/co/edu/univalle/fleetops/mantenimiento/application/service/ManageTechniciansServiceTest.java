package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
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
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageTechniciansServiceTest {

    @Mock
    private TechnicianRepositoryPort technicianRepository;
    @Mock
    private OutboxRepositoryPort outboxRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ManageTechniciansService service;

    @BeforeEach
    void setUp() {
        service = new ManageTechniciansService(technicianRepository, outboxRepository, objectMapper,
                Clock.fixed(Instant.parse("2026-12-09T15:30:00Z"), ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Registering a technician stores the registered event for the Cognito provisioning")
    void shouldStoreRegisteredEventInOutbox() throws Exception {
        UUID technicianId = UUID.randomUUID();
        when(technicianRepository.existsByEmail("ana.gomez@fleetops.test")).thenReturn(false);
        when(technicianRepository.save(any(Technician.class))).thenAnswer(inv -> {
            Technician t = inv.getArgument(0);
            t.setId(technicianId);
            return t;
        });

        service.registerTechnician(Technician.builder().name(" Ana Gómez ").email("Ana.Gomez@fleetops.test")
                .phoneNumber("+573001234567").build());

        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepository).save(captor.capture());
        OutboxMessage message = captor.getValue();
        assertEquals("maintenance_technician_registered_event", message.getEventType());
        assertEquals("mantenimiento.tecnico.registrado", message.getRoutingKey());
        assertEquals("mantenimiento.tecnico.registrado", message.getDestination());
        assertEquals("TECHNICIAN", message.getAggregateType());
        assertNull(message.getAggregateId(), "The outbox aggregate column is a foreign key to maintenance orders");
        assertEquals(technicianId.toString(), message.getMessageGroupId());
        assertEquals(OutboxStatus.PENDING, message.getStatus());

        JsonNode json = objectMapper.readTree(message.getPayload());
        assertEquals(message.getId().toString(), json.get("event_id").asText());
        assertEquals("maintenance_technician_registered_event", json.get("event_type").asText());
        assertEquals("2026-12-09T15:30:00Z", json.get("occurred_at").asText());
        JsonNode data = json.get("data");
        assertEquals(technicianId.toString(), data.get("technician_id").asText());
        assertEquals("ana.gomez@fleetops.test", data.get("email").asText());
        assertEquals("Ana Gómez", data.get("name").asText());
        assertEquals("+573001234567", data.get("phone_number").asText());
        assertEquals(4, data.size(), "No password, group or username travels in the event");
    }

    @Test
    @DisplayName("The phone number is sent as null when the technician has none")
    void shouldSendNullPhoneNumber() throws Exception {
        when(technicianRepository.existsByEmail("ana.gomez@fleetops.test")).thenReturn(false);
        when(technicianRepository.save(any(Technician.class))).thenAnswer(inv -> {
            Technician t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });

        service.registerTechnician(Technician.builder().name("Ana Gómez").email("ana.gomez@fleetops.test").build());

        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepository).save(captor.capture());
        JsonNode data = objectMapper.readTree(captor.getValue().getPayload()).get("data");
        assertTrue(data.has("phone_number"));
        assertTrue(data.get("phone_number").isNull());
    }

    @Test
    @DisplayName("Registra un técnico activo con el email normalizado")
    void shouldRegisterActiveTechnicianWithNormalizedEmail() {
        Technician technician = Technician.builder()
                .id(UUID.randomUUID())
                .name("  Técnico Demo  ")
                .email("  Tecnico.Demo@FleetOps.test ")
                .phoneNumber("3001234567")
                .isActive(false)
                .build();
        when(technicianRepository.existsByEmail("tecnico.demo@fleetops.test")).thenReturn(false);
        // Like the persistence adapter: the id is generated when saving
        when(technicianRepository.save(any(Technician.class))).thenAnswer(inv -> {
            Technician toSave = inv.getArgument(0);
            assertNull(toSave.getId(), "The id is generated by the persistence layer");
            toSave.setId(UUID.randomUUID());
            return toSave;
        });

        service.registerTechnician(technician);

        ArgumentCaptor<Technician> saved = ArgumentCaptor.forClass(Technician.class);
        verify(technicianRepository).save(saved.capture());
        assertEquals("Técnico Demo", saved.getValue().getName());
        assertEquals("tecnico.demo@fleetops.test", saved.getValue().getEmail());
        assertEquals("3001234567", saved.getValue().getPhoneNumber());
        assertTrue(saved.getValue().getIsActive());
    }

    @Test
    @DisplayName("Rechaza un email que ya pertenece a otro técnico con 409")
    void shouldRejectDuplicatedEmail() {
        Technician technician = Technician.builder()
                .name("Técnico Demo")
                .email("Tecnico.Demo@fleetops.test")
                .build();
        when(technicianRepository.existsByEmail("tecnico.demo@fleetops.test")).thenReturn(true);

        ResourceConflictException ex = assertThrows(ResourceConflictException.class,
                () -> service.registerTechnician(technician));

        assertEquals("TECHNICIAN_ALREADY_EXISTS", ex.getErrorCode());
        verify(technicianRepository, never()).save(any());
        verify(outboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("Lista los técnicos con el filtro de actividad y la paginación recibidos")
    void shouldListTechnicians() {
        List<Technician> technicians = List.of(Technician.builder().name("Técnico Demo").build());
        when(technicianRepository.findAll(true, 2, 10)).thenReturn(technicians);

        assertEquals(technicians, service.listTechnicians(true, 2, 10));
    }
}
