package com.vms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vms.dto.DriverRequest;
import com.vms.dto.DriverResponse;
import com.vms.entity.Assignment;
import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleStatus;
import com.vms.exception.BusinessRuleException;
import com.vms.exception.DuplicateLicenseNumberException;
import com.vms.repository.AssignmentRepository;
import com.vms.repository.DriverRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class DriverServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate EXPIRY = LocalDate.of(2027, 1, 1);

    @Mock
    DriverRepository drivers;

    @Mock
    AssignmentRepository assignments;

    DriverService service() {
        return new DriverService(drivers, assignments, new ExpiryPolicy(CLOCK, 30, "UTC"));
    }

    private static DriverRequest request(String license, DriverStatus status) {
        return new DriverRequest("  Rahim Uddin ", " 01700-000000 ", "  Rahim@Example.COM ", license, EXPIRY, status);
    }

    private static Driver driver(DriverStatus status) {
        Driver driver = new Driver("Rahim Uddin", null, null, "DL-1", EXPIRY, status);
        ReflectionTestUtils.setField(driver, "id", 1L);
        return driver;
    }

    private static Assignment assignmentFor(Driver driver) {
        Vehicle vehicle = new Vehicle("DHAKA 1", "Acme", "Van", "Ford", "Transit", VehicleStatus.ACTIVE);
        return new Assignment(vehicle, driver, Instant.parse("2026-05-01T00:00:00Z"), null);
    }

    @Nested
    class Create {

        @Test
        void normalizesFieldsAndDefaultsToActive() {
            when(drivers.existsByLicenseNumber("DL 123")).thenReturn(false);
            when(drivers.saveAndFlush(any(Driver.class))).thenAnswer(inv -> inv.getArgument(0));

            DriverResponse created = service().create(request("  dl   123 ", null));

            assertThat(created.licenseNumber()).isEqualTo("DL 123");
            assertThat(created.fullName()).isEqualTo("Rahim Uddin");
            assertThat(created.email()).isEqualTo("rahim@example.com");
            assertThat(created.status()).isEqualTo(DriverStatus.ACTIVE);
        }

        @Test
        void rejectsDuplicateLicenseNumberAndDoesNotSave() {
            when(drivers.existsByLicenseNumber("DL-1")).thenReturn(true);

            assertThatThrownBy(() -> service().create(request("dl-1", null)))
                    .isInstanceOf(DuplicateLicenseNumberException.class)
                    .hasMessageContaining("DL-1");

            verify(drivers, never()).saveAndFlush(any());
        }

        @Test
        void translatesDatabaseUniqueViolationFromARace() {
            when(drivers.existsByLicenseNumber("DL-1")).thenReturn(false);
            when(drivers.saveAndFlush(any(Driver.class))).thenThrow(new DataIntegrityViolationException("uk"));

            assertThatThrownBy(() -> service().create(request("DL-1", null)))
                    .isInstanceOf(DuplicateLicenseNumberException.class);
        }
    }

    @Nested
    class Update {

        @Test
        void aDriverMayKeepTheirOwnLicenseNumber() {
            Driver existing = driver(DriverStatus.ACTIVE);
            when(drivers.findById(1L)).thenReturn(Optional.of(existing));
            when(drivers.existsByLicenseNumberAndIdNot("DL-1", 1L)).thenReturn(false);
            when(drivers.saveAndFlush(any(Driver.class))).thenAnswer(inv -> inv.getArgument(0));

            assertThat(service().update(1L, request("dl-1", null)).licenseNumber()).isEqualTo("DL-1");
        }

        @Test
        void omittedStatusMeansUnchanged() {
            Driver existing = driver(DriverStatus.ON_LEAVE);
            when(drivers.findById(1L)).thenReturn(Optional.of(existing));
            when(drivers.saveAndFlush(any(Driver.class))).thenAnswer(inv -> inv.getArgument(0));

            assertThat(service().update(1L, request("DL-1", null)).status()).isEqualTo(DriverStatus.ON_LEAVE);
        }

        @Test
        void cannotGoOnLeaveOrInactiveWhileDriving() {
            Driver existing = driver(DriverStatus.ACTIVE);
            when(drivers.findById(1L)).thenReturn(Optional.of(existing));
            when(assignments.findByDriver_IdAndUnassignedAtIsNull(1L)).thenReturn(Optional.of(assignmentFor(existing)));

            assertThatThrownBy(() -> service().update(1L, request("DL-1", DriverStatus.ON_LEAVE)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("DHAKA 1")
                    .hasMessageContaining("End the assignment");
            verify(drivers, never()).saveAndFlush(any());
        }
    }

    @Nested
    class Delete {

        @Test
        void cannotDeleteWhileDriving() {
            Driver existing = driver(DriverStatus.ACTIVE);
            when(drivers.findById(1L)).thenReturn(Optional.of(existing));
            when(assignments.findByDriver_IdAndUnassignedAtIsNull(1L)).thenReturn(Optional.of(assignmentFor(existing)));

            assertThatThrownBy(() -> service().delete(1L)).isInstanceOf(BusinessRuleException.class);

            verify(drivers, never()).delete(any(Driver.class));
            verify(assignments, never()).deleteByDriver_Id(any());
        }

        @Test
        void deletingRemovesTheirAssignmentHistoryFirst() {
            Driver existing = driver(DriverStatus.ACTIVE);
            when(drivers.findById(1L)).thenReturn(Optional.of(existing));
            when(assignments.findByDriver_IdAndUnassignedAtIsNull(1L)).thenReturn(Optional.empty());

            service().delete(1L);

            var order = org.mockito.Mockito.inOrder(assignments, drivers);
            order.verify(assignments).deleteByDriver_Id(1L);
            order.verify(drivers).delete(existing);
        }
    }

    @Test
    void responsesShowTheCurrentVehicleAndLicenceState() {
        Driver existing = new Driver("Rahim", null, null, "DL-1", LocalDate.of(2026, 6, 11), DriverStatus.ACTIVE);
        ReflectionTestUtils.setField(existing, "id", 1L);
        Assignment active = assignmentFor(existing);
        when(drivers.findById(1L)).thenReturn(Optional.of(existing));
        when(assignments.findByDriver_IdInAndUnassignedAtIsNull(any())).thenReturn(List.of(active));

        DriverResponse response = service().get(1L);

        assertThat(response.currentVehicleNumber()).isEqualTo("DHAKA 1");
        assertThat(response.licenseStatus().name()).isEqualTo("EXPIRING_SOON");
        assertThat(response.licenseDaysRemaining()).isEqualTo(10);
    }
}
