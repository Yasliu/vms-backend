package com.vms.dto;

import com.vms.entity.ExpiryStatus;
import java.time.LocalDate;

/**
 * One thing that is expired or about to expire: a vehicle document or a driver's licence.
 * {@code subjectId} is the vehicle id for documents and the driver id for licences.
 */
public record ExpiryItemResponse(
        Kind kind,
        Long itemId,
        String title,
        String subject,
        Long subjectId,
        LocalDate expiryDate,
        Long daysRemaining,
        ExpiryStatus status) {

    public enum Kind {
        VEHICLE_DOCUMENT,
        DRIVER_LICENSE
    }
}
