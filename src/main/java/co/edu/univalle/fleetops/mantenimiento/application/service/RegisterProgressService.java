package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.BusinessRuleException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.EntityNotFoundException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceLog;
import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RegisterProgressUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OrderRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.ProgressRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.UUID;

/**
 * HU-09: registra una revisión, avance o novedad en la bitácora de una orden EN_PROCESO.
 *
 * <p>El avance y la actualización del costo total de la orden se guardan en la misma transacción.
 * La orden se lee con bloqueo de fila para que dos avances simultáneos no pierdan una suma de costo.
 * Mientras no haya JWT, el autor es el técnico asignado a la orden (o el tecnico_id enviado, que
 * debe coincidir con el asignado).
 */
@Service
public class RegisterProgressService implements RegisterProgressUseCase {

    static final String AUTHOR_TYPE_TECHNICIAN = "TECHNICIAN";

    private static final Logger LOG = LoggerFactory.getLogger(RegisterProgressService.class);
    private static final ZoneId BOGOTA_ZONE = ZoneId.of("America/Bogota");

    private final OrderRepositoryPort orderRepository;
    private final ProgressRepositoryPort progressRepository;
    private final TechnicianRepositoryPort technicianRepository;
    private final Clock clock;

    @Autowired
    public RegisterProgressService(OrderRepositoryPort orderRepository,
                                   ProgressRepositoryPort progressRepository,
                                   TechnicianRepositoryPort technicianRepository) {
        this(orderRepository, progressRepository, technicianRepository, Clock.systemUTC());
    }

    RegisterProgressService(OrderRepositoryPort orderRepository,
                            ProgressRepositoryPort progressRepository,
                            TechnicianRepositoryPort technicianRepository,
                            Clock clock) {
        this.orderRepository = orderRepository;
        this.progressRepository = progressRepository;
        this.technicianRepository = technicianRepository;
        this.clock = clock;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MaintenanceLog registerProgress(RegisterProgressCommand command) {
        MaintenanceOrder order = orderRepository.findByIdForUpdate(command.orderId())
                .orElseThrow(() -> new EntityNotFoundException("ORDER_NOT_FOUND",
                        "La orden de mantenimiento especificada no existe"));

        MaintenanceLog log = MaintenanceLog.builder()
                .logType(command.logType())
                .notes(command.notes())
                .costDelta(command.costDelta())
                .registeredAt(LocalDateTime.now(clock.withZone(BOGOTA_ZONE)))
                .attachments(command.attachments() != null ? new ArrayList<>(command.attachments()) : new ArrayList<>())
                .build();

        // Dominio: exige EN_PROCESO (409) y suma el costo del avance al total de la orden
        order.recordLog(log);

        Technician author = resolveAuthor(order, command.technicianId());
        log.setAuthorType(AUTHOR_TYPE_TECHNICIAN);
        log.setAuthorId(author.getId().toString());
        log.setAuthorName(author.getName());

        // Primero la orden y luego el log: guardar la orden reescribe su colección de logs, así que el log
        // nuevo se inserta después para que no quede fuera de ella.
        orderRepository.save(order);
        MaintenanceLog saved = progressRepository.save(log);

        LOG.info("Avance {} registrado en la orden {} (tipo={}, costo={}, total={})",
                saved.getId(), order.getId(), saved.getLogType(), saved.getCostDelta(), order.getTotalCost());
        return saved;
    }

    private Technician resolveAuthor(MaintenanceOrder order, UUID requestedTechnicianId) {
        UUID assigned = order.getTechnicianId();
        if (requestedTechnicianId != null && assigned != null && !requestedTechnicianId.equals(assigned)) {
            throw new BusinessRuleException("TECHNICIAN_NOT_ASSIGNED",
                    "El técnico indicado no es el asignado a la orden");
        }
        UUID authorId = requestedTechnicianId != null ? requestedTechnicianId : assigned;
        if (authorId == null) {
            throw new BusinessRuleException("TECHNICIAN_REQUIRED",
                    "La orden no tiene un técnico asignado; indique tecnico_id");
        }
        Technician technician = technicianRepository.findById(authorId)
                .orElseThrow(() -> new EntityNotFoundException("TECHNICIAN_NOT_FOUND",
                        "El técnico especificado no existe"));
        if (!Boolean.TRUE.equals(technician.getIsActive())) {
            throw new BusinessRuleException("TECHNICIAN_INACTIVE", "El técnico especificado está inactivo");
        }
        return technician;
    }
}
