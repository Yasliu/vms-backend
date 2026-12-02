package com.vms.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AssignmentRequest(
        @NotNull Long vehicleId,
        @NotNull Long driverId,
        @Size(max = 300) String notes) {
}
