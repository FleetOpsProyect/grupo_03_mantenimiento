package co.edu.univalle.fleetops.mantenimiento.domain.port.in;

import co.edu.univalle.fleetops.mantenimiento.domain.model.AccessAuditLog;

/**
 * Records who performed a critical action, on which resource and with which result.
 */
public interface RecordAccessAuditUseCase {

    void record(AccessAuditLog auditLog);
}
