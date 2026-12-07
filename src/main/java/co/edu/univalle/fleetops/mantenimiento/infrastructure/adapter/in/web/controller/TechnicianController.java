package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ManageTechniciansUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.RegisterTechnicianRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.TechnicianPageResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.TechnicianResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.TechnicianWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Adaptador de entrada REST para el alta y la consulta de técnicos. */
@RestController
@RequestMapping("/technicians")
@Tag(name = "Técnicos", description = "Alta y consulta de técnicos; las credenciales se gestionan en Cognito")
public class TechnicianController {

    private static final String INVALID_REQUEST_MESSAGE =
            "Estructura de solicitud inválida o campos requeridos ausentes";
    private static final String RANGE_ERROR_CODE = "RANGO_INVALIDO";
    private static final int MAX_PAGE_SIZE = 100;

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

    @GetMapping
    @Operation(summary = "Listar técnicos",
            description = "Consulta paginada de técnicos, opcionalmente filtrada por is_active. "
                    + "El id de cada técnico es el que se usa en tecnico_id al asignar una orden.")
    public ResponseEntity<TechnicianPageResponse> listTechnicians(
            @RequestParam(name = "is_active", required = false) Boolean isActive,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        if (page < 1) {
            throw new InvalidRequestException("page", RANGE_ERROR_CODE, INVALID_REQUEST_MESSAGE);
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("size", RANGE_ERROR_CODE, INVALID_REQUEST_MESSAGE);
        }
        List<Technician> technicians = manageTechniciansUseCase.listTechnicians(isActive, page, size);
        return ResponseEntity.ok(mapper.toPageResponse(technicians, page, size));
    }
}
