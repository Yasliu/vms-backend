package com.vms.service;

import com.vms.dto.DashboardResponse;
import com.vms.dto.DashboardResponse.Documents;
import com.vms.dto.DashboardResponse.Drivers;
import com.vms.dto.DashboardResponse.Licenses;
import com.vms.dto.DashboardResponse.Maintenance;
import com.vms.dto.DashboardResponse.Vehicles;
import com.vms.dto.ExpiryItemResponse;
import com.vms.dto.MaintenanceResponse;
import com.vms.entity.DriverStatus;
import com.vms.entity.MaintenanceStatus;
import com.vms.entity.VehicleStatus;
import com.vms.repository.AssignmentRepository;
import com.vms.repository.DriverRepository;
import com.vms.repository.MaintenanceRecordRepository;
import com.vms.repository.VehicleDocumentRepository;
import com.vms.repository.VehicleRepository;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only fleet statistics for the dashboard. Everything uses the same {@link ExpiryPolicy} as the lists. */
@Service
@Transactional(readOnly = true)
public class DashboardService {

    private static final int UPCOMING = 5;

    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final VehicleDocumentRepository documents;
    private final MaintenanceRecordRepository maintenance;
    private final AssignmentRepository assignments;
    private final ExpiryService expiries;
    private final ExpiryPolicy policy;

    public DashboardService(VehicleRepository vehicles, DriverRepository drivers, VehicleDocumentRepository documents,
            MaintenanceRecordRepository maintenance, AssignmentRepository assignments, ExpiryService expiries,
            ExpiryPolicy policy) {
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.documents = documents;
        this.maintenance = maintenance;
        this.assignments = assignments;
        this.expiries = expiries;
        this.policy = policy;
    }

    public DashboardResponse summary() {
        LocalDate today = policy.today();
        LocalDate limit = policy.limit(policy.warningDays());
        long assigned = assignments.countByUnassignedAtIsNull();

        long vActive = vehicles.countByStatus(VehicleStatus.ACTIVE);
        long vInactive = vehicles.countByStatus(VehicleStatus.INACTIVE);
        long vMaintenance = vehicles.countByStatus(VehicleStatus.UNDER_MAINTENANCE);
        long dActive = drivers.countByStatus(DriverStatus.ACTIVE);
        long dLeave = drivers.countByStatus(DriverStatus.ON_LEAVE);
        long dInactive = drivers.countByStatus(DriverStatus.INACTIVE);

        // An expiring-soon window starts today, and "expired" is strictly before today (see ExpiryPolicy).
        Documents docs = new Documents(documents.count(),
                documents.countByVehicle_StatusNotAndExpiryDateLessThan(VehicleStatus.INACTIVE, today),
                documents.countByVehicle_StatusNotAndExpiryDateBetween(VehicleStatus.INACTIVE, today, limit));
        Licenses licenses = new Licenses(
                drivers.countByStatusNotAndLicenseExpiryDateLessThan(DriverStatus.INACTIVE, today),
                drivers.countByStatusNotAndLicenseExpiryDateBetween(DriverStatus.INACTIVE, today, limit));

        LocalDate since = today.minusDays(30);
        Maintenance work = new Maintenance(
                maintenance.countByStatus(MaintenanceStatus.SCHEDULED),
                maintenance.countByStatus(MaintenanceStatus.IN_PROGRESS),
                maintenance.countByStatusAndScheduledDateLessThan(MaintenanceStatus.SCHEDULED, today),
                maintenance.countByStatusAndCompletedDateGreaterThanEqual(MaintenanceStatus.COMPLETED, since),
                maintenance.sumCostSince(MaintenanceStatus.COMPLETED, since));

        Map<String, Long> byType = new LinkedHashMap<>();
        vehicles.countByType().stream()
                .sorted((a, b) -> Long.compare((Long) b[1], (Long) a[1]))
                .forEach(row -> byType.merge((String) row[0], (Long) row[1], Long::sum));

        List<ExpiryItemResponse> upcomingExpiries = expiries.list(null, null).stream().limit(UPCOMING).toList();
        List<MaintenanceResponse> upcomingMaintenance = maintenance
                .findTop5ByStatusOrderByScheduledDateAscIdAsc(MaintenanceStatus.SCHEDULED).stream()
                .map(m -> MaintenanceResponse.from(m, today)).toList();

        return new DashboardResponse(
                new Vehicles(vActive + vInactive + vMaintenance, vActive, vInactive, vMaintenance, assigned,
                        Math.max(0, vActive - assigned)),
                new Drivers(dActive + dLeave + dInactive, dActive, dLeave, dInactive, assigned,
                        Math.max(0, dActive - assigned)),
                docs, licenses, work, policy.warningDays(), byType, upcomingExpiries, upcomingMaintenance);
    }
}
