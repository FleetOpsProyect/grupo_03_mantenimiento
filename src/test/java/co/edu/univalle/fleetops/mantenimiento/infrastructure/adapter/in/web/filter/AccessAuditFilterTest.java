package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.filter;

import co.edu.univalle.fleetops.mantenimiento.domain.model.AccessAuditLog;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RecordAccessAuditUseCase;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AccessAuditFilterTest {

    private static final String ADMIN_SUB = "admin-sub-123";
    private static final String TECHNICIAN_ID = "7d3f0c1e-2b4a-4c5d-9e8f-1a2b3c4d5e6f";
    private static final String ORDER_ID = "0f1e2d3c-4b5a-4968-8776-655443322110";

    private RecordAccessAuditUseCase recordAccessAudit;
    private AccessAuditFilter filter;

    @BeforeEach
    void setUp() {
        recordAccessAudit = mock(RecordAccessAuditUseCase.class);
        filter = new AccessAuditFilter(recordAccessAudit);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private static void authenticateAs(String role, String subject, String email, String technicianId) {
        Jwt.Builder token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(subject)
                .claim("email", email)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300));
        if (technicianId != null) {
            token.claim("custom:technician_id", technicianId);
        }
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(
                token.build(), List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private static MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        request.setRemoteAddr("10.0.0.5");
        return request;
    }

    private static FilterChain respondingWith(int status) {
        return (req, res) -> ((MockHttpServletResponse) res).setStatus(status);
    }

    private AccessAuditLog recorded() {
        ArgumentCaptor<AccessAuditLog> captor = ArgumentCaptor.forClass(AccessAuditLog.class);
        verify(recordAccessAudit).record(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Registra quién creó una orden manual, desde dónde y con qué resultado")
    void shouldRecordCriticalActionWithActorAndOrigin() throws Exception {
        authenticateAs("FLEET_ADMIN", ADMIN_SUB, "lider@fleetops.test", null);
        MockHttpServletRequest request = request("POST", "/maintenance");
        request.addHeader("X-Forwarded-For", "190.24.10.8, 172.31.5.10");
        request.addHeader("User-Agent", "Mozilla/5.0 (FleetOps Test)");

        filter.doFilter(request, new MockHttpServletResponse(), respondingWith(201));

        AccessAuditLog log = recorded();
        assertThat(log.getAction()).isEqualTo("CREATE_MANUAL_ORDER");
        assertThat(log.getActorType()).isEqualTo("FLEET_ADMIN");
        assertThat(log.getActorId()).isEqualTo(ADMIN_SUB);
        assertThat(log.getActorEmail()).isEqualTo("lider@fleetops.test");
        assertThat(log.getResourceAccessed()).isEqualTo("/maintenance");
        assertThat(log.getHttpMethod()).isEqualTo("POST");
        assertThat(log.getIpAddress()).isEqualTo("190.24.10.8");
        assertThat(log.getUserAgent()).isEqualTo("Mozilla/5.0 (FleetOps Test)");
        assertThat(log.getStatusResult()).isEqualTo("SUCCESS");
        assertThat(log.getDetails()).isEqualTo("{\"http_status\":201}");
    }

    @Test
    @DisplayName("Para un técnico usa su custom:technician_id como actor")
    void shouldUseTechnicianIdAsActorForTechnicians() throws Exception {
        authenticateAs("MAINTENANCE_TECHNICIAN", "tech-sub", "tecnico@fleetops.test", TECHNICIAN_ID);

        filter.doFilter(request("PUT", "/maintenance/" + ORDER_ID + "/status"),
                new MockHttpServletResponse(), respondingWith(200));

        AccessAuditLog log = recorded();
        assertThat(log.getAction()).isEqualTo("UPDATE_ORDER_STATUS");
        assertThat(log.getActorType()).isEqualTo("MAINTENANCE_TECHNICIAN");
        assertThat(log.getActorId()).isEqualTo(TECHNICIAN_ID);
        assertThat(log.getResourceAccessed()).isEqualTo("/maintenance/" + ORDER_ID + "/status");
        assertThat(log.getIpAddress()).isEqualTo("10.0.0.5");
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({
            "POST, /maintenance,                     CREATE_MANUAL_ORDER",
            "PUT,  /maintenance/{id}/status,         UPDATE_ORDER_STATUS",
            "PUT,  /maintenance/{id}/technician,     ASSIGN_TECHNICIAN",
            "POST, /maintenance/{id}/logs,           ADD_ORDER_LOG",
            "POST, /maintenance/inspections,         RUN_PREVENTIVE_INSPECTION",
            "POST, /maintenance/rules,               CREATE_PREVENTIVE_RULE",
            "PUT,  /maintenance/rules/{id},          UPDATE_PREVENTIVE_RULE",
            "POST, /technicians,                     REGISTER_TECHNICIAN"
    })
    @DisplayName("Cada endpoint crítico se registra con su acción")
    void shouldNameEveryCriticalAction(String method, String path, String action) throws Exception {
        authenticateAs("FLEET_ADMIN", ADMIN_SUB, "lider@fleetops.test", null);

        filter.doFilter(request(method, path.replace("{id}", ORDER_ID)),
                new MockHttpServletResponse(), respondingWith(200));

        assertThat(recorded().getAction()).isEqualTo(action);
    }

    @ParameterizedTest(name = "{0} {1} no se audita")
    @CsvSource({
            "GET,  /maintenance",
            "GET,  /maintenance/{id}",
            "GET,  /maintenance/my_orders",
            "GET,  /maintenance/rules",
            "GET,  /technicians",
            "GET,  /actuator/health",
            "POST, /maintenance/{id}/unknown"
    })
    @DisplayName("Las consultas y las rutas no críticas no se auditan")
    void shouldIgnoreNonCriticalRequests(String method, String path) throws Exception {
        authenticateAs("FLEET_ADMIN", ADMIN_SUB, "lider@fleetops.test", null);

        filter.doFilter(request(method, path.replace("{id}", ORDER_ID)),
                new MockHttpServletResponse(), respondingWith(200));

        verify(recordAccessAudit, never()).record(any());
    }

    @ParameterizedTest(name = "HTTP {0} -> {1}")
    @CsvSource({
            "204, SUCCESS",
            "401, DENIED",
            "403, DENIED",
            "400, FAILURE",
            "409, FAILURE",
            "503, FAILURE"
    })
    @DisplayName("El resultado refleja el código HTTP de la respuesta")
    void shouldMapResponseStatusToResult(int status, String result) throws Exception {
        authenticateAs("MAINTENANCE_TECHNICIAN", "tech-sub", "tecnico@fleetops.test", TECHNICIAN_ID);

        filter.doFilter(request("POST", "/maintenance/inspections"),
                new MockHttpServletResponse(), respondingWith(status));

        AccessAuditLog log = recorded();
        assertThat(log.getStatusResult()).isEqualTo(result);
        assertThat(log.getDetails()).isEqualTo("{\"http_status\":" + status + "}");
    }

    @Test
    @DisplayName("Sin autenticación registra al actor como ANONYMOUS")
    void shouldRecordAnonymousActor() throws Exception {
        filter.doFilter(request("POST", "/technicians"), new MockHttpServletResponse(), respondingWith(401));

        AccessAuditLog log = recorded();
        assertThat(log.getActorType()).isEqualTo("ANONYMOUS");
        assertThat(log.getActorId()).isNull();
        assertThat(log.getStatusResult()).isEqualTo("DENIED");
    }

    @Test
    @DisplayName("Si guardar la auditoría falla, la respuesta al cliente no cambia")
    void shouldNotBreakTheRequestWhenAuditFails() throws Exception {
        authenticateAs("FLEET_ADMIN", ADMIN_SUB, "lider@fleetops.test", null);
        doThrow(new IllegalStateException("db down")).when(recordAccessAudit).record(any());
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request("POST", "/maintenance/rules"), response, respondingWith(201));

        assertThat(response.getStatus()).isEqualTo(201);
    }

    @Test
    @DisplayName("Si el request lanza una excepción, se audita como FAILURE y la excepción sigue")
    void shouldRecordFailureWhenTheChainThrows() {
        authenticateAs("FLEET_ADMIN", ADMIN_SUB, "lider@fleetops.test", null);
        FilterChain failing = (req, res) -> {
            throw new ServletException("boom");
        };

        assertThatThrownBy(() -> filter.doFilter(request("POST", "/maintenance"),
                new MockHttpServletResponse(), failing)).isInstanceOf(ServletException.class);

        AccessAuditLog log = recorded();
        assertThat(log.getStatusResult()).isEqualTo("FAILURE");
        assertThat(log.getDetails()).isEqualTo("{\"http_status\":500}");
    }
}
