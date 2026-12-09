package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.application.service.TechnicianAssignmentService.Assignment;
import co.edu.univalle.fleetops.mantenimiento.domain.event.TechnicianAssignedEvent;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.ServiceUnavailableException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.OutboxStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.VehicleServiceClientPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@DisplayName("HU-04 ProcessReportedIncidentService Unit Tests")
class ProcessReportedIncidentServiceTest {

    @Mock
    private OrderRepositoryPort orderRepositoryPort;

    @Mock
    private VehicleServiceClientPort vehicleServiceClientPort;

    @Mock
    private OutboxRepositoryPort outboxRepositoryPort;

    @Mock
    private TechnicianAssignmentService assignmentService;

    private ProcessReportedIncidentService service;

    @BeforeEach
    void setUp() {
        service = new ProcessReportedIncidentService(
                orderRepositoryPort,
                vehicleServiceClientPort,
                outboxRepositoryPort,
                assignmentService
        );
    }

    @Test
    @DisplayName("Crea orden correctiva en menos de 500ms y bloquea el vehiculo en EN_MANTENIMIENTO")
    void shouldCreateCorrectiveOrderAndLockVehicle() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        String description = "Impacto frontal con dano en radiador y tren delantero.";

        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false);
        when(orderRepositoryPort.save(any(MaintenanceOrder.class))).thenAnswer(invocation -> {
            MaintenanceOrder order = invocation.getArgument(0);
            order.setId(orderId);
            return order;
        });
        when(vehicleServiceClientPort.updateVehicleStatus(vehicleId, orderId, "EN_MANTENIMIENTO")).thenReturn(true);

        assertTimeout(Duration.ofMillis(500), () ->
                service.processIncident(incidentId, vehicleId, description, "ACCIDENTE_GRAVE")
        );

        ArgumentCaptor<MaintenanceOrder> orderCaptor = ArgumentCaptor.forClass(MaintenanceOrder.class);
        verify(orderRepositoryPort).save(orderCaptor.capture());

        MaintenanceOrder created = orderCaptor.getValue();
        assertEquals(vehicleId, created.getVehicleId());
        assertEquals(incidentId, created.getIncidentId());
        assertEquals(MaintenanceType.CORRECTIVE, created.getMaintenanceType());
        assertEquals(MaintenanceStatus.SCHEDULED_PENDING, created.getStatus());
        assertEquals(MaintenanceOrigin.INCIDENT, created.getOrigin());
        assertEquals(description, created.getDescription());

        verify(vehicleServiceClientPort).updateVehicleStatus(vehicleId, orderId, "EN_MANTENIMIENTO");
        verify(outboxRepositoryPort, never()).save(any());
    }

    @Test
    @DisplayName("Ignora de forma idempotente un incidente_id ya registrado y emite log exacto")
    void shouldIgnoreDuplicateIncidentAndEmitExpectedLog(CapturedOutput output) {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();

        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(true);

        service.processIncident(incidentId, vehicleId, "Golpe lateral", "COLISION_MENOR");

        verify(orderRepositoryPort, never()).save(any());
        verify(vehicleServiceClientPort, never()).updateVehicleStatus(any(), any(), any());
        assertTrue(output.getOut().contains("Evento duplicado ignorado para incidente_id: " + incidentId));
    }

    @Test
    @DisplayName("Maneja condicion de carrera en BD por indice unico uq_corrective_incident_order")
    void shouldHandleConcurrentDuplicateGracefully(CapturedOutput output) {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();

        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false, true);
        when(orderRepositoryPort.save(any(MaintenanceOrder.class)))
                .thenThrow(new DataIntegrityViolationException("uq_corrective_incident_order"));

        service.processIncident(incidentId, vehicleId, "Falla de frenos", "FALLA_MECANICA");

        verify(vehicleServiceClientPort, never()).updateVehicleStatus(any(), any(), any());
        assertTrue(output.getOut().contains("Evento duplicado ignorado para incidente_id: " + incidentId));
    }

    @Test
    @DisplayName("Propaga excepcion de integridad si no corresponde a incidente duplicado")
    void shouldRethrowNonDuplicateIntegrityViolation() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();

        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false, false);
        when(orderRepositoryPort.save(any(MaintenanceOrder.class)))
                .thenThrow(new DataIntegrityViolationException("unexpected_constraint"));

        assertThrows(DataIntegrityViolationException.class, () ->
                service.processIncident(incidentId, vehicleId, "Dano motor", "FALLA_MECANICA")
        );
    }

    @Test
    @DisplayName("Propaga error tecnico de base de datos para permitir reintentos SQS")
    void shouldPropagateDatabaseOutageException() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();

        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false);
        when(orderRepositoryPort.save(any(MaintenanceOrder.class)))
                .thenThrow(new DataAccessResourceFailureException("Connection refused"));

        assertThrows(DataAccessResourceFailureException.class, () ->
                service.processIncident(incidentId, vehicleId, "Dano motor", "FALLA_MECANICA")
        );
    }

    @Test
    @DisplayName("Conserva la orden y encola tarea VEHICLE_CALL en Outbox si falla bloqueo HTTP del vehiculo")
    void shouldPreserveOrderAndEnqueueOutboxWhenVehicleClientReturnsFalse() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false);
        when(orderRepositoryPort.save(any(MaintenanceOrder.class))).thenAnswer(invocation -> {
            MaintenanceOrder order = invocation.getArgument(0);
            order.setId(orderId);
            return order;
        });
        when(vehicleServiceClientPort.updateVehicleStatus(vehicleId, orderId, "EN_MANTENIMIENTO")).thenReturn(false);

        service.processIncident(incidentId, vehicleId, null, "FALLA_ELECTRICA");

        ArgumentCaptor<OutboxMessage> outboxCaptor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepositoryPort).save(outboxCaptor.capture());

        OutboxMessage outbox = outboxCaptor.getValue();
        assertEquals(orderId, outbox.getAggregateId());
        assertEquals("MAINTENANCE_ORDER", outbox.getAggregateType());
        assertEquals("VEHICLE_CALL", outbox.getEventType());
        assertEquals("/vehicles/" + vehicleId + "/status", outbox.getDestination());
        assertEquals("{\"status\":\"IN_MAINTENANCE\",\"maintenance_id\":\"" + orderId + "\"}", outbox.getPayload());
        assertEquals(OutboxStatus.PENDING, outbox.getStatus());
    }

    @Test
    @DisplayName("No revierte la orden si el cliente de vehiculos lanza excepcion inesperada ni si falla Outbox")
    void shouldNotFailOrderCreationWhenVehicleClientAndOutboxThrow() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false);
        when(orderRepositoryPort.save(any(MaintenanceOrder.class))).thenAnswer(invocation -> {
            MaintenanceOrder order = invocation.getArgument(0);
            order.setId(orderId);
            return order;
        });
        when(vehicleServiceClientPort.updateVehicleStatus(vehicleId, orderId, "EN_MANTENIMIENTO"))
                .thenThrow(new RuntimeException("Timeout hacia MS Vehiculos"));
        when(outboxRepositoryPort.save(any(OutboxMessage.class)))
                .thenThrow(new RuntimeException("Outbox write error"));

        service.processIncident(incidentId, vehicleId, "   ", null);

        verify(orderRepositoryPort).save(any(MaintenanceOrder.class));
        verify(outboxRepositoryPort).save(any(OutboxMessage.class));
    }

    @Test
    @DisplayName("Rechaza eventos sin incidente_id o sin vehiculo_id")
    void shouldValidateRequiredIdentifiers() {
        UUID validId = UUID.randomUUID();

        BusinessRuleException missingIncident = assertThrows(BusinessRuleException.class, () ->
                service.processIncident(null, validId, "Detalle", "CHOQUE")
        );
        assertEquals("MISSING_INCIDENT_ID", missingIncident.getErrorCode());

        BusinessRuleException missingVehicle = assertThrows(BusinessRuleException.class, () ->
                service.processIncident(validId, null, "Detalle", "CHOQUE")
        );
        assertEquals("MISSING_VEHICLE_ID", missingVehicle.getErrorCode());
    }

    @Test
    @DisplayName("Guarda en la orden correctiva la placa que devuelve el servicio de vehículos")
    void shouldStoreVehiclePlateOnCorrectiveOrder() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false);
        when(vehicleServiceClientPort.getVehicleById(vehicleId)).thenReturn(Optional.of(
                new VehicleServiceClientPort.VehicleSummary(vehicleId, 50000, "ACTIVE", null, "JKL321")));
        when(orderRepositoryPort.save(any(MaintenanceOrder.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(vehicleServiceClientPort.updateVehicleStatus(any(), any(), any())).thenReturn(true);

        service.processIncident(incidentId, vehicleId, "Falla en el sistema de frenos", "FALLA_MECANICA");

        ArgumentCaptor<MaintenanceOrder> orderCaptor = ArgumentCaptor.forClass(MaintenanceOrder.class);
        verify(orderRepositoryPort).save(orderCaptor.capture());
        assertEquals("JKL321", orderCaptor.getValue().getVehiclePlate());
    }

    @Test
    @DisplayName("Crea la orden correctiva sin placa si el servicio de vehículos no responde")
    void shouldCreateCorrectiveOrderWithoutPlateWhenVehiclesIsUnavailable() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false);
        when(vehicleServiceClientPort.getVehicleById(vehicleId))
                .thenThrow(new ServiceUnavailableException("VEHICLE_SERVICE_UNAVAILABLE", "caído"));
        when(orderRepositoryPort.save(any(MaintenanceOrder.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(vehicleServiceClientPort.updateVehicleStatus(any(), any(), any())).thenReturn(true);

        service.processIncident(incidentId, vehicleId, "Falla en el sistema de frenos", "FALLA_MECANICA");

        ArgumentCaptor<MaintenanceOrder> orderCaptor = ArgumentCaptor.forClass(MaintenanceOrder.class);
        verify(orderRepositoryPort).save(orderCaptor.capture());
        assertNull(orderCaptor.getValue().getVehiclePlate());
    }

    @Test
    @DisplayName("Assigns the corrective order to a technician automatically and stores the event")
    void shouldAssignTechnicianAutomaticallyToCorrectiveOrder() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        Technician technician = Technician.builder().id(UUID.randomUUID()).isActive(true).build();
        Assignment assignment = new Assignment(technician, TechnicianAssignedEvent.AUTOMATIC);
        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false);
        when(orderRepositoryPort.save(any(MaintenanceOrder.class))).thenAnswer(invocation -> {
            MaintenanceOrder order = invocation.getArgument(0);
            order.setId(UUID.randomUUID());
            return order;
        });
        when(vehicleServiceClientPort.updateVehicleStatus(any(), any(), any())).thenReturn(true);
        when(assignmentService.assignOnCreation(any())).thenAnswer(inv -> {
            inv.getArgument(0, MaintenanceOrder.class).setTechnicianId(technician.getId());
            return Optional.of(assignment);
        });

        service.processIncident(incidentId, vehicleId, "Falla de frenos", "MECANICA");

        ArgumentCaptor<MaintenanceOrder> captor = ArgumentCaptor.forClass(MaintenanceOrder.class);
        verify(orderRepositoryPort).save(captor.capture());
        assertEquals(technician.getId(), captor.getValue().getTechnicianId());
        verify(assignmentService).storeAssignedEvent(captor.getValue(), assignment, null);
    }

    @Test
    @DisplayName("A failure storing the assigned event does not undo the order nor skip the vehicle lock")
    void shouldKeepOrderWhenAssignedEventCannotBeStored() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        Assignment assignment = new Assignment(Technician.builder().id(UUID.randomUUID()).build(),
                TechnicianAssignedEvent.AUTOMATIC);
        when(orderRepositoryPort.existsByIncidentId(incidentId)).thenReturn(false);
        when(orderRepositoryPort.save(any(MaintenanceOrder.class))).thenAnswer(invocation -> {
            MaintenanceOrder order = invocation.getArgument(0);
            order.setId(UUID.randomUUID());
            return order;
        });
        when(vehicleServiceClientPort.updateVehicleStatus(any(), any(), any())).thenReturn(true);
        when(assignmentService.assignOnCreation(any())).thenReturn(Optional.of(assignment));
        doThrow(new IllegalStateException("outbox down")).when(assignmentService).storeAssignedEvent(any(), any(), any());

        service.processIncident(incidentId, vehicleId, "Falla de frenos", "MECANICA");

        verify(vehicleServiceClientPort).updateVehicleStatus(eq(vehicleId), any(), any());
    }
}
