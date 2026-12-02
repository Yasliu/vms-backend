package com.vms.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vms.entity.Assignment;
import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleStatus;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

/** The one-driver-per-vehicle rule must hold in the database itself, whatever the service layer does. */
@DataJpaTest
@ActiveProfiles("test")
@DisplayName("Assignment uniqueness in the database")
class AssignmentRepositoryTest {

    @Autowired
    AssignmentRepository assignments;

    @Autowired
    VehicleRepository vehicles;

    @Autowired
    DriverRepository drivers;

    Vehicle v1, v2;
    Driver d1, d2;

    @BeforeEach
    void setUp() {
        v1 = vehicles.save(new Vehicle("AAA 1", "Acme", "Van", "Ford", "T", VehicleStatus.ACTIVE));
        v2 = vehicles.save(new Vehicle("BBB 2", "Acme", "Van", "Ford", "T", VehicleStatus.ACTIVE));
        d1 = drivers.save(new Driver("Rahim", null, null, "DL 1", LocalDate.of(2030, 1, 1), DriverStatus.ACTIVE));
        d2 = drivers.save(new Driver("Karim", null, null, "DL 2", LocalDate.of(2030, 1, 1), DriverStatus.ACTIVE));
    }

    private Assignment of(Vehicle v, Driver d) {
        return new Assignment(v, d, Instant.parse("2026-06-01T00:00:00Z"), null);
    }

    @Test
    @DisplayName("two active assignments for one vehicle are impossible")
    void oneActiveAssignmentPerVehicle() {
        assignments.saveAndFlush(of(v1, d1));

        assertThatThrownBy(() -> assignments.saveAndFlush(of(v1, d2)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("two active assignments for one driver are impossible")
    void oneActiveAssignmentPerDriver() {
        assignments.saveAndFlush(of(v1, d1));

        assertThatThrownBy(() -> assignments.saveAndFlush(of(v2, d1)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ended assignments never block anything, however many there are")
    void historyDoesNotBlock() {
        for (int i = 0; i < 3; i++) {
            Assignment a = assignments.saveAndFlush(of(v1, d1));
            a.end(Instant.parse("2026-06-02T00:00:00Z"));
            assignments.saveAndFlush(a);
        }
        assignments.saveAndFlush(of(v1, d1));

        assertThat(assignments.countByUnassignedAtIsNull()).isEqualTo(1);
        assertThat(assignments.count()).isEqualTo(4);
    }

    @Test
    @DisplayName("looking up the active assignment of a vehicle or driver ignores history")
    void activeLookups() {
        Assignment old = assignments.saveAndFlush(of(v1, d1));
        old.end(Instant.parse("2026-06-02T00:00:00Z"));
        assignments.saveAndFlush(old);
        assertThat(assignments.findByVehicle_IdAndUnassignedAtIsNull(v1.getId())).isEmpty();

        assignments.saveAndFlush(of(v1, d2));
        assertThat(assignments.findByVehicle_IdAndUnassignedAtIsNull(v1.getId())).isPresent();
        assertThat(assignments.findByDriver_IdAndUnassignedAtIsNull(d1.getId())).isEmpty();
        assertThat(assignments.existsByDriver_IdAndUnassignedAtIsNull(d2.getId())).isTrue();
    }
}
