package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Validador utilitario para identificadores UUID v4 estrictos en la capa web.
 */
public final class UuidValidator {

    private static final Pattern UUID_V4_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$"
    );
    private static final String INVALID_REQUEST_MESSAGE =
            "Estructura de solicitud inválida o campos requeridos ausentes";

    private UuidValidator() {
    }

    public static UUID parseUuidV4(String rawId, String fieldName) {
        if (rawId == null || !UUID_V4_PATTERN.matcher(rawId).matches()) {
            throw new InvalidRequestException(fieldName, "FORMATO_INVALIDO", INVALID_REQUEST_MESSAGE);
        }
        return UUID.fromString(rawId);
    }
}
