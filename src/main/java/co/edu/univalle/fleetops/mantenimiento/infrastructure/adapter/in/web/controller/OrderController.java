package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.security.AuthenticatedTechnician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.GetOrderDetailUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.OrderFilter;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.PagedOrdersResult;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterManualOrderUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateOrderStatusUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.AssignTechnicianRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.CreateManualOrderRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.CreateManualOrderResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderDetailResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.OrderUpdateResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.PagedOrdersResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.UpdateOrderStatusRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderDetailWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderQueryWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping
@Tag(name = "Órdenes de Mantenimiento", description = "Endpoints para la gestión de órdenes de trabajo")
public class OrderController {

    private static final String INVALID_STATUS_MESSAGE = "El estado debe ser EN_PROCESO o COMPLETADO";

    private final RegisterManualOrderUseCase registerManualOrderUseCase;
    private final UpdateOrderStatusUseCase updateOrderStatusUseCase;
    private final GetOrderDetailUseCase getOrderDetailUseCase;
    private final QueryOrdersUseCase queryOrdersUseCase;
    private final OrderDetailWebMapper orderDetailWebMapper;
    private final OrderQueryWebMapper orderQueryWebMapper;

    public OrderController(RegisterManualOrderUseCase registerManualOrderUseCase,
                           UpdateOrderStatusUseCase updateOrderStatusUseCase,
                           GetOrderDetailUseCase getOrderDetailUseCase,
                           QueryOrdersUseCase queryOrdersUseCase,
                           OrderDetailWebMapper orderDetailWebMapper,
                           OrderQueryWebMapper orderQueryWebMapper) {
        this.registerManualOrderUseCase = registerManualOrderUseCase;
        this.updateOrderStatusUseCase = updateOrderStatusUseCase;
        this.getOrderDetailUseCase = getOrderDetailUseCase;
        this.queryOrdersUseCase = queryOrdersUseCase;
        this.orderDetailWebMapper = orderDetailWebMapper;
        this.orderQueryWebMapper = orderQueryWebMapper;
    }

    @GetMapping("/maintenance/my_orders")
    @Operation(summary = "Listar órdenes de mantenimiento asignadas a un técnico (HU-07)",
            description = "Consulta paginada de las órdenes asignadas al técnico autenticado (atributo "
                    + "custom:technician_id del token de Cognito), con filtrado opcional por estado "
                    + "(PROGRAMADO_PENDIENTE o EN_PROCESO) y bloque resumen. Con un token de técnico se ignora "
                    + "technician_id (o alias tecnico_id).")
    public ResponseEntity<PagedOrdersResponse> getMyOrders(
            @RequestParam(name = "technician_id", required = false) String technicianId,
            @RequestParam(name = "tecnico_id", required = false) String tecnicoId,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        // A technician only sees their own orders: the token identity replaces the query parameters
        Optional<UUID> tokenTechnicianId = AuthenticatedTechnician.currentTechnicianId();
        OrderFilter filter = tokenTechnicianId
                .map(id -> orderQueryWebMapper.toMyOrdersFilter(id.toString(), null, status, estado, page, size))
                .orElseGet(() -> orderQueryWebMapper.toMyOrdersFilter(
                        technicianId, tecnicoId, status, estado, page, size));
        PagedOrdersResult result = queryOrdersUseCase.queryOrders(filter);
        return ResponseEntity.ok(orderQueryWebMapper.toPagedResponse(result));
    }

    @GetMapping("/maintenance")
    @Operation(summary = "Consultar órdenes de mantenimiento con filtros dinámicos (HU-05)",
            description = "Consulta paginada de todas las órdenes, ordenadas de la más reciente a la más antigua. "
                    + "Filtros opcionales y combinables: estado (PROGRAMADO_PENDIENTE, EN_PROCESO o COMPLETADO), "
                    + "tipo_mantenimiento (PREVENTIVO o CORRECTIVO), vehiculo_id y tecnico_id. "
                    + "Incluye un bloque resumen por estado y tipo.")
    public ResponseEntity<PagedOrdersResponse> searchOrders(
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "tipo_mantenimiento", required = false) String tipoMantenimiento,
            @RequestParam(name = "vehiculo_id", required = false) String vehiculoId,
            @RequestParam(name = "tecnico_id", required = false) String tecnicoId,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        OrderFilter filter = orderQueryWebMapper.toOrdersFilter(
                estado, tipoMantenimiento, vehiculoId, tecnicoId, page, size);
        PagedOrdersResult result = queryOrdersUseCase.queryOrders(filter);
        return ResponseEntity.ok(orderQueryWebMapper.toPagedResponse(result));
    }

    @GetMapping("/maintenance/{id}")
    @Operation(summary = "Consultar el detalle completo de una orden de mantenimiento (HU-06)",
            description = "Retorna la orden con sus intervenciones de bitácora y adjuntos en orden cronológico. "
                    + "Exige formato UUID v4 estricto en el identificador de ruta.")
    public ResponseEntity<OrderDetailResponse> getOrderDetail(@PathVariable("id") String id) {
        UUID orderId = orderDetailWebMapper.parseUuidV4(id);
        MaintenanceOrder order = getOrderDetailUseCase.getOrderDetail(orderId);
        return ResponseEntity.ok(orderDetailWebMapper.toDetailResponse(order));
    }

    @PutMapping("/maintenance/{id}/status")
    @Operation(summary = "Iniciar o completar una orden de mantenimiento (HU-08)",
            description = "Transiciones permitidas: PROGRAMADO_PENDIENTE -> EN_PROCESO -> COMPLETADO. "
                    + "Completar exige un técnico asignado y publica maintenance_completed_event "
                    + "para que Vehículos reactive la unidad.")
    public ResponseEntity<OrderUpdateResponse> updateStatus(
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateOrderStatusRequest request) {

        MaintenanceOrder order = updateOrderStatusUseCase.updateStatus(id, parseStatus(request.getEstado()),
                AuthenticatedTechnician.currentTechnicianId().orElse(null));
        String message = order.getStatus() == MaintenanceStatus.COMPLETED
                ? "Orden de mantenimiento completada exitosamente"
                : "Orden de mantenimiento iniciada exitosamente";

        return ResponseEntity.ok(OrderUpdateResponse.builder()
                .ordenId(order.getId())
                .estado(toSpanish(order.getStatus()))
                .mensaje(message)
                .build());
    }

    @PutMapping("/maintenance/{id}/technician")
    @Operation(summary = "Asignar el técnico responsable de una orden")
    public ResponseEntity<OrderUpdateResponse> assignTechnician(
            @PathVariable("id") UUID id,
            @Valid @RequestBody AssignTechnicianRequest request) {

        MaintenanceOrder order = updateOrderStatusUseCase.assignTechnician(id, request.getTecnicoId());

        return ResponseEntity.ok(OrderUpdateResponse.builder()
                .ordenId(order.getId())
                .estado(toSpanish(order.getStatus()))
                .tecnicoId(order.getTechnicianId())
                .mensaje("Técnico asignado exitosamente")
                .build());
    }

    private static MaintenanceStatus parseStatus(String value) {
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "EN_PROCESO", "IN_PROGRESS" -> MaintenanceStatus.IN_PROGRESS;
            case "COMPLETADO", "COMPLETED" -> MaintenanceStatus.COMPLETED;
            default -> throw new InvalidRequestException("estado", "VALOR_NO_PERMITIDO", INVALID_STATUS_MESSAGE);
        };
    }

    private static String toSpanish(MaintenanceStatus status) {
        return switch (status) {
            case SCHEDULED_PENDING -> "PROGRAMADO_PENDIENTE";
            case IN_PROGRESS -> "EN_PROCESO";
            case COMPLETED -> "COMPLETADO";
            case CANCELLED -> "CANCELADO";
        };
    }

    @PostMapping("/maintenance")
    @Operation(summary = "Registrar orden manual extraordinaria (HU-03)")
    public ResponseEntity<CreateManualOrderResponse> createManualOrder(
            @Valid @RequestBody CreateManualOrderRequest request) {

        MaintenanceType type = ("PREVENTIVO".equalsIgnoreCase(request.getTipoMantenimiento())
                || "PREVENTIVE".equalsIgnoreCase(request.getTipoMantenimiento()))
                ? MaintenanceType.PREVENTIVE
                : MaintenanceType.CORRECTIVE;

        MaintenanceOrder order = MaintenanceOrder.builder()
                .vehicleId(request.getVehiculoId())
                .maintenanceType(type)
                .description(request.getDescripcion())
                .assignedWorkshop(request.getTallerAsignado())
                .technicianId(request.getTecnicoId())
                .build();

        MaintenanceOrder createdOrder = registerManualOrderUseCase.registerManualOrder(order);

        CreateManualOrderResponse response = CreateManualOrderResponse.builder()
                .ordenId(createdOrder.getId())
                .mensaje("Orden de mantenimiento creada exitosamente")
                .build();

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
