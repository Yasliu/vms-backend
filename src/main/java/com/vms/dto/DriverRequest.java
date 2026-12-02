package com.vms.dto;

import com.vms.entity.DriverStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Used for create and update. {@code status} defaults to ACTIVE on create and means "unchanged" when omitted on update. */
public record DriverRequest(
        @NotBlank @Size(max = 120) String fullName,
        @Size(max = 30) String phone,
        @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 40) String licenseNumber,
        @NotNull LocalDate licenseExpiryDate,
        DriverStatus status) {
}
