package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.VehicleSyncException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterManualOrderUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.VehicleServiceClientPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

@Service
public class RegisterManualOrderService implements RegisterManualOrderUseCase {

    private static final ZoneId BOGOTA_ZONE = ZoneId.of("America/Bogota");

    private final OrderRepositoryPort orderRepositoryPort;
    private final VehicleServiceClientPort vehicleServiceClientPort;
    private final TechnicianAssignmentService assignmentService;

    public RegisterManualOrderService(OrderRepositoryPort orderRepositoryPort,
                                      VehicleServiceClientPort vehicleServiceClientPort,
                                      TechnicianAssignmentService assignmentService) {
        this.orderRepositoryPort = orderRepositoryPort;
        this.vehicleServiceClientPort = vehicleServiceClientPort;
        this.assignmentService = assignmentService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MaintenanceOrder registerManualOrder(MaintenanceOrder order) {
        if (order.getVehicleId() == null) {
            throw new IllegalArgumentException("El vehiculo_id es obligatorio");
        }

        // 1. Consultar sincronamente al microservicio de Vehiculos
        Optional<VehicleServiceClientPort.VehicleSummary> vehicleOpt =
                vehicleServiceClientPort.getVehicleById(order.getVehicleId());

        if (vehicleOpt.isEmpty()) {
            throw new EntityNotFoundException("El vehículo especificado no existe en el sistema");
        }

        VehicleServiceClientPort.VehicleSummary vehicle = vehicleOpt.get();
        if (vehicle.mileage() != null) {
            order.setCurrentMileage(vehicle.mileage());
        }
        order.setVehiclePlate(vehicle.plate());

        // 2. Asignar estado inicial PENDIENTE (SCHEDULED_PENDING) y origen MANUAL
        order.setStatus(MaintenanceStatus.SCHEDULED_PENDING);
        order.setOrigin(MaintenanceOrigin.MANUAL);
        LocalDateTime now = LocalDateTime.now(BOGOTA_ZONE);
        if (order.getCreatedAt() == null) {
            order.setCreatedAt(now);
        }
        order.setUpdatedAt(now);

        // Keeps the technician chosen by the admin, or picks the least loaded one
        Optional<TechnicianAssignmentService.Assignment> assignment = assignmentService.assignOnCreation(order);

        // 3. Persistir la orden de mantenimiento
        MaintenanceOrder savedOrder = orderRepositoryPort.save(order);

        // 4. Notificar a Vehiculos para cambiar su estado a EN_MANTENIMIENTO
        boolean vehicleUpdated = vehicleServiceClientPort.updateVehicleStatus(
                order.getVehicleId(),
                savedOrder.getId(),
                "EN_MANTENIMIENTO"
        );

        if (!vehicleUpdated) {
            // Provoca rollback inmediato de la transaccion de base de datos
            throw new VehicleSyncException("Error de sincronización con el servicio de vehículos");
        }

        // Same transaction: the event is stored only if the order is committed
        assignment.ifPresent(value -> assignmentService.storeAssignedEvent(savedOrder, value, null));
        return savedOrder;
    }
}
