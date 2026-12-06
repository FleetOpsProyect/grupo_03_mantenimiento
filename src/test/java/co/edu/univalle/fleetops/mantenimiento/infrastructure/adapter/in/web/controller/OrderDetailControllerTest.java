package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLogAttachment;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.LogType;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.GetOrderDetailUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase;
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
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@Import({OrderDetailWebMapper.class, OrderQueryWebMapper.class, SecurityConfig.class})
@WithMockUser(roles = {"FLEET_ADMIN", "MAINTENANCE_TECHNICIAN"})
class OrderDetailControllerTest {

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

    @Test
    @DisplayName("HU-06 CA-1/CA-2: GET /maintenance/{id} retorna 200 OK con detalle completo en snake_case")
    void shouldReturn200WithFullOrderDetailInSnakeCase() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        UUID technicianId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.of(2026, 12, 2, 17, 30, 0);

        MaintenanceLogAttachment attachment = MaintenanceLogAttachment.builder()
                .id(attachmentId)
                .maintenanceLogId(logId)
                .fileUrl("https://storage.fleetops.com/evidencia.png")
                .fileName("evidencia.png")
                .mimeType("image/png")
                .fileSizeBytes(204800L)
                .createdAt(now)
                .build();

        MaintenanceLog log = MaintenanceLog.builder()
                .id(logId)
                .orderId(orderId)
                .logType(LogType.PROGRESS)
                .notes("Ajuste de frenos y cambio de líquido")
                .costDelta(new BigDecimal("180000.00"))
                .authorType("TECHNICIAN")
                .authorId(technicianId.toString())
                .authorName("Carlos Ruiz")
                .registeredAt(now)
                .attachments(List.of(attachment))
                .build();

        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(orderId)
                .vehicleId(vehicleId)
                .technicianId(technicianId)
                .maintenanceType(MaintenanceType.PREVENTIVE)
                .status(MaintenanceStatus.IN_PROGRESS)
                .origin(MaintenanceOrigin.SCHEDULER)
                .currentMileage(30000)
                .description("Revisión preventiva de 30,000 km")
                .assignedWorkshop("Taller Central")
                .totalCost(new BigDecimal("180000.00"))
                .createdAt(now.minusHours(2))
                .updatedAt(now)
                .logs(List.of(log))
                .build();

        when(getOrderDetailUseCase.getOrderDetail(orderId)).thenReturn(order);

        mockMvc.perform(get("/maintenance/{id}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(orderId.toString())))
                .andExpect(jsonPath("$.vehicle_id", is(vehicleId.toString())))
                .andExpect(jsonPath("$.technician_id", is(technicianId.toString())))
                .andExpect(jsonPath("$.maintenance_type", is("PREVENTIVE")))
                .andExpect(jsonPath("$.status", is("IN_PROGRESS")))
                .andExpect(jsonPath("$.origin", is("SCHEDULER")))
                .andExpect(jsonPath("$.current_mileage", is(30000)))
                .andExpect(jsonPath("$.description", is("Revisión preventiva de 30,000 km")))
                .andExpect(jsonPath("$.assigned_workshop", is("Taller Central")))
                .andExpect(jsonPath("$.total_cost", is(180000.0)))
                .andExpect(jsonPath("$.logs", hasSize(1)))
                .andExpect(jsonPath("$.logs[0].id", is(logId.toString())))
                .andExpect(jsonPath("$.logs[0].log_type", is("PROGRESS")))
                .andExpect(jsonPath("$.logs[0].notes", is("Ajuste de frenos y cambio de líquido")))
                .andExpect(jsonPath("$.logs[0].author_name", is("Carlos Ruiz")))
                .andExpect(jsonPath("$.logs[0].attachments", hasSize(1)))
                .andExpect(jsonPath("$.logs[0].attachments[0].id", is(attachmentId.toString())))
                .andExpect(jsonPath("$.logs[0].attachments[0].file_name", is("evidencia.png")))
                .andExpect(jsonPath("$.logs[0].attachments[0].file_size_bytes", is(204800)));

        verify(getOrderDetailUseCase).getOrderDetail(orderId);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "123-abc",
            "not-a-uuid",
            "550e8400-e29b-11d4-a716-446655440000", // UUID v1
            "550e8400-e29b-31d4-a716-446655440000"  // UUID v3
    })
    @DisplayName("HU-06 CA-4: rechaza id malformado o UUID no-v4 con 400 Bad Request sin consultar BD")
    void shouldReturn400WhenIdIsNotStrictUuidV4(String invalidId) throws Exception {
        mockMvc.perform(get("/maintenance/{id}", invalidId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.mensaje", is("Estructura de solicitud inválida o campos requeridos ausentes")))
                .andExpect(jsonPath("$.ruta", is("/maintenance/" + invalidId)))
                .andExpect(jsonPath("$.errores[0].campo", is("id")))
                .andExpect(jsonPath("$.errores[0].codigo", is("FORMATO_INVALIDO")));

        verifyNoInteractions(getOrderDetailUseCase);
    }

    @Test
    @DisplayName("HU-06 CA-3: retorna 404 Not Found con MAINTENANCE_NOT_FOUND cuando la orden no existe")
    void shouldReturn404WhenOrderNotFound() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(getOrderDetailUseCase.getOrderDetail(orderId))
                .thenThrow(new EntityNotFoundException("MAINTENANCE_NOT_FOUND",
                        "La orden de mantenimiento especificada no existe"));

        mockMvc.perform(get("/maintenance/{id}", orderId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo", is("MAINTENANCE_NOT_FOUND")))
                .andExpect(jsonPath("$.mensaje", is("La orden de mantenimiento especificada no existe")))
                .andExpect(jsonPath("$.ruta", is("/maintenance/" + orderId)));
    }

    @Test
    @DisplayName("Solo se expone la ruta en inglés: GET /mantenimientos/{id} responde 404 sin tocar el caso de uso")
    void shouldNotExposeSpanishGetRoute() throws Exception {
        mockMvc.perform(get("/mantenimientos/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound());

        verifyNoInteractions(getOrderDetailUseCase);
    }

    @Test
    @DisplayName("HU-06 CA-5: retorna 503 Service Unavailable ante fallo de base de datos")
    void shouldReturn503WhenDatabaseUnavailable() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(getOrderDetailUseCase.getOrderDetail(orderId))
                .thenThrow(new QueryTimeoutException("Conexión perdida con PostgreSQL"));

        mockMvc.perform(get("/maintenance/{id}", orderId))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo", is("SERVICE_UNAVAILABLE")))
                .andExpect(jsonPath("$.mensaje", is("Servicio no disponible temporalmente, intente más tarde")));
    }

    @Test
    @DisplayName("HU-06 CA-5: retorna 500 Internal Server Error ante excepción inesperada")
    void shouldReturn500OnUnexpectedError() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(getOrderDetailUseCase.getOrderDetail(orderId))
                .thenThrow(new IllegalStateException("Error interno no controlado"));

        mockMvc.perform(get("/maintenance/{id}", orderId))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo", is("INTERNAL_ERROR")))
                .andExpect(jsonPath("$.mensaje", is("Error interno del servidor")));
    }
}
