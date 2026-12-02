package com.vms.service;

import com.vms.dto.MaintenanceRequest;
import com.vms.dto.MaintenanceResponse;
import com.vms.dto.PageResponse;
import com.vms.entity.MaintenanceRecord;
import com.vms.entity.MaintenanceStatus;
import com.vms.entity.MaintenanceType;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleStatus;
import com.vms.exception.BusinessRuleException;
import com.vms.exception.InvalidRequestException;
import com.vms.exception.ResourceNotFoundException;
import com.vms.repository.AssignmentRepository;
import com.vms.repository.MaintenanceRecordRepository;
import com.vms.repository.MaintenanceSpecifications;
import com.vms.repository.VehicleRepository;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business rules:
 * <ul>
 *   <li>COMPLETED and CANCELLED are final: their status cannot change again (other details stay editable).</li>
 *   <li>COMPLETED records get today's date as completion date unless one is given, which cannot be in the future.
 *       The completion date is only allowed on COMPLETED records.</li>
 *   <li>Work can only be IN_PROGRESS on a vehicle that is not INACTIVE and has no active driver assignment.</li>
 *   <li>While any record is IN_PROGRESS the vehicle is UNDER_MAINTENANCE; when the last one finishes (completed,
 *       cancelled or deleted) an UNDER_MAINTENANCE vehicle becomes ACTIVE again. A vehicle put under maintenance
 *       by hand is left alone unless an IN_PROGRESS record was involved.</li>
 *   <li>A record belongs to one vehicle for life.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class MaintenanceService {

    private final MaintenanceRecordRepository records;
    private final VehicleRepository vehicles;
    private final AssignmentRepository assignments;
    private final ExpiryPolicy clock;

    public MaintenanceService(MaintenanceRecordRepository records, VehicleRepository vehicles,
            AssignmentRepository assignments, ExpiryPolicy clock) {
        this.records = records;
        this.vehicles = vehicles;
        this.assignments = assignments;
        this.clock = clock;
    }

    @Transactional
    public MaintenanceResponse create(MaintenanceRequest request) {
        Vehicle vehicle = vehicles.findById(request.vehicleId())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", request.vehicleId()));
        MaintenanceStatus status = request.status() != null ? request.status() : MaintenanceStatus.SCHEDULED;
        MaintenanceRecord record = new MaintenanceRecord(vehicle);
        applyChange(record, request, null, status);
        MaintenanceRecord saved = records.saveAndFlush(record);
        reconcileVehicle(vehicle, null, status);
        return toResponse(saved);
    }

    public MaintenanceResponse get(Long id) {
        return toResponse(find(id));
    }

    public PageResponse<MaintenanceResponse> search(Long vehicleId, MaintenanceStatus status, MaintenanceType type,
            LocalDate scheduledFrom, LocalDate scheduledTo, Boolean overdue, String text, Pageable pageable) {
        var spec = MaintenanceSpecifications.forVehicle(vehicleId)
                .and(MaintenanceSpecifications.hasStatus(status))
                .and(MaintenanceSpecifications.hasType(type))
                .and(MaintenanceSpecifications.scheduledFrom(scheduledFrom))
                .and(MaintenanceSpecifications.scheduledTo(scheduledTo))
                .and(MaintenanceSpecifications.overdue(overdue, clock.today()))
                .and(MaintenanceSpecifications.matchesText(text));
        return PageResponse.from(records.findAll(spec, pageable), this::toResponse);
    }

    @Transactional
    public MaintenanceResponse update(Long id, MaintenanceRequest request) {
        MaintenanceRecord record = find(id);
        Vehicle vehicle = record.getVehicle();
        if (!vehicle.getId().equals(request.vehicleId())) {
            throw new BusinessRuleException("A maintenance record cannot be moved to another vehicle. "
                    + "Delete it and add it to the other vehicle instead.");
        }
        MaintenanceStatus before = record.getStatus();
        MaintenanceStatus after = request.status() != null ? request.status() : before;
        if (before.isFinal() && after != before) {
            throw new BusinessRuleException("A " + before.name().toLowerCase().replace('_', ' ')
                    + " maintenance record cannot be changed to another status.");
        }
        applyChange(record, request, before, after);
        MaintenanceRecord saved = records.saveAndFlush(record);
        reconcileVehicle(vehicle, before, after);
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        MaintenanceRecord record = find(id);
        Vehicle vehicle = record.getVehicle();
        MaintenanceStatus before = record.getStatus();
        records.delete(record);
        records.flush();
        reconcileVehicle(vehicle, before, null);
    }

    private MaintenanceRecord find(Long id) {
        return records.findById(id).orElseThrow(() -> new ResourceNotFoundException("Maintenance record", id));
    }

    /** Validates the request against the target status and copies it onto the record. */
    private void applyChange(MaintenanceRecord record, MaintenanceRequest request, MaintenanceStatus before,
            MaintenanceStatus after) {
        LocalDate completed = request.completedDate();
        if (after == MaintenanceStatus.COMPLETED) {
            LocalDate today = clock.today();
            completed = completed != null ? completed : today;
            if (completed.isAfter(today)) {
                throw new InvalidRequestException("completedDate", "must not be in the future");
            }
        } else if (completed != null) {
            throw new InvalidRequestException("completedDate", "can only be set when the status is COMPLETED");
        }

        if (after == MaintenanceStatus.IN_PROGRESS && before != MaintenanceStatus.IN_PROGRESS) {
            ensureVehicleCanBeServiced(record.getVehicle());
        }

        record.setType(request.type());
        record.setDescription(request.description().trim());
        record.setStatus(after);
        record.setScheduledDate(request.scheduledDate());
        record.setCompletedDate(completed);
        record.setCost(request.cost());
        record.setOdometerKm(request.odometerKm());
        record.setServiceProvider(Text.blankToNull(request.serviceProvider()));
        record.setNotes(Text.blankToNull(request.notes()));
    }

    private void ensureVehicleCanBeServiced(Vehicle vehicle) {
        if (vehicle.getStatus() == VehicleStatus.INACTIVE) {
            throw new BusinessRuleException(vehicle.getVehicleNumber()
                    + " is inactive. Set the vehicle to Active before starting maintenance.");
        }
        assignments.findByVehicle_IdAndUnassignedAtIsNull(vehicle.getId()).ifPresent(a -> {
            throw new BusinessRuleException(vehicle.getVehicleNumber() + " is currently driven by "
                    + a.getDriver().getFullName() + ". End the assignment before starting maintenance.");
        });
    }

    /** Keeps the vehicle's status in step with work that is IN_PROGRESS (see the class comment). */
    private void reconcileVehicle(Vehicle vehicle, MaintenanceStatus before, MaintenanceStatus after) {
        if (before != MaintenanceStatus.IN_PROGRESS && after != MaintenanceStatus.IN_PROGRESS) {
            return;
        }
        boolean workInProgress = records.existsByVehicle_IdAndStatus(vehicle.getId(), MaintenanceStatus.IN_PROGRESS);
        if (workInProgress && vehicle.getStatus() == VehicleStatus.ACTIVE) {
            vehicle.setStatus(VehicleStatus.UNDER_MAINTENANCE);
            vehicles.save(vehicle);
        } else if (!workInProgress && vehicle.getStatus() == VehicleStatus.UNDER_MAINTENANCE) {
            vehicle.setStatus(VehicleStatus.ACTIVE);
            vehicles.save(vehicle);
        }
    }

    private MaintenanceResponse toResponse(MaintenanceRecord record) {
        return MaintenanceResponse.from(record, clock.today());
    }
}
