package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.security;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.MissingTechnicianIdentityException;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Optional;
import java.util.UUID;

/**
 * Identifica al técnico autenticado a partir del token de Cognito.
 *
 * <p>Cada usuario técnico de Cognito guarda en el atributo {@code custom:technician_id} el id del técnico
 * en esta base de datos. El atributo es de solo lectura para el usuario, así que el valor es confiable
 * una vez validada la firma del token.
 *
 * <p>Solo para pruebas: si se configura un técnico de respaldo ({@code DEV_FALLBACK_TECHNICIAN_ID}),
 * un técnico cuyo token no trae el atributo actúa como ese técnico. Ver {@code TechnicianFallbackConfig}.
 */
public final class AuthenticatedTechnician {

    public static final String TECHNICIAN_ID_CLAIM = "custom:technician_id";

    private static final String TECHNICIAN_ROLE = "ROLE_" + SecurityConfig.MAINTENANCE_TECHNICIAN;

    private static volatile UUID fallbackTechnicianId;

    private AuthenticatedTechnician() {
    }

    /** Configures (or with {@code null} disables) the test-only fallback technician. */
    public static void useFallbackTechnician(UUID technicianId) {
        fallbackTechnicianId = technicianId;
    }

    /**
     * Id del técnico autenticado, o vacío si quien llama no es un técnico autenticado con un token JWT.
     *
     * @throws MissingTechnicianIdentityException si el token de un técnico no trae un id válido
     */
    public static Optional<UUID> currentTechnicianId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt) || !isTechnician(authentication)) {
            return Optional.empty();
        }

        String claim = jwt.getClaimAsString(TECHNICIAN_ID_CLAIM);
        if ((claim == null || claim.isBlank()) && fallbackTechnicianId != null) {
            return Optional.of(fallbackTechnicianId);
        }
        if (claim == null || claim.isBlank()) {
            throw new MissingTechnicianIdentityException(
                    "El usuario no tiene un técnico asociado (atributo custom:technician_id)");
        }
        try {
            return Optional.of(UUID.fromString(claim.trim()));
        } catch (IllegalArgumentException ex) {
            throw new MissingTechnicianIdentityException(
                    "El atributo custom:technician_id del usuario no es un UUID válido");
        }
    }

    private static boolean isTechnician(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> TECHNICIAN_ROLE.equals(authority.getAuthority()));
    }
}
