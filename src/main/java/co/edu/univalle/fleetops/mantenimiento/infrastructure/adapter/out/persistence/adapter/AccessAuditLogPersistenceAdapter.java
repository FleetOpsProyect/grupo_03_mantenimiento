package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence.adapter;

import co.edu.univalle.fleetops.mantenimiento.domain.model.AccessAuditLog;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.AccessAuditLogRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence.mapper.AccessAuditLogPersistenceMapper;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence.repository.SpringDataAccessAuditLogRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AccessAuditLogPersistenceAdapter implements AccessAuditLogRepositoryPort {

    private final SpringDataAccessAuditLogRepository repository;
    private final AccessAuditLogPersistenceMapper mapper;

    public AccessAuditLogPersistenceAdapter(SpringDataAccessAuditLogRepository repository,
                                            AccessAuditLogPersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    /**
     * Runs in its own transaction so an audit record is never rolled back with, or able to roll
     * back, the business operation it describes.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AccessAuditLog save(AccessAuditLog auditLog) {
        return mapper.toDomain(repository.save(mapper.toEntity(auditLog)));
    }
}
