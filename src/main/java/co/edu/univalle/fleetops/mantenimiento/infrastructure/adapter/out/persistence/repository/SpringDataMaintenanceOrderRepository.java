package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence.repository;

import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.persistence.entity.MaintenanceOrderJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SpringDataMaintenanceOrderRepository
        extends JpaRepository<MaintenanceOrderJpaEntity, UUID>, JpaSpecificationExecutor<MaintenanceOrderJpaEntity> {

    @EntityGraph(attributePaths = {"logs"})
    @Override
    Optional<MaintenanceOrderJpaEntity> findById(UUID id);

    // No entity graph here: PostgreSQL rejects FOR UPDATE on the nullable side of an outer join.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM MaintenanceOrderJpaEntity o WHERE o.id = :id")
    Optional<MaintenanceOrderJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    Optional<MaintenanceOrderJpaEntity> findFirstByVehicleIdAndStatusIn(
            UUID vehicleId,
            Collection<String> statuses
    );

    Optional<MaintenanceOrderJpaEntity> findFirstByVehicleIdAndMaintenanceTypeAndStatusInOrderByCreatedAtDesc(
            UUID vehicleId,
            String maintenanceType,
            Collection<String> statuses
    );

    Optional<MaintenanceOrderJpaEntity> findFirstByVehicleIdAndStatusOrderByCompletedAtDesc(
            UUID vehicleId,
            String status
    );

    boolean existsByIncidentId(UUID incidentId);

    @Query(value = "SELECT AVG(EXTRACT(EPOCH FROM (completed_at - created_at)) / 3600.0) " +
                   "FROM maintenance_order WHERE status = 'COMPLETED' AND completed_at IS NOT NULL",
           nativeQuery = true)
    Double calculateAverageRepairHours();

    @Query(value = "SELECT AVG(EXTRACT(EPOCH FROM (completed_at - created_at)) / 3600.0) " +
                   "FROM maintenance_order WHERE status = 'COMPLETED' AND completed_at IS NOT NULL " +
                   "AND (CAST(:vehicleId AS UUID) IS NULL OR vehicle_id = :vehicleId) " +
                   "AND (CAST(:technicianId AS UUID) IS NULL OR technician_id = :technicianId) " +
                   "AND (:maintenanceType IS NULL OR maintenance_type = :maintenanceType)",
           nativeQuery = true)
    Double calculateAverageRepairHoursFiltered(
            @Param("vehicleId") UUID vehicleId,
            @Param("technicianId") UUID technicianId,
            @Param("maintenanceType") String maintenanceType
    );

    @Query(value = "SELECT status, COUNT(*) FROM maintenance_order " +
                   "WHERE (:status IS NULL OR status = :status) " +
                   "AND (:maintenanceType IS NULL OR maintenance_type = :maintenanceType) " +
                   "AND (CAST(:vehicleId AS UUID) IS NULL OR vehicle_id = :vehicleId) " +
                   "AND (CAST(:technicianId AS UUID) IS NULL OR technician_id = :technicianId) " +
                   "GROUP BY status",
           nativeQuery = true)
    List<Object[]> countByStatusFiltered(
            @Param("status") String status,
            @Param("maintenanceType") String maintenanceType,
            @Param("vehicleId") UUID vehicleId,
            @Param("technicianId") UUID technicianId
    );

    @Query(value = "SELECT maintenance_type, COUNT(*) FROM maintenance_order " +
                   "WHERE (:status IS NULL OR status = :status) " +
                   "AND (:maintenanceType IS NULL OR maintenance_type = :maintenanceType) " +
                   "AND (CAST(:vehicleId AS UUID) IS NULL OR vehicle_id = :vehicleId) " +
                   "AND (CAST(:technicianId AS UUID) IS NULL OR technician_id = :technicianId) " +
                   "GROUP BY maintenance_type",
           nativeQuery = true)
    List<Object[]> countByTypeFiltered(
            @Param("status") String status,
            @Param("maintenanceType") String maintenanceType,
            @Param("vehicleId") UUID vehicleId,
            @Param("technicianId") UUID technicianId
    );
}
