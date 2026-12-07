package co.edu.univalle.fleetops.mantenimiento.infrastructure.config;

import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ExecutePreventiveInspectionUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.GetOrderDetailUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterManualOrderUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryRulesUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterRuleUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateRuleUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateOrderStatusUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.RuleController;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller.InspectionController;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller.OrderController;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller.OrderLogController;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.LogWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderDetailWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderQueryWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.RuleWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.security.AuthenticatedTechnician;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Route-to-role rules. Requests that pass authorization may still fail afterwards (validation or
 * unmocked use cases); these tests only assert that authorization did or did not let them through.
 */
@WebMvcTest(controllers = {OrderController.class, OrderLogController.class, RuleController.class,
        InspectionController.class})
@Import({SecurityConfig.class, OrderDetailWebMapper.class, OrderQueryWebMapper.class,
        LogWebMapper.class, RuleWebMapper.class})
class SecurityConfigTest {

    private static final String ADMIN = SecurityConfig.FLEET_ADMIN;
    private static final String TECHNICIAN = SecurityConfig.MAINTENANCE_TECHNICIAN;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegisterManualOrderUseCase registerManualOrderUseCase;

    @MockitoBean
    private UpdateOrderStatusUseCase updateOrderStatusUseCase;

    @MockitoBean
    private GetOrderDetailUseCase getOrderDetailUseCase;

    @MockitoBean
    private QueryOrdersUseCase queryOrdersUseCase;

    @MockitoBean
    private RegisterProgressUseCase registerProgressUseCase;

    @MockitoBean
    private RegisterRuleUseCase registerRuleUseCase;

    @MockitoBean
    private QueryRulesUseCase queryRulesUseCase;

    @MockitoBean
    private UpdateRuleUseCase updateRuleUseCase;

    @MockitoBean
    private ExecutePreventiveInspectionUseCase inspectionUseCase;

    private static JwtRequestPostProcessor tokenWithGroups(String... groups) {
        return jwt()
                .jwt(token -> token.subject(UUID.randomUUID().toString())
                        .claim(SecurityConfig.GROUPS_CLAIM, List.of(groups))
                        .claim(AuthenticatedTechnician.TECHNICIAN_ID_CLAIM, UUID.randomUUID().toString()))
                .authorities(SecurityConfig.cognitoGroupsAuthoritiesConverter());
    }

    private static MockHttpServletRequestBuilder call(String method, String path) {
        return request(HttpMethod.valueOf(method), path.replace("{id}", UUID.randomUUID().toString()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}");
    }

    private static void assertAuthorized(MvcResult result) {
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    @ParameterizedTest(name = "{0} {1} without a token responds 401")
    @CsvSource({
            "POST, /maintenance",
            "GET, /maintenance/{id}",
            "GET, /maintenance/my_orders",
            "PUT, /maintenance/{id}/technician",
            "PUT, /maintenance/{id}/status",
            "POST, /maintenance/{id}/logs",
            "POST, /maintenance/rules",
            "POST, /maintenance/inspections"
    })
    @DisplayName("Rejects requests without a token")
    void shouldRejectRequestsWithoutToken(String method, String path) throws Exception {
        mockMvc.perform(call(method, path)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0} {1}: {2} allowed, {3} forbidden")
    @CsvSource({
            "POST, /maintenance,                  FLEET_ADMIN,            MAINTENANCE_TECHNICIAN",
            "PUT,  /maintenance/{id}/technician,  FLEET_ADMIN,            MAINTENANCE_TECHNICIAN",
            "POST, /maintenance/rules,            FLEET_ADMIN,            MAINTENANCE_TECHNICIAN",
            "POST, /maintenance/inspections,      FLEET_ADMIN,            MAINTENANCE_TECHNICIAN",
            "GET,  /maintenance/my_orders,        MAINTENANCE_TECHNICIAN, FLEET_ADMIN",
            "PUT,  /maintenance/{id}/status,      MAINTENANCE_TECHNICIAN, FLEET_ADMIN",
            "POST, /maintenance/{id}/logs,        MAINTENANCE_TECHNICIAN, FLEET_ADMIN"
    })
    @DisplayName("Applies the same route-to-role rules as the API Gateway authorizer")
    void shouldEnforceRolePerRoute(String method, String path, String allowed, String forbidden) throws Exception {
        assertAuthorized(mockMvc.perform(call(method, path).with(tokenWithGroups(allowed))).andReturn());

        mockMvc.perform(call(method, path).with(tokenWithGroups(forbidden)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Both roles can read an order detail")
    void shouldAllowBothRolesToReadOrderDetail() throws Exception {
        assertAuthorized(mockMvc.perform(call("GET", "/maintenance/{id}").with(tokenWithGroups(ADMIN))).andReturn());
        assertAuthorized(mockMvc.perform(call("GET", "/maintenance/{id}").with(tokenWithGroups(TECHNICIAN))).andReturn());
    }

    @Test
    @DisplayName("A valid token without Cognito groups is forbidden on protected routes")
    void shouldForbidTokenWithoutGroups() throws Exception {
        mockMvc.perform(call("GET", "/maintenance/{id}").with(tokenWithGroups()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("The API documentation does not require a token")
    void shouldNotRequireTokenForApiDocs() throws Exception {
        assertAuthorized(mockMvc.perform(call("GET", "/v3/api-docs")).andReturn());
    }

    @Test
    @DisplayName("Maps the cognito:groups claim to Spring Security roles")
    void shouldMapCognitoGroupsToRoles() {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .claim(SecurityConfig.GROUPS_CLAIM, List.of(ADMIN, TECHNICIAN))
                .build();

        List<String> roles = SecurityConfig.cognitoGroupsAuthoritiesConverter().convert(token).stream()
                .map(GrantedAuthority::getAuthority)
                .toList();

        assertThat(roles).containsExactlyInAnyOrder("ROLE_FLEET_ADMIN", "ROLE_MAINTENANCE_TECHNICIAN");
    }
}
