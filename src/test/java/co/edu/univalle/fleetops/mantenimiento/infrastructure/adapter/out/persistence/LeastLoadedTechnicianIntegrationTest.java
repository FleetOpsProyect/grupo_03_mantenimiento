package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence;

import co.edu.univalle.fleetops.mantenimiento.AbstractIntegrationTest;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Each test runs in a rolled back transaction; existing technicians are deactivated first so data
 * left by other integration tests cannot change the pick.
 */
@Transactional
class LeastLoadedTechnicianIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 12, 1, 8, 0);

    @Autowired
    private TechnicianRepositoryPort technicianRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void deactivateExistingTechnicians() {
        jdbc.update("UPDATE technician SET is_active = false");
    }

    @Test
    @DisplayName("Picks the active technician with the fewest open orders; closed orders do not count")
    void shouldPickTechnicianWithFewestOpenOrders() {
        UUID busy = insertTechnician("busy@fleetops.test", true);
        UUID light = insertTechnician("light@fleetops.test", true);
        insertTechnician("inactive@fleetops.test", false);
        insertOrder(busy, "SCHEDULED_PENDING", BASE);
        insertOrder(busy, "IN_PROGRESS", BASE);
        insertOrder(light, "IN_PROGRESS", BASE);
        insertOrder(light, "COMPLETED", BASE);
        insertOrder(light, "COMPLETED", BASE);
        insertOrder(light, "CANCELLED", BASE);

        assertThat(technicianRepository.findLeastLoadedActive()).map(Technician::getId).contains(light);
    }

    @Test
    @DisplayName("On a tie, picks the technician whose orders were touched least recently")
    void shouldBreakTiesByLeastRecentActivity() {
        UUID recent = insertTechnician("recent@fleetops.test", true);
        UUID older = insertTechnician("older@fleetops.test", true);
        insertOrder(recent, "COMPLETED", BASE.plusDays(5));
        insertOrder(older, "COMPLETED", BASE);

        assertThat(technicianRepository.findLeastLoadedActive()).map(Technician::getId).contains(older);
    }

    @Test
    @DisplayName("A technician who never had an order goes first on a tie")
    void shouldPreferTechnicianWithoutOrders() {
        UUID withHistory = insertTechnician("history@fleetops.test", true);
        UUID newcomer = insertTechnician("new@fleetops.test", true);
        insertOrder(withHistory, "COMPLETED", BASE);

        assertThat(technicianRepository.findLeastLoadedActive()).map(Technician::getId).contains(newcomer);
    }

    @Test
    @DisplayName("Returns empty when there are no active technicians")
    void shouldReturnEmptyWithoutActiveTechnicians() {
        insertTechnician("off@fleetops.test", false);

        assertThat(technicianRepository.findLeastLoadedActive()).isEmpty();
    }

    private UUID insertTechnician(String email, boolean active) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO technician (id, email, name, is_active, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)", id, UUID.randomUUID() + "-" + email, "Tech " + email, active,
                BASE, BASE);
        return id;
    }

    private void insertOrder(UUID technicianId, String status, LocalDateTime updatedAt) {
        jdbc.update("INSERT INTO maintenance_order (id, vehicle_id, technician_id, maintenance_type, status, "
                + "origin, created_at, updated_at) VALUES (?, ?, ?, 'CORRECTIVE', ?, 'MANUAL', ?, ?)",
                UUID.randomUUID(), UUID.randomUUID(), technicianId, status, BASE, updatedAt);
    }
}
