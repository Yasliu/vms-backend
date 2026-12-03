package com.vms.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vms.entity.DriverStatus;
import com.vms.entity.VehicleStatus;
import com.vms.support.FleetApiTestBase;
import org.junit.jupiter.api.Test;

class ChangeDriverApiIntegrationTest extends FleetApiTestBase {

    private static final String ASSIGNMENTS = "/api/v1/assignments";

    private static String body(long vehicleId, long driverId) {
        return "{\"vehicleId\":" + vehicleId + ",\"driverId\":" + driverId + ",\"notes\":\"swap\"}";
    }

    private long assign(long vehicleId, long driverId) throws Exception {
        return idOf(postJson(ASSIGNMENTS, body(vehicleId, driverId)).andExpect(status().isCreated()));
    }

    @Test
    void changingTheDriverEndsTheOldAssignmentAndStartsANewOneInOneStep() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long rahim = newDriver("Rahim", "DL 1", today().plusYears(1));
        long karim = newDriver("Karim", "DL 2", today().plusYears(1));
        long old = assign(vehicle, rahim);

        postJson(ASSIGNMENTS + "/change", body(vehicle, karim)).andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.active", is(true)))
                .andExpect(jsonPath("$.driverName", is("Karim")))
                .andExpect(jsonPath("$.vehicleNumber", is("AAA 1")))
                .andExpect(jsonPath("$.notes", is("swap")));

        getJson(ASSIGNMENTS + "/" + old).andExpect(jsonPath("$.active", is(false)))
                .andExpect(jsonPath("$.unassignedAt").exists());
        getJson("/api/v1/drivers/" + rahim).andExpect(jsonPath("$.currentVehicleId", nullValue()));
        getJson("/api/v1/drivers/" + karim).andExpect(jsonPath("$.currentVehicleNumber", is("AAA 1")));
        getJson(ASSIGNMENTS + "?vehicleId=" + vehicle).andExpect(jsonPath("$.content", hasSize(2)));
        getJson(ASSIGNMENTS + "?vehicleId=" + vehicle + "&active=true").andExpect(jsonPath("$.content", hasSize(1)));
        assertThat(assignments.countByUnassignedAtIsNull()).isEqualTo(1);
    }

    @Test
    void theNewDriverMustBeAbleToDriveOrNothingChanges() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long rahim = newDriver("Rahim", "DL 1", today().plusYears(1));
        long expired = newDriver("Expired Ed", "DL 2", today().minusDays(2));
        long away = newDriver("Away", "DL 3", today().plusYears(1));
        var onLeave = drivers.findById(away).orElseThrow();
        onLeave.setStatus(DriverStatus.ON_LEAVE);
        drivers.save(onLeave);
        long busy = newDriver("Busy", "DL 4", today().plusYears(1));
        long otherVehicle = newVehicle("BBB 2");
        assign(otherVehicle, busy);
        assign(vehicle, rahim);

        postJson(ASSIGNMENTS + "/change", body(vehicle, expired)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("licence expired")));
        postJson(ASSIGNMENTS + "/change", body(vehicle, away)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("on leave")));
        postJson(ASSIGNMENTS + "/change", body(vehicle, busy)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", is("Busy is already driving BBB 2.")));

        getJson("/api/v1/drivers/" + rahim).andExpect(jsonPath("$.currentVehicleNumber", is("AAA 1")));
        assertThat(assignments.count()).isEqualTo(2);
        assertThat(assignments.countByUnassignedAtIsNull()).isEqualTo(2);
    }

    @Test
    void changingToTheSameDriverOrOnAVehicleWithoutOneIsExplained() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long empty = newVehicle("BBB 2");
        long rahim = newDriver("Rahim", "DL 1", today().plusYears(1));
        long karim = newDriver("Karim", "DL 2", today().plusYears(1));
        assign(vehicle, rahim);

        postJson(ASSIGNMENTS + "/change", body(vehicle, rahim)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", is("Rahim is already driving AAA 1.")));
        postJson(ASSIGNMENTS + "/change", body(empty, karim)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("has no driver to change")));
        assertThat(assignments.count()).isEqualTo(1);
    }

    @Test
    void aVehicleThatIsNotActiveCannotChangeDriver() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long rahim = newDriver("Rahim", "DL 1", today().plusYears(1));
        long karim = newDriver("Karim", "DL 2", today().plusYears(1));
        assign(vehicle, rahim);
        var v = vehicles.findById(vehicle).orElseThrow();
        v.setStatus(VehicleStatus.MAINTENANCE);
        vehicles.save(v);

        postJson(ASSIGNMENTS + "/change", body(vehicle, karim)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("under maintenance")));
    }

    @Test
    void unknownIdsAndBadBodiesAreRejected() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long rahim = newDriver("Rahim", "DL 1", today().plusYears(1));

        postJson(ASSIGNMENTS + "/change", body(999999, rahim)).andExpect(status().isNotFound());
        postJson(ASSIGNMENTS + "/change", body(vehicle, 999999)).andExpect(status().isNotFound());
        postJson(ASSIGNMENTS + "/change", "{}").andExpect(status().isBadRequest());
    }

    @Test
    void theOldDriverCanBeChangedBackLater() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long rahim = newDriver("Rahim", "DL 1", today().plusYears(1));
        long karim = newDriver("Karim", "DL 2", today().plusYears(1));
        assign(vehicle, rahim);

        postJson(ASSIGNMENTS + "/change", body(vehicle, karim)).andExpect(status().isCreated());
        postJson(ASSIGNMENTS + "/change", body(vehicle, rahim)).andExpect(status().isCreated());

        getJson(ASSIGNMENTS + "?vehicleId=" + vehicle).andExpect(jsonPath("$.content", hasSize(3)));
        getJson("/api/v1/drivers/" + rahim).andExpect(jsonPath("$.currentVehicleNumber", is("AAA 1")));
        getJson("/api/v1/drivers/" + karim).andExpect(jsonPath("$.currentVehicleId", nullValue()));
    }
}
