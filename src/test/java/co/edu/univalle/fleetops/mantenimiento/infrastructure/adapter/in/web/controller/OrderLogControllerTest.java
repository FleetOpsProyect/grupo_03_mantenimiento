package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLogAttachment;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.LogType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase.RegisterProgressCommand;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.LogWebMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Capa web de HU-09: validación, contrato JSON y códigos HTTP. El caso de uso es un mock. */
@WebMvcTest(OrderLogController.class)
@Import({LogWebMapper.class, SecurityConfig.class})
@WithMockUser(roles = {"FLEET_ADMIN", "MAINTENANCE_TECHNICIAN"})
class OrderLogControllerTest {

    private static final String VALID_BODY = """
            {"log_type":"AVANCE","notes":"Se cambiaron las pastillas de freno","cost_delta":120.50,
             "attachments":[{"file_url":"https://files.fleetops/foto.jpg","file_name":"foto.jpg",
                             "mime_type":"image/jpeg","file_size_bytes":2048}]}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegisterProgressUseCase registerProgressUseCase;

    private ResultActions postLog(Object orderId, String body) throws Exception {
        return mockMvc.perform(post("/maintenance/{id}/logs", orderId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    /** Simula el caso de uso: devuelve el log como lo dejaría la persistencia. */
    private void givenUseCaseEchoesLog() {
        when(registerProgressUseCase.registerProgress(any())).thenAnswer(inv -> {
            RegisterProgressCommand cmd = inv.getArgument(0);
            List<MaintenanceLogAttachment> attachments = cmd.attachments().stream()
                    .peek(a -> {
                        a.setId(UUID.randomUUID());
                        a.setCreatedAt(LocalDateTime.now());
                    })
                    .toList();
            return MaintenanceLog.builder()
                    .id(UUID.randomUUID())
                    .orderId(cmd.orderId())
                    .logType(cmd.logType())
                    .notes(cmd.notes())
                    .costDelta(cmd.costDelta())
                    .authorType("TECHNICIAN")
                    .authorId("tec-1")
                    .authorName("Ana Técnica")
                    .registeredAt(LocalDateTime.now())
                    .attachments(attachments)
                    .build();
        });
    }

    @Test
    @DisplayName("201: registra el avance y responde en snake_case con el log_type del contrato")
    void shouldRegisterLog() throws Exception {
        UUID orderId = UUID.randomUUID();
        givenUseCaseEchoesLog();

        postLog(orderId, VALID_BODY)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.order_id").value(orderId.toString()))
                .andExpect(jsonPath("$.log_type").value("AVANCE"))
                .andExpect(jsonPath("$.notes").value("Se cambiaron las pastillas de freno"))
                .andExpect(jsonPath("$.cost_delta").value(120.50))
                .andExpect(jsonPath("$.author_name").value("Ana Técnica"))
                .andExpect(jsonPath("$.registered_at").exists())
                .andExpect(jsonPath("$.attachments[0].id").exists())
                .andExpect(jsonPath("$.attachments[0].file_url").value("https://files.fleetops/foto.jpg"))
                .andExpect(jsonPath("$.attachments[0].file_size_bytes").value(2048));

        ArgumentCaptor<RegisterProgressCommand> captor = ArgumentCaptor.forClass(RegisterProgressCommand.class);
        verify(registerProgressUseCase).registerProgress(captor.capture());
        assertEquals(orderId, captor.getValue().orderId());
        assertEquals(LogType.PROGRESS, captor.getValue().logType());
        assertEquals(0, new BigDecimal("120.50").compareTo(captor.getValue().costDelta()));
        assertNull(captor.getValue().technicianId());
    }

    @Test
    @DisplayName("201: acepta los alias del backlog (descripcion, tecnico_id) y valores en inglés")
    void shouldAcceptAliases() throws Exception {
        UUID technicianId = UUID.randomUUID();
        givenUseCaseEchoesLog();

        postLog(UUID.randomUUID(), "{\"log_type\":\"incident_update\",\"descripcion\":\"Se detectó fuga de aceite\","
                + "\"tecnico_id\":\"" + technicianId + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.log_type").value("NOVEDAD"))
                .andExpect(jsonPath("$.attachments").isEmpty());

        ArgumentCaptor<RegisterProgressCommand> captor = ArgumentCaptor.forClass(RegisterProgressCommand.class);
        verify(registerProgressUseCase).registerProgress(captor.capture());
        assertEquals(technicianId, captor.getValue().technicianId());
        assertEquals("Se detectó fuga de aceite", captor.getValue().notes());
    }

    @Test
    @DisplayName("400: faltan campos obligatorios")
    void shouldReturn400WhenRequiredFieldsMissing() throws Exception {
        postLog(UUID.randomUUID(), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errores[?(@.campo == 'log_type')]").exists())
                .andExpect(jsonPath("$.errores[?(@.campo == 'notes')]").exists());

        verify(registerProgressUseCase, never()).registerProgress(any());
    }

    @Test
    @DisplayName("400: notas demasiado cortas, costo negativo y adjunto inválido se reportan juntos")
    void shouldReturn400WithAllInvalidFields() throws Exception {
        postLog(UUID.randomUUID(), """
                {"log_type":"REVISION","notes":"corto","cost_delta":-5,
                 "attachments":[{"file_url":"ftp://x","file_name":"","file_size_bytes":-1}]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[?(@.campo == 'notes')]").exists())
                .andExpect(jsonPath("$.errores[?(@.campo == 'cost_delta')]").exists())
                .andExpect(jsonPath("$.errores[?(@.campo == 'attachments[0].file_url')]").exists())
                .andExpect(jsonPath("$.errores[?(@.campo == 'attachments[0].file_name')]").exists())
                .andExpect(jsonPath("$.errores[?(@.campo == 'attachments[0].file_size_bytes')]").exists());

        verify(registerProgressUseCase, never()).registerProgress(any());
    }

    @Test
    @DisplayName("400: log_type fuera del catálogo")
    void shouldReturn400WhenLogTypeInvalid() throws Exception {
        postLog(UUID.randomUUID(), "{\"log_type\":\"ASIGNACION_TECNICO\",\"notes\":\"Intento de tipo reservado\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo").value("log_type"))
                .andExpect(jsonPath("$.errores[0].codigo").value("VALOR_NO_PERMITIDO"));
    }

    @Test
    @DisplayName("400: el id de la ruta no es UUID v4, sin llegar al caso de uso")
    void shouldReturn400WhenOrderIdInvalid() throws Exception {
        postLog("123-abc", VALID_BODY)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo").value("id"));

        verify(registerProgressUseCase, never()).registerProgress(any());
    }

    @Test
    @DisplayName("404: la orden no existe")
    void shouldReturn404WhenOrderNotFound() throws Exception {
        when(registerProgressUseCase.registerProgress(any()))
                .thenThrow(new EntityNotFoundException("ORDER_NOT_FOUND", "La orden no existe"));

        postLog(UUID.randomUUID(), VALID_BODY)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("ORDER_NOT_FOUND"));
    }

    @Test
    @DisplayName("409: la orden no está EN_PROCESO")
    void shouldReturn409WhenOrderNotInProgress() throws Exception {
        when(registerProgressUseCase.registerProgress(any()))
                .thenThrow(new ResourceConflictException("ORDER_NOT_IN_PROGRESS", "No está EN_PROCESO"));

        postLog(UUID.randomUUID(), VALID_BODY)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ORDER_NOT_IN_PROGRESS"));
    }

    @Test
    @DisplayName("422: el técnico no es el asignado")
    void shouldReturn422OnBusinessRule() throws Exception {
        when(registerProgressUseCase.registerProgress(any()))
                .thenThrow(new BusinessRuleException("TECHNICIAN_NOT_ASSIGNED", "No es el asignado"));

        postLog(UUID.randomUUID(), VALID_BODY)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("TECHNICIAN_NOT_ASSIGNED"));
    }

    @Test
    @DisplayName("503: la base de datos no está disponible")
    void shouldReturn503WhenDatabaseDown() throws Exception {
        when(registerProgressUseCase.registerProgress(any())).thenThrow(new QueryTimeoutException("db down"));

        postLog(UUID.randomUUID(), VALID_BODY)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("SERVICE_UNAVAILABLE"));
    }
}
