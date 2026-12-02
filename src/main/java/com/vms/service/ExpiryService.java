package com.vms.service;

import com.vms.dto.ExpiryItemResponse;
import com.vms.dto.ExpiryItemResponse.Kind;
import com.vms.entity.ExpiryStatus;
import com.vms.entity.DriverStatus;
import com.vms.entity.VehicleStatus;
import com.vms.exception.InvalidRequestException;
import com.vms.repository.DriverRepository;
import com.vms.repository.VehicleDocumentRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One list of everything expired or expiring: vehicle documents and driver licences, most urgent first.
 * Documents of INACTIVE vehicles and licences of INACTIVE drivers are left out, because they are out of service.
 */
@Service
@Transactional(readOnly = true)
public class ExpiryService {

    private final VehicleDocumentRepository documents;
    private final DriverRepository drivers;
    private final ExpiryPolicy policy;

    public ExpiryService(VehicleDocumentRepository documents, DriverRepository drivers, ExpiryPolicy policy) {
        this.documents = documents;
        this.drivers = drivers;
        this.policy = policy;
    }

    /**
     * @param days   items expiring within this many days are included (null: the configured default)
     * @param status EXPIRED or EXPIRING_SOON to show only that state; null for both
     */
    public List<ExpiryItemResponse> list(Integer days, ExpiryStatus status) {
        int window = days != null ? days : policy.warningDays();
        if (window < 1 || window > ExpiryPolicy.MAX_DAYS) {
            throw new InvalidRequestException("days", "must be between 1 and " + ExpiryPolicy.MAX_DAYS);
        }
        if (status == ExpiryStatus.VALID || status == ExpiryStatus.NO_EXPIRY) {
            throw new InvalidRequestException("status", "must be EXPIRED or EXPIRING_SOON");
        }
        LocalDate limit = policy.limit(window);

        List<ExpiryItemResponse> items = new ArrayList<>();
        documents.findByVehicle_StatusNotAndExpiryDateLessThanEqualOrderByExpiryDateAsc(VehicleStatus.INACTIVE, limit)
                .forEach(d -> items.add(new ExpiryItemResponse(Kind.VEHICLE_DOCUMENT, d.getId(),
                        d.getTitle() != null ? d.getTitle() : label(d.getType().name()),
                        d.getVehicle().getVehicleNumber(), d.getVehicle().getId(), d.getExpiryDate(),
                        policy.daysRemaining(d.getExpiryDate()), policy.status(d.getExpiryDate(), window))));
        drivers.findByStatusNotAndLicenseExpiryDateLessThanEqualOrderByLicenseExpiryDateAsc(DriverStatus.INACTIVE, limit)
                .forEach(d -> items.add(new ExpiryItemResponse(Kind.DRIVER_LICENSE, d.getId(),
                        "Driving licence " + d.getLicenseNumber(), d.getFullName(), d.getId(),
                        d.getLicenseExpiryDate(), policy.daysRemaining(d.getLicenseExpiryDate()),
                        policy.status(d.getLicenseExpiryDate(), window))));

        return items.stream()
                .filter(i -> status == null || i.status() == status)
                .sorted(Comparator.comparing(ExpiryItemResponse::expiryDate)
                        .thenComparing(ExpiryItemResponse::subject))
                .toList();
    }

    private static String label(String enumName) {
        String lower = enumName.toLowerCase().replace('_', ' ');
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
