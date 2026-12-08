package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.model.AccessAuditLog;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RecordAccessAuditUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.AccessAuditLogRepositoryPort;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Stores the audit trail of critical actions in {@code access_audit_log}. Values longer than their
 * column are cut so an unusual header (a long User-Agent, for example) never loses the record.
 */
@Service
public class RecordAccessAuditService implements RecordAccessAuditUseCase {

    private static final ZoneId BOGOTA_ZONE = ZoneId.of("America/Bogota");

    private static final int ACTOR_ID_MAX = 100;
    private static final int ACTOR_EMAIL_MAX = 255;
    private static final int RESOURCE_MAX = 255;
    private static final int IP_MAX = 100;
    private static final int USER_AGENT_MAX = 500;

    private final AccessAuditLogRepositoryPort repository;

    public RecordAccessAuditService(AccessAuditLogRepositoryPort repository) {
        this.repository = repository;
    }

    @Override
    public void record(AccessAuditLog auditLog) {
        if (auditLog.getId() == null) {
            auditLog.setId(UUID.randomUUID());
        }
        if (auditLog.getCreatedAt() == null) {
            auditLog.setCreatedAt(LocalDateTime.now(BOGOTA_ZONE));
        }
        auditLog.setActorId(truncate(auditLog.getActorId(), ACTOR_ID_MAX));
        auditLog.setActorEmail(truncate(auditLog.getActorEmail(), ACTOR_EMAIL_MAX));
        auditLog.setResourceAccessed(truncate(auditLog.getResourceAccessed(), RESOURCE_MAX));
        auditLog.setIpAddress(truncate(auditLog.getIpAddress(), IP_MAX));
        auditLog.setUserAgent(truncate(auditLog.getUserAgent(), USER_AGENT_MAX));
        repository.save(auditLog);
    }

    private static String truncate(String value, int max) {
        return value != null && value.length() > max ? value.substring(0, max) : value;
    }
}
