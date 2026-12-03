package com.vms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vms.dto.AssignmentRequest;
import com.vms.dto.AssignmentResponse;
import com.vms.entity.Assignment;
import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleStatus;
import com.vms.exception.BusinessRuleException;
import com.vms.exception.ResourceNotFoundException;
import com.vms.repository.AssignmentRepository;
import com.vms.repository.DriverRepository;
import com.vms.repository.VehicleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
@DisplayName("Assigning a driver to a vehicle")
class AssignmentServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    @Mock
    AssignmentRepository assignments;

    @Mock
    VehicleRepository vehicles;

    @Mock
    DriverRepository drivers;

    Vehicle vehicle = new Vehicle("DHAKA 1", "Acme", "Van", "Ford", "Transit", VehicleStatus.ACTIVE);
    Driver driver = new Driver("Rahim Uddin", null, null, "DL-1", TODAY.plusYears(1), DriverStatus.ACTIVE);
    AssignmentService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(vehicle, "id", 1L);
        ReflectionTestUtils.setField(driver, "id", 2L);
        service = new AssignmentService(assignments, vehicles, drivers, new ExpiryPolicy(CLOCK, 30, "UTC"), CLOCK);
    }

    private void found() {
        when(vehicles.findById(1L)).thenReturn(Optional.of(vehicle));
        when(drivers.findById(2L)).thenReturn(Optional.of(driver));
    }

    private AssignmentResponse assign() {
        return service.assign(new AssignmentRequest(1L, 2L, "  night shift "));
    }

    private void assertRefused(String messagePart) {
        assertThatThrownBy(this::assign).isInstanceOf(BusinessRuleException.class).hasMessageContaining(messagePart);
        verify(assignments, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("an active vehicle and an active driver with a valid licence are assigned from now")
    void happyPath() {
        found();
        when(assignments.saveAndFlush(any(Assignment.class))).thenAnswer(inv -> inv.getArgument(0));

        AssignmentResponse created = assign();

        assertThat(created.active()).isTrue();
        assertThat(created.assignedAt()).isEqualTo(NOW);
        assertThat(created.vehicleNumber()).isEqualTo("DHAKA 1");
        assertThat(created.driverName()).isEqualTo("Rahim Uddin");
        assertThat(created.notes()).isEqualTo("night shift");
    }

    @Test
    @DisplayName("an unknown vehicle or driver is a 404, not a rule violation")
    void unknownIds() {
        when(vehicles.findById(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(this::assign).isInstanceOf(ResourceNotFoundException.class).hasMessageContaining("Vehicle");

        when(vehicles.findById(1L)).thenReturn(Optional.of(vehicle));
        when(drivers.findById(2L)).thenReturn(Optional.empty());
        assertThatThrownBy(this::assign).isInstanceOf(ResourceNotFoundException.class).hasMessageContaining("Driver");
    }

    @Test
    @DisplayName("a vehicle under maintenance or inactive is refused")
    void vehicleMustBeActive() {
        found();
        vehicle.setStatus(VehicleStatus.MAINTENANCE);
        assertRefused("under maintenance");

        vehicle.setStatus(VehicleStatus.INACTIVE);
        assertRefused("inactive");
    }

    @Test
    @DisplayName("a driver on leave or inactive is refused")
    void driverMustBeActive() {
        found();
        driver.setStatus(DriverStatus.ON_LEAVE);
        assertRefused("on leave");

        driver.setStatus(DriverStatus.INACTIVE);
        assertRefused("inactive");
    }

    @Test
    @DisplayName("a driver whose licence expired yesterday is refused, one expiring today is allowed")
    void licenceMustNotBeExpired() {
        found();
        driver.setLicenseExpiryDate(TODAY.minusDays(1));
        assertRefused("licence expired");

        driver.setLicenseExpiryDate(TODAY);
        when(assignments.saveAndFlush(any(Assignment.class))).thenAnswer(inv -> inv.getArgument(0));
        assertThat(assign().active()).isTrue();
    }

    @Test
    @DisplayName("a vehicle that already has a driver is refused and the message names them")
    void vehicleAlreadyAssigned() {
        found();
        Driver other = new Driver("Karim", null, null, "DL-9", TODAY.plusYears(1), DriverStatus.ACTIVE);
        when(assignments.findByVehicle_IdAndUnassignedAtIsNull(any()))
                .thenReturn(Optional.of(new Assignment(vehicle, other, NOW, null)));

        assertRefused("already assigned to Karim");
    }

    @Test
    @DisplayName("a driver who already has a vehicle is refused and the message names it")
    void driverAlreadyDriving() {
        found();
        Vehicle other = new Vehicle("CTG 9", "Acme", "Van", "Ford", "Transit", VehicleStatus.ACTIVE);
        when(assignments.findByDriver_IdAndUnassignedAtIsNull(any()))
                .thenReturn(Optional.of(new Assignment(other, driver, NOW, null)));

        assertRefused("already driving CTG 9");
    }

    @Test
    @DisplayName("a simultaneous assignment that wins the database constraint race is reported as a rule violation")
    void raceLostToUniqueConstraint() {
        found();
        when(assignments.saveAndFlush(any(Assignment.class))).thenThrow(new DataIntegrityViolationException("uk"));

        assertThatThrownBy(this::assign).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("just assigned");
    }

    @Test
    @DisplayName("ending an assignment stamps the end time; ending it again is refused")
    void endingAnAssignment() {
        Assignment active = new Assignment(vehicle, driver, NOW.minusSeconds(3600), null);
        when(assignments.findById(5L)).thenReturn(Optional.of(active));
        when(assignments.save(any(Assignment.class))).thenAnswer(inv -> inv.getArgument(0));

        AssignmentResponse ended = service.end(5L);

        assertThat(ended.active()).isFalse();
        assertThat(ended.unassignedAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> service.end(5L)).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("already ended");
    }

    @Test
    @DisplayName("changing the driver writes the ended assignment before the new one, so the unique constraints hold")
    void changeOrdersTheWrites() {
        found();
        Driver old = new Driver("Old Driver", null, null, "DL-0", TODAY.plusYears(1), DriverStatus.ACTIVE);
        ReflectionTestUtils.setField(old, "id", 9L);
        Assignment current = new Assignment(vehicle, old, NOW.minusSeconds(60), null);
        when(assignments.findByVehicle_IdAndUnassignedAtIsNull(any())).thenReturn(Optional.of(current));
        when(assignments.saveAndFlush(any(Assignment.class))).thenAnswer(inv -> inv.getArgument(0));

        AssignmentResponse created = service.change(new AssignmentRequest(1L, 2L, null));

        var order = org.mockito.Mockito.inOrder(assignments);
        order.verify(assignments).saveAndFlush(current);
        order.verify(assignments).saveAndFlush(org.mockito.ArgumentMatchers.argThat(a -> a != current && a.isActive()));
        assertThat(current.isActive()).isFalse();
        assertThat(current.getUnassignedAt()).isEqualTo(NOW);
        assertThat(created.driverName()).isEqualTo("Rahim Uddin");
    }

    @Test
    @DisplayName("a refused change does not end the current assignment")
    void refusedChangeTouchesNothing() {
        found();
        driver.setStatus(DriverStatus.INACTIVE);

        assertThatThrownBy(() -> service.change(new AssignmentRequest(1L, 2L, null)))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("inactive");

        verify(assignments, never()).saveAndFlush(any());
        verify(assignments, never()).save(any());
    }
}
