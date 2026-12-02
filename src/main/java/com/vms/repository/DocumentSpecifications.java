package com.vms.repository;

import com.vms.entity.DocumentType;
import com.vms.entity.ExpiryStatus;
import com.vms.entity.VehicleDocument;
import java.time.LocalDate;
import org.springframework.data.jpa.domain.Specification;

public final class DocumentSpecifications {

    private DocumentSpecifications() {
    }

    public static Specification<VehicleDocument> forVehicle(Long vehicleId) {
        return (root, query, cb) -> vehicleId == null ? cb.conjunction()
                : cb.equal(root.get("vehicle").get("id"), vehicleId);
    }

    public static Specification<VehicleDocument> hasType(DocumentType type) {
        return (root, query, cb) -> type == null ? cb.conjunction() : cb.equal(root.get("type"), type);
    }

    public static Specification<VehicleDocument> matchesText(String text) {
        return (root, query, cb) -> {
            if (text == null || text.isBlank()) {
                return cb.conjunction();
            }
            String pattern = "%" + text.trim().toLowerCase() + "%";
            return cb.or(
                    cb.like(cb.lower(cb.coalesce(root.<String>get("documentNumber"), "")), pattern),
                    cb.like(cb.lower(cb.coalesce(root.<String>get("title"), "")), pattern),
                    cb.like(cb.lower(root.get("vehicle").<String>get("vehicleNumber")), pattern));
        };
    }

    /** Filters on the expiry state. {@code limit} is the last date still counted as "expiring soon". */
    public static Specification<VehicleDocument> expiryStatus(ExpiryStatus status, LocalDate today, LocalDate limit) {
        return (root, query, cb) -> {
            if (status == null) {
                return cb.conjunction();
            }
            return switch (status) {
                case EXPIRED -> cb.lessThan(root.get("expiryDate"), today);
                case EXPIRING_SOON -> cb.between(root.get("expiryDate"), today, limit);
                case VALID -> cb.greaterThan(root.get("expiryDate"), limit);
                case NO_EXPIRY -> cb.isNull(root.get("expiryDate"));
            };
        };
    }
}
