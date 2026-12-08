package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.AbstractIntegrationTest;
import co.edu.univalle.fleetops.mantenimiento.domain.model.AccessAuditLog;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RecordAccessAuditUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence.entity.AccessAuditLogJpaEntity;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence.repository.SpringDataAccessAuditLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AccessAuditIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private RecordAccessAuditUseCase recordAccessAudit;

    @Autowired
    private SpringDataAccessAuditLogRepository repository;

    @BeforeEach
    void cleanUp() {
        repository.deleteAll();
    }

    @Test
    @DisplayName("El registro de auditoría se guarda en access_audit_log con details en JSONB")
    void shouldPersistAuditRecord() throws Exception {
        recordAccessAudit.record(AccessAuditLog.builder()
                .actorType("FLEET_ADMIN").actorId("admin-sub").actorEmail("lider@fleetops.test")
                .action("REGISTER_TECHNICIAN").resourceAccessed("/technicians").httpMethod("POST")
                .ipAddress("190.24.10.8").userAgent("FleetOps Test").statusResult("SUCCESS")
                .details("{\"http_status\":201}").build());

        List<AccessAuditLogJpaEntity> rows = repository.findAll();
        assertThat(rows).hasSize(1);
        AccessAuditLogJpaEntity row = rows.get(0);
        assertThat(row.getId()).isNotNull();
        assertThat(row.getCreatedAt()).isNotNull();
        assertThat(row.getAction()).isEqualTo("REGISTER_TECHNICIAN");
        assertThat(row.getActorEmail()).isEqualTo("lider@fleetops.test");
        assertThat(row.getStatusResult()).isEqualTo("SUCCESS");
        assertThat(new ObjectMapper().readTree(row.getDetails()).get("http_status").asInt()).isEqualTo(201);
    }
}
