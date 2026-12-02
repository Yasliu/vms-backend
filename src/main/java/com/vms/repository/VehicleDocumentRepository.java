package com.vms.repository;

import com.vms.entity.VehicleDocument;
import com.vms.entity.VehicleStatus;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface VehicleDocumentRepository
        extends JpaRepository<VehicleDocument, Long>, JpaSpecificationExecutor<VehicleDocument> {

    @Override
    @EntityGraph(attributePaths = "vehicle")
    Page<VehicleDocument> findAll(Specification<VehicleDocument> spec, Pageable pageable);

    void deleteByVehicle_Id(Long vehicleId);

    long countByVehicle_StatusNotAndExpiryDateLessThan(VehicleStatus status, LocalDate date);

    long countByVehicle_StatusNotAndExpiryDateBetween(VehicleStatus status, LocalDate from, LocalDate to);

    @EntityGraph(attributePaths = "vehicle")
    List<VehicleDocument> findByVehicle_StatusNotAndExpiryDateLessThanEqualOrderByExpiryDateAsc(VehicleStatus status,
            LocalDate limit);
}
