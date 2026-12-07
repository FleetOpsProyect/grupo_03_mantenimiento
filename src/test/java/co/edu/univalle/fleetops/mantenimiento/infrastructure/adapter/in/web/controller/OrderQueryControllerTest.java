package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@Import({OrderDetailWebMapper.class, OrderQueryWebMapper.class, SecurityConfig.class})
@WithMockUser(roles = {"FLEET_ADMIN", "MAINTENANCE_TECHNICIAN"})
class OrderQueryControllerTest {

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

    private static Map<String, Object> buildSummary(long pending, long inProgress, long completed,
                                                    long preventive, long corrective, Double avgHours) {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        byStatus.put("PROGRAMADO_PENDIENTE", pending);
        byStatus.put("EN_PROCESO", inProgress);
        byStatus.put("COMPLETADO", completed);

        Map<String, Long> byType = new LinkedHashMap<>();
        byType.put("PREVENTIVO", preventive);
        byType.put("CORRECTIVO", corrective);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("by_status", byStatus);
        summary.put("by_type", byType);
        summary.put("avg_repair_hours", avgHours);
        return summary;
    }

    @Test
    @DisplayName("HU-07 CA-1/CA-2: GET /maintenance/my_orders retorna 200 OK con órdenes y resumen en snake_case")
    void shouldReturn200WithAssignedOrdersAndSummary() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        UUID technicianId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.of(2026, 12, 2, 18, 0, 0);

        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(orderId)
                .vehicleId(vehicleId)
                .technicianId(technicianId)
                .maintenanceType(MaintenanceType.PREVENTIVE)
                .status(MaintenanceStatus.SCHEDULED_PENDING)
                .origin(MaintenanceOrigin.SCHEDULER)
                .currentMileage(20000)
                .description("Revisión preventiva 20,000 km")
                .assignedWorkshop("Taller Central")
                .totalCost(BigDecimal.ZERO)
                .createdAt(now)
                .updatedAt(now)
                .build();

        PagedOrdersResult result = new PagedOrdersResult(
                List.of(order),
                1,
                20,
                1L,
                1,
                buildSummary(1L, 0L, 0L, 1L, 0L, null)
        );

        when(queryOrdersUseCase.queryOrders(any(OrderFilter.class))).thenReturn(result);

        mockMvc.perform(get("/maintenance/my_orders")
                        .param("technician_id", technicianId.toString())
                        .param("status", "PROGRAMADO_PENDIENTE")
                        .param("page", "1")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido", hasSize(1)))
                .andExpect(jsonPath("$.contenido[0].id", is(orderId.toString())))
                .andExpect(jsonPath("$.contenido[0].vehicle_id", is(vehicleId.toString())))
                .andExpect(jsonPath("$.contenido[0].technician_id", is(technicianId.toString())))
                .andExpect(jsonPath("$.contenido[0].maintenance_type", is("PREVENTIVE")))
                .andExpect(jsonPath("$.contenido[0].status", is("SCHEDULED_PENDING")))
                .andExpect(jsonPath("$.contenido[0].origin", is("SCHEDULER")))
                .andExpect(jsonPath("$.page", is(1)))
                .andExpect(jsonPath("$.size", is(20)))
                .andExpect(jsonPath("$.total", is(1)))
                .andExpect(jsonPath("$.resumen.by_status.PROGRAMADO_PENDIENTE", is(1)))
                .andExpect(jsonPath("$.resumen.by_status.EN_PROCESO", is(0)))
                .andExpect(jsonPath("$.resumen.by_status.COMPLETADO", is(0)))
                .andExpect(jsonPath("$.resumen.by_type.PREVENTIVO", is(1)))
                .andExpect(jsonPath("$.resumen.by_type.CORRECTIVO", is(0)))
                .andExpect(jsonPath("$.resumen.avg_repair_hours", nullValue()));

        verify(queryOrdersUseCase).queryOrders(new OrderFilter(
                MaintenanceStatus.SCHEDULED_PENDING, null, null, technicianId, 1, 20));
    }

    @Test
    @DisplayName("HU-07 CA-4: retorna 200 OK con contenido vacío y totalizadores en cero cuando no hay órdenes")
    void shouldReturn200WithEmptyContentAndZeroCounters() throws Exception {
        UUID technicianId = UUID.randomUUID();
        PagedOrdersResult emptyResult = new PagedOrdersResult(
                List.of(),
                1,
                20,
                0L,
                0,
                buildSummary(0L, 0L, 0L, 0L, 0L, null)
        );

        when(queryOrdersUseCase.queryOrders(any(OrderFilter.class))).thenReturn(emptyResult);

        mockMvc.perform(get("/maintenance/my_orders")
                        .param("tecnico_id", technicianId.toString())
                        .param("estado", "EN_PROCESO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido", hasSize(0)))
                .andExpect(jsonPath("$.page", is(1)))
                .andExpect(jsonPath("$.size", is(20)))
                .andExpect(jsonPath("$.total", is(0)))
                .andExpect(jsonPath("$.resumen.by_status.PROGRAMADO_PENDIENTE", is(0)))
                .andExpect(jsonPath("$.resumen.by_status.EN_PROCESO", is(0)))
                .andExpect(jsonPath("$.resumen.by_status.COMPLETADO", is(0)))
                .andExpect(jsonPath("$.resumen.by_type.PREVENTIVO", is(0)))
                .andExpect(jsonPath("$.resumen.by_type.CORRECTIVO", is(0)));

        verify(queryOrdersUseCase).queryOrders(new OrderFilter(
                MaintenanceStatus.IN_PROGRESS, null, null, technicianId, 1, 20));
    }

    @Test
    @DisplayName("HU-07 CA-3: rechaza technician_id faltante con 400 Bad Request sin consultar BD")
    void shouldReturn400WhenTechnicianIdMissing() throws Exception {
        mockMvc.perform(get("/maintenance/my_orders"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.errores[0].campo", is("technician_id")))
                .andExpect(jsonPath("$.errores[0].codigo", is("CAMPO_REQUERIDO")));

        verifyNoInteractions(queryOrdersUseCase);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "123-abc",
            "550e8400-e29b-11d4-a716-446655440000", // UUID v1
            "550e8400-e29b-31d4-a716-446655440000"  // UUID v3
    })
    @DisplayName("HU-07 CA-3: rechaza technician_id malformado o UUID no-v4 con 400 Bad Request sin consultar BD")
    void shouldReturn400WhenTechnicianIdInvalidOrNotV4(String invalidId) throws Exception {
        mockMvc.perform(get("/maintenance/my_orders")
                        .param("technician_id", invalidId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.errores[0].campo", is("technician_id")))
                .andExpect(jsonPath("$.errores[0].codigo", is("FORMATO_INVALIDO")));

        verifyNoInteractions(queryOrdersUseCase);
    }

    @ParameterizedTest
    @ValueSource(strings = {"COMPLETADO", "COMPLETED", "CANCELADO", "ESTADO_INVALIDO"})
    @DisplayName("HU-07 CA-3: rechaza estados ajenos al catálogo del técnico con 400 Bad Request sin consultar BD")
    void shouldReturn400WhenStatusNotAllowedForTechnician(String invalidStatus) throws Exception {
        mockMvc.perform(get("/maintenance/my_orders")
                        .param("technician_id", UUID.randomUUID().toString())
                        .param("status", invalidStatus))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.errores[0].campo", is("status")))
                .andExpect(jsonPath("$.errores[0].codigo", is("VALOR_NO_PERMITIDO")));

        verifyNoInteractions(queryOrdersUseCase);
    }

    @Test
    @DisplayName("HU-07 CA-3: rechaza page o size inválidos con 400 Bad Request sin consultar BD")
    void shouldReturn400WhenPaginationOutOfRange() throws Exception {
        String techId = UUID.randomUUID().toString();

        mockMvc.perform(get("/maintenance/my_orders")
                        .param("technician_id", techId)
                        .param("page", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo", is("page")))
                .andExpect(jsonPath("$.errores[0].codigo", is("RANGO_INVALIDO")));

        mockMvc.perform(get("/maintenance/my_orders")
                        .param("technician_id", techId)
                        .param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo", is("size")))
                .andExpect(jsonPath("$.errores[0].codigo", is("RANGO_INVALIDO")));

        verifyNoInteractions(queryOrdersUseCase);
    }

    @Test
    @DisplayName("Solo se expone ruta en inglés: GET /mantenimientos responde 404 sin tocar el caso de uso")
    void shouldNotExposeSpanishListRoute() throws Exception {
        mockMvc.perform(get("/mantenimientos"))
                .andExpect(status().isNotFound());

        verifyNoInteractions(queryOrdersUseCase);
    }

    @Test
    @DisplayName("HU-07 CA-5: retorna 503 Service Unavailable ante interrupción de BD")
    void shouldReturn503WhenDatabaseDown() throws Exception {
        when(queryOrdersUseCase.queryOrders(any()))
                .thenThrow(new QueryTimeoutException("Conexión perdida con Supabase"));

        mockMvc.perform(get("/maintenance/my_orders")
                        .param("technician_id", UUID.randomUUID().toString()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo", is("SERVICE_UNAVAILABLE")))
                .andExpect(jsonPath("$.mensaje", is("Servicio no disponible temporalmente, intente más tarde")));
    }

    @Test
    @DisplayName("HU-07 CA-5: retorna 500 Internal Server Error ante error inesperado")
    void shouldReturn500OnUnexpectedError() throws Exception {
        when(queryOrdersUseCase.queryOrders(any()))
                .thenThrow(new IllegalStateException("Fallo interno inesperado"));

        mockMvc.perform(get("/maintenance/my_orders")
                        .param("technician_id", UUID.randomUUID().toString()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo", is("INTERNAL_ERROR")))
                .andExpect(jsonPath("$.mensaje", is("Error interno del servidor")));
    }
}
