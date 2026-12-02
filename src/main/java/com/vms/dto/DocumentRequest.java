package com.vms.dto;

import com.vms.entity.DocumentType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record DocumentRequest(
        @NotNull Long vehicleId,
        @NotNull DocumentType type,
        @Size(max = 100) String title,
        @Size(max = 60) String documentNumber,
        LocalDate issueDate,
        LocalDate expiryDate,
        @Size(max = 500) String notes) {
}
