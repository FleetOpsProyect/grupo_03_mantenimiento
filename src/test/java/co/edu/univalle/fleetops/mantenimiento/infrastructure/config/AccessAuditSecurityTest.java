package co.edu.univalle.fleetops.mantenimiento.infrastructure.config;

import co.edu.univalle.fleetops.mantenimiento.domain.model.AccessAuditLog;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ExecutePreventiveInspectionUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RecordAccessAuditUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller.InspectionController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * The audit filter runs inside the real security chain, so it also records requests that
 * authorization rejects.
 */
@WebMvcTest(controllers = InspectionController.class)
@Import(SecurityConfig.class)
class AccessAuditSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExecutePreventiveInspectionUseCase inspectionUseCase;

    @MockitoBean
    private RecordAccessAuditUseCase recordAccessAudit;

    private AccessAuditLog recorded() {
        ArgumentCaptor<AccessAuditLog> captor = ArgumentCaptor.forClass(AccessAuditLog.class);
        verify(recordAccessAudit).record(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Una inspección disparada por el líder de flota queda auditada como SUCCESS")
    void shouldAuditAllowedCriticalAction() throws Exception {
        mockMvc.perform(post("/maintenance/inspections")
                        .with(jwt().jwt(token -> token.subject("admin-sub")
                                        .claim("email", "lider@fleetops.test")
                                        .claim(SecurityConfig.GROUPS_CLAIM, List.of(SecurityConfig.FLEET_ADMIN)))
                                .authorities(SecurityConfig.cognitoGroupsAuthoritiesConverter())))
                .andExpect(status().isNoContent());

        AccessAuditLog log = recorded();
        assertThat(log.getAction()).isEqualTo("RUN_PREVENTIVE_INSPECTION");
        assertThat(log.getActorType()).isEqualTo("FLEET_ADMIN");
        assertThat(log.getActorId()).isEqualTo("admin-sub");
        assertThat(log.getStatusResult()).isEqualTo("SUCCESS");
    }

    @Test
    @DisplayName("Un técnico que intenta disparar la inspección queda auditado como DENIED")
    void shouldAuditDeniedCriticalAction() throws Exception {
        mockMvc.perform(post("/maintenance/inspections")
                        .with(jwt().jwt(token -> token.subject("tech-sub")
                                        .claim(SecurityConfig.GROUPS_CLAIM, List.of(SecurityConfig.MAINTENANCE_TECHNICIAN)))
                                .authorities(SecurityConfig.cognitoGroupsAuthoritiesConverter())))
                .andExpect(status().isForbidden());

        AccessAuditLog log = recorded();
        assertThat(log.getActorType()).isEqualTo("MAINTENANCE_TECHNICIAN");
        assertThat(log.getStatusResult()).isEqualTo("DENIED");
        assertThat(log.getDetails()).isEqualTo("{\"http_status\":403}");
    }

    @Test
    @DisplayName("Las consultas no se auditan")
    void shouldNotAuditQueries() throws Exception {
        mockMvc.perform(get("/maintenance/inspections")
                .with(jwt().jwt(token -> token.claim(SecurityConfig.GROUPS_CLAIM, List.of(SecurityConfig.FLEET_ADMIN)))
                        .authorities(SecurityConfig.cognitoGroupsAuthoritiesConverter())));

        verify(recordAccessAudit, never()).record(any());
    }
}
