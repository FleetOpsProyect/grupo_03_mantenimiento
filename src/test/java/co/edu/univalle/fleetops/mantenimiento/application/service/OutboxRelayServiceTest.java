package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.OutboxStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort.OutboundEvent;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.VehicleServiceClientPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayServiceTest {

    @Mock
    private OutboxRepositoryPort outboxRepository;
    @Mock
    private EventPublisherPort eventPublisher;
    @Mock
    private VehicleServiceClientPort vehicleClient;

    private OutboxRelayService relay() {
        return new OutboxRelayService(outboxRepository, eventPublisher, vehicleClient, 50);
    }

    private static OutboxMessage vehicleCallRow(UUID id, UUID orderId, UUID vehicleId) {
        return OutboxMessage.builder()
                .id(id)
                .aggregateId(orderId)
                .eventType("VEHICLE_CALL")
                .destination("/vehicles/" + vehicleId + "/status")
                .routingKey("/vehicles/" + vehicleId + "/status")
                .payload("{\"status\":\"IN_MAINTENANCE\",\"maintenance_id\":\"" + orderId + "\"}")
                .status(OutboxStatus.PENDING)
                .retryCount(0)
                .build();
    }

    @Test
    @DisplayName("VEHICLE_CALL se reintenta como PUT a MS Vehiculos y no se publica en SNS")
    void shouldRetryVehicleLockOverHttp() {
        UUID id = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        when(outboxRepository.findPendingMessages(50)).thenReturn(List.of(vehicleCallRow(id, orderId, vehicleId)));
        when(vehicleClient.updateVehicleStatus(vehicleId, orderId, "IN_MAINTENANCE")).thenReturn(true);

        relay().publishPendingMessages();

        verify(vehicleClient).updateVehicleStatus(vehicleId, orderId, "IN_MAINTENANCE");
        verifyNoInteractions(eventPublisher);
        verify(outboxRepository).markAsSent(id);
        verify(outboxRepository, never()).markAsFailed(any(), any());
    }

    @Test
    @DisplayName("VEHICLE_CALL sin confirmacion de MS Vehiculos queda para reintento")
    void shouldMarkVehicleLockFailedWhenVehiclesRejects() {
        UUID id = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        when(outboxRepository.findPendingMessages(50)).thenReturn(List.of(vehicleCallRow(id, orderId, vehicleId)));
        when(vehicleClient.updateVehicleStatus(vehicleId, orderId, "IN_MAINTENANCE")).thenReturn(false);

        relay().publishPendingMessages();

        verify(outboxRepository).markAsFailed(argThat(failed -> failed.equals(id)), any());
        verify(outboxRepository, never()).markAsSent(any());
        verifyNoInteractions(eventPublisher);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "no-es-json", "{}", "{\"status\":5}", "{\"status\":\"  \"}"})
    @DisplayName("VEHICLE_CALL sin un status valido en el payload bloquea el vehiculo con IN_MAINTENANCE")
    void shouldDefaultVehicleStatusWhenPayloadHasNoValidStatus(String payload) {
        UUID id = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        OutboxMessage row = vehicleCallRow(id, orderId, vehicleId);
        row.setPayload(payload);
        when(outboxRepository.findPendingMessages(50)).thenReturn(List.of(row));
        when(vehicleClient.updateVehicleStatus(vehicleId, orderId, "IN_MAINTENANCE")).thenReturn(true);

        relay().publishPendingMessages();

        verify(vehicleClient).updateVehicleStatus(vehicleId, orderId, "IN_MAINTENANCE");
        verify(outboxRepository).markAsSent(id);
    }

    @Test
    @DisplayName("VEHICLE_CALL usa el status que trae el payload")
    void shouldUseVehicleStatusFromPayload() {
        UUID id = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        OutboxMessage row = vehicleCallRow(id, orderId, vehicleId);
        row.setPayload("{\"status\":\"ACTIVE\",\"maintenance_id\":\"" + orderId + "\"}");
        when(outboxRepository.findPendingMessages(50)).thenReturn(List.of(row));
        when(vehicleClient.updateVehicleStatus(vehicleId, orderId, "ACTIVE")).thenReturn(true);

        relay().publishPendingMessages();

        verify(vehicleClient).updateVehicleStatus(vehicleId, orderId, "ACTIVE");
        verify(outboxRepository).markAsSent(id);
    }

    @Test
    @DisplayName("VEHICLE_CALL sin destino se marca fallido sin llamar a MS Vehiculos")
    void shouldFailVehicleLockWithoutDestination() {
        UUID id = UUID.randomUUID();
        OutboxMessage row = vehicleCallRow(id, UUID.randomUUID(), UUID.randomUUID());
        row.setDestination(null);
        when(outboxRepository.findPendingMessages(50)).thenReturn(List.of(row));

        relay().publishPendingMessages();

        verify(outboxRepository).markAsFailed(argThat(failed -> failed.equals(id)), any());
        verifyNoInteractions(vehicleClient, eventPublisher);
    }

    @Test
    @DisplayName("VEHICLE_CALL con un destino invalido se marca fallido sin llamar a MS Vehiculos")
    void shouldFailVehicleLockWithInvalidDestination() {
        UUID id = UUID.randomUUID();
        OutboxMessage row = vehicleCallRow(id, UUID.randomUUID(), UUID.randomUUID());
        row.setDestination("mantenimiento.finalizado");
        when(outboxRepository.findPendingMessages(50)).thenReturn(List.of(row));

        relay().publishPendingMessages();

        verify(outboxRepository).markAsFailed(argThat(failed -> failed.equals(id)), any());
        verifyNoInteractions(vehicleClient, eventPublisher);
    }

    private static OutboxMessage completedEventRow(UUID id, String payload) {
        return OutboxMessage.builder()
                .id(id)
                .aggregateId(UUID.randomUUID())
                .eventType("maintenance_completed_event")
                .destination("mantenimiento.finalizado")
                .routingKey("mantenimiento.finalizado")
                .payload(payload)
                .messageGroupId("vehicle-1")
                .deduplicationId(id.toString())
                .status(OutboxStatus.PENDING)
                .retryCount(0)
                .build();
    }

    @Test
    @DisplayName("Publica cada mensaje pendiente y lo marca SENT")
    void shouldPublishAndMarkAsSent() {
        UUID id = UUID.randomUUID();
        when(outboxRepository.findPendingMessages(50)).thenReturn(List.of(completedEventRow(id, "{\"a\":1}")));

        relay().publishPendingMessages();

        ArgumentCaptor<OutboundEvent> captor = ArgumentCaptor.forClass(OutboundEvent.class);
        verify(eventPublisher).publish(captor.capture());
        OutboundEvent sent = captor.getValue();
        assertThat(sent.destination()).isNull();
        assertThat(sent.subject()).isEqualTo("mantenimiento.finalizado");
        assertThat(sent.payloadJson()).isEqualTo("{\"a\":1}");
        assertThat(sent.groupId()).isEqualTo("vehicle-1");
        assertThat(sent.deduplicationId()).isEqualTo(id.toString());
        assertThat(sent.attributes()).containsEntry("event_type", "maintenance_completed_event");
        verify(outboxRepository).markAsSent(id);
        verify(outboxRepository, never()).markAsFailed(any(), any());
    }

    @Test
    @DisplayName("Un fallo marca el mensaje para reintento y sigue con el resto del lote")
    void shouldMarkFailedAndContinue() {
        UUID failing = UUID.randomUUID();
        UUID ok = UUID.randomUUID();
        when(outboxRepository.findPendingMessages(50))
                .thenReturn(List.of(completedEventRow(failing, "{}"), completedEventRow(ok, "{}")));
        doThrow(new IllegalStateException("SNS caído"))
                .when(eventPublisher).publish(argThat((OutboundEvent e) -> e.deduplicationId().equals(failing.toString())));

        relay().publishPendingMessages();

        verify(outboxRepository).markAsFailed(failing, "SNS caído");
        verify(outboxRepository, never()).markAsSent(failing);
        verify(outboxRepository).markAsSent(ok);
    }

    @Test
    @DisplayName("Sin mensajes pendientes no publica nada")
    void shouldDoNothingWhenThereIsNothingPending() {
        when(outboxRepository.findPendingMessages(50)).thenReturn(List.of());

        relay().publishPendingMessages();

        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("Las filas antiguas usan el topic por defecto y su propio id para FIFO")
    void shouldMapLegacyRowsWithFallbacks() {
        UUID id = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();
        OutboxMessage legacy = OutboxMessage.builder()
                .id(id)
                .aggregateId(aggregateId)
                .eventType("com.fleetops.mantenimiento.preventivo.requerido")
                .destination("mantenimiento.preventivo.requerido")
                .payload("{}")
                .build();

        OutboundEvent event = OutboxRelayService.toOutboundEvent(legacy);

        assertThat(event.destination()).isNull();
        assertThat(event.subject()).isEqualTo("mantenimiento.preventivo.requerido");
        assertThat(event.groupId()).isEqualTo(aggregateId.toString());
        assertThat(event.deduplicationId()).isEqualTo(id.toString());
    }

    @Test
    @DisplayName("Un destino que es un ARN de SNS se respeta")
    void shouldKeepExplicitTopicArn() {
        UUID id = UUID.randomUUID();
        OutboxMessage row = OutboxMessage.builder()
                .id(id)
                .destination("arn:aws:sns:us-east-2:000000000000:other.fifo")
                .routingKey("subject")
                .payload("{}")
                .build();

        OutboundEvent event = OutboxRelayService.toOutboundEvent(row);

        assertThat(event.destination()).isEqualTo("arn:aws:sns:us-east-2:000000000000:other.fifo");
        assertThat(event.groupId()).isEqualTo(id.toString());
        assertThat(event.attributes()).isEmpty();
        verify(outboxRepository, never()).markAsSent(id);
    }
}