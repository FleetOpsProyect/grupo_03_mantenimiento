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
    @DisplayName("Procesa correctamente un mensaje CloudEvents v1.0 directo desde SQS (Raw Message Delivery)")
    void shouldConsumeCloudEventPayload() {
        UUID incidentId = UUID.fromString("4b6c92d0-7a3e-4d5e-9f33-1b9f67a21a01");
        UUID assignmentId = UUID.fromString("993a4bc1-12ef-4d92-bb82-cc4499110022");
        UUID vehicleId = UUID.fromString("018f3a5e-b9cd-7621-aa01-44bb55cc66dd");
        UUID driverId = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");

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
        IncidentReportedDataDto dto = parsed.data();
        assertEquals("evt-inc-8a9d1e34-5f67-4890", parsed.eventId());
        assertEquals(incidentId, dto.incidentId());
        assertEquals(assignmentId, dto.assignmentId());
        assertEquals(vehicleId, dto.vehicleId());
        assertEquals(driverId, dto.driverId());
        assertNotNull(dto.reportedAt());
        assertTrue(dto.requiresAssistance());

        listener.onIncidentReported(cloudEventJson, "1", null);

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

        String innerCloudEvent = "{\\\"specversion\\\":\\\"1.0\\\",\\\"id\\\":\\\"evt-1\\\","
                + "\\\"data\\\":{\\\"incidente_id\\\":\\\"" + incidentId + "\\\","
                + "\\\"vehiculo_id\\\":\\\"" + vehicleId + "\\\","
                + "\\\"tipo_incidente\\\":\\\"FALLA_MECANICA\\\","
                + "\\\"descripcion\\\":\\\"Falla en caja de cambios\\\"}}";

        String snsEnvelope = """
                {
                  "Type": "Notification",
                  "MessageId": "sns-msg-001",
                  "TopicArn": "arn:aws:sns:us-east-1:123456789012:fleetops-incidentes",
                  "Message": "%s"
                }
                """.formatted(innerCloudEvent);

        listener.onIncidentReported(snsEnvelope, "1", "corr-123");

        verify(processReportedIncidentUseCase).processIncident(
                incidentId,
                vehicleId,
                "Falla en caja de cambios",
                "FALLA_MECANICA"
        );
        assertNull(MDC.get("correlationId"));
    }

    @Test
    @DisplayName("Soporta payload plano sin envoltorio CloudEvents")
    void shouldParseFlatPayload() {
        UUID incidentId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();

        String flatJson = """
                {
                  "incidente_id": "%s",
                  "vehiculo_id": "%s",
                  "descripcion": "Rotura de parabrisas"
                }
                """.formatted(incidentId, vehicleId);

        listener.onIncidentReported(flatJson, null, null);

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
                  "incidente_id": "%s",
                  "vehiculo_id": "%s",
                  "descripcion": "Falla electrica"
                }
                """.formatted(incidentId, vehicleId);

        doThrow(new DataAccessResourceFailureException("DB down"))
                .when(processReportedIncidentUseCase)
                .processIncident(any(), any(), any(), any());

        assertThrows(DataAccessResourceFailureException.class, () ->
                listener.onIncidentReported(payload, "1", null)
        );
        assertTrue(output.getOut().contains("intento 1/3"));

        assertThrows(DataAccessResourceFailureException.class, () ->
                listener.onIncidentReported(payload, "2", null)
        );
        assertTrue(output.getOut().contains("intento 2/3"));

        assertThrows(DataAccessResourceFailureException.class, () ->
                listener.onIncidentReported(payload, "3", null)
        );
        assertTrue(output.getOut().contains("Fallo al procesar IncidenteReportadoEvent, mensaje enviado a DLQ"));
    }

    @Test
    @DisplayName("Lanza BusinessRuleException ante JSON vacio o corrupto")
    void shouldRejectInvalidJsonPayload() {
        assertThrows(BusinessRuleException.class, () ->
                listener.onIncidentReported("   ", "invalid-number", null)
        );
        assertThrows(BusinessRuleException.class, () ->
                listener.onIncidentReported("{malformed-json", "1", null)
        );
    }
}
