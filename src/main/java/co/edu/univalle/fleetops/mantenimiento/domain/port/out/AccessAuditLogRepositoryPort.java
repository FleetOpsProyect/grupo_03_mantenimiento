package co.edu.univalle.fleetops.mantenimiento.domain.port.out;

import co.edu.univalle.fleetops.mantenimiento.domain.model.AccessAuditLog;

public interface AccessAuditLogRepositoryPort {

    AccessAuditLog save(AccessAuditLog auditLog);
}
