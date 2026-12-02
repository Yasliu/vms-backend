package com.vms.repository;

import com.vms.entity.Assignment;
import org.springframework.data.jpa.domain.Specification;

public final class AssignmentSpecifications {

    private AssignmentSpecifications() {
    }

    /** {@code true}: only active assignments; {@code false}: only ended ones. */
    public static Specification<Assignment> active(Boolean active) {
        return (root, query, cb) -> active == null ? cb.conjunction()
                : (active ? cb.isNull(root.get("unassignedAt")) : cb.isNotNull(root.get("unassignedAt")));
    }

    public static Specification<Assignment> forVehicle(Long vehicleId) {
        return (root, query, cb) -> vehicleId == null ? cb.conjunction()
                : cb.equal(root.get("vehicle").get("id"), vehicleId);
    }

    public static Specification<Assignment> forDriver(Long driverId) {
        return (root, query, cb) -> driverId == null ? cb.conjunction()
                : cb.equal(root.get("driver").get("id"), driverId);
    }

    public static Specification<Assignment> matchesText(String text) {
        return (root, query, cb) -> {
            if (text == null || text.isBlank()) {
                return cb.conjunction();
            }
            String pattern = "%" + text.trim().toLowerCase() + "%";
            return cb.or(
                    cb.like(cb.lower(root.get("vehicle").<String>get("vehicleNumber")), pattern),
                    cb.like(cb.lower(root.get("driver").<String>get("fullName")), pattern));
        };
    }
}
