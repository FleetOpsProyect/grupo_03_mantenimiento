package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.messaging.dto.IncidentReportedDataDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class ReportedIncidentEventParser {

    public record ParsedIncidentEvent(
            String eventId,
            IncidentReportedDataDto data
    ) {
    }

    private final ObjectMapper objectMapper;

    public ReportedIncidentEventParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedIncidentEvent parse(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            throw new BusinessRuleException("INVALID_EVENT_PAYLOAD", "El payload de IncidenteReportadoEvent esta vacio");
        }

        try {
            JsonNode rootNode = objectMapper.readTree(rawPayload);
            String snsMessageId = textOrNull(rootNode, "MessageId");

            // Si llega envuelto en una notificacion estandar de AWS SNS (sin Raw Message Delivery)
            if (isSnsNotificationEnvelope(rootNode)) {
                rootNode = objectMapper.readTree(rootNode.get("Message").asText());
            }

            String eventId = textOrNull(rootNode, "id");
            if (eventId == null) {
                eventId = snsMessageId;
            }

            // Si viene en estructura CloudEvents v1.0 (campo "data")
            JsonNode dataNode = rootNode.hasNonNull("data") && rootNode.get("data").isObject()
                    ? rootNode.get("data")
                    : rootNode;

            IncidentReportedDataDto dto = objectMapper.treeToValue(dataNode, IncidentReportedDataDto.class);
            if (dto == null) {
                throw new BusinessRuleException("INVALID_EVENT_PAYLOAD", "No fue posible extraer los datos del incidente");
            }

            return new ParsedIncidentEvent(eventId, dto);
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException("INVALID_EVENT_JSON",
                    "Formato JSON invalido en IncidenteReportadoEvent: " + ex.getOriginalMessage());
        }
    }

    private boolean isSnsNotificationEnvelope(JsonNode node) {
        return node.hasNonNull("Type")
                && "Notification".equalsIgnoreCase(node.get("Type").asText())
                && node.hasNonNull("Message")
                && node.get("Message").isTextual();
    }

    private String textOrNull(JsonNode node, String fieldName) {
        JsonNode child = node.get(fieldName);
        if (child != null && !child.isNull() && child.isTextual() && !child.asText().isBlank()) {
            return child.asText();
        }
        return null;
    }
}
