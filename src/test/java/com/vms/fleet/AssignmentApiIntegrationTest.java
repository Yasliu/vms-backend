package com.vms.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vms.entity.DriverStatus;
import com.vms.entity.VehicleStatus;
import com.vms.support.FleetApiTestBase;
import org.junit.jupiter.api.Test;

class AssignmentApiIntegrationTest extends FleetApiTestBase {

    private static final String ASSIGNMENTS = "/api/v1/assignments";

    private static String body(long vehicleId, long driverId) {
        return "{\"vehicleId\":" + vehicleId + ",\"driverId\":" + driverId + ",\"notes\":\"day shift\"}";
    }

    private long assign(long vehicleId, long driverId) throws Exception {
        return idOf(postJson(ASSIGNMENTS, body(vehicleId, driverId)).andExpect(status().isCreated()));
    }

    @Test
    void assigningCreatesAnActiveAssignmentThatBothSidesCanSee() throws Exception {
        long vehicle = newVehicle("DHAKA 1");
        long driver = newDriver("Rahim Uddin", "DL 1", today().plusYears(1));

        postJson(ASSIGNMENTS, body(vehicle, driver)).andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.active", is(true)))
                .andExpect(jsonPath("$.vehicleNumber", is("DHAKA 1")))
                .andExpect(jsonPath("$.driverName", is("Rahim Uddin")))
                .andExpect(jsonPath("$.assignedAt", notNullValue()))
                .andExpect(jsonPath("$.unassignedAt", nullValue()))
                .andExpect(jsonPath("$.notes", is("day shift")));

        getJson("/api/v1/drivers/" + driver).andExpect(jsonPath("$.currentVehicleNumber", is("DHAKA 1")))
                .andExpect(jsonPath("$.currentVehicleId", is((int) vehicle)));
    }

    @Test
    void endingKeepsHistoryAndFreesBothSides() throws Exception {
        long vehicle = newVehicle("DHAKA 1");
        long driver = newDriver("Rahim Uddin", "DL 1", today().plusYears(1));
        long id = assign(vehicle, driver);

        postNoBody(ASSIGNMENTS + "/" + id + "/end").andExpect(status().isOk())
                .andExpect(jsonPath("$.active", is(false)))
                .andExpect(jsonPath("$.unassignedAt", notNullValue()));
        postNoBody(ASSIGNMENTS + "/" + id + "/end").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("already ended")));

        getJson("/api/v1/drivers/" + driver).andExpect(jsonPath("$.currentVehicleId", nullValue()));
        assign(vehicle, driver); // both are free again
        getJson(ASSIGNMENTS + "?vehicleId=" + vehicle).andExpect(jsonPath("$.content", hasSize(2)));
    }

    @Test
    void aVehicleHasOneDriverAndADriverOneVehicle() throws Exception {
        long v1 = newVehicle("AAA 1");
        long v2 = newVehicle("BBB 2");
        long d1 = newDriver("Rahim", "DL 1", today().plusYears(1));
        long d2 = newDriver("Karim", "DL 2", today().plusYears(1));
        assign(v1, d1);

        postJson(ASSIGNMENTS, body(v1, d2)).andExpect(status().isUnprocessableEntity())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.detail", is("AAA 1 is already assigned to Rahim.")));
        postJson(ASSIGNMENTS, body(v2, d1)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", is("Rahim is already driving AAA 1.")));
        assertThat(assignments.count()).isEqualTo(1);
    }

    @Test
    void ineligibleVehiclesAndDriversAreRefusedWithAClearReason() throws Exception {
        long active = newVehicle("AAA 1");
        long maintenance = newVehicle("BBB 2", "Van", "Acme", VehicleStatus.UNDER_MAINTENANCE);
        long inactive = newVehicle("CCC 3", "Van", "Acme", VehicleStatus.INACTIVE);
        long driver = newDriver("Rahim", "DL 1", today().plusYears(1));
        long expired = newDriver("Expired Ed", "DL 2", today().minusDays(2));

        postJson(ASSIGNMENTS, body(maintenance, driver)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("under maintenance")));
        postJson(ASSIGNMENTS, body(inactive, driver)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("inactive")));
        postJson(ASSIGNMENTS, body(active, expired)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("licence expired")));

        var onLeave = drivers.findById(driver).orElseThrow();
        onLeave.setStatus(DriverStatus.ON_LEAVE);
        drivers.save(onLeave);
        postJson(ASSIGNMENTS, body(active, driver)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("on leave")));
        assertThat(assignments.count()).isZero();
    }

    @Test
    void unknownIdsAndBadBodiesAreRejected() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long driver = newDriver("Rahim", "DL 1", today().plusYears(1));

        postJson(ASSIGNMENTS, body(999999, driver)).andExpect(status().isNotFound());
        postJson(ASSIGNMENTS, body(vehicle, 999999)).andExpect(status().isNotFound());
        postJson(ASSIGNMENTS, "{}").andExpect(status().isBadRequest());
        postNoBody(ASSIGNMENTS + "/999999/end").andExpect(status().isNotFound());
        getJson(ASSIGNMENTS + "/999999").andExpect(status().isNotFound());
    }

    @Test
    void whileDrivenTheVehicleAndDriverAreLockedInPlace() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long driver = newDriver("Rahim Uddin", "DL 1", today().plusYears(1));
        assign(vehicle, driver);

        putJson("/api/v1/vehicles/" + vehicle,
                "{\"vehicleNumber\":\"AAA 1\",\"company\":\"Acme\",\"type\":\"Truck\",\"brand\":\"Volvo\",\"model\":\"FH16\",\"status\":\"INACTIVE\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("Rahim Uddin")));
        putJson("/api/v1/drivers/" + driver,
                "{\"fullName\":\"Rahim Uddin\",\"licenseNumber\":\"DL 1\",\"licenseExpiryDate\":\"" + today().plusYears(1)
                        + "\",\"status\":\"ON_LEAVE\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("AAA 1")));
        deleteJson("/api/v1/vehicles/" + vehicle).andExpect(status().isUnprocessableEntity());
        deleteJson("/api/v1/drivers/" + driver).andExpect(status().isUnprocessableEntity());
        assertThat(vehicles.count()).isEqualTo(1);
        assertThat(drivers.count()).isEqualTo(1);
    }

    @Test
    void afterEndingTheyCanBeDeletedAndTheirHistoryGoesWithThem() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long driver = newDriver("Rahim", "DL 1", today().plusYears(1));
        postNoBody(ASSIGNMENTS + "/" + assign(vehicle, driver) + "/end").andExpect(status().isOk());
        postJson("/api/v1/documents", "{\"vehicleId\":" + vehicle + ",\"type\":\"INSURANCE\"}")
                .andExpect(status().isCreated());
        postJson("/api/v1/maintenance", "{\"vehicleId\":" + vehicle
                + ",\"type\":\"REPAIR\",\"description\":\"x\",\"scheduledDate\":\"" + today() + "\"}")
                .andExpect(status().isCreated());

        deleteJson("/api/v1/vehicles/" + vehicle).andExpect(status().isNoContent());

        assertThat(assignments.count()).isZero();
        assertThat(documents.count()).isZero();
        assertThat(maintenance.count()).isZero();
        assertThat(drivers.count()).isEqualTo(1);
    }

    @Test
    void filtersByActiveVehicleDriverAndText() throws Exception {
        long v1 = newVehicle("AAA 1");
        long v2 = newVehicle("BBB 2");
        long d1 = newDriver("Rahim", "DL 1", today().plusYears(1));
        long d2 = newDriver("Karim", "DL 2", today().plusYears(1));
        postNoBody(ASSIGNMENTS + "/" + assign(v1, d1) + "/end").andExpect(status().isOk());
        assign(v2, d2);

        getJson(ASSIGNMENTS + "?active=true").andExpect(jsonPath("$.content[*].vehicleNumber", is(java.util.List.of("BBB 2"))));
        getJson(ASSIGNMENTS + "?active=false").andExpect(jsonPath("$.content[*].vehicleNumber", is(java.util.List.of("AAA 1"))));
        getJson(ASSIGNMENTS + "?vehicleId=" + v1).andExpect(jsonPath("$.content", hasSize(1)));
        getJson(ASSIGNMENTS + "?driverId=" + d2).andExpect(jsonPath("$.content[0].driverName", is("Karim")));
        getJson(ASSIGNMENTS + "?q=rahim").andExpect(jsonPath("$.content", hasSize(1)));
        getJson(ASSIGNMENTS + "?q=bbb&active=false").andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void vehiclesAndDriversCanBeFilteredByWhetherTheyAreAssigned() throws Exception {
        long v1 = newVehicle("AAA 1", "Truck", "Stark Danmark", VehicleStatus.ACTIVE);
        long v2 = newVehicle("BBB 2", "Van", "Stark Norge", VehicleStatus.ACTIVE);
        long d1 = newDriver("Rahim", "DL 1", today().plusYears(1));
        newDriver("Karim", "DL 2", today().plusYears(1));
        assign(v1, d1);

        getJson("/api/v1/vehicles?assigned=true").andExpect(jsonPath("$.content[*].vehicleNumber", is(java.util.List.of("AAA 1"))));
        getJson("/api/v1/vehicles?assigned=false&status=ACTIVE").andExpect(jsonPath("$.content[*].vehicleNumber", is(java.util.List.of("BBB 2"))));
        getJson("/api/v1/drivers?assigned=true").andExpect(jsonPath("$.content[*].fullName", is(java.util.List.of("Rahim"))));
        getJson("/api/v1/drivers?assigned=false").andExpect(jsonPath("$.content[*].fullName", is(java.util.List.of("Karim"))));
        getJson("/api/v1/vehicles?type=van").andExpect(jsonPath("$.content[*].vehicleNumber", is(java.util.List.of("BBB 2"))));
        getJson("/api/v1/vehicles?company=STARK DANMARK").andExpect(jsonPath("$.content[*].vehicleNumber", is(java.util.List.of("AAA 1"))));
        assertThat(v2).isNotEqualTo(v1);
    }
}
