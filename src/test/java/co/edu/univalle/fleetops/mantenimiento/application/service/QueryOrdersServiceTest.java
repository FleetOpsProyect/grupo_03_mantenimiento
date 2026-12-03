package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.OrderFilter;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.PagedOrdersResult;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QueryOrdersServiceTest {

    @Mock
    private OrderRepositoryPort orderRepository;

    private QueryOrdersService service;

    @BeforeEach
    void setUp() {
        service = new QueryOrdersService(orderRepository);
    }

    @Test
    @DisplayName("HU-07: delega el filtro y retorna las órdenes paginadas con su resumen")
    void shouldDelegateQueryOrdersToRepository() {
        UUID technicianId = UUID.randomUUID();
        OrderFilter filter = new OrderFilter(
                MaintenanceStatus.SCHEDULED_PENDING,
                null,
                null,
                technicianId,
                1,
                20
        );

        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(UUID.randomUUID())
                .vehicleId(UUID.randomUUID())
                .technicianId(technicianId)
                .maintenanceType(MaintenanceType.PREVENTIVE)
                .status(MaintenanceStatus.SCHEDULED_PENDING)
                .origin(MaintenanceOrigin.SCHEDULER)
                .build();

        PagedOrdersResult expected = new PagedOrdersResult(
                List.of(order),
                1,
                20,
                1L,
                1,
                Map.of(
                        "by_status", Map.of("PROGRAMADO_PENDIENTE", 1L, "EN_PROCESO", 0L, "COMPLETADO", 0L),
                        "by_type", Map.of("PREVENTIVO", 1L, "CORRECTIVO", 0L)
                )
        );

        when(orderRepository.queryOrders(filter)).thenReturn(expected);

        PagedOrdersResult result = service.queryOrders(filter);

        assertNotNull(result);
        assertEquals(1, result.content().size());
        assertEquals(1L, result.totalElements());
        verify(orderRepository).queryOrders(filter);
    }

    @Test
    @DisplayName("HU-07: usa filtro por defecto (page=1, size=20) cuando el filtro recibido es null")
    void shouldUseDefaultFilterWhenNull() {
        PagedOrdersResult emptyResult = new PagedOrdersResult(List.of(), 1, 20, 0L, 0, Map.of());
        when(orderRepository.queryOrders(any())).thenReturn(emptyResult);

        PagedOrdersResult result = service.queryOrders(null);

        assertTrue(result.content().isEmpty());
        ArgumentCaptor<OrderFilter> captor = ArgumentCaptor.forClass(OrderFilter.class);
        verify(orderRepository).queryOrders(captor.capture());
        assertEquals(1, captor.getValue().page());
        assertEquals(20, captor.getValue().size());
    }

    @Test
    @DisplayName("HU-07 CA-5: propaga DataAccessException ante fallos de base de datos")
    void shouldPropagateDataAccessException() {
        OrderFilter filter = new OrderFilter(null, null, null, UUID.randomUUID(), 1, 20);
        when(orderRepository.queryOrders(filter)).thenThrow(new QueryTimeoutException("DB timeout"));

        assertThrows(QueryTimeoutException.class, () -> service.queryOrders(filter));
    }
}
