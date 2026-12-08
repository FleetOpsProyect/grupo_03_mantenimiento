package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.security;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.MissingTechnicianIdentityException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthenticatedTechnicianTest {

    private static final String TECHNICIAN_ROLE = "ROLE_MAINTENANCE_TECHNICIAN";

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        AuthenticatedTechnician.useFallbackTechnician(null);
    }

    private static void authenticate(String role, String technicianIdClaim) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "RS256").subject(UUID.randomUUID().toString());
        if (technicianIdClaim != null) {
            builder.claim(AuthenticatedTechnician.TECHNICIAN_ID_CLAIM, technicianIdClaim);
        }
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(builder.build(), List.of(new SimpleGrantedAuthority(role))));
    }

    @Test
    @DisplayName("Returns the technician id from the custom:technician_id claim")
    void shouldReturnTechnicianIdFromClaim() {
        UUID technicianId = UUID.randomUUID();
        authenticate(TECHNICIAN_ROLE, technicianId.toString());

        assertThat(AuthenticatedTechnician.currentTechnicianId()).contains(technicianId);
    }

    @Test
    @DisplayName("A technician token without the claim is rejected")
    void shouldRejectTechnicianTokenWithoutClaim() {
        authenticate(TECHNICIAN_ROLE, null);

        assertThatThrownBy(AuthenticatedTechnician::currentTechnicianId)
                .isInstanceOf(MissingTechnicianIdentityException.class);
    }

    @Test
    @DisplayName("A technician token whose claim is not a UUID is rejected")
    void shouldRejectInvalidClaim() {
        authenticate(TECHNICIAN_ROLE, "not-a-uuid");

        assertThatThrownBy(AuthenticatedTechnician::currentTechnicianId)
                .isInstanceOf(MissingTechnicianIdentityException.class);
    }

    @Test
    @DisplayName("A user that is not a technician has no technician identity")
    void shouldReturnEmptyForOtherRoles() {
        authenticate("ROLE_FLEET_ADMIN", null);

        assertThat(AuthenticatedTechnician.currentTechnicianId()).isEmpty();
    }

    @Test
    @DisplayName("An authentication that is not a JWT has no technician identity")
    void shouldReturnEmptyWithoutJwt() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user", "n/a", List.of(new SimpleGrantedAuthority(TECHNICIAN_ROLE))));

        assertThat(AuthenticatedTechnician.currentTechnicianId()).isEqualTo(Optional.empty());
    }

    @Test
    @DisplayName("With a fallback technician configured, a token without the claim acts as that technician")
    void shouldUseFallbackTechnicianWhenClaimIsMissing() {
        UUID fallback = UUID.randomUUID();
        AuthenticatedTechnician.useFallbackTechnician(fallback);
        authenticate(TECHNICIAN_ROLE, null);

        assertThat(AuthenticatedTechnician.currentTechnicianId()).contains(fallback);
    }

    @Test
    @DisplayName("The claim wins over the fallback technician")
    void shouldPreferClaimOverFallback() {
        UUID technicianId = UUID.randomUUID();
        AuthenticatedTechnician.useFallbackTechnician(UUID.randomUUID());
        authenticate(TECHNICIAN_ROLE, technicianId.toString());

        assertThat(AuthenticatedTechnician.currentTechnicianId()).contains(technicianId);
    }

    @Test
    @DisplayName("A malformed claim is still rejected with a fallback configured")
    void shouldRejectInvalidClaimEvenWithFallback() {
        AuthenticatedTechnician.useFallbackTechnician(UUID.randomUUID());
        authenticate(TECHNICIAN_ROLE, "not-a-uuid");

        assertThatThrownBy(AuthenticatedTechnician::currentTechnicianId)
                .isInstanceOf(MissingTechnicianIdentityException.class);
    }

    @Test
    @DisplayName("The fallback never applies to users that are not technicians")
    void shouldNotApplyFallbackToOtherRoles() {
        AuthenticatedTechnician.useFallbackTechnician(UUID.randomUUID());
        authenticate("ROLE_FLEET_ADMIN", null);

        assertThat(AuthenticatedTechnician.currentTechnicianId()).isEmpty();
    }
}
