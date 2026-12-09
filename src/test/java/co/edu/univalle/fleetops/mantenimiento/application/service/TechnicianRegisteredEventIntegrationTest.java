package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.AbstractIntegrationTest;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ManageTechniciansUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The registered event is stored together with the technician against PostgreSQL; it has no
 * maintenance order, so the outbox foreign key must stay null.
 */
class TechnicianRegisteredEventIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private ManageTechniciansUseCase manageTechnicians;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("TRUNCATE TABLE outbox_message, maintenance_order, technician CASCADE");
    }

    @Test
    @DisplayName("Registering a technician persists the registered event in the outbox")
    void shouldPersistRegisteredEvent() {
        Technician saved = manageTechnicians.registerTechnician(Technician.builder()
                .name("Ana Gómez").email("ana.gomez@fleetops.test").phoneNumber("+573001234567").build());

        Map<String, Object> row = jdbc.queryForMap("SELECT message_type, routing_key, status, maintenance_order_id, "
                + "aggregate_type, payload->'data'->>'technician_id' AS technician_id, "
                + "payload->'data'->>'email' AS email FROM outbox_message");
        assertThat(row)
                .containsEntry("message_type", "maintenance_technician_registered_event")
                .containsEntry("routing_key", "mantenimiento.tecnico.registrado")
                .containsEntry("status", "PENDING")
                .containsEntry("aggregate_type", "TECHNICIAN")
                .containsEntry("technician_id", saved.getId().toString())
                .containsEntry("email", "ana.gomez@fleetops.test");
        assertThat(row.get("maintenance_order_id")).isNull();
    }
}
