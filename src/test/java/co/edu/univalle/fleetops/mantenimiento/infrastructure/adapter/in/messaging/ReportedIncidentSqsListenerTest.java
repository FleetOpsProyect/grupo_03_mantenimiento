package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ProcessReportedIncidentUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging.ReportedIncidentEventParser.ParsedIncidentEvent;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging.dto.IncidentReportedDataDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@DisplayName("HU-04 ReportedIncidentSqsListener & Parser Unit Tests")
class ReportedIncidentSqsListenerTest {

    @Mock
    private ProcessReportedIncidentUseCase processReportedIncidentUseCase;

    private ReportedIncidentEventParser parser;
    private ReportedIncidentSqsListener listener;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        parser = new ReportedIncidentEventParser(objectMapper);
        listener = new ReportedIncidentSqsListener(parser, processReportedIncidentUseCase, 3);
    }

    @Test
    @DisplayName("Procesa evento oficial severe_incident_reported_event de G5 (raw message delivery)")
    void shouldConsumeOfficialSevereIncidentEvent() {
        UUID incidentId = UUID.fromString("3f6c2a9e-1b7d-4c8e-9f0a-2d4e6f8a0b1c");
        UUID assignmentId = UUID.fromString("0b9e5d2a-7c41-4f3e-8a6d-1e2f3a4b5c6d");
        UUID vehicleId = UUID.fromString("01960000-0000-7000-8000-000000000001");
        UUID driverId = UUID.fromString("3f2b8c1e-9a4d-4e6b-8c2f-1d5e7a9b0c34");

        String severeEventJson = """
                {
                  "event_id": "8f14e45f-ceea-4f2a-9b1e-6a5c2d3b4e10",
                  "event_type": "severe_incident_reported_event",
                  "occurred_at": "2026-10-27T09:30:02-05:00",
                  "source": "incident",
                  "correlation_id": "6f1c2b7e-3d4a-4b5c-9d6e-7f8a9b0c1d2e",
                  "data": {
                    "incident_id": "3f6c2a9e-1b7d-4c8e-9f0a-2d4e6f8a0b1c",
                    "assignment_id": "0b9e5d2a-7c41-4f3e-8a6d-1e2f3a4b5c6d",
                    "vehicle_id": "01960000-0000-7000-8000-000000000001",
                    "driver_id": "3f2b8c1e-9a4d-4e6b-8c2f-1d5e7a9b0c34",
                    "severity": "severe",
                    "description": "Falla del motor en el km 45 de la Autopista Sur",
                    "reported_at": "2026-10-27T09:29:55-05:00"
                  }
                }
                """;

        ParsedIncidentEvent parsed = parser.parse(severeEventJson);
        IncidentReportedDataDto dto = parsed.data();
        assertEquals("8f14e45f-ceea-4f2a-9b1e-6a5c2d3b4e10", parsed.eventId());
        assertEquals("severe_incident_reported_event", parsed.eventType());
        assertEquals("6f1c2b7e-3d4a-4b5c-9d6e-7f8a9b0c1d2e", parsed.correlationId());
        assertEquals(incidentId, dto.incidentId());
        assertEquals(assignmentId, dto.assignmentId());
        assertEquals(vehicleId, dto.vehicleId());
        assertEquals(driverId, dto.driverId());
        assertEquals("severe", dto.severity());
        assertNotNull(dto.reportedAt());

        listener.onIncidentReported(severeEventJson, "1", null, "severe_incident_reported_event");

        verify(processReportedIncidentUseCase).processIncident(
                incidentId,
                vehicleId,
                "Falla del motor en el km 45 de la Autopista Sur",
                "severe"
        );
        assertNull(MDC.get("correlationId"));
    }

    @Test
    @DisplayName("Ignora minor_incident_reported_event sin crear orden correctiva y hace ACK")
    void shouldIgnoreMinorIncidentEvent(CapturedOutput output) {
        String minorEventJson = """
                {
                  "event_id": "5c2e8a1f-4b3d-4e6f-9a0b-1c2d3e4f5a6b",
                  "event_type": "minor_incident_reported_event",
                  "occurred_at": "2026-10-27T11:05:12-05:00",
                  "source": "incident",
                  "correlation_id": "9d8c7b6a-5f4e-4d3c-8b2a-1f0e9d8c7b6a",
                  "data": {
                    "incident_id": "7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d",
                    "assignment_id": "0b9e5d2a-7c41-4f3e-8a6d-1e2f3a4b5c6d",
                    "vehicle_id": "01960000-0000-7000-8000-000000000001",
                    "driver_id": "3f2b8c1e-9a4d-4e6b-8c2f-1d5e7a9b0c34",
                    "severity": "minor",
                    "description": "Fisura menor en el parabrisas por gravilla en el km 78",
                    "reported_at": "2026-10-27T11:05:10-05:00"
                  }
                }
                """;

        listener.onIncidentReported(minorEventJson, "1", null, "minor_incident_reported_event");

        verify(processReportedIncidentUseCase, never()).processIncident(any(), any(), any(), any());
        assertTrue(output.getOut().contains("Incidente menor ignorado para incident_id: 7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d"));
        assertNull(MDC.get("correlationId"));
    }

    @Test
    @DisplayName("Mantiene compatibilidad con formato CloudEvents v1.0 en espanol")
    void shouldConsumeLegacySpanishCloudEventPayload() {
        UUID incidentId = UUID.fromString("4b6c92d0-7a3e-4d5e-9f33-1b9f67a21a01");
        UUID vehicleId = UUID.fromString("018f3a5e-b9cd-7621-aa01-44bb55cc66dd");

        String cloudEventJson = """
                {
                  "specversion": "1.0",
                  "id": "evt-inc-8a9d1e34-5f67-4890",
                  "type": "com.fleetops.incidentes.reportado",
                  "source": "/servicios/ms-incidentes",
                  "time": "2026-10-18T16:30:00Z",
                  "datacontenttype": "application/json",
                  "data": {
                    "incidente_id": "4b6c92d0-7a3e-4d5e-9f33-1b9f67a21a01",
                    "asignacion_id": "993a4bc1-12ef-4d92-bb82-cc4499110022",
                    "vehiculo_id": "018f3a5e-b9cd-7621-aa01-44bb55cc66dd",
                    "conductor_id": "550e8400-e29b-41d4-a716-446655440000",
                    "tipo_incidente": "ACCIDENTE_GRAVE",
                    "descripcion": "Impacto frontal con dano en radiador y tren delantero.",
                    "fecha_reporte": "2026-10-18T16:29:45Z",
                    "requiere_asistencia": true
                  }
                }
                """;

        ParsedIncidentEvent parsed = parser.parse(cloudEventJson);
        assertTrue(parsed.data().requiresAssistance());

        listener.onIncidentReported(cloudEventJson, "1", null, null);

        verify(processReportedIncidentUseCase).processIncident(
                incidentId,
                vehicleId,
                "Impacto frontal con dano en radiador y tren delantero.",
                "ACCIDENTE_GRAVE"
        );
        assertNull(MDC.get("correlationId"));
    }

    @Test
    @DisplayName("Desempaqueta automaticamente el envelope Notification de AWS SNS hacia SQS")
    void shouldUnwrapSnsNotificationEnvelope() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();

        String innerEvent = "{\\\"event_id\\\":\\\"evt-1\\\",\\\"event_type\\\":\\\"severe_incident_reported_event\\\","
                + "\\\"data\\\":{\\\"incident_id\\\":\\\"" + incidentId + "\\\","
                + "\\\"vehicle_id\\\":\\\"" + vehicleId + "\\\","
                + "\\\"severity\\\":\\\"severe\\\","
                + "\\\"description\\\":\\\"Falla en caja de cambios\\\"}}";

        String snsEnvelope = """
                {
                  "Type": "Notification",
                  "MessageId": "sns-msg-001",
                  "TopicArn": "arn:aws:sns:us-east-2:123456789012:fleetops_incident_events",
                  "Message": "%s"
                }
                """.formatted(innerEvent);

        listener.onIncidentReported(snsEnvelope, "1", "corr-123", null);

        verify(processReportedIncidentUseCase).processIncident(
                incidentId,
                vehicleId,
                "Falla en caja de cambios",
                "severe"
        );
        assertNull(MDC.get("correlationId"));
    }

    @Test
    @DisplayName("Soporta payload plano sin envoltorio")
    void shouldParseFlatPayload() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();

        String flatJson = """
                {
                  "incident_id": "%s",
                  "vehicle_id": "%s",
                  "description": "Rotura de parabrisas"
                }
                """.formatted(incidentId, vehicleId);

        listener.onIncidentReported(flatJson, null, null, null);

        verify(processReportedIncidentUseCase).processIncident(
                incidentId,
                vehicleId,
                "Rotura de parabrisas",
                null
        );
    }

    @Test
    @DisplayName("Reintenta en intentos 1 y 2 y al 3er fallo registra log exacto de envio a DLQ")
    void shouldRetryUpToThreeTimesAndLogDlqMessageOnExhaustion(CapturedOutput output) {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        String payload = """
                {
                  "incident_id": "%s",
                  "vehicle_id": "%s",
                  "severity": "severe",
                  "description": "Falla electrica"
                }
                """.formatted(incidentId, vehicleId);

        doThrow(new DataAccessResourceFailureException("DB down"))
                .when(processReportedIncidentUseCase)
                .processIncident(any(), any(), any(), any());

        assertThrows(DataAccessResourceFailureException.class, () ->
                listener.onIncidentReported(payload, "1", null, null)
        );
        assertTrue(output.getOut().contains("intento 1/3"));

        assertThrows(DataAccessResourceFailureException.class, () ->
                listener.onIncidentReported(payload, "2", null, null)
        );
        assertTrue(output.getOut().contains("intento 2/3"));

        assertThrows(DataAccessResourceFailureException.class, () ->
                listener.onIncidentReported(payload, "3", null, null)
        );
        assertTrue(output.getOut().contains("Fallo al procesar IncidenteReportadoEvent, mensaje enviado a DLQ"));
    }

    @Test
    @DisplayName("Lanza BusinessRuleException ante JSON vacio o corrupto")
    void shouldRejectInvalidJsonPayload() {
        assertThrows(BusinessRuleException.class, () ->
                listener.onIncidentReported("   ", "invalid-number", null, null)
        );
        assertThrows(BusinessRuleException.class, () ->
                listener.onIncidentReported("{malformed-json", "1", null, null)
        );
    }
}
