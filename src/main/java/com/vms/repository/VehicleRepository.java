package com.vms.repository;

import com.vms.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;
import com.vms.entity.VehicleStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface VehicleRepository extends JpaRepository<Vehicle, Long>, JpaSpecificationExecutor<Vehicle> {

    boolean existsByVehicleNumber(String vehicleNumber);

    boolean existsByVehicleNumberAndIdNot(String vehicleNumber, Long id);

    long countByStatus(VehicleStatus status);

    @Query("select v.type, count(v) from Vehicle v group by v.type")
    List<Object[]> countByType();
}
