package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.AbstractIntegrationTest;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.Month;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HU-09 de punta a punta contra PostgreSQL: los avances se acumulan en la bitácora (registrar uno
 * nuevo no borra los anteriores), su costo se suma a la orden y HU-08 conserva ese total al completar.
 */
@AutoConfigureMockMvc
@WithMockUser(roles = {"FLEET_ADMIN", "MAINTENANCE_TECHNICIAN"})
class OrderLogFlowIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2026, Month.DECEMBER, 2, 10, 0);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private OrderRepositoryPort orderRepository;
    @Autowired
    private TechnicianRepositoryPort technicianRepository;
    @Autowired
    private JdbcTemplate jdbc;

    private UUID technicianId;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("TRUNCATE TABLE outbox_message, maintenance_order, technician CASCADE");
        technicianId = UUID.randomUUID();
        technicianRepository.save(Technician.builder()
                .id(technicianId).name("Ana Técnica").email(technicianId + "@fleetops.test").isActive(true)
                .createdAt(FIXED_TIME).updatedAt(FIXED_TIME).build());
    }

    private UUID givenOrder(MaintenanceStatus status) {
        return orderRepository.save(MaintenanceOrder.builder()
                .vehicleId(UUID.randomUUID())
                .technicianId(technicianId)
                .maintenanceType(MaintenanceType.CORRECTIVE)
                .status(status)
                .origin(MaintenanceOrigin.MANUAL)
                .description("Reparación del sistema de frenos")
                .createdAt(FIXED_TIME)
                .build()).getId();
    }

    private ResultActions postLog(UUID orderId, String body) throws Exception {
        return mockMvc.perform(post("/maintenance/{id}/logs", orderId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private int logCount(UUID orderId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_log WHERE maintenance_order_id = ?",
                Integer.class, orderId);
    }

    private BigDecimal totalCost(UUID orderId) {
        return jdbc.queryForObject("SELECT total_cost FROM maintenance_order WHERE id = ?", BigDecimal.class, orderId);
    }

    @Test
    @DisplayName("Dos avances quedan en la bitácora, suman su costo y el total se conserva al completar")
    void shouldAccumulateLogsAndCost() throws Exception {
        UUID orderId = givenOrder(MaintenanceStatus.IN_PROGRESS);

        postLog(orderId, """
                {"log_type":"REVISION","notes":"Diagnóstico inicial del sistema de frenos","cost_delta":80.00,
                 "attachments":[{"file_url":"https://files.fleetops/diag.pdf","file_name":"diag.pdf",
                                 "mime_type":"application/pdf","file_size_bytes":1024}]}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.author_id").value(technicianId.toString()))
                .andExpect(jsonPath("$.attachments[0].id").exists());

        postLog(orderId, "{\"log_type\":\"AVANCE\",\"notes\":\"Cambio de pastillas y discos\",\"cost_delta\":120.50}")
                .andExpect(status().isCreated());

        // El segundo avance no borró el primero (la orden tiene orphanRemoval sobre sus logs)
        assertThat(logCount(orderId)).isEqualTo(2);
        assertThat(totalCost(orderId)).isEqualByComparingTo("200.50");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_log_attachment", Integer.class)).isEqualTo(1);

        // HU-06 muestra la bitácora en orden cronológico con su adjunto
        mockMvc.perform(get("/maintenance/{id}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(2))
                .andExpect(jsonPath("$.logs[0].log_type").value("REVISION"))
                .andExpect(jsonPath("$.logs[0].attachments[0].file_name").value("diag.pdf"))
                .andExpect(jsonPath("$.logs[1].log_type").value("PROGRESS"));

        // HU-08: completar conserva el total acumulado y la bitácora
        mockMvc.perform(put("/maintenance/{id}/status", orderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"COMPLETADO\"}"))
                .andExpect(status().isOk());
        assertThat(totalCost(orderId)).isEqualByComparingTo("200.50");
        assertThat(logCount(orderId)).isEqualTo(2);

        // Con la orden COMPLETADA ya no se aceptan avances
        postLog(orderId, "{\"log_type\":\"NOVEDAD\",\"notes\":\"Novedad después de cerrar\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ORDER_NOT_IN_PROGRESS"));
        assertThat(logCount(orderId)).isEqualTo(2);
    }

    @Test
    @DisplayName("Una orden PROGRAMADO_PENDIENTE rechaza avances con 409 y no cambia su costo")
    void shouldRejectLogOnPendingOrder() throws Exception {
        UUID orderId = givenOrder(MaintenanceStatus.SCHEDULED_PENDING);

        postLog(orderId, "{\"log_type\":\"AVANCE\",\"notes\":\"Avance antes de iniciar\",\"cost_delta\":10}")
                .andExpect(status().isConflict());

        assertThat(logCount(orderId)).isZero();
        assertThat(totalCost(orderId)).isNull();
    }

    @Test
    @DisplayName("Una orden inexistente responde 404")
    void shouldReturn404ForUnknownOrder() throws Exception {
        postLog(UUID.randomUUID(), "{\"log_type\":\"AVANCE\",\"notes\":\"Avance de una orden fantasma\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("ORDER_NOT_FOUND"));
    }
}
