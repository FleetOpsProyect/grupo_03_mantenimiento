package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.GetOrderDetailUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.ProgressRepositoryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * HU-06: Consultar el detalle completo de una orden de mantenimiento,
 * incluyendo sus intervenciones de bitácora y adjuntos en orden cronológico.
 */
@Service
public class GetOrderDetailService implements GetOrderDetailUseCase {

    private final OrderRepositoryPort orderRepository;
    private final ProgressRepositoryPort progressRepository;

    public GetOrderDetailService(OrderRepositoryPort orderRepository,
                                 ProgressRepositoryPort progressRepository) {
        this.orderRepository = orderRepository;
        this.progressRepository = progressRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public MaintenanceOrder getOrderDetail(UUID orderId) {
        MaintenanceOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "MAINTENANCE_NOT_FOUND",
                        "La orden de mantenimiento especificada no existe"));

        List<MaintenanceLog> logs = progressRepository.findByOrderId(orderId);
        order.setLogs(logs != null ? logs : List.of());
        return order;
    }
}
