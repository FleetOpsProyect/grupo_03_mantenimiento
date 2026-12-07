package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.InvalidStateTransitionException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.GetOrderDetailUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterManualOrderUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateOrderStatusUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderDetailWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderQueryWebMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@Import({OrderDetailWebMapper.class, OrderQueryWebMapper.class, SecurityConfig.class})
@WithMockUser(roles = {"FLEET_ADMIN", "MAINTENANCE_TECHNICIAN"})
class OrderStatusControllerTest {

    private static final UUID ORDER_ID = UUID.randomUUID();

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

    private static String statusBody(String value) {
        return "{\"estado\": \"" + value + "\"}";
    }

    private static MaintenanceOrder order(MaintenanceStatus status) {
        return MaintenanceOrder.builder().id(ORDER_ID).status(status).build();
    }

    @ParameterizedTest
    @CsvSource({
            "EN_PROCESO, IN_PROGRESS, EN_PROCESO, Orden de mantenimiento iniciada exitosamente",
            "in_progress, IN_PROGRESS, EN_PROCESO, Orden de mantenimiento iniciada exitosamente",
            "COMPLETADO, COMPLETED, COMPLETADO, Orden de mantenimiento completada exitosamente",
            "COMPLETED, COMPLETED, COMPLETADO, Orden de mantenimiento completada exitosamente"
    })
    @DisplayName("PUT /maintenance/{id}/status responde 200 con el estado en español")
    void shouldUpdateStatus(String requested, MaintenanceStatus expected, String shown, String message) throws Exception {
        when(updateOrderStatusUseCase.updateStatus(ORDER_ID, expected, null)).thenReturn(order(expected));

        mockMvc.perform(put("/maintenance/{id}/status", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody(requested)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orden_id", is(ORDER_ID.toString())))
                .andExpect(jsonPath("$.estado", is(shown)))
                .andExpect(jsonPath("$.mensaje", is(message)));

        verify(updateOrderStatusUseCase).updateStatus(ORDER_ID, expected, null);
    }

    @ParameterizedTest
    @CsvSource({"/mantenimientos/{id}/estado", "/mantenimientos/{id}/tecnico"})
    @DisplayName("Solo se exponen las rutas en inglés: las rutas en español responden 404")
    void shouldNotExposeSpanishRoutes(String route) throws Exception {
        mockMvc.perform(put(route, ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody("EN_PROCESO")))
                .andExpect(status().isNotFound());

        verifyNoInteractions(updateOrderStatusUseCase);
    }

    @ParameterizedTest
    @CsvSource({"CANCELADO", "PROGRAMADO_PENDIENTE", "TERMINADO"})
    @DisplayName("Un estado fuera del catálogo responde 400 sin llegar al caso de uso")
    void shouldRejectUnknownStatus(String value) throws Exception {
        mockMvc.perform(put("/maintenance/{id}/status", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody(value)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo", is("estado")));

        verifyNoInteractions(updateOrderStatusUseCase);
    }

    @Test
    @DisplayName("Sin el campo estado responde 400")
    void shouldRejectMissingStatus() throws Exception {
        mockMvc.perform(put("/maintenance/{id}/status", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(updateOrderStatusUseCase);
    }

    @Test
    @DisplayName("Un id que no es UUID responde 400 sin consultar la base de datos")
    void shouldRejectInvalidId() throws Exception {
        mockMvc.perform(put("/maintenance/{id}/status", "123-abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody("EN_PROCESO")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo", is("id")));

        verifyNoInteractions(updateOrderStatusUseCase);
    }

    @Test
    @DisplayName("Una orden inexistente responde 404")
    void shouldReturn404WhenOrderDoesNotExist() throws Exception {
        when(updateOrderStatusUseCase.updateStatus(any(), any(), any()))
                .thenThrow(new EntityNotFoundException("ORDER_NOT_FOUND", "La orden de mantenimiento especificada no existe"));

        mockMvc.perform(put("/maintenance/{id}/status", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody("EN_PROCESO")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Una transición inválida responde 409")
    void shouldReturn409OnInvalidTransition() throws Exception {
        when(updateOrderStatusUseCase.updateStatus(any(), any(), any()))
                .thenThrow(new InvalidStateTransitionException("Solo se puede completar una orden EN_PROCESO"));

        mockMvc.perform(put("/maintenance/{id}/status", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody("COMPLETADO")))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Completar sin técnico asignado responde 422")
    void shouldReturn422WithoutTechnician() throws Exception {
        when(updateOrderStatusUseCase.updateStatus(any(), any(), any()))
                .thenThrow(new BusinessRuleException("TECHNICIAN_REQUIRED", "La orden no tiene un técnico asignado"));

        mockMvc.perform(put("/maintenance/{id}/status", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody("COMPLETADO")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.mensaje", is("La orden no tiene un técnico asignado")));
    }

    @Test
    @DisplayName("PUT /maintenance/{id}/technician asigna el técnico y responde 200")
    void shouldAssignTechnician() throws Exception {
        UUID technicianId = UUID.randomUUID();
        MaintenanceOrder assigned = MaintenanceOrder.builder()
                .id(ORDER_ID).status(MaintenanceStatus.SCHEDULED_PENDING).technicianId(technicianId).build();
        when(updateOrderStatusUseCase.assignTechnician(ORDER_ID, technicianId)).thenReturn(assigned);

        mockMvc.perform(put("/maintenance/{id}/technician", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tecnico_id\": \"" + technicianId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tecnico_id", is(technicianId.toString())))
                .andExpect(jsonPath("$.estado", is("PROGRAMADO_PENDIENTE")))
                .andExpect(jsonPath("$.mensaje", is("Técnico asignado exitosamente")));

        verify(updateOrderStatusUseCase).assignTechnician(eq(ORDER_ID), eq(technicianId));
    }

    @Test
    @DisplayName("Asignar sin tecnico_id responde 400")
    void shouldRejectAssignmentWithoutTechnician() throws Exception {
        mockMvc.perform(put("/maintenance/{id}/technician", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(updateOrderStatusUseCase);
    }
}
