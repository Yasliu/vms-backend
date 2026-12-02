package com.vms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vms.dto.VehicleCreateRequest;
import com.vms.dto.VehicleResponse;
import com.vms.dto.VehicleUpdateRequest;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleStatus;
import com.vms.exception.DuplicateVehicleNumberException;
import com.vms.exception.ResourceNotFoundException;
import com.vms.repository.AssignmentRepository;
import com.vms.repository.MaintenanceRecordRepository;
import com.vms.repository.VehicleDocumentRepository;
import com.vms.repository.VehicleRepository;
import com.vms.entity.Assignment;
import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.exception.BusinessRuleException;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class VehicleServiceTest {

    @Mock
    VehicleRepository repository;

    @Mock
    AssignmentRepository assignments;

    @Mock
    VehicleDocumentRepository documents;

    @Mock
    MaintenanceRecordRepository maintenance;

    @InjectMocks
    VehicleService service;

    private static VehicleCreateRequest createRequest(String vehicleNumber) {
        return new VehicleCreateRequest(vehicleNumber, "Acme Logistics", "Truck", "Volvo", "FH16", null);
    }

    private static VehicleUpdateRequest updateRequest(String vehicleNumber) {
        return new VehicleUpdateRequest(vehicleNumber, "Acme Logistics", "Truck", "Volvo", "FH16",
                VehicleStatus.ACTIVE);
    }

    private static Vehicle existingVehicle() {
        return new Vehicle("DHAKA-11-2345", "Acme Logistics", "Truck", "Volvo", "FH16", VehicleStatus.ACTIVE);
    }

    @Nested
    class Create {

        @Test
        void savesVehicleWhenNumberIsNew() {
            when(repository.existsByVehicleNumber("DHAKA-11-2345")).thenReturn(false);
            when(repository.saveAndFlush(any(Vehicle.class))).thenAnswer(inv -> inv.getArgument(0));

            VehicleResponse response = service.create(createRequest("DHAKA-11-2345"));

            assertThat(response.vehicleNumber()).isEqualTo("DHAKA-11-2345");
            assertThat(response.status()).isEqualTo(VehicleStatus.ACTIVE);
        }

        @Test
        void rejectsDuplicateVehicleNumberAndDoesNotSave() {
            when(repository.existsByVehicleNumber("DHAKA-11-2345")).thenReturn(true);

            assertThatThrownBy(() -> service.create(createRequest("DHAKA-11-2345")))
                    .isInstanceOf(DuplicateVehicleNumberException.class)
                    .hasMessageContaining("DHAKA-11-2345")
                    .extracting("vehicleNumber").isEqualTo("DHAKA-11-2345");

            verify(repository, never()).saveAndFlush(any());
        }

        @Test
        void comparesNormalizedNumberSoCaseAndWhitespaceDoNotBypassTheRule() {
            when(repository.existsByVehicleNumber("DHAKA METRO 11")).thenReturn(true);

            assertThatThrownBy(() -> service.create(createRequest("  dhaka   metro 11 ")))
                    .isInstanceOf(DuplicateVehicleNumberException.class);

            verify(repository, never()).saveAndFlush(any());
        }

        @Test
        void translatesDatabaseUniqueViolationFromConcurrentRequestIntoSameError() {
            when(repository.existsByVehicleNumber("DHAKA-11-2345")).thenReturn(false);
            DataIntegrityViolationException dbError = new DataIntegrityViolationException("uk_vehicles_vehicle_number");
            when(repository.saveAndFlush(any(Vehicle.class))).thenThrow(dbError);

            assertThatThrownBy(() -> service.create(createRequest("DHAKA-11-2345")))
                    .isInstanceOf(DuplicateVehicleNumberException.class)
                    .hasCause(dbError);
        }
    }

    @Nested
    class Update {

        @Test
        void rejectsNumberBelongingToAnotherVehicle() {
            when(repository.findById(1L)).thenReturn(Optional.of(existingVehicle()));
            when(repository.existsByVehicleNumberAndIdNot("CTG-22-0001", 1L)).thenReturn(true);

            assertThatThrownBy(() -> service.update(1L, updateRequest("ctg-22-0001")))
                    .isInstanceOf(DuplicateVehicleNumberException.class)
                    .hasMessageContaining("CTG-22-0001");

            verify(repository, never()).saveAndFlush(any());
        }

        @Test
        void allowsVehicleToKeepItsOwnNumber() {
            when(repository.findById(1L)).thenReturn(Optional.of(existingVehicle()));
            when(repository.existsByVehicleNumberAndIdNot("DHAKA-11-2345", 1L)).thenReturn(false);
            when(repository.saveAndFlush(any(Vehicle.class))).thenAnswer(inv -> inv.getArgument(0));

            VehicleResponse response = service.update(1L, updateRequest("DHAKA-11-2345"));

            assertThat(response.vehicleNumber()).isEqualTo("DHAKA-11-2345");
        }

        @Test
        void translatesDatabaseUniqueViolationFromConcurrentRequestIntoSameError() {
            when(repository.findById(1L)).thenReturn(Optional.of(existingVehicle()));
            when(repository.existsByVehicleNumberAndIdNot("CTG-22-0001", 1L)).thenReturn(false);
            when(repository.saveAndFlush(any(Vehicle.class))).thenThrow(new DataIntegrityViolationException("dup"));

            assertThatThrownBy(() -> service.update(1L, updateRequest("CTG-22-0001")))
                    .isInstanceOf(DuplicateVehicleNumberException.class);
        }

        @Test
        void failsWithNotFoundBeforeCheckingDuplicates() {
            when(repository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.update(99L, updateRequest("CTG-22-0001")))
                    .isInstanceOf(ResourceNotFoundException.class);

            verify(repository, never()).existsByVehicleNumberAndIdNot(any(), any());
        }
    }

    @Test
    void normalizeTrimsCollapsesWhitespaceAndUpperCases() {
        assertThat(VehicleService.normalizeVehicleNumber("  dhaka \t metro-ga   11 ")).isEqualTo("DHAKA METRO-GA 11");
    }

    @Nested
    class WithDriverAssignments {

        private Vehicle vehicle() {
            Vehicle v = existingVehicle();
            ReflectionTestUtils.setField(v, "id", 1L);
            return v;
        }

        private Assignment activeAssignment(Vehicle v) {
            Driver driver = new Driver("Rahim Uddin", null, null, "DL-1", LocalDate.of(2030, 1, 1), DriverStatus.ACTIVE);
            return new Assignment(v, driver, Instant.parse("2026-05-01T00:00:00Z"), null);
        }

        @Test
        void aDrivenVehicleCannotBeSetInactiveOrUnderMaintenance() {
            Vehicle v = vehicle();
            when(repository.findById(1L)).thenReturn(Optional.of(v));
            when(assignments.findByVehicle_IdAndUnassignedAtIsNull(1L)).thenReturn(Optional.of(activeAssignment(v)));
            var request = new VehicleUpdateRequest("DHAKA-11-2345", "Acme Logistics", "Truck", "Volvo", "FH16",
                    VehicleStatus.UNDER_MAINTENANCE);

            assertThatThrownBy(() -> service.update(1L, request)).isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("Rahim Uddin").hasMessageContaining("End the assignment");
            verify(repository, never()).saveAndFlush(any());
        }

        @Test
        void aDrivenVehicleCanStillBeEditedWhileStayingActive() {
            Vehicle v = vehicle();
            when(repository.findById(1L)).thenReturn(Optional.of(v));
            when(repository.saveAndFlush(any(Vehicle.class))).thenAnswer(inv -> inv.getArgument(0));

            assertThat(service.update(1L, updateRequest("DHAKA-11-2345")).status()).isEqualTo(VehicleStatus.ACTIVE);
        }

        @Test
        void aDrivenVehicleCannotBeDeleted() {
            Vehicle v = vehicle();
            when(repository.findById(1L)).thenReturn(Optional.of(v));
            when(assignments.findByVehicle_IdAndUnassignedAtIsNull(1L)).thenReturn(Optional.of(activeAssignment(v)));

            assertThatThrownBy(() -> service.delete(1L)).isInstanceOf(BusinessRuleException.class);

            verify(repository, never()).delete(any(Vehicle.class));
            verify(documents, never()).deleteByVehicle_Id(any());
        }

        @Test
        void deletingAVehicleAlsoRemovesItsRecords() {
            Vehicle v = vehicle();
            when(repository.findById(1L)).thenReturn(Optional.of(v));
            when(assignments.findByVehicle_IdAndUnassignedAtIsNull(1L)).thenReturn(Optional.empty());

            service.delete(1L);

            verify(assignments).deleteByVehicle_Id(1L);
            verify(documents).deleteByVehicle_Id(1L);
            verify(maintenance).deleteByVehicle_Id(1L);
            verify(repository).delete(v);
        }
    }
}
