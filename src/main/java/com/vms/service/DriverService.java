package com.vms.service;

import com.vms.dto.DriverRequest;
import com.vms.dto.DriverResponse;
import com.vms.dto.PageResponse;
import com.vms.entity.Assignment;
import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.entity.ExpiryStatus;
import com.vms.exception.BusinessRuleException;
import com.vms.exception.DuplicateLicenseNumberException;
import com.vms.exception.ResourceNotFoundException;
import com.vms.repository.AssignmentRepository;
import com.vms.repository.DriverRepository;
import com.vms.repository.DriverSpecifications;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business rules:
 * <ul>
 *   <li>Licence number is unique (stored trimmed and upper-case).</li>
 *   <li>A driver with an active assignment cannot be set to ON_LEAVE or INACTIVE, or deleted;
 *       end the assignment first.</li>
 *   <li>Deleting a driver also removes their (ended) assignment history.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class DriverService {

    private final DriverRepository drivers;
    private final AssignmentRepository assignments;
    private final ExpiryPolicy expiry;

    public DriverService(DriverRepository drivers, AssignmentRepository assignments, ExpiryPolicy expiry) {
        this.drivers = drivers;
        this.assignments = assignments;
        this.expiry = expiry;
    }

    @Transactional
    public DriverResponse create(DriverRequest request) {
        String license = Text.normalizeCode(request.licenseNumber());
        if (drivers.existsByLicenseNumber(license)) {
            throw new DuplicateLicenseNumberException(license);
        }
        Driver driver = new Driver(request.fullName().trim(), Text.blankToNull(request.phone()),
                lowerOrNull(request.email()), license, request.licenseExpiryDate(),
                request.status() != null ? request.status() : DriverStatus.ACTIVE);
        return toResponse(saveEnforcingUniqueness(driver));
    }

    public DriverResponse get(Long id) {
        return toResponse(find(id));
    }

    public PageResponse<DriverResponse> search(String text, DriverStatus status, ExpiryStatus licenseStatus,
            Boolean assigned, Pageable pageable) {
        var spec = DriverSpecifications.matchesText(text)
                .and(DriverSpecifications.hasStatus(status))
                .and(DriverSpecifications.licenseStatus(licenseStatus, expiry.today(),
                        expiry.limit(expiry.warningDays())))
                .and(DriverSpecifications.isAssigned(assigned));
        Page<Driver> page = drivers.findAll(spec, pageable);
        return new PageResponse<>(toResponses(page.getContent()), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    @Transactional
    public DriverResponse update(Long id, DriverRequest request) {
        Driver driver = find(id);
        String license = Text.normalizeCode(request.licenseNumber());
        if (drivers.existsByLicenseNumberAndIdNot(license, id)) {
            throw new DuplicateLicenseNumberException(license);
        }
        DriverStatus status = request.status() != null ? request.status() : driver.getStatus();
        if (status != DriverStatus.ACTIVE) {
            assignments.findByDriver_IdAndUnassignedAtIsNull(id).ifPresent(a -> {
                throw new BusinessRuleException(driver.getFullName() + " is currently driving "
                        + a.getVehicle().getVehicleNumber() + ". End the assignment before setting the driver to "
                        + readable(status) + ".");
            });
        }
        driver.setFullName(request.fullName().trim());
        driver.setPhone(Text.blankToNull(request.phone()));
        driver.setEmail(lowerOrNull(request.email()));
        driver.setLicenseNumber(license);
        driver.setLicenseExpiryDate(request.licenseExpiryDate());
        driver.setStatus(status);
        return toResponse(saveEnforcingUniqueness(driver));
    }

    @Transactional
    public void delete(Long id) {
        Driver driver = find(id);
        assignments.findByDriver_IdAndUnassignedAtIsNull(id).ifPresent(a -> {
            throw new BusinessRuleException(driver.getFullName() + " is currently driving "
                    + a.getVehicle().getVehicleNumber() + ". End the assignment before deleting the driver.");
        });
        assignments.deleteByDriver_Id(id);
        drivers.delete(driver);
    }

    private Driver find(Long id) {
        return drivers.findById(id).orElseThrow(() -> new ResourceNotFoundException("Driver", id));
    }

    private Driver saveEnforcingUniqueness(Driver driver) {
        try {
            return drivers.saveAndFlush(driver);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateLicenseNumberException(driver.getLicenseNumber(), ex);
        }
    }

    private DriverResponse toResponse(Driver driver) {
        return toResponses(List.of(driver)).get(0);
    }

    /** Looks up every driver's active assignment with one query rather than one per driver. */
    private List<DriverResponse> toResponses(List<Driver> list) {
        Map<Long, Assignment> active = new HashMap<>();
        if (!list.isEmpty()) {
            assignments.findByDriver_IdInAndUnassignedAtIsNull(list.stream().map(Driver::getId).toList())
                    .forEach(a -> active.put(a.getDriver().getId(), a));
        }
        return list.stream().map(d -> {
            Assignment a = active.get(d.getId());
            return DriverResponse.from(d, expiry.status(d.getLicenseExpiryDate()),
                    expiry.daysRemaining(d.getLicenseExpiryDate()),
                    a == null ? null : a.getVehicle().getId(),
                    a == null ? null : a.getVehicle().getVehicleNumber());
        }).toList();
    }

    private static String lowerOrNull(String email) {
        String value = Text.blankToNull(email);
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    private static String readable(DriverStatus status) {
        return status == DriverStatus.ON_LEAVE ? "On leave" : "Inactive";
    }
}
