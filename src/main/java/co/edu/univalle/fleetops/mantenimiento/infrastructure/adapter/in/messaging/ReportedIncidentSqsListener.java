package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging;

import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ProcessReportedIncidentUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging.ReportedIncidentEventParser.ParsedIncidentEvent;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging.dto.IncidentReportedDataDto;
import io.awspring.cloud.sqs.annotation.SqsListener;
import io.awspring.cloud.sqs.listener.SqsHeaders;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@ConditionalOnProperty(name = "spring.cloud.aws.sqs.enabled", havingValue = "true", matchIfMissing = true)
public class ReportedIncidentSqsListener {

    private static final Logger LOG = LoggerFactory.getLogger(ReportedIncidentSqsListener.class);
    private static final String CORRELATION_ID_KEY = "correlationId";
    private static final String MINOR_EVENT_TYPE = "minor_incident_reported_event";
    private static final String MINOR_SEVERITY = "minor";

    private final ReportedIncidentEventParser eventParser;
    private final ProcessReportedIncidentUseCase processReportedIncidentUseCase;
    private final int maxReceiveCount;

    public ReportedIncidentSqsListener(
            ReportedIncidentEventParser eventParser,
            ProcessReportedIncidentUseCase processReportedIncidentUseCase,
            @Value("${aws.messaging.sqs.max-receive-count:3}") int maxReceiveCount) {
        this.eventParser = eventParser;
        this.processReportedIncidentUseCase = processReportedIncidentUseCase;
        this.maxReceiveCount = maxReceiveCount;
    }

    @SqsListener("${aws.messaging.sqs.incident-queue}")
    public void onIncidentReported(
            @Payload String rawPayload,
            @Header(name = SqsHeaders.MessageSystemAttributes.SQS_APPROXIMATE_RECEIVE_COUNT, required = false)
            String approximateReceiveCount,
            @Header(name = "X-Correlation-Id", required = false) String correlationIdHeader,
            @Header(name = "event_type", required = false) String eventTypeHeader) {
        int receiveCount = parseReceiveCount(approximateReceiveCount);
        MDC.put(CORRELATION_ID_KEY, resolveInitialCorrelationId(correlationIdHeader));

        try {
            ParsedIncidentEvent parsedEvent = eventParser.parse(rawPayload);
            if ((correlationIdHeader == null || correlationIdHeader.isBlank()) && parsedEvent.correlationId() != null) {
                MDC.put(CORRELATION_ID_KEY, parsedEvent.correlationId());
            }

            IncidentReportedDataDto data = parsedEvent.data();
            String resolvedEventType = (eventTypeHeader != null && !eventTypeHeader.isBlank())
                    ? eventTypeHeader.trim()
                    : parsedEvent.eventType();

            if (isMinorIncident(resolvedEventType, data.severity())) {
                LOG.info("Incidente menor ignorado para incident_id: {} (event_type={}, severity={})",
                        data.incidentId(), resolvedEventType, data.severity());
                return;
            }

            processReportedIncidentUseCase.processIncident(
                    data.incidentId(),
                    data.vehicleId(),
                    data.description(),
                    data.severity()
            );
        } catch (RuntimeException ex) {
            if (receiveCount >= maxReceiveCount) {
                LOG.error("Fallo al procesar IncidenteReportadoEvent, mensaje enviado a DLQ", ex);
            } else {
                LOG.warn("Error procesando IncidenteReportadoEvent (intento {}/{}): {}",
                        receiveCount, maxReceiveCount, ex.getMessage());
            }
            throw ex;
        } finally {
            MDC.remove(CORRELATION_ID_KEY);
        }
    }

    private boolean isMinorIncident(String eventType, String severity) {
        return MINOR_EVENT_TYPE.equalsIgnoreCase(eventType)
                || MINOR_SEVERITY.equalsIgnoreCase(severity);
    }

    private int parseReceiveCount(String approximateReceiveCount) {
        if (approximateReceiveCount == null || approximateReceiveCount.isBlank()) {
            return 1;
        }
        try {
            return Math.max(1, Integer.parseInt(approximateReceiveCount.trim()));
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    private String resolveInitialCorrelationId(String correlationIdHeader) {
        if (correlationIdHeader != null && !correlationIdHeader.isBlank()) {
            return correlationIdHeader.trim();
        }
        return UUID.randomUUID().toString();
    }
}
