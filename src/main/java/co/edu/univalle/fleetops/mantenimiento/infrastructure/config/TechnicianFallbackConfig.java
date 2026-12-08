package co.edu.univalle.fleetops.mantenimiento.infrastructure.config;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.security.AuthenticatedTechnician;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.util.UUID;

/**
 * TEST ONLY: lets a technician whose Cognito user still lacks {@code custom:technician_id} act as the
 * technician set in {@code DEV_FALLBACK_TECHNICIAN_ID}. While it is set, every technician token
 * without the attribute acts as that technician, so remove the variable once the User Pool assigns
 * the attribute. Disabled when the variable is empty (the default).
 */
@Configuration
public class TechnicianFallbackConfig {

    private static final Logger LOG = LoggerFactory.getLogger(TechnicianFallbackConfig.class);

    private final String rawFallbackId;

    public TechnicianFallbackConfig(@Value("${fleetops.security.dev-fallback-technician-id:}") String rawFallbackId) {
        this.rawFallbackId = rawFallbackId;
    }

    @PostConstruct
    void apply() {
        if (rawFallbackId == null || rawFallbackId.isBlank()) {
            AuthenticatedTechnician.useFallbackTechnician(null);
            return;
        }
        UUID fallbackId;
        try {
            fallbackId = UUID.fromString(rawFallbackId.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("DEV_FALLBACK_TECHNICIAN_ID debe ser el UUID de un técnico registrado", ex);
        }
        AuthenticatedTechnician.useFallbackTechnician(fallbackId);
        LOG.warn("MODO PRUEBA: los técnicos sin custom:technician_id actúan como el técnico {} "
                + "(DEV_FALLBACK_TECHNICIAN_ID). Quitar la variable en cuanto Cognito asigne el atributo.", fallbackId);
    }
}
