package com.vms.service;

import com.vms.dto.AssignmentRequest;
import com.vms.dto.AssignmentResponse;
import com.vms.dto.PageResponse;
import com.vms.entity.Assignment;
import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleStatus;
import com.vms.exception.BusinessRuleException;
import com.vms.exception.ResourceNotFoundException;
import com.vms.repository.AssignmentRepository;
import com.vms.repository.AssignmentSpecifications;
import com.vms.repository.DriverRepository;
import com.vms.repository.VehicleRepository;
import java.time.Clock;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business rules for putting a driver in a vehicle:
 * <ul>
 *   <li>The vehicle must be ACTIVE (not inactive and not under maintenance).</li>
 *   <li>The driver must be ACTIVE and their licence must not be expired.</li>
 *   <li>A vehicle has at most one driver and a driver at most one vehicle at a time. This is also enforced by
 *       unique constraints in the database, so two simultaneous requests cannot both succeed.</li>
 *   <li>Ending an assignment keeps it as history; assignments are never edited or deleted on their own.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class AssignmentService {

    private final AssignmentRepository assignments;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final ExpiryPolicy expiry;
    private final Clock clock;

    public AssignmentService(AssignmentRepository assignments, VehicleRepository vehicles, DriverRepository drivers,
            ExpiryPolicy expiry, Clock clock) {
        this.assignments = assignments;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.expiry = expiry;
        this.clock = clock;
    }

    @Transactional
    public AssignmentResponse assign(AssignmentRequest request) {
        Vehicle vehicle = vehicles.findById(request.vehicleId())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", request.vehicleId()));
        Driver driver = drivers.findById(request.driverId())
                .orElseThrow(() -> new ResourceNotFoundException("Driver", request.driverId()));

        if (vehicle.getStatus() != VehicleStatus.ACTIVE) {
            throw new BusinessRuleException(vehicle.getVehicleNumber() + " is "
                    + (vehicle.getStatus() == VehicleStatus.UNDER_MAINTENANCE ? "under maintenance" : "inactive")
                    + " and cannot be assigned a driver.");
        }
        if (driver.getStatus() != DriverStatus.ACTIVE) {
            throw new BusinessRuleException(driver.getFullName() + " is "
                    + (driver.getStatus() == DriverStatus.ON_LEAVE ? "on leave" : "inactive")
                    + " and cannot be assigned a vehicle.");
        }
        if (driver.getLicenseExpiryDate().isBefore(expiry.today())) {
            throw new BusinessRuleException(driver.getFullName() + "'s licence expired on "
                    + driver.getLicenseExpiryDate() + " and cannot be assigned a vehicle.");
        }
        assignments.findByVehicle_IdAndUnassignedAtIsNull(vehicle.getId()).ifPresent(a -> {
            throw new BusinessRuleException(vehicle.getVehicleNumber() + " is already assigned to "
                    + a.getDriver().getFullName() + ".");
        });
        assignments.findByDriver_IdAndUnassignedAtIsNull(driver.getId()).ifPresent(a -> {
            throw new BusinessRuleException(driver.getFullName() + " is already driving "
                    + a.getVehicle().getVehicleNumber() + ".");
        });

        Assignment assignment = new Assignment(vehicle, driver, clock.instant(), Text.blankToNull(request.notes()));
        try {
            return AssignmentResponse.from(assignments.saveAndFlush(assignment));
        } catch (DataIntegrityViolationException ex) {
            // The checks above can lose a race; the unique constraints decide, and we report it the same way.
            throw new BusinessRuleException("The vehicle or the driver was just assigned by someone else. "
                    + "Refresh and try again.");
        }
    }

    @Transactional
    public AssignmentResponse end(Long id) {
        Assignment assignment = find(id);
        if (!assignment.isActive()) {
            throw new BusinessRuleException("This assignment has already ended.");
        }
        assignment.end(clock.instant());
        return AssignmentResponse.from(assignments.save(assignment));
    }

    public AssignmentResponse get(Long id) {
        return AssignmentResponse.from(find(id));
    }

    public PageResponse<AssignmentResponse> search(Boolean active, Long vehicleId, Long driverId, String text,
            Pageable pageable) {
        var spec = AssignmentSpecifications.active(active)
                .and(AssignmentSpecifications.forVehicle(vehicleId))
                .and(AssignmentSpecifications.forDriver(driverId))
                .and(AssignmentSpecifications.matchesText(text));
        return PageResponse.from(assignments.findAll(spec, pageable), AssignmentResponse::from);
    }

    private Assignment find(Long id) {
        return assignments.findById(id).orElseThrow(() -> new ResourceNotFoundException("Assignment", id));
    }
}
