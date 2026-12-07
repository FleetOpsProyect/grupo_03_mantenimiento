package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.AbstractIntegrationTest;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceRule;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.RuleScope;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.VehicleCategory;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.RuleRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Complemento de HU-01 contra PostgreSQL: consulta y edición de reglas preventivas. */
@AutoConfigureMockMvc
@WithMockUser(roles = "FLEET_ADMIN")
class RuleManagementIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RuleRepositoryPort ruleRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID activeCategoryRule;
    private UUID inactiveCategoryRule;

    @BeforeEach
    void givenRules() {
        jdbc.execute("TRUNCATE TABLE preventive_rule CASCADE");
        ruleRepository.save(rule(RuleScope.GLOBAL, null, true));
        activeCategoryRule = ruleRepository.save(rule(RuleScope.CATEGORY, VehicleCategory.CAMIONETA, true)).getId();
        inactiveCategoryRule = ruleRepository.save(rule(RuleScope.CATEGORY, VehicleCategory.CAMIONETA, false)).getId();
    }

    private static MaintenanceRule rule(RuleScope scope, VehicleCategory category, boolean active) {
        return MaintenanceRule.builder()
                .scope(scope)
                .category(category)
                .mileageIntervalKm(10000)
                .timeIntervalDays(180)
                .routineDescription("Revisión general")
                .isActive(active)
                .build();
    }

    private static String update(boolean active) {
        return "{\"mileage_interval_km\": 7000, \"time_interval_days\": 120, \"is_active\": " + active + "}";
    }

    @Test
    @DisplayName("Lista todas las reglas y filtra por alcance y estado")
    void shouldListAndFilterRules() throws Exception {
        mockMvc.perform(get("/maintenance/rules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido", hasSize(3)));

        mockMvc.perform(get("/maintenance/rules").param("scope_type", "CATEGORIA").param("is_active", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido", hasSize(1)))
                .andExpect(jsonPath("$.contenido[0].id").value(activeCategoryRule.toString()));
    }

    @Test
    @DisplayName("Edita una regla y persiste los nuevos umbrales")
    void shouldPersistUpdate() throws Exception {
        mockMvc.perform(put("/maintenance/rules/{id}", activeCategoryRule)
                        .contentType(MediaType.APPLICATION_JSON).content(update(true)))
                .andExpect(status().isOk());

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT mileage_interval_km, time_interval_days, is_active, routine_description "
                        + "FROM preventive_rule WHERE id = ?", activeCategoryRule);
        assertThat(row).containsEntry("mileage_interval_km", 7000)
                .containsEntry("time_interval_days", 120)
                .containsEntry("is_active", true)
                .containsEntry("routine_description", "Revisión general");
    }

    @Test
    @DisplayName("Reactivar una regla con otra activa para el mismo alcance responde 409 y no cambia nada")
    void shouldRejectSecondActiveRule() throws Exception {
        mockMvc.perform(put("/maintenance/rules/{id}", inactiveCategoryRule)
                        .contentType(MediaType.APPLICATION_JSON).content(update(true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("RULE_ALREADY_EXISTS"));

        Boolean active = jdbc.queryForObject("SELECT is_active FROM preventive_rule WHERE id = ?",
                Boolean.class, inactiveCategoryRule);
        assertThat(active).isFalse();
    }
}
