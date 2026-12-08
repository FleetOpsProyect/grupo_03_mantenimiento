package co.edu.univalle.fleetops.mantenimiento.infrastructure.config;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.MissingTechnicianIdentityException;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.security.AuthenticatedTechnician;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TechnicianFallbackConfigTest {

    @BeforeEach
    void authenticateTechnicianWithoutClaim() {
        Jwt token = Jwt.withTokenValue("token").header("alg", "RS256").subject("tech1").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(
                token, List.of(new SimpleGrantedAuthority("ROLE_MAINTENANCE_TECHNICIAN"))));
    }

    @AfterEach
    void reset() {
        SecurityContextHolder.clearContext();
        AuthenticatedTechnician.useFallbackTechnician(null);
    }

    @Test
    @DisplayName("DEV_FALLBACK_TECHNICIAN_ID con un UUID activa el técnico de respaldo")
    void shouldEnableFallbackWithValidId() {
        UUID fallback = UUID.randomUUID();

        new TechnicianFallbackConfig(fallback.toString()).apply();

        assertThat(AuthenticatedTechnician.currentTechnicianId()).contains(fallback);
    }

    @Test
    @DisplayName("Sin la variable, un técnico sin custom:technician_id sigue siendo rechazado")
    void shouldKeepFallbackDisabledWhenBlank() {
        AuthenticatedTechnician.useFallbackTechnician(UUID.randomUUID());

        new TechnicianFallbackConfig("  ").apply();

        assertThatThrownBy(AuthenticatedTechnician::currentTechnicianId)
                .isInstanceOf(MissingTechnicianIdentityException.class);
    }

    @Test
    @DisplayName("Un valor que no es UUID impide arrancar el servicio")
    void shouldFailStartupWithInvalidId() {
        TechnicianFallbackConfig config = new TechnicianFallbackConfig("tech1");

        assertThatThrownBy(config::apply)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DEV_FALLBACK_TECHNICIAN_ID");
    }
}
