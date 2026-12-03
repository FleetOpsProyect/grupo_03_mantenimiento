package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HU-05 / HU-07: Consulta paginada y filtrada de órdenes de mantenimiento.
 */
@Service
public class QueryOrdersService implements QueryOrdersUseCase {

    private final OrderRepositoryPort orderRepository;

    public QueryOrdersService(OrderRepositoryPort orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public PagedOrdersResult queryOrders(OrderFilter filter) {
        OrderFilter effectiveFilter = filter != null
                ? filter
                : new OrderFilter(null, null, null, null, 1, 20);
        return orderRepository.queryOrders(effectiveFilter);
    }
}
