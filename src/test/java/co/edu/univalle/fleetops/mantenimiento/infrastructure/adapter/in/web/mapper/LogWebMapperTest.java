package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.LogType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogWebMapperTest {

    @Test
    @DisplayName("Traduce cada tipo de log del dominio al valor del contrato")
    void shouldMapEveryLogTypeToApiValue() {
        assertEquals("REVISION", LogWebMapper.toApiLogType(LogType.REVISION));
        assertEquals("AVANCE", LogWebMapper.toApiLogType(LogType.PROGRESS));
        assertEquals("NOVEDAD", LogWebMapper.toApiLogType(LogType.INCIDENT_UPDATE));
        assertEquals("ASIGNACION_TECNICO", LogWebMapper.toApiLogType(LogType.TECHNICIAN_ASSIGNMENT));
        assertNull(LogWebMapper.toApiLogType(null));
    }

    @Test
    @DisplayName("Acepta los valores en español e inglés sin importar mayúsculas ni espacios")
    void shouldParseSpanishAndEnglishValues() {
        assertEquals(LogType.REVISION, LogWebMapper.parseLogType(" revision "));
        assertEquals(LogType.PROGRESS, LogWebMapper.parseLogType("progress"));
        assertEquals(LogType.INCIDENT_UPDATE, LogWebMapper.parseLogType("Novedad"));
    }

    @Test
    @DisplayName("Un log sin adjuntos se responde con una lista vacía")
    void shouldMapNullAttachmentsToEmptyList() {
        MaintenanceLog log = MaintenanceLog.builder().logType(LogType.REVISION).attachments(null).build();

        assertTrue(new LogWebMapper().toResponse(log).attachments().isEmpty());
    }
}
