package co.edu.univalle.fleetops.mantenimiento.infrastructure.config;

import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RecordAccessAuditUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.filter.AccessAuditFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Collection;

/**
 * Authentication and authorization with the Cognito JWT that the API Gateway forwards.
 *
 * <p>The token signature, expiration and issuer are validated against the User Pool configured in
 * {@code spring.security.oauth2.resourceserver.jwt.issuer-uri}, so a request that reaches the
 * service directly (without going through the API Gateway) is rejected unless it carries a valid
 * token. The {@code cognito:groups} claim becomes the user's roles.
 *
 * <p>The route-to-role rules mirror the API Gateway authorizer map, so both layers enforce the
 * same contract.
 *
 * <p>Critical actions are audited by {@link AccessAuditFilter}, placed right after the JWT is
 * authenticated so requests rejected by authorization are recorded too.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    public static final String FLEET_ADMIN = "FLEET_ADMIN";
    public static final String MAINTENANCE_TECHNICIAN = "MAINTENANCE_TECHNICIAN";

    static final String GROUPS_CLAIM = "cognito:groups";
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String ORDER_BY_ID = "/maintenance/{id}";

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   ObjectProvider<RecordAccessAuditUseCase> recordAccessAudit)
            throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/error", "/actuator/**",
                                "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        // Preventive rules
                        .requestMatchers(HttpMethod.POST, "/maintenance/rules").hasRole(FLEET_ADMIN)
                        .requestMatchers(HttpMethod.GET, "/maintenance/rules").hasRole(FLEET_ADMIN)
                        .requestMatchers(HttpMethod.PUT, "/maintenance/rules/{id}").hasRole(FLEET_ADMIN)
                        // Manual preventive inspection
                        .requestMatchers(HttpMethod.POST, "/maintenance/inspections").hasRole(FLEET_ADMIN)
                        // Orders (specific paths before /maintenance/{id})
                        .requestMatchers(HttpMethod.GET, "/maintenance/my_orders").hasRole(MAINTENANCE_TECHNICIAN)
                        .requestMatchers(HttpMethod.POST, "/maintenance").hasRole(FLEET_ADMIN)
                        .requestMatchers(HttpMethod.GET, "/maintenance").hasRole(FLEET_ADMIN)
                        .requestMatchers(HttpMethod.GET, ORDER_BY_ID).hasAnyRole(FLEET_ADMIN, MAINTENANCE_TECHNICIAN)
                        .requestMatchers(HttpMethod.PUT, ORDER_BY_ID + "/technician").hasRole(FLEET_ADMIN)
                        .requestMatchers(HttpMethod.PUT, ORDER_BY_ID + "/status").hasRole(MAINTENANCE_TECHNICIAN)
                        .requestMatchers(HttpMethod.POST, ORDER_BY_ID + "/logs").hasRole(MAINTENANCE_TECHNICIAN)
                        // Technicians
                        .requestMatchers("/technicians", "/technicians/**").hasRole(FLEET_ADMIN)
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        // Absent only in slice tests that do not provide it.
        recordAccessAudit.ifAvailable(useCase ->
                http.addFilterAfter(new AccessAuditFilter(useCase), BearerTokenAuthenticationFilter.class));
        return http.build();
    }

    /**
     * Maps the {@code cognito:groups} claim to Spring Security roles ({@code FLEET_ADMIN} becomes
     * {@code ROLE_FLEET_ADMIN}). Public so tests can build authenticated requests with the same mapping.
     */
    public static Converter<Jwt, Collection<GrantedAuthority>> cognitoGroupsAuthoritiesConverter() {
        JwtGrantedAuthoritiesConverter converter = new JwtGrantedAuthoritiesConverter();
        converter.setAuthoritiesClaimName(GROUPS_CLAIM);
        converter.setAuthorityPrefix(ROLE_PREFIX);
        return converter;
    }

    private static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(cognitoGroupsAuthoritiesConverter());
        return converter;
    }
}
