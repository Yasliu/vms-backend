package com.vms.dto;

import com.vms.entity.Assignment;
import java.time.Instant;

public record AssignmentResponse(
        Long id,
        Long vehicleId,
        String vehicleNumber,
        Long driverId,
        String driverName,
        Instant assignedAt,
        Instant unassignedAt,
        boolean active,
        String notes) {

    public static AssignmentResponse from(Assignment a) {
        return new AssignmentResponse(a.getId(), a.getVehicle().getId(), a.getVehicle().getVehicleNumber(),
                a.getDriver().getId(), a.getDriver().getFullName(), a.getAssignedAt(), a.getUnassignedAt(),
                a.isActive(), a.getNotes());
    }
}
