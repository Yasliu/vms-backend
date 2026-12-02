package com.vms.repository;

import com.vms.entity.MaintenanceRecord;
import com.vms.entity.MaintenanceStatus;
import com.vms.entity.MaintenanceType;
import java.time.LocalDate;
import org.springframework.data.jpa.domain.Specification;

public final class MaintenanceSpecifications {

    private MaintenanceSpecifications() {
    }

    public static Specification<MaintenanceRecord> forVehicle(Long vehicleId) {
        return (root, query, cb) -> vehicleId == null ? cb.conjunction()
                : cb.equal(root.get("vehicle").get("id"), vehicleId);
    }

    public static Specification<MaintenanceRecord> hasStatus(MaintenanceStatus status) {
        return (root, query, cb) -> status == null ? cb.conjunction() : cb.equal(root.get("status"), status);
    }

    public static Specification<MaintenanceRecord> hasType(MaintenanceType type) {
        return (root, query, cb) -> type == null ? cb.conjunction() : cb.equal(root.get("type"), type);
    }

    public static Specification<MaintenanceRecord> scheduledFrom(LocalDate from) {
        return (root, query, cb) -> from == null ? cb.conjunction()
                : cb.greaterThanOrEqualTo(root.get("scheduledDate"), from);
    }

    public static Specification<MaintenanceRecord> scheduledTo(LocalDate to) {
        return (root, query, cb) -> to == null ? cb.conjunction()
                : cb.lessThanOrEqualTo(root.get("scheduledDate"), to);
    }

    /** Scheduled records whose date has passed without being started. */
    public static Specification<MaintenanceRecord> overdue(Boolean overdue, LocalDate today) {
        return (root, query, cb) -> {
            if (overdue == null) {
                return cb.conjunction();
            }
            var isOverdue = cb.and(cb.equal(root.get("status"), MaintenanceStatus.SCHEDULED),
                    cb.lessThan(root.get("scheduledDate"), today));
            return overdue ? isOverdue : cb.not(isOverdue);
        };
    }

    public static Specification<MaintenanceRecord> matchesText(String text) {
        return (root, query, cb) -> {
            if (text == null || text.isBlank()) {
                return cb.conjunction();
            }
            String pattern = "%" + text.trim().toLowerCase() + "%";
            return cb.or(
                    cb.like(cb.lower(root.get("description")), pattern),
                    cb.like(cb.lower(cb.coalesce(root.<String>get("serviceProvider"), "")), pattern),
                    cb.like(cb.lower(root.get("vehicle").<String>get("vehicleNumber")), pattern));
        };
    }
}
