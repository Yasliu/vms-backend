package com.vms.repository;

import com.vms.entity.Assignment;
import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.entity.ExpiryStatus;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.LocalDate;
import org.springframework.data.jpa.domain.Specification;

public final class DriverSpecifications {

    private DriverSpecifications() {
    }

    public static Specification<Driver> hasStatus(DriverStatus status) {
        return (root, query, cb) -> status == null ? cb.conjunction() : cb.equal(root.get("status"), status);
    }

    public static Specification<Driver> matchesText(String text) {
        return (root, query, cb) -> {
            if (text == null || text.isBlank()) {
                return cb.conjunction();
            }
            String pattern = "%" + text.trim().toLowerCase() + "%";
            return cb.or(
                    cb.like(cb.lower(root.get("fullName")), pattern),
                    cb.like(cb.lower(root.get("licenseNumber")), pattern),
                    cb.like(cb.lower(cb.coalesce(root.<String>get("phone"), "")), pattern),
                    cb.like(cb.lower(cb.coalesce(root.<String>get("email"), "")), pattern));
        };
    }

    /** Filters on the licence expiry state. {@code limit} is the last date still counted as "expiring soon". */
    public static Specification<Driver> licenseStatus(ExpiryStatus status, LocalDate today, LocalDate limit) {
        return (root, query, cb) -> {
            if (status == null) {
                return cb.conjunction();
            }
            return switch (status) {
                case EXPIRED -> cb.lessThan(root.get("licenseExpiryDate"), today);
                case EXPIRING_SOON -> cb.between(root.get("licenseExpiryDate"), today, limit);
                case VALID -> cb.greaterThan(root.get("licenseExpiryDate"), limit);
                case NO_EXPIRY -> cb.disjunction();
            };
        };
    }

    public static Specification<Driver> isAssigned(Boolean assigned) {
        return (root, query, cb) -> {
            if (assigned == null) {
                return cb.conjunction();
            }
            Subquery<Long> active = query.subquery(Long.class);
            Root<Assignment> a = active.from(Assignment.class);
            active.select(a.get("id")).where(cb.equal(a.get("driver"), root), cb.isNull(a.get("unassignedAt")));
            return assigned ? cb.exists(active) : cb.not(cb.exists(active));
        };
    }
}
