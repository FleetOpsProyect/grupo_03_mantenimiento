package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.GetOrderDetailUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.OrderFilter;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.PagedOrdersResult;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterManualOrderUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateOrderStatusUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderDetailWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderQueryWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HU-05: GET /maintenance, consulta de órdenes con filtros dinámicos para el administrador de flota. */
@WebMvcTest(OrderController.class)
@Import({OrderDetailWebMapper.class, OrderQueryWebMapper.class, SecurityConfig.class})
@WithMockUser(roles = "FLEET_ADMIN")
class OrderSearchControllerTest {

    private static final String URL = "/maintenance";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegisterManualOrderUseCase registerManualOrderUseCase;

    @MockitoBean
    private UpdateOrderStatusUseCase updateOrderStatusUseCase;

    @MockitoBean
    private GetOrderDetailUseCase getOrderDetailUseCase;

    @MockitoBean
    private QueryOrdersUseCase queryOrdersUseCase;

    private OrderFilter capturedFilter() {
        ArgumentCaptor<OrderFilter> filter = ArgumentCaptor.forClass(OrderFilter.class);
        verify(queryOrdersUseCase).queryOrders(filter.capture());
        return filter.getValue();
    }

    private void givenEmptyResult() {
        when(queryOrdersUseCase.queryOrders(any(OrderFilter.class)))
                .thenReturn(new PagedOrdersResult(List.of(), 1, 20, 0, 0, Map.of()));
    }

    @Test
    @DisplayName("Sin filtros lista todas las órdenes en la página 1 de 20")
    void shouldListAllOrdersWithoutFilters() throws Exception {
        UUID orderId = UUID.randomUUID();
        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(orderId)
                .vehicleId(UUID.randomUUID())
                .maintenanceType(MaintenanceType.CORRECTIVE)
                .status(MaintenanceStatus.COMPLETED)
                .origin(MaintenanceOrigin.INCIDENT)
                .totalCost(BigDecimal.TEN)
                .createdAt(LocalDateTime.of(2026, 12, 6, 9, 0))
                .build();
        when(queryOrdersUseCase.queryOrders(any(OrderFilter.class)))
                .thenReturn(new PagedOrdersResult(List.of(order), 1, 20, 1, 1, Map.of()));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido", hasSize(1)))
                .andExpect(jsonPath("$.contenido[0].id", is(orderId.toString())))
                .andExpect(jsonPath("$.contenido[0].status", is("COMPLETED")))
                .andExpect(jsonPath("$.total", is(1)))
                .andExpect(jsonPath("$.resumen.by_status").exists());

        assertThat(capturedFilter()).isEqualTo(new OrderFilter(null, null, null, null, 1, 20));
    }

    @Test
    @DisplayName("Aplica los filtros de estado, tipo, vehículo, técnico y paginación")
    void shouldApplyAllFilters() throws Exception {
        givenEmptyResult();
        UUID vehicleId = UUID.randomUUID();
        UUID technicianId = UUID.randomUUID();

        mockMvc.perform(get(URL)
                        .param("estado", "COMPLETADO")
                        .param("tipo_mantenimiento", "CORRECTIVO")
                        .param("vehiculo_id", vehicleId.toString())
                        .param("tecnico_id", technicianId.toString())
                        .param("page", "2")
                        .param("size", "50"))
                .andExpect(status().isOk());

        assertThat(capturedFilter()).isEqualTo(new OrderFilter(MaintenanceStatus.COMPLETED,
                MaintenanceType.CORRECTIVE, vehicleId, technicianId, 2, 50));
    }

    @ParameterizedTest(name = "estado={0} -> {1}")
    @CsvSource({
            "PROGRAMADO_PENDIENTE, SCHEDULED_PENDING",
            "en_proceso,           IN_PROGRESS",
            "COMPLETED,            COMPLETED"
    })
    @DisplayName("Acepta el estado en español o en inglés, sin importar mayúsculas")
    void shouldAcceptStatusValues(String value, MaintenanceStatus expected) throws Exception {
        givenEmptyResult();

        mockMvc.perform(get(URL).param("estado", value)).andExpect(status().isOk());

        assertThat(capturedFilter().status()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "tipo_mantenimiento={0} -> {1}")
    @CsvSource({
            "PREVENTIVO, PREVENTIVE",
            "corrective, CORRECTIVE"
    })
    @DisplayName("Acepta el tipo de mantenimiento en español o en inglés")
    void shouldAcceptMaintenanceTypeValues(String value, MaintenanceType expected) throws Exception {
        givenEmptyResult();

        mockMvc.perform(get(URL).param("tipo_mantenimiento", value)).andExpect(status().isOk());

        assertThat(capturedFilter().maintenanceType()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}={1} responde 400")
    @CsvSource({
            "estado,             CANCELADO",
            "tipo_mantenimiento, URGENTE",
            "vehiculo_id,        123-abc",
            "tecnico_id,         no-es-uuid",
            "page,               0",
            "size,               101"
    })
    @DisplayName("Un filtro inválido responde 400 indicando el campo")
    void shouldRejectInvalidFilter(String field, String value) throws Exception {
        mockMvc.perform(get(URL).param(field, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo", is(field)));

        verifyNoInteractions(queryOrdersUseCase);
    }

    @Test
    @WithMockUser(roles = "MAINTENANCE_TECHNICIAN")
    @DisplayName("Un técnico no puede consultar todas las órdenes (403)")
    void shouldForbidTechnicianRole() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isForbidden());

        verifyNoInteractions(queryOrdersUseCase);
    }
}
