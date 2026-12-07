package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceRule;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.RuleScope;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.VehicleCategory;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryRulesUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterRuleUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateRuleUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateRuleUseCase.RuleChanges;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.RuleWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Complemento de HU-01: consulta y edición de reglas de mantenimiento preventivo. */
@WebMvcTest(RuleController.class)
@Import({RuleWebMapper.class, SecurityConfig.class})
@WithMockUser(roles = "FLEET_ADMIN")
class RuleManagementControllerTest {

    private static final String URL = "/maintenance/rules";
    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, Month.DECEMBER, 6, 12, 0);
    private static final String VALID_UPDATE = """
            {"mileage_interval_km": 8000, "time_interval_days": 90,
             "routine_description": "Cambio de aceite y frenos", "is_active": false}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegisterRuleUseCase registerRuleUseCase;

    @MockitoBean
    private QueryRulesUseCase queryRulesUseCase;

    @MockitoBean
    private UpdateRuleUseCase updateRuleUseCase;

    private static MaintenanceRule rule(UUID id) {
        return MaintenanceRule.builder()
                .id(id)
                .scope(RuleScope.CATEGORY)
                .category(VehicleCategory.CAMIONETA)
                .mileageIntervalKm(8000)
                .timeIntervalDays(90)
                .routineDescription("Cambio de aceite y frenos")
                .isActive(false)
                .createdAt(FIXED_NOW)
                .updatedAt(FIXED_NOW)
                .build();
    }

    private ResultActions putRule(String id, String body) throws Exception {
        return mockMvc.perform(put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("GET /maintenance/rules lista las reglas filtradas con los valores del contrato")
    void shouldListRules() throws Exception {
        UUID id = UUID.randomUUID();
        when(queryRulesUseCase.listRules(RuleScope.CATEGORY, false, 2, 10)).thenReturn(List.of(rule(id)));

        mockMvc.perform(get(URL).param("scope_type", "CATEGORIA").param("is_active", "false")
                        .param("page", "2").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido.length()").value(1))
                .andExpect(jsonPath("$.contenido[0].id").value(id.toString()))
                .andExpect(jsonPath("$.contenido[0].scope_type").value("CATEGORIA"))
                .andExpect(jsonPath("$.contenido[0].vehicle_category").value("CAMIONETA"))
                .andExpect(jsonPath("$.contenido[0].is_active").value(false))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(10));
    }

    @Test
    @DisplayName("GET /maintenance/rules sin parámetros lista todas las reglas en la página 1 de 20")
    void shouldListAllRulesByDefault() throws Exception {
        when(queryRulesUseCase.listRules(null, null, 1, 20)).thenReturn(List.of());

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido.length()").value(0));

        verify(queryRulesUseCase).listRules(null, null, 1, 20);
    }

    @ParameterizedTest(name = "{0}={1} responde 400")
    @CsvSource({
            "scope_type, FLOTA",
            "is_active,  quizas",
            "page,       0",
            "size,       101"
    })
    @DisplayName("GET /maintenance/rules con parámetros inválidos responde 400")
    void shouldRejectInvalidListParameters(String field, String value) throws Exception {
        mockMvc.perform(get(URL).param(field, value)).andExpect(status().isBadRequest());

        verifyNoInteractions(queryRulesUseCase);
    }

    @Test
    @DisplayName("PUT /maintenance/rules/{id} actualiza la regla y responde 200")
    void shouldUpdateRule() throws Exception {
        UUID id = UUID.randomUUID();
        RuleChanges expected = new RuleChanges(8000, 90, "Cambio de aceite y frenos", false);
        when(updateRuleUseCase.updateRule(id, expected)).thenReturn(rule(id));

        putRule(id.toString(), VALID_UPDATE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.mileage_interval_km").value(8000))
                .andExpect(jsonPath("$.time_interval_days").value(90))
                .andExpect(jsonPath("$.is_active").value(false));

        verify(updateRuleUseCase).updateRule(id, expected);
    }

    @Test
    @DisplayName("PUT /maintenance/rules/{id} sin umbrales responde 400")
    void shouldRejectUpdateWithoutThresholds() throws Exception {
        putRule(UUID.randomUUID().toString(), "{\"routine_description\": \"Solo descripción\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[?(@.campo == 'mileage_interval_km')]").exists())
                .andExpect(jsonPath("$.errores[?(@.campo == 'time_interval_days')]").exists());

        verifyNoInteractions(updateRuleUseCase);
    }

    @Test
    @DisplayName("PUT /maintenance/rules/{id} con un id que no es UUID responde 400")
    void shouldRejectInvalidId() throws Exception {
        putRule("123-abc", VALID_UPDATE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo").value("id"));

        verifyNoInteractions(updateRuleUseCase);
    }

    @Test
    @DisplayName("PUT /maintenance/rules/{id} de una regla inexistente responde 404")
    void shouldRespondNotFound() throws Exception {
        when(updateRuleUseCase.updateRule(any(), any()))
                .thenThrow(new EntityNotFoundException("RULE_NOT_FOUND", "La regla especificada no existe"));

        putRule(UUID.randomUUID().toString(), VALID_UPDATE)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("RULE_NOT_FOUND"));
    }

    @Test
    @DisplayName("PUT /maintenance/rules/{id} que choca con otra regla activa responde 409")
    void shouldRespondConflict() throws Exception {
        when(updateRuleUseCase.updateRule(any(), any()))
                .thenThrow(new ResourceConflictException("RULE_ALREADY_EXISTS",
                        "Ya existe una regla activa para el alcance especificado"));

        putRule(UUID.randomUUID().toString(), VALID_UPDATE)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("RULE_ALREADY_EXISTS"));
    }

    @Test
    @WithMockUser(roles = "MAINTENANCE_TECHNICIAN")
    @DisplayName("Un técnico no puede consultar ni editar reglas (403)")
    void shouldForbidTechnicianRole() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isForbidden());
        putRule(UUID.randomUUID().toString(), VALID_UPDATE).andExpect(status().isForbidden());

        verifyNoInteractions(queryRulesUseCase, updateRuleUseCase);
    }
}
