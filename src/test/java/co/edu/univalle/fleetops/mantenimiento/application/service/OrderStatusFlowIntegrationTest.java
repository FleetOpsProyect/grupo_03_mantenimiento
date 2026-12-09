package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.AbstractIntegrationTest;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.Month;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


/**
 * HU-08 end to end against PostgreSQL: the order and its outbox event are stored together or not at all.
 */
@AutoConfigureMockMvc
@WithMockUser(roles = {"FLEET_ADMIN", "MAINTENANCE_TECHNICIAN"})
class OrderStatusFlowIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2026, Month.NOVEMBER, 18, 10, 0);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private OrderRepositoryPort orderRepository;
    @Autowired
    private TechnicianRepositoryPort technicianRepository;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper objectMapper;
    @MockitoSpyBean
    private OutboxRepositoryPort outboxRepository;

    private UUID vehicleId;

    @BeforeEach
    void cleanDatabase() {
        reset(outboxRepository);
        jdbc.execute("TRUNCATE TABLE outbox_message, maintenance_order, technician CASCADE");
        vehicleId = UUID.randomUUID();
    }

    private UUID givenOrder(MaintenanceStatus status) {
        MaintenanceOrder order = orderRepository.save(MaintenanceOrder.builder()
                .vehicleId(vehicleId)
                .maintenanceType(MaintenanceType.PREVENTIVE)
                .status(status)
                .origin(MaintenanceOrigin.MANUAL)
                .description("Cambio de aceite y filtros")
                .createdAt(FIXED_TIME)
                .build());
        return order.getId();
    }

    private UUID givenTechnician() {
        UUID id = UUID.randomUUID();
        technicianRepository.save(Technician.builder()
                .id(id).name("Ana Técnica").email(id + "@fleetops.test").isActive(true)
                .createdAt(FIXED_TIME).updatedAt(FIXED_TIME).build());
        return id;
    }

    private void putStatus(UUID orderId, String value, int expectedStatus) throws Exception {
        mockMvc.perform(put("/maintenance/{id}/status", orderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\": \"" + value + "\"}"))
                .andExpect(status().is(expectedStatus));
    }

    private Map<String, Object> orderRow(UUID orderId) {
        return jdbc.queryForMap("SELECT status, technician_id, completed_by_type, completed_by_id, completed_at "
                + "FROM maintenance_order WHERE id = ?", orderId);
    }

    private int outboxCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM outbox_message", Integer.class);
    }

    @Test
    @DisplayName("Asignar técnico, iniciar y completar deja la orden COMPLETED y un evento PENDING en el outbox")
    void shouldCompleteOrderAndStoreEvent() throws Exception {
        UUID orderId = givenOrder(MaintenanceStatus.SCHEDULED_PENDING);
        UUID technicianId = givenTechnician();

        mockMvc.perform(put("/maintenance/{id}/technician", orderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tecnico_id\": \"" + technicianId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tecnico_id").value(technicianId.toString()));
        assertThat(jdbc.queryForObject("SELECT message_type FROM outbox_message", String.class))
                .isEqualTo("maintenance_technician_assigned_event");
        putStatus(orderId, "EN_PROCESO", 200);
        assertThat(outboxCount()).isEqualTo(1);
        putStatus(orderId, "COMPLETADO", 200);

        Map<String, Object> order = orderRow(orderId);
        assertThat(order)
                .containsEntry("status", "COMPLETED")
                .containsEntry("completed_by_type", "TECHNICIAN")
                .containsEntry("completed_by_id", technicianId.toString());
        assertThat(order.get("completed_at")).isNotNull();

        Map<String, Object> outbox = jdbc.queryForMap("SELECT id, status, message_type, routing_key, "
                + "message_group_id, deduplication_id, payload::text AS payload, maintenance_order_id FROM outbox_message "
                + "WHERE message_type = 'maintenance_completed_event'");
        assertThat(outbox)
                .containsEntry("status", "PENDING")
                .containsEntry("message_type", "maintenance_completed_event")
                .containsEntry("routing_key", "mantenimiento.finalizado")
                .containsEntry("maintenance_order_id", orderId)
                .containsEntry("message_group_id", vehicleId.toString())
                .containsEntry("deduplication_id", outbox.get("id").toString());

        JsonNode event = objectMapper.readTree((String) outbox.get("payload"));
        assertThat(event.get("event_id").asText()).isEqualTo(outbox.get("id").toString());
        assertThat(event.get("event_type").asText()).isEqualTo("maintenance_completed_event");
        assertThat(event.get("data").get("maintenance_id").asText()).isEqualTo(orderId.toString());
        assertThat(event.get("data").get("vehicle_id").asText()).isEqualTo(vehicleId.toString());
        assertThat(event.get("data").has("incident_id")).isFalse();
    }

    @Test
    @DisplayName("Completar sin técnico responde 422 y no cambia nada")
    void shouldRejectCompletionWithoutTechnician() throws Exception {
        UUID orderId = givenOrder(MaintenanceStatus.IN_PROGRESS);

        putStatus(orderId, "COMPLETADO", 422);

        assertThat(orderRow(orderId)).containsEntry("status", "IN_PROGRESS");
        assertThat(outboxCount()).isZero();
    }

    @Test
    @DisplayName("Saltar de PROGRAMADO_PENDIENTE a COMPLETADO responde 409")
    void shouldRejectInvalidJump() throws Exception {
        UUID orderId = givenOrder(MaintenanceStatus.SCHEDULED_PENDING);

        putStatus(orderId, "COMPLETADO", 409);

        assertThat(orderRow(orderId)).containsEntry("status", "SCHEDULED_PENDING");
        assertThat(outboxCount()).isZero();
    }

    @Test
    @DisplayName("Una orden inexistente responde 404")
    void shouldReturn404ForUnknownOrder() throws Exception {
        putStatus(UUID.randomUUID(), "EN_PROCESO", 404);
    }

    @Test
    @DisplayName("Si falla el guardado del evento, la orden no queda completada (misma transacción)")
    void shouldRollBackOrderWhenOutboxWriteFails() throws Exception {
        UUID orderId = givenOrder(MaintenanceStatus.SCHEDULED_PENDING);
        UUID technicianId = givenTechnician();
        jdbc.update("UPDATE maintenance_order SET status = 'IN_PROGRESS', technician_id = ? WHERE id = ?",
                technicianId, orderId);
        doThrow(new IllegalStateException("outbox write failed")).when(outboxRepository).save(any(OutboxMessage.class));

        putStatus(orderId, "COMPLETADO", 500);

        Map<String, Object> order = orderRow(orderId);
        assertThat(order).containsEntry("status", "IN_PROGRESS");
        assertThat(order.get("completed_at")).isNull();
        assertThat(outboxCount()).isZero();
    }
}