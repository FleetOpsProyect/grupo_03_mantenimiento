package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ManageTechniciansUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.TechnicianRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Alta y consulta de técnicos.
 *
 * <p>El técnico se registra primero aquí; su id se guarda después en el atributo
 * {@code custom:technician_id} del usuario de Cognito, que es quien gestiona las credenciales.
 */
@Service
public class ManageTechniciansService implements ManageTechniciansUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(ManageTechniciansService.class);

    private final TechnicianRepositoryPort technicianRepository;

    public ManageTechniciansService(TechnicianRepositoryPort technicianRepository) {
        this.technicianRepository = technicianRepository;
    }

    @Override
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
        LOG.info("Técnico registrado: id={}", saved.getId());
        return saved;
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
