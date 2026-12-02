package com.vms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vms.dto.MaintenanceRequest;
import com.vms.dto.MaintenanceResponse;
import com.vms.entity.Assignment;
import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.entity.MaintenanceRecord;
import com.vms.entity.MaintenanceStatus;
import com.vms.entity.MaintenanceType;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleStatus;
import com.vms.exception.BusinessRuleException;
import com.vms.exception.InvalidRequestException;
import com.vms.repository.AssignmentRepository;
import com.vms.repository.MaintenanceRecordRepository;
import com.vms.repository.VehicleRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@DisplayName("Maintenance records")
class MaintenanceServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    @Mock
    MaintenanceRecordRepository records;

    @Mock
    VehicleRepository vehicles;

    @Mock
    AssignmentRepository assignments;

    Vehicle vehicle = new Vehicle("DHAKA 1", "Acme", "Van", "Ford", "Transit", VehicleStatus.ACTIVE);
    MaintenanceService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(vehicle, "id", 1L);
        service = new MaintenanceService(records, vehicles, assignments, new ExpiryPolicy(CLOCK, 30, "UTC"));
        lenient().when(vehicles.findById(1L)).thenReturn(Optional.of(vehicle));
        lenient().when(records.saveAndFlush(any(MaintenanceRecord.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static MaintenanceRequest request(MaintenanceStatus status, LocalDate completed) {
        return new MaintenanceRequest(1L, MaintenanceType.REPAIR, "  Replace brake pads ", status, TODAY,
                completed, new BigDecimal("120.50"), 45_000L, " Speedy Garage ", null);
    }

    private MaintenanceRecord existing(MaintenanceStatus status) {
        MaintenanceRecord record = new MaintenanceRecord(vehicle);
        record.setType(MaintenanceType.REPAIR);
        record.setDescription("Brakes");
        record.setStatus(status);
        record.setScheduledDate(TODAY);
        if (status == MaintenanceStatus.COMPLETED) {
            record.setCompletedDate(TODAY);
        }
        when(records.findById(7L)).thenReturn(Optional.of(record));
        return record;
    }

    @Nested
    @DisplayName("creating")
    class Create {

        @Test
        void defaultsToScheduledAndTidiesText() {
            MaintenanceResponse created = service.create(request(null, null));

            assertThat(created.status()).isEqualTo(MaintenanceStatus.SCHEDULED);
            assertThat(created.description()).isEqualTo("Replace brake pads");
            assertThat(created.serviceProvider()).isEqualTo("Speedy Garage");
            assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.ACTIVE);
        }

        @Test
        void completedWithoutADateIsCompletedToday() {
            assertThat(service.create(request(MaintenanceStatus.COMPLETED, null)).completedDate()).isEqualTo(TODAY);
        }

        @Test
        void completionInTheFutureIsRejected() {
            assertThatThrownBy(() -> service.create(request(MaintenanceStatus.COMPLETED, TODAY.plusDays(1))))
                    .isInstanceOf(InvalidRequestException.class)
                    .extracting("field").isEqualTo("completedDate");
            verify(records, never()).saveAndFlush(any());
        }

        @Test
        void aCompletionDateOnAnUnfinishedRecordIsRejected() {
            assertThatThrownBy(() -> service.create(request(MaintenanceStatus.SCHEDULED, TODAY)))
                    .isInstanceOf(InvalidRequestException.class)
                    .extracting("field").isEqualTo("completedDate");
        }

        @Test
        void startingWorkPutsTheVehicleUnderMaintenance() {
            when(records.existsByVehicle_IdAndStatus(any(), org.mockito.ArgumentMatchers.eq(MaintenanceStatus.IN_PROGRESS)))
                    .thenReturn(true);

            service.create(request(MaintenanceStatus.IN_PROGRESS, null));

            assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.UNDER_MAINTENANCE);
            verify(vehicles).save(vehicle);
        }

        @Test
        void cannotStartWorkOnAnInactiveVehicle() {
            vehicle.setStatus(VehicleStatus.INACTIVE);

            assertThatThrownBy(() -> service.create(request(MaintenanceStatus.IN_PROGRESS, null)))
                    .isInstanceOf(BusinessRuleException.class).hasMessageContaining("inactive");
            verify(records, never()).saveAndFlush(any());
        }

        @Test
        void cannotStartWorkOnAVehicleThatHasADriver() {
            Driver driver = new Driver("Rahim Uddin", null, null, "DL-1", TODAY.plusYears(1), DriverStatus.ACTIVE);
            when(assignments.findByVehicle_IdAndUnassignedAtIsNull(any()))
                    .thenReturn(Optional.of(new Assignment(vehicle, driver, Instant.now(), null)));

            assertThatThrownBy(() -> service.create(request(MaintenanceStatus.IN_PROGRESS, null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("Rahim Uddin")
                    .hasMessageContaining("End the assignment");
            assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.ACTIVE);
        }

        @Test
        void aScheduledRecordNeverTouchesTheVehicleStatus() {
            service.create(request(MaintenanceStatus.SCHEDULED, null));

            verify(vehicles, never()).save(any());
        }
    }

    @Nested
    @DisplayName("updating")
    class Update {

        @Test
        void finishingTheLastJobReturnsTheVehicleToActive() {
            existing(MaintenanceStatus.IN_PROGRESS);
            vehicle.setStatus(VehicleStatus.UNDER_MAINTENANCE);
            when(records.existsByVehicle_IdAndStatus(any(), org.mockito.ArgumentMatchers.eq(MaintenanceStatus.IN_PROGRESS)))
                    .thenReturn(false);

            service.update(7L, request(MaintenanceStatus.COMPLETED, null));

            assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.ACTIVE);
        }

        @Test
        void aVehicleStaysUnderMaintenanceWhileAnotherJobIsStillRunning() {
            existing(MaintenanceStatus.IN_PROGRESS);
            vehicle.setStatus(VehicleStatus.UNDER_MAINTENANCE);
            when(records.existsByVehicle_IdAndStatus(any(), org.mockito.ArgumentMatchers.eq(MaintenanceStatus.IN_PROGRESS)))
                    .thenReturn(true);

            service.update(7L, request(MaintenanceStatus.CANCELLED, null));

            assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.UNDER_MAINTENANCE);
        }

        @Test
        void completingAnUnrelatedScheduledRecordLeavesAHandSetStatusAlone() {
            existing(MaintenanceStatus.SCHEDULED);
            vehicle.setStatus(VehicleStatus.UNDER_MAINTENANCE);

            service.update(7L, request(MaintenanceStatus.COMPLETED, null));

            assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.UNDER_MAINTENANCE);
            verify(vehicles, never()).save(any());
        }

        @Test
        void finishedRecordsCannotChangeStatusButCanStillBeCorrected() {
            existing(MaintenanceStatus.COMPLETED);

            assertThatThrownBy(() -> service.update(7L, request(MaintenanceStatus.SCHEDULED, null)))
                    .isInstanceOf(BusinessRuleException.class).hasMessageContaining("completed");

            MaintenanceResponse corrected = service.update(7L, request(null, TODAY.minusDays(2)));
            assertThat(corrected.status()).isEqualTo(MaintenanceStatus.COMPLETED);
            assertThat(corrected.completedDate()).isEqualTo(TODAY.minusDays(2));
        }

        @Test
        void aRecordCannotBeMovedToAnotherVehicle() {
            existing(MaintenanceStatus.SCHEDULED);
            MaintenanceRequest other = new MaintenanceRequest(99L, MaintenanceType.REPAIR, "x", null, TODAY, null,
                    null, null, null, null);

            assertThatThrownBy(() -> service.update(7L, other)).isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("another vehicle");
        }
    }

    @Test
    @DisplayName("deleting the running job releases the vehicle")
    void deletingTheRunningJobReleasesTheVehicle() {
        existing(MaintenanceStatus.IN_PROGRESS);
        vehicle.setStatus(VehicleStatus.UNDER_MAINTENANCE);
        when(records.existsByVehicle_IdAndStatus(any(), org.mockito.ArgumentMatchers.eq(MaintenanceStatus.IN_PROGRESS)))
                .thenReturn(false);

        service.delete(7L);

        assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.ACTIVE);
    }

    @Test
    @DisplayName("a scheduled record whose date passed is flagged overdue")
    void overdueFlag() {
        MaintenanceRecord late = existing(MaintenanceStatus.SCHEDULED);
        late.setScheduledDate(TODAY.minusDays(1));

        assertThat(service.get(7L).overdue()).isTrue();
        late.setScheduledDate(TODAY);
        assertThat(service.get(7L).overdue()).isFalse();
    }
}
