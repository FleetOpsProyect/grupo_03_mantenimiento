package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.AbstractIntegrationTest;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.Month;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HU-05 against PostgreSQL: the filters reach the query and the summary counts. */
@AutoConfigureMockMvc
@WithMockUser(roles = "FLEET_ADMIN")
class OrderSearchIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2026, Month.DECEMBER, 6, 8, 0);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderRepositoryPort orderRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID vehicleA;
    private UUID vehicleB;

    @BeforeEach
    void givenOrders() {
        jdbc.execute("TRUNCATE TABLE outbox_message, maintenance_order, technician CASCADE");
        vehicleA = UUID.randomUUID();
        vehicleB = UUID.randomUUID();
        givenOrder(vehicleA, MaintenanceType.PREVENTIVE, MaintenanceStatus.SCHEDULED_PENDING);
        givenOrder(vehicleA, MaintenanceType.CORRECTIVE, MaintenanceStatus.IN_PROGRESS);
        givenOrder(vehicleB, MaintenanceType.CORRECTIVE, MaintenanceStatus.IN_PROGRESS);
    }

    private void givenOrder(UUID vehicleId, MaintenanceType type, MaintenanceStatus status) {
        orderRepository.save(MaintenanceOrder.builder()
                .vehicleId(vehicleId)
                .maintenanceType(type)
                .status(status)
                .origin(MaintenanceOrigin.MANUAL)
                .description("Orden de prueba para la consulta")
                .createdAt(FIXED_TIME)
                .build());
    }

    @Test
    @DisplayName("Sin filtros devuelve todas las órdenes y el resumen por estado y tipo")
    void shouldListAllOrders() throws Exception {
        mockMvc.perform(get("/maintenance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido", hasSize(3)))
                .andExpect(jsonPath("$.total", is(3)))
                .andExpect(jsonPath("$.resumen.by_status.EN_PROCESO", is(2)))
                .andExpect(jsonPath("$.resumen.by_type.CORRECTIVO", is(2)));
    }

    @Test
    @DisplayName("Filtra por vehículo, estado y tipo a la vez")
    void shouldCombineFilters() throws Exception {
        mockMvc.perform(get("/maintenance")
                        .param("vehiculo_id", vehicleA.toString())
                        .param("estado", "EN_PROCESO")
                        .param("tipo_mantenimiento", "CORRECTIVO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido", hasSize(1)))
                .andExpect(jsonPath("$.contenido[0].vehicle_id", is(vehicleA.toString())))
                .andExpect(jsonPath("$.total", is(1)))
                .andExpect(jsonPath("$.resumen.by_status.EN_PROCESO", is(1)));
    }
}
