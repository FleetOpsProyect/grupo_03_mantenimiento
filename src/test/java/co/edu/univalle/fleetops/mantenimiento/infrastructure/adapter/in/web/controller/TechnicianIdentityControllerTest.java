package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.GetOrderDetailUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.OrderFilter;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.PagedOrdersResult;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterManualOrderUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase.RegisterProgressCommand;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.UpdateOrderStatusUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.LogWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderDetailWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper.OrderQueryWebMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.security.AuthenticatedTechnician;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The technician that acts on an order comes from the custom:technician_id claim of the Cognito token. */
@WebMvcTest(controllers = {OrderController.class, OrderLogController.class})
@Import({SecurityConfig.class, OrderDetailWebMapper.class,
        OrderQueryWebMapper.class, LogWebMapper.class})
class TechnicianIdentityControllerTest {

    private static final UUID TECHNICIAN_ID = UUID.randomUUID();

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

    @MockitoBean
    private RegisterProgressUseCase registerProgressUseCase;

    private static JwtRequestPostProcessor technicianToken(UUID technicianId) {
        return jwt()
                .jwt(token -> {
                    token.claim("cognito:groups", List.of(SecurityConfig.MAINTENANCE_TECHNICIAN));
                    if (technicianId != null) {
                        token.claim(AuthenticatedTechnician.TECHNICIAN_ID_CLAIM, technicianId.toString());
                    }
                })
                .authorities(SecurityConfig.cognitoGroupsAuthoritiesConverter());
    }

    @Test
    @DisplayName("GET /maintenance/my_orders lists the orders of the technician in the token")
    void shouldListOrdersOfTokenTechnician() throws Exception {
        when(queryOrdersUseCase.queryOrders(any(OrderFilter.class)))
                .thenReturn(new PagedOrdersResult(List.of(), 1, 20, 0, 0, Map.of()));

        mockMvc.perform(get("/maintenance/my_orders")
                        .param("technician_id", UUID.randomUUID().toString())
                        .with(technicianToken(TECHNICIAN_ID)))
                .andExpect(status().isOk());

        ArgumentCaptor<OrderFilter> filter = ArgumentCaptor.forClass(OrderFilter.class);
        verify(queryOrdersUseCase).queryOrders(filter.capture());
        assertThat(filter.getValue().technicianId()).isEqualTo(TECHNICIAN_ID);
    }

    @Test
    @DisplayName("GET /maintenance/my_orders does not need technician_id when the token identifies the technician")
    void shouldListOrdersWithoutQueryParameter() throws Exception {
        when(queryOrdersUseCase.queryOrders(any(OrderFilter.class)))
                .thenReturn(new PagedOrdersResult(List.of(), 1, 20, 0, 0, Map.of()));

        mockMvc.perform(get("/maintenance/my_orders").param("estado", "EN_PROCESO")
                        .with(technicianToken(TECHNICIAN_ID)))
                .andExpect(status().isOk());

        ArgumentCaptor<OrderFilter> filter = ArgumentCaptor.forClass(OrderFilter.class);
        verify(queryOrdersUseCase).queryOrders(filter.capture());
        assertThat(filter.getValue().technicianId()).isEqualTo(TECHNICIAN_ID);
        assertThat(filter.getValue().status()).isEqualTo(MaintenanceStatus.IN_PROGRESS);
    }

    @Test
    @DisplayName("A technician token without custom:technician_id responds 403")
    void shouldForbidTokenWithoutTechnicianId() throws Exception {
        mockMvc.perform(get("/maintenance/my_orders").with(technicianToken(null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("TECHNICIAN_IDENTITY_MISSING"));

        verifyNoInteractions(queryOrdersUseCase);
    }

    @Test
    @DisplayName("PUT /maintenance/{id}/status acts as the technician in the token")
    void shouldUpdateStatusAsTokenTechnician() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(updateOrderStatusUseCase.updateStatus(orderId, MaintenanceStatus.IN_PROGRESS, TECHNICIAN_ID))
                .thenReturn(MaintenanceOrder.builder().id(orderId).status(MaintenanceStatus.IN_PROGRESS).build());

        mockMvc.perform(put("/maintenance/{id}/status", orderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"EN_PROCESO\"}")
                        .with(technicianToken(TECHNICIAN_ID)))
                .andExpect(status().isOk());

        verify(updateOrderStatusUseCase).updateStatus(orderId, MaintenanceStatus.IN_PROGRESS, TECHNICIAN_ID);
        verify(updateOrderStatusUseCase, never()).updateStatus(any(), any());
    }

    @Test
    @DisplayName("POST /maintenance/{id}/logs records the technician in the token as the author")
    void shouldRegisterLogAsTokenTechnician() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(registerProgressUseCase.registerProgress(any(RegisterProgressCommand.class)))
                .thenAnswer(inv -> {
                    RegisterProgressCommand cmd = inv.getArgument(0);
                    return MaintenanceLog.builder()
                            .id(UUID.randomUUID())
                            .orderId(cmd.orderId())
                            .logType(cmd.logType())
                            .notes(cmd.notes())
                            .costDelta(cmd.costDelta())
                            .authorType("TECHNICIAN")
                            .authorId(cmd.technicianId().toString())
                            .authorName("Técnico Demo")
                            .registeredAt(LocalDateTime.now())
                            .attachments(List.of())
                            .build();
                });

        mockMvc.perform(post("/maintenance/{id}/logs", orderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"log_type":"AVANCE","notes":"Se cambiaron las pastillas de freno",
                                 "cost_delta":120.50,"tecnico_id":"%s"}
                                """.formatted(UUID.randomUUID()))
                        .with(technicianToken(TECHNICIAN_ID)))
                .andExpect(status().isCreated());

        ArgumentCaptor<RegisterProgressCommand> command = ArgumentCaptor.forClass(RegisterProgressCommand.class);
        verify(registerProgressUseCase).registerProgress(command.capture());
        assertThat(command.getValue().orderId()).isEqualTo(orderId);
        assertThat(command.getValue().technicianId()).isEqualTo(TECHNICIAN_ID);
    }

    @Test
    @DisplayName("PUT /maintenance/{id}/status without custom:technician_id responds 403")
    void shouldForbidStatusUpdateWithoutTechnicianId() throws Exception {
        mockMvc.perform(put("/maintenance/{id}/status", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"EN_PROCESO\"}")
                        .with(technicianToken(null)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(updateOrderStatusUseCase);
    }
}
