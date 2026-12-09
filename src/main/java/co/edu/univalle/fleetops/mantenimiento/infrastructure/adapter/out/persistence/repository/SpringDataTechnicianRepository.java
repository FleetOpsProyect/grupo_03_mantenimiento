package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence.repository;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence.entity.TechnicianJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SpringDataTechnicianRepository extends JpaRepository<TechnicianJpaEntity, UUID> {

    Optional<TechnicianJpaEntity> findByEmail(String email);

    boolean existsByEmail(String email);

    Page<TechnicianJpaEntity> findByIsActive(Boolean isActive, Pageable pageable);

    /**
     * Open orders are SCHEDULED_PENDING and IN_PROGRESS. Ties go to the technician whose orders were
     * touched least recently (never touched first), then to the oldest technician, so the pick is stable.
     */
    @Query(value = """
            SELECT t.* FROM technician t
            LEFT JOIN maintenance_order o ON o.technician_id = t.id
            WHERE t.is_active = true
            GROUP BY t.id
            ORDER BY COUNT(o.id) FILTER (WHERE o.status IN ('SCHEDULED_PENDING', 'IN_PROGRESS')),
                     MAX(o.updated_at) NULLS FIRST,
                     t.created_at,
                     t.id
            LIMIT 1
            """, nativeQuery = true)
    Optional<TechnicianJpaEntity> findLeastLoadedActive();
}
