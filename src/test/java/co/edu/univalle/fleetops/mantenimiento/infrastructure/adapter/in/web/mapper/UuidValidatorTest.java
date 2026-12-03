package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UuidValidatorTest {

    @Test
    @DisplayName("Acepta UUID v4 válido en minúsculas y mayúsculas")
    void shouldAcceptValidUuidV4() {
        UUID generated = UUID.randomUUID();
        assertEquals(generated, UuidValidator.parseUuidV4(generated.toString(), "technician_id"));
        assertEquals(generated, UuidValidator.parseUuidV4(generated.toString().toUpperCase(), "technician_id"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "123-abc",
            "   ",
            "550e8400-e29b-11d4-a716-446655440000", // v1
            "550e8400-e29b-21d4-a716-446655440000", // v2
            "550e8400-e29b-31d4-a716-446655440000", // v3
            "550e8400-e29b-51d4-a716-446655440000", // v5
            "550e8400-e29b-41d4-0716-446655440000"  // variante inválida
    })
    @DisplayName("Rechaza valores nulos, malformados o UUID no-v4 con FORMATO_INVALIDO")
    void shouldRejectInvalidOrNonV4Uuids(String raw) {
        InvalidRequestException ex = assertThrows(InvalidRequestException.class,
                () -> UuidValidator.parseUuidV4(raw, "technician_id"));

        assertEquals("technician_id", ex.getField());
        assertEquals("FORMATO_INVALIDO", ex.getCode());
    }
}
