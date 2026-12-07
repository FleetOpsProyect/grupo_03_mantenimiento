package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ManageTechniciansUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.TechnicianWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.time.Month;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TechnicianController.class)
@Import({TechnicianWebMapper.class, SecurityConfig.class})
@WithMockUser(roles = "FLEET_ADMIN")
class TechnicianControllerTest {

    private static final String URL = "/technicians";
    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, Month.DECEMBER, 6, 12, 0);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ManageTechniciansUseCase manageTechniciansUseCase;

    private ResultActions postJson(String body) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("POST /technicians registra el técnico y responde 201 con su id")
    void shouldRegisterTechnician() throws Exception {
        UUID id = UUID.randomUUID();
        when(manageTechniciansUseCase.registerTechnician(any(Technician.class))).thenReturn(Technician.builder()
                .id(id)
                .name("Técnico Demo")
                .email("tecnico.demo@fleetops.test")
                .phoneNumber("3001234567")
                .isActive(true)
                .createdAt(FIXED_NOW)
                .updatedAt(FIXED_NOW)
                .build());

        postJson("""
                {"name": "Técnico Demo", "email": "tecnico.demo@fleetops.test", "phone_number": "3001234567"}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.name").value("Técnico Demo"))
                .andExpect(jsonPath("$.email").value("tecnico.demo@fleetops.test"))
                .andExpect(jsonPath("$.phone_number").value("3001234567"))
                .andExpect(jsonPath("$.is_active").value(true))
                .andExpect(jsonPath("$.password").doesNotExist());

        ArgumentCaptor<Technician> sent = ArgumentCaptor.forClass(Technician.class);
        verify(manageTechniciansUseCase).registerTechnician(sent.capture());
        assertEquals("Técnico Demo", sent.getValue().getName());
        assertEquals("tecnico.demo@fleetops.test", sent.getValue().getEmail());
        assertEquals("3001234567", sent.getValue().getPhoneNumber());
    }

    @Test
    @DisplayName("POST /technicians sin nombre o con un email inválido responde 400")
    void shouldRejectInvalidBody() throws Exception {
        postJson("""
                {"name": " ", "email": "no-es-un-email"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[?(@.campo == 'name')]").exists())
                .andExpect(jsonPath("$.errores[?(@.campo == 'email')]").exists());

        verify(manageTechniciansUseCase, never()).registerTechnician(any());
    }

    @Test
    @DisplayName("POST /technicians con un email ya registrado responde 409")
    void shouldRespondConflictWhenEmailExists() throws Exception {
        when(manageTechniciansUseCase.registerTechnician(any(Technician.class)))
                .thenThrow(new ResourceConflictException("TECHNICIAN_ALREADY_EXISTS",
                        "Ya existe un técnico con el email especificado"));

        postJson("""
                {"name": "Técnico Demo", "email": "tecnico.demo@fleetops.test"}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("TECHNICIAN_ALREADY_EXISTS"));
    }

    @Test
    @WithMockUser(roles = "MAINTENANCE_TECHNICIAN")
    @DisplayName("POST /technicians con rol de técnico responde 403")
    void shouldForbidTechnicianRole() throws Exception {
        postJson("""
                {"name": "Técnico Demo", "email": "tecnico.demo@fleetops.test"}
                """)
                .andExpect(status().isForbidden());

        verify(manageTechniciansUseCase, never()).registerTechnician(any());
    }

    @Test
    @DisplayName("GET /technicians lista los técnicos con el filtro de actividad y la paginación")
    void shouldListTechnicians() throws Exception {
        UUID id = UUID.randomUUID();
        when(manageTechniciansUseCase.listTechnicians(true, 2, 10)).thenReturn(List.of(Technician.builder()
                .id(id)
                .name("Técnico Demo")
                .email("tecnico.demo@fleetops.test")
                .isActive(true)
                .createdAt(FIXED_NOW)
                .updatedAt(FIXED_NOW)
                .build()));

        mockMvc.perform(get(URL).param("is_active", "true").param("page", "2").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido.length()").value(1))
                .andExpect(jsonPath("$.contenido[0].id").value(id.toString()))
                .andExpect(jsonPath("$.contenido[0].email").value("tecnico.demo@fleetops.test"))
                .andExpect(jsonPath("$.contenido[0].is_active").value(true))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(10));
    }

    @Test
    @DisplayName("GET /technicians sin parámetros lista todos los técnicos en la página 1 de 20")
    void shouldListAllTechniciansByDefault() throws Exception {
        when(manageTechniciansUseCase.listTechnicians(null, 1, 20)).thenReturn(List.of());

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido.length()").value(0))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20));

        verify(manageTechniciansUseCase).listTechnicians(null, 1, 20);
    }

    @ParameterizedTest(name = "{0}={1} responde 400")
    @CsvSource({
            "page,      0",
            "size,      0",
            "size,      101",
            "is_active, quizas"
    })
    @DisplayName("GET /technicians con parámetros inválidos responde 400")
    void shouldRejectInvalidListParameters(String field, String value) throws Exception {
        mockMvc.perform(get(URL).param(field, value))
                .andExpect(status().isBadRequest());

        verify(manageTechniciansUseCase, never()).listTechnicians(any(), anyInt(), anyInt());
    }

    @Test
    @WithMockUser(roles = "MAINTENANCE_TECHNICIAN")
    @DisplayName("GET /technicians con rol de técnico responde 403")
    void shouldForbidTechnicianRoleOnList() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isForbidden());

        verify(manageTechniciansUseCase, never()).listTechnicians(any(), anyInt(), anyInt());
    }
}
