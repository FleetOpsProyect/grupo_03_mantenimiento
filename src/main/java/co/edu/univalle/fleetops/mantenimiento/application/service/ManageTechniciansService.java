package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.event.TechnicianRegisteredEvent;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.OutboxStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ManageTechniciansUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Alta y consulta de técnicos.
 *
 * <p>El técnico se registra primero aquí. El evento {@link TechnicianRegisteredEvent} le pide al
 * dueño del User Pool que cree el usuario de Cognito con su id en {@code custom:technician_id};
 * Cognito gestiona las credenciales.
 */
@Service
public class ManageTechniciansService implements ManageTechniciansUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(ManageTechniciansService.class);
    private static final ZoneId BOGOTA_ZONE = ZoneId.of("America/Bogota");
    private static final String AGGREGATE_TYPE = "TECHNICIAN";

    private final TechnicianRepositoryPort technicianRepository;
    private final OutboxRepositoryPort outboxRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public ManageTechniciansService(TechnicianRepositoryPort technicianRepository,
                                    OutboxRepositoryPort outboxRepository,
                                    ObjectMapper objectMapper) {
        this(technicianRepository, outboxRepository, objectMapper, Clock.systemUTC());
    }

    ManageTechniciansService(TechnicianRepositoryPort technicianRepository,
                             OutboxRepositoryPort outboxRepository,
                             ObjectMapper objectMapper,
                             Clock clock) {
        this.technicianRepository = technicianRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Technician registerTechnician(Technician technician) {
        String email = normalizeEmail(technician.getEmail());
        if (technicianRepository.existsByEmail(email)) {
            throw new ResourceConflictException("TECHNICIAN_ALREADY_EXISTS",
                    "Ya existe un técnico con el email especificado");
        }

        // Si otra petición concurrente registra el mismo email, el índice único de la BD lanza
        // DataIntegrityViolationException, que el manejador global traduce a 409.
        Technician saved = technicianRepository.save(Technician.builder()
                .name(technician.getName().trim())
                .email(email)
                .phoneNumber(technician.getPhoneNumber())
                .isActive(true)
                .build());
        storeRegisteredEvent(saved);
        LOG.info("Técnico registrado: id={}", saved.getId());
        return saved;
    }

    /** Same transaction as the technician: the event exists only if the technician does. */
    private void storeRegisteredEvent(Technician technician) {
        UUID eventId = UUID.randomUUID();
        TechnicianRegisteredEvent event = TechnicianRegisteredEvent.of(technician, eventId, clock.instant());
        outboxRepository.save(OutboxMessage.builder()
                .id(eventId)
                .aggregateType(AGGREGATE_TYPE)
                // aggregateId is stored in a foreign key to maintenance orders, so it stays null here
                .eventType(TechnicianRegisteredEvent.EVENT_TYPE)
                .destination(TechnicianRegisteredEvent.SUBJECT)
                .routingKey(TechnicianRegisteredEvent.SUBJECT)
                .payload(toJson(event))
                .messageGroupId(technician.getId().toString())
                .deduplicationId(eventId.toString())
                .status(OutboxStatus.PENDING)
                .retryCount(0)
                .createdAt(LocalDateTime.now(clock.withZone(BOGOTA_ZONE)))
                .build());
    }

    private String toJson(TechnicianRegisteredEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            // Rolls back the registration: a technician is never stored without its event
            throw new IllegalStateException("No se pudo serializar el evento de técnico registrado", ex);
        }
    }

    @Override
    public List<Technician> listTechnicians(Boolean isActive, int page, int size) {
        return technicianRepository.findAll(isActive, page, size);
    }

    @Override
    public Optional<Technician> findByEmail(String email) {
        return technicianRepository.findByEmail(normalizeEmail(email));
    }

    @Override
    public Optional<Technician> findById(UUID id) {
        return technicianRepository.findById(id);
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
