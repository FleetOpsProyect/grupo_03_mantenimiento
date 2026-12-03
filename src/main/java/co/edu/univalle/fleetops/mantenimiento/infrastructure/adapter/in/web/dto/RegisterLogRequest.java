package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Cuerpo de POST /maintenance/{id}/logs (HU-09), en snake_case.
 * Aquí solo se valida la forma (400); el estado de la orden y el autor los valida el caso de uso.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record RegisterLogRequest(
        @NotBlank String logType,
        @NotBlank @Size(min = 10, max = 500) @JsonAlias("descripcion") String notes,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal costDelta,
        @JsonAlias("tecnico_id") UUID technicianId,
        @Valid @Size(max = 10) List<Attachment> attachments
) {

    /** Metadatos de un adjunto: la carga real del archivo queda fuera del alcance del caso. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Attachment(
            @NotBlank @Size(max = 1000) @Pattern(regexp = "^https?://\\S+$") String fileUrl,
            @NotBlank @Size(max = 255) String fileName,
            @Size(max = 100) String mimeType,
            @PositiveOrZero Long fileSizeBytes
    ) {
    }
}
