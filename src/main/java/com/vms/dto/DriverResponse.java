package com.vms.dto;

import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.entity.ExpiryStatus;
import java.time.LocalDate;

/** {@code currentVehicle*} is set while the driver has an active assignment. */
public record DriverResponse(
        Long id,
        String fullName,
        String phone,
        String email,
        String licenseNumber,
        LocalDate licenseExpiryDate,
        ExpiryStatus licenseStatus,
        Long licenseDaysRemaining,
        DriverStatus status,
        Long currentVehicleId,
        String currentVehicleNumber) {

    public static DriverResponse from(Driver d, ExpiryStatus licenseStatus, Long daysRemaining, Long vehicleId,
            String vehicleNumber) {
        return new DriverResponse(d.getId(), d.getFullName(), d.getPhone(), d.getEmail(), d.getLicenseNumber(),
                d.getLicenseExpiryDate(), licenseStatus, daysRemaining, d.getStatus(), vehicleId, vehicleNumber);
    }
}
