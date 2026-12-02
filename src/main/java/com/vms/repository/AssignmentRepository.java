package com.vms.repository;

import com.vms.entity.Assignment;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AssignmentRepository extends JpaRepository<Assignment, Long>, JpaSpecificationExecutor<Assignment> {

    @Override
    @EntityGraph(attributePaths = {"vehicle", "driver"})
    Page<Assignment> findAll(Specification<Assignment> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"vehicle", "driver"})
    Optional<Assignment> findByVehicle_IdAndUnassignedAtIsNull(Long vehicleId);

    @EntityGraph(attributePaths = {"vehicle", "driver"})
    Optional<Assignment> findByDriver_IdAndUnassignedAtIsNull(Long driverId);

    @EntityGraph(attributePaths = {"vehicle", "driver"})
    List<Assignment> findByDriver_IdInAndUnassignedAtIsNull(Collection<Long> driverIds);

    boolean existsByVehicle_IdAndUnassignedAtIsNull(Long vehicleId);

    boolean existsByDriver_IdAndUnassignedAtIsNull(Long driverId);

    long countByUnassignedAtIsNull();

    void deleteByVehicle_Id(Long vehicleId);

    void deleteByDriver_Id(Long driverId);
}
