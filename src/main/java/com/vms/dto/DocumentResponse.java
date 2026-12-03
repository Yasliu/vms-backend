package com.vms.dto;

import com.vms.entity.DocumentType;
import com.vms.entity.ExpiryStatus;
import com.vms.entity.VehicleDocument;
import java.time.LocalDate;

public record DocumentResponse(
        Long id,
        Long vehicleId,
        String vehicleNumber,
        DocumentType type,
        String title,
        String documentNumber,
        LocalDate issueDate,
        LocalDate expiryDate,
        ExpiryStatus expiryStatus,
        Long daysRemaining,
        String notes,
        boolean hasFile,
        String fileName,
        String fileContentType,
        Long fileSize) {

    public static DocumentResponse from(VehicleDocument d, ExpiryStatus status, Long daysRemaining) {
        return new DocumentResponse(d.getId(), d.getVehicle().getId(), d.getVehicle().getVehicleNumber(), d.getType(),
                d.getTitle(), d.getDocumentNumber(), d.getIssueDate(), d.getExpiryDate(), status, daysRemaining,
                d.getNotes(), d.hasFile(), d.getFileName(), d.getFileContentType(), d.getFileSize());
    }
}
