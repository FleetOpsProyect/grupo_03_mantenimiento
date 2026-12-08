package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.model.AccessAuditLog;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.AccessAuditLogRepositoryPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RecordAccessAuditServiceTest {

    @Mock
    private AccessAuditLogRepositoryPort repository;

    @InjectMocks
    private RecordAccessAuditService service;

    private AccessAuditLog saved() {
        ArgumentCaptor<AccessAuditLog> captor = ArgumentCaptor.forClass(AccessAuditLog.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Asigna id y fecha y guarda el registro de auditoría")
    void shouldAssignIdAndTimestamp() {
        service.record(AccessAuditLog.builder()
                .actorType("FLEET_ADMIN").action("CREATE_MANUAL_ORDER").resourceAccessed("/maintenance")
                .httpMethod("POST").statusResult("SUCCESS").build());

        AccessAuditLog log = saved();
        assertThat(log.getId()).isNotNull();
        assertThat(log.getCreatedAt()).isNotNull();
        assertThat(log.getAction()).isEqualTo("CREATE_MANUAL_ORDER");
    }

    @Test
    @DisplayName("Recorta los textos que superan el tamaño de sus columnas")
    void shouldTruncateValuesToColumnLimits() {
        service.record(AccessAuditLog.builder()
                .actorType("FLEET_ADMIN").actorEmail("a".repeat(300)).action("CREATE_MANUAL_ORDER")
                .resourceAccessed("/" + "x".repeat(400)).httpMethod("POST")
                .ipAddress("1".repeat(150)).userAgent("u".repeat(800)).statusResult("SUCCESS").build());

        AccessAuditLog log = saved();
        assertThat(log.getActorEmail()).hasSize(255);
        assertThat(log.getResourceAccessed()).hasSize(255);
        assertThat(log.getIpAddress()).hasSize(100);
        assertThat(log.getUserAgent()).hasSize(500);
    }
}
