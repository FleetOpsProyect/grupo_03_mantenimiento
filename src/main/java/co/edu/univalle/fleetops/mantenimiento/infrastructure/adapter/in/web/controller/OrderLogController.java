package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.security.AuthenticatedTechnician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase.RegisterProgressCommand;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.LogResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.RegisterLogRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.LogWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.UuidValidator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Adaptador de entrada REST para la bitácora de avances de una orden (HU-09). */
@RestController
@Tag(name = "Órdenes de Mantenimiento", description = "Endpoints para la gestión de órdenes de trabajo")
public class OrderLogController {

    private final RegisterProgressUseCase registerProgressUseCase;
    private final LogWebMapper mapper;

    public OrderLogController(RegisterProgressUseCase registerProgressUseCase, LogWebMapper mapper) {
        this.registerProgressUseCase = registerProgressUseCase;
        this.mapper = mapper;
    }

    @PostMapping("/maintenance/{id}/logs")
    @Operation(summary = "Registrar una revisión, avance o novedad en la bitácora de una orden (HU-09)",
            description = "Solo con la orden EN_PROCESO. log_type: REVISION | AVANCE | NOVEDAD. "
                    + "El cost_delta se suma al costo total de la orden. El autor es el técnico asignado "
                    + "(o tecnico_id, que debe coincidir con él). Los adjuntos son solo metadatos y URL.")
    public ResponseEntity<LogResponse> registerLog(@PathVariable("id") String id,
                                                   @Valid @RequestBody RegisterLogRequest request) {
        UUID orderId = UuidValidator.parseUuidV4(id, "id");
        RegisterProgressCommand command = mapper.toCommand(orderId, request);
        // The author is the technician in the token, never the tecnico_id sent in the body
        RegisterProgressCommand authored = AuthenticatedTechnician.currentTechnicianId()
                .map(tokenTechnicianId -> new RegisterProgressCommand(command.orderId(), tokenTechnicianId,
                        command.logType(), command.notes(), command.costDelta(), command.attachments()))
                .orElse(command);
        MaintenanceLog log = registerProgressUseCase.registerProgress(authored);
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(log));
    }
}
