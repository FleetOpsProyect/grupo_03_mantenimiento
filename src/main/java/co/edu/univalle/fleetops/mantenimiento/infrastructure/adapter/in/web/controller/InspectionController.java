package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ExecutePreventiveInspectionUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Manual trigger of the preventive inspection (HU-02) that otherwise runs on the daily scheduler.
 * Runs synchronously: when it answers, the orders for the due vehicles are already created.
 */
@RestController
@Tag(name = "Inspección preventiva", description = "HU-02: ejecución manual del escaneo preventivo")
public class InspectionController {

    private final ExecutePreventiveInspectionUseCase inspectionUseCase;

    public InspectionController(ExecutePreventiveInspectionUseCase inspectionUseCase) {
        this.inspectionUseCase = inspectionUseCase;
    }

    @PostMapping("/maintenance/inspections")
    @Operation(summary = "Ejecutar ahora la inspección preventiva (HU-02)",
            description = "Evalúa la flota activa de MS Vehículos contra las reglas preventivas y crea las órdenes "
                    + "de los vehículos que cumplen un umbral, igual que el scheduler diario. Responde 204 al "
                    + "terminar, 409 si ya hay una inspección en curso y 503 si MS Vehículos no responde.")
    public ResponseEntity<Void> runInspection() {
        inspectionUseCase.executeInspection();
        return ResponseEntity.noContent().build();
    }
}
