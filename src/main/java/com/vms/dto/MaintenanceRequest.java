package com.vms.dto;

import com.vms.entity.MaintenanceStatus;
import com.vms.entity.MaintenanceType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/** {@code status} defaults to SCHEDULED on create and means "unchanged" when omitted on update. */
public record MaintenanceRequest(
        @NotNull Long vehicleId,
        @NotNull MaintenanceType type,
        @NotBlank @Size(max = 300) String description,
        MaintenanceStatus status,
        @NotNull LocalDate scheduledDate,
        LocalDate completedDate,
        @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal cost,
        @PositiveOrZero Long odometerKm,
        @Size(max = 100) String serviceProvider,
        @Size(max = 500) String notes) {
}
