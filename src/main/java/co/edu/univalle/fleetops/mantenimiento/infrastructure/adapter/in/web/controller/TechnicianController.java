package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ManageTechniciansUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.RegisterTechnicianRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.TechnicianResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.TechnicianWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Adaptador de entrada REST para el alta de técnicos. */
@RestController
@RequestMapping("/technicians")
@Tag(name = "Técnicos", description = "Alta de técnicos; las credenciales se gestionan en Cognito")
public class TechnicianController {

    private final ManageTechniciansUseCase manageTechniciansUseCase;
    private final TechnicianWebMapper mapper;

    public TechnicianController(ManageTechniciansUseCase manageTechniciansUseCase, TechnicianWebMapper mapper) {
        this.manageTechniciansUseCase = manageTechniciansUseCase;
        this.mapper = mapper;
    }

    @PostMapping
    @Operation(summary = "Registrar un técnico",
            description = "Devuelve el id que se debe guardar en el atributo custom:technician_id del usuario de Cognito.")
    public ResponseEntity<TechnicianResponse> registerTechnician(@Valid @RequestBody RegisterTechnicianRequest request) {
        Technician created = manageTechniciansUseCase.registerTechnician(mapper.toDomain(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(created));
    }
}
