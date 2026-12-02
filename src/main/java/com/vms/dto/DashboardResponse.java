package com.vms.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record DashboardResponse(
        Vehicles vehicles,
        Drivers drivers,
        Documents documents,
        Licenses licenses,
        Maintenance maintenance,
        int expiryWarningDays,
        Map<String, Long> vehiclesByType,
        List<ExpiryItemResponse> upcomingExpiries,
        List<MaintenanceResponse> upcomingMaintenance) {

    /** {@code assigned} vehicles have an active driver; {@code available} ones are ACTIVE and unassigned. */
    public record Vehicles(long total, long active, long inactive, long underMaintenance, long assigned,
            long available) {
    }

    public record Drivers(long total, long active, long onLeave, long inactive, long assigned, long available) {
    }

    /** {@code expired} and {@code expiringSoon} exclude documents of INACTIVE vehicles; {@code total} counts all. */
    public record Documents(long total, long expired, long expiringSoon) {
    }

    /** Counts exclude INACTIVE drivers. */
    public record Licenses(long expired, long expiringSoon) {
    }

    public record Maintenance(long scheduled, long inProgress, long overdue, long completedLast30Days,
            BigDecimal costLast30Days) {
    }
}
