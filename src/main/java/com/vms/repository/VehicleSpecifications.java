package com.vms.repository;

import com.vms.entity.Assignment;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleStatus;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

public final class VehicleSpecifications {

    private VehicleSpecifications() {
    }

    public static Specification<Vehicle> hasStatus(VehicleStatus status) {
        return (root, query, cb) -> status == null ? cb.conjunction() : cb.equal(root.get("status"), status);
    }

    public static Specification<Vehicle> matchesText(String text) {
        return (root, query, cb) -> {
            if (text == null || text.isBlank()) {
                return cb.conjunction();
            }
            String pattern = "%" + text.trim().toLowerCase() + "%";
            return cb.or(
                    cb.like(cb.lower(root.get("vehicleNumber")), pattern),
                    cb.like(cb.lower(root.get("company")), pattern),
                    cb.like(cb.lower(root.get("type")), pattern),
                    cb.like(cb.lower(root.get("brand")), pattern),
                    cb.like(cb.lower(root.get("model")), pattern));
        };
    }

    public static Specification<Vehicle> hasType(String type) {
        return (root, query, cb) -> type == null || type.isBlank() ? cb.conjunction()
                : cb.equal(cb.lower(root.get("type")), type.trim().toLowerCase());
    }

    public static Specification<Vehicle> hasCompany(String company) {
        return (root, query, cb) -> company == null || company.isBlank() ? cb.conjunction()
                : cb.equal(cb.lower(root.get("company")), company.trim().toLowerCase());
    }

    /** {@code true}: vehicles with an active driver assignment; {@code false}: vehicles without one. */
    public static Specification<Vehicle> isAssigned(Boolean assigned) {
        return (root, query, cb) -> {
            if (assigned == null) {
                return cb.conjunction();
            }
            Subquery<Long> active = query.subquery(Long.class);
            Root<Assignment> a = active.from(Assignment.class);
            active.select(a.get("id")).where(cb.equal(a.get("vehicle"), root), cb.isNull(a.get("unassignedAt")));
            return assigned ? cb.exists(active) : cb.not(cb.exists(active));
        };
    }
}
