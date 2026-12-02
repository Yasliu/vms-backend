package com.vms.dto;

import com.vms.entity.MaintenanceRecord;
import com.vms.entity.MaintenanceStatus;
import com.vms.entity.MaintenanceType;
import java.math.BigDecimal;
import java.time.LocalDate;

/** {@code overdue} means still SCHEDULED although the scheduled date has passed. */
public record MaintenanceResponse(
        Long id,
        Long vehicleId,
        String vehicleNumber,
        MaintenanceType type,
        String description,
        MaintenanceStatus status,
        LocalDate scheduledDate,
        LocalDate completedDate,
        BigDecimal cost,
        Long odometerKm,
        String serviceProvider,
        String notes,
        boolean overdue) {

    public static MaintenanceResponse from(MaintenanceRecord m, LocalDate today) {
        boolean overdue = m.getStatus() == MaintenanceStatus.SCHEDULED && m.getScheduledDate().isBefore(today);
        return new MaintenanceResponse(m.getId(), m.getVehicle().getId(), m.getVehicle().getVehicleNumber(),
                m.getType(), m.getDescription(), m.getStatus(), m.getScheduledDate(), m.getCompletedDate(),
                m.getCost(), m.getOdometerKm(), m.getServiceProvider(), m.getNotes(), overdue);
    }
}
