package com.vms.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vms.entity.VehicleStatus;
import com.vms.support.FleetApiTestBase;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class MaintenanceApiIntegrationTest extends FleetApiTestBase {

    private static final String MAINT = "/api/v1/maintenance";

    private static String body(long vehicleId, String type, String description, String status, LocalDate scheduled,
            LocalDate completed, String cost) {
        return """
                {"vehicleId":%d,"type":"%s","description":"%s","status":%s,"scheduledDate":"%s","completedDate":%s,"cost":%s,"serviceProvider":"Speedy Garage"}
                """.formatted(vehicleId, type, description, status == null ? "null" : "\"" + status + "\"", scheduled,
                completed == null ? "null" : "\"" + completed + "\"", cost == null ? "null" : cost);
    }

    private long create(long vehicleId, String description, String status, LocalDate scheduled) throws Exception {
        return idOf(postJson(MAINT, body(vehicleId, "REPAIR", description, status, scheduled, null, null))
                .andExpect(status().isCreated()));
    }

    private VehicleStatus vehicleStatus(long id) {
        return vehicles.findById(id).orElseThrow().getStatus();
    }

    @Test
    void createDefaultsToScheduledAndReturnsTheVehicle() throws Exception {
        long vehicle = newVehicle("DHAKA 1");

        postJson(MAINT, body(vehicle, "ROUTINE_SERVICE", "Oil change", null, today().plusDays(5), null, "89.90"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("SCHEDULED")))
                .andExpect(jsonPath("$.vehicleNumber", is("DHAKA 1")))
                .andExpect(jsonPath("$.cost", is(89.9)))
                .andExpect(jsonPath("$.overdue", is(false)));
        assertThat(vehicleStatus(vehicle)).isEqualTo(VehicleStatus.ACTIVE);
    }

    @Test
    void aScheduledRecordInThePastIsFlaggedOverdue() throws Exception {
        long vehicle = newVehicle("DHAKA 1");

        postJson(MAINT, body(vehicle, "REPAIR", "Brakes", "SCHEDULED", today().minusDays(3), null, null))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.overdue", is(true)));
    }

    @Test
    void validationErrorsReturn400() throws Exception {
        postJson(MAINT, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field",
                        containsInAnyOrder("vehicleId", "type", "description", "scheduledDate")));

        long vehicle = newVehicle("DHAKA 1");
        postJson(MAINT, body(vehicle, "REPAIR", "x", null, today(), null, "-5")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field", is("cost")));
        postJson(MAINT, body(vehicle, "REPAIR", "x", null, today(), null, "1.234")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field", is("cost")));
        postJson(MAINT, body(vehicle, "REPAIR", "x", "COMPLETED", today(), today().plusDays(3), null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field", is("completedDate")));
        postJson(MAINT, body(vehicle, "REPAIR", "x", "SCHEDULED", today(), today(), null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field", is("completedDate")));
        assertThat(maintenance.count()).isZero();
    }

    @Test
    void unknownVehicleOrRecordReturns404() throws Exception {
        postJson(MAINT, body(999999, "REPAIR", "x", null, today(), null, null)).andExpect(status().isNotFound());
        getJson(MAINT + "/999999").andExpect(status().isNotFound());
    }

    @Test
    void theWholeWorkflowKeepsTheVehicleStatusInStep() throws Exception {
        long vehicle = newVehicle("DHAKA 1");
        long id = create(vehicle, "Gearbox", "SCHEDULED", today());
        assertThat(vehicleStatus(vehicle)).isEqualTo(VehicleStatus.ACTIVE);

        putJson(MAINT + "/" + id, body(vehicle, "REPAIR", "Gearbox", "IN_PROGRESS", today(), null, null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status", is("IN_PROGRESS")));
        assertThat(vehicleStatus(vehicle)).isEqualTo(VehicleStatus.UNDER_MAINTENANCE);

        putJson(MAINT + "/" + id, body(vehicle, "REPAIR", "Gearbox", "COMPLETED", today(), null, "450.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("COMPLETED")))
                .andExpect(jsonPath("$.completedDate", is(today().toString())));
        assertThat(vehicleStatus(vehicle)).isEqualTo(VehicleStatus.ACTIVE);
    }

    @Test
    void completedRecordsCannotGoBackButCanBeCorrected() throws Exception {
        long vehicle = newVehicle("DHAKA 1");
        long id = idOf(postJson(MAINT, body(vehicle, "REPAIR", "Brakes", "COMPLETED", today().minusDays(4),
                today().minusDays(3), "10")).andExpect(status().isCreated()));

        putJson(MAINT + "/" + id, body(vehicle, "REPAIR", "Brakes", "SCHEDULED", today(), null, null))
                .andExpect(status().isUnprocessableEntity());
        putJson(MAINT + "/" + id, body(vehicle, "REPAIR", "Brakes (corrected)", null, today().minusDays(4),
                today().minusDays(2), "12.50")).andExpect(status().isOk())
                .andExpect(jsonPath("$.description", is("Brakes (corrected)")))
                .andExpect(jsonPath("$.status", is("COMPLETED")));
    }

    @Test
    void workCannotStartOnAnInactiveVehicle() throws Exception {
        long vehicle = newVehicle("DHAKA 1", "Van", "Acme", VehicleStatus.INACTIVE);

        postJson(MAINT, body(vehicle, "REPAIR", "x", "IN_PROGRESS", today(), null, null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", org.hamcrest.Matchers.containsString("inactive")));
        assertThat(maintenance.count()).isZero();
    }

    @Test
    void workCannotStartWhileADriverHasTheVehicle() throws Exception {
        long vehicle = newVehicle("DHAKA 1");
        long driver = newDriver("Rahim Uddin", "DL 1", today().plusYears(1));
        postJson("/api/v1/assignments", "{\"vehicleId\":" + vehicle + ",\"driverId\":" + driver + "}")
                .andExpect(status().isCreated());

        postJson(MAINT, body(vehicle, "REPAIR", "x", "IN_PROGRESS", today(), null, null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", org.hamcrest.Matchers.containsString("Rahim Uddin")));
        assertThat(vehicleStatus(vehicle)).isEqualTo(VehicleStatus.ACTIVE);
    }

    @Test
    void deletingTheRunningJobReleasesTheVehicle() throws Exception {
        long vehicle = newVehicle("DHAKA 1");
        long id = idOf(postJson(MAINT, body(vehicle, "REPAIR", "x", "IN_PROGRESS", today(), null, null))
                .andExpect(status().isCreated()));
        assertThat(vehicleStatus(vehicle)).isEqualTo(VehicleStatus.UNDER_MAINTENANCE);

        deleteJson(MAINT + "/" + id).andExpect(status().isNoContent());

        assertThat(vehicleStatus(vehicle)).isEqualTo(VehicleStatus.ACTIVE);
    }

    @Test
    void filtersByVehicleStatusTypeDatesOverdueAndText() throws Exception {
        long a = newVehicle("AAA 1");
        long b = newVehicle("BBB 2");
        create(a, "Oil change", "SCHEDULED", today().minusDays(10));          // overdue
        create(a, "Tyres", "SCHEDULED", today().plusDays(10));
        idOf(postJson(MAINT, body(b, "INSPECTION", "Annual inspection", "COMPLETED", today().minusDays(40),
                today().minusDays(39), "50")).andExpect(status().isCreated()));

        getJson(MAINT + "?vehicleId=" + a).andExpect(jsonPath("$.content", hasSize(2)));
        getJson(MAINT + "?status=COMPLETED").andExpect(jsonPath("$.content", hasSize(1)));
        getJson(MAINT + "?type=INSPECTION").andExpect(jsonPath("$.content[0].description", is("Annual inspection")));
        getJson(MAINT + "?overdue=true").andExpect(jsonPath("$.content[*].description", is(java.util.List.of("Oil change"))));
        getJson(MAINT + "?overdue=false").andExpect(jsonPath("$.content", hasSize(2)));
        getJson(MAINT + "?scheduledFrom=" + today().minusDays(15) + "&scheduledTo=" + today().plusDays(1))
                .andExpect(jsonPath("$.content[*].description", is(java.util.List.of("Oil change"))));
        getJson(MAINT + "?q=tyres").andExpect(jsonPath("$.content", hasSize(1)));
        getJson(MAINT + "?q=bbb").andExpect(jsonPath("$.content[0].vehicleNumber", is("BBB 2")));
        getJson(MAINT + "?q=speedy").andExpect(jsonPath("$.content", hasSize(3)));
    }

    @Test
    void newestScheduledDateComesFirst() throws Exception {
        long vehicle = newVehicle("AAA 1");
        create(vehicle, "Old", "SCHEDULED", today().minusDays(10));
        create(vehicle, "New", "SCHEDULED", today().plusDays(10));

        getJson(MAINT).andExpect(jsonPath("$.content[0].description", is("New")))
                .andExpect(jsonPath("$.content[0].completedDate", nullValue()));
    }

    @Test
    void invalidFilterValuesReturn400() throws Exception {
        getJson(MAINT + "?status=NOPE").andExpect(status().isBadRequest());
        getJson(MAINT + "?scheduledFrom=yesterday").andExpect(status().isBadRequest());
        getJson(MAINT + "?overdue=maybe").andExpect(status().isBadRequest());
    }
}
