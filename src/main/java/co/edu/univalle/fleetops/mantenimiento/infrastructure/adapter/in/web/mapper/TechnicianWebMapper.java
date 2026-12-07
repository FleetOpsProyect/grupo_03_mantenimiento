package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.domain.model.Technician;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.RegisterTechnicianRequest;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.TechnicianPageResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.TechnicianResponse;
import org.springframework.stereotype.Component;

import java.util.List;

/** Traduce entre el contrato HTTP de técnicos y el dominio. */
@Component
public class TechnicianWebMapper {

    public Technician toDomain(RegisterTechnicianRequest request) {
        return Technician.builder()
                .name(request.name())
                .email(request.email())
                .phoneNumber(request.phoneNumber())
                .build();
    }

    public TechnicianPageResponse toPageResponse(List<Technician> technicians, int page, int size) {
        return new TechnicianPageResponse(technicians.stream().map(this::toResponse).toList(), page, size);
    }

    public TechnicianResponse toResponse(Technician technician) {
        return new TechnicianResponse(
                technician.getId(),
                technician.getName(),
                technician.getEmail(),
                technician.getPhoneNumber(),
                technician.getIsActive(),
                technician.getCreatedAt(),
                technician.getUpdatedAt()
        );
    }
}
