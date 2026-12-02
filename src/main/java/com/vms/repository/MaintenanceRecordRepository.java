package com.vms.repository;

import com.vms.entity.MaintenanceRecord;
import com.vms.entity.MaintenanceStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MaintenanceRecordRepository
        extends JpaRepository<MaintenanceRecord, Long>, JpaSpecificationExecutor<MaintenanceRecord> {

    @Override
    @EntityGraph(attributePaths = "vehicle")
    Page<MaintenanceRecord> findAll(Specification<MaintenanceRecord> spec, Pageable pageable);

    void deleteByVehicle_Id(Long vehicleId);

    boolean existsByVehicle_IdAndStatus(Long vehicleId, MaintenanceStatus status);

    long countByStatus(MaintenanceStatus status);

    long countByStatusAndScheduledDateLessThan(MaintenanceStatus status, LocalDate date);

    @EntityGraph(attributePaths = "vehicle")
    List<MaintenanceRecord> findTop5ByStatusOrderByScheduledDateAscIdAsc(MaintenanceStatus status);

    long countByStatusAndCompletedDateGreaterThanEqual(MaintenanceStatus status, LocalDate from);

    @Query("select coalesce(sum(m.cost), 0) from MaintenanceRecord m "
            + "where m.status = :status and m.completedDate >= :from")
    BigDecimal sumCostSince(@Param("status") MaintenanceStatus status, @Param("from") LocalDate from);
}
