package com.vms.repository;

import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface DriverRepository extends JpaRepository<Driver, Long>, JpaSpecificationExecutor<Driver> {

    boolean existsByLicenseNumber(String licenseNumber);

    boolean existsByLicenseNumberAndIdNot(String licenseNumber, Long id);

    long countByStatus(DriverStatus status);

    long countByStatusNotAndLicenseExpiryDateLessThan(DriverStatus status, LocalDate date);

    long countByStatusNotAndLicenseExpiryDateBetween(DriverStatus status, LocalDate from, LocalDate to);

    List<Driver> findByStatusNotAndLicenseExpiryDateLessThanEqualOrderByLicenseExpiryDateAsc(DriverStatus status,
            LocalDate limit);
}
