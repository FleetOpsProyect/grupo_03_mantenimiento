package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class OrderUpdateResponse {

    @JsonProperty("orden_id")
    private UUID ordenId;

    @JsonProperty("estado")
    private String estado;

    @JsonProperty("tecnico_id")
    private UUID tecnicoId;

    @JsonProperty("mensaje")
    private String mensaje;
}
