package com.vms.fleet;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vms.entity.DriverStatus;
import com.vms.entity.VehicleStatus;
import com.vms.support.FleetApiTestBase;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class FleetOverviewApiIntegrationTest extends FleetApiTestBase {

    private void document(long vehicleId, String type, LocalDate expiry) throws Exception {
        postJson("/api/v1/documents", "{\"vehicleId\":" + vehicleId + ",\"type\":\"" + type + "\",\"expiryDate\":"
                + (expiry == null ? "null" : "\"" + expiry + "\"") + "}").andExpect(status().isCreated());
    }

    /** COMPLETED records are completed on their scheduled date here, so the age of the job is explicit. */
    private void maintenanceRecord(long vehicleId, String status, LocalDate scheduled, String cost) throws Exception {
        String completed = "COMPLETED".equals(status) ? "\"" + scheduled + "\"" : "null";
        postJson("/api/v1/maintenance", "{\"vehicleId\":" + vehicleId + ",\"type\":\"REPAIR\",\"description\":\"job\","
                + "\"status\":\"" + status + "\",\"scheduledDate\":\"" + scheduled + "\",\"completedDate\":" + completed
                + ",\"cost\":" + cost + "}").andExpect(status().isCreated());
    }

    @Test
    void anEmptyFleetHasAllZeroes() throws Exception {
        getJson("/api/v1/dashboard").andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicles.total", is(0)))
                .andExpect(jsonPath("$.drivers.total", is(0)))
                .andExpect(jsonPath("$.documents.expired", is(0)))
                .andExpect(jsonPath("$.licenses.expiringSoon", is(0)))
                .andExpect(jsonPath("$.maintenance.costLast30Days", is(0)))
                .andExpect(jsonPath("$.upcomingExpiries", hasSize(0)))
                .andExpect(jsonPath("$.upcomingMaintenance", hasSize(0)))
                .andExpect(jsonPath("$.expiryWarningDays", is(30)));
        getJson("/api/v1/expiries").andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void theDashboardCountsEverythingConsistently() throws Exception {
        long truck = newVehicle("AAA 1", "Truck", "Acme", VehicleStatus.ACTIVE);
        long van = newVehicle("BBB 2", "Van", "Acme", VehicleStatus.ACTIVE);
        newVehicle("CCC 3", "Truck", "Acme", VehicleStatus.INACTIVE);
        newVehicle("DDD 4", "Truck", "Acme", VehicleStatus.UNDER_MAINTENANCE);
        long rahim = newDriver("Rahim", "DL 1", today().plusYears(1));
        newDriver("Karim", "DL 2", today().plusDays(7));          // licence expiring soon
        newDriver("Expired Ed", "DL 3", today().minusDays(4));    // licence expired
        var away = drivers.save(new com.vms.entity.Driver("Away", null, null, "DL 4", today().plusYears(1),
                DriverStatus.ON_LEAVE));
        var gone = drivers.save(new com.vms.entity.Driver("Gone", null, null, "DL 5", today().minusDays(30),
                DriverStatus.INACTIVE));   // inactive: its expired licence must not count
        postJson("/api/v1/assignments", "{\"vehicleId\":" + truck + ",\"driverId\":" + rahim + "}")
                .andExpect(status().isCreated());

        document(truck, "INSURANCE", today().minusDays(2));       // expired
        document(truck, "ROAD_TAX", today().plusDays(10));        // expiring soon
        document(van, "INSURANCE", today().plusDays(200));        // valid
        document(van, "REGISTRATION", null);                      // no expiry

        maintenanceRecord(van, "SCHEDULED", today().minusDays(5), "0");   // overdue
        maintenanceRecord(van, "SCHEDULED", today().plusDays(5), "0");
        maintenanceRecord(van, "COMPLETED", today().minusDays(10), "200.50");
        maintenanceRecord(van, "COMPLETED", today().minusDays(90), "999");  // too old to count

        getJson("/api/v1/dashboard").andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicles.total", is(4)))
                .andExpect(jsonPath("$.vehicles.active", is(2)))
                .andExpect(jsonPath("$.vehicles.inactive", is(1)))
                .andExpect(jsonPath("$.vehicles.underMaintenance", is(1)))
                .andExpect(jsonPath("$.vehicles.assigned", is(1)))
                .andExpect(jsonPath("$.vehicles.available", is(1)))
                .andExpect(jsonPath("$.drivers.total", is(5)))
                .andExpect(jsonPath("$.drivers.active", is(3)))
                .andExpect(jsonPath("$.drivers.onLeave", is(1)))
                .andExpect(jsonPath("$.drivers.inactive", is(1)))
                .andExpect(jsonPath("$.drivers.assigned", is(1)))
                .andExpect(jsonPath("$.drivers.available", is(2)))
                .andExpect(jsonPath("$.documents.total", is(4)))
                .andExpect(jsonPath("$.documents.expired", is(1)))
                .andExpect(jsonPath("$.documents.expiringSoon", is(1)))
                .andExpect(jsonPath("$.licenses.expired", is(1)))
                .andExpect(jsonPath("$.licenses.expiringSoon", is(1)))
                .andExpect(jsonPath("$.maintenance.scheduled", is(2)))
                .andExpect(jsonPath("$.maintenance.overdue", is(1)))
                .andExpect(jsonPath("$.maintenance.completedLast30Days", is(1)))
                .andExpect(jsonPath("$.maintenance.costLast30Days", is(200.5)))
                .andExpect(jsonPath("$.vehiclesByType.Truck", is(3)))
                .andExpect(jsonPath("$.vehiclesByType.Van", is(1)))
                .andExpect(jsonPath("$.upcomingMaintenance[0].overdue", is(true)))
                .andExpect(jsonPath("$.upcomingExpiries", hasSize(4)));
        org.assertj.core.api.Assertions.assertThat(away.getId()).isNotEqualTo(gone.getId());
    }

    @Test
    void expiriesListDocumentsAndLicencesMostUrgentFirst() throws Exception {
        long vehicle = newVehicle("AAA 1");
        newDriver("Karim", "DL 2", today().plusDays(7));
        newDriver("Expired Ed", "DL 3", today().minusDays(4));
        document(vehicle, "INSURANCE", today().minusDays(2));
        document(vehicle, "ROAD_TAX", today().plusDays(20));
        document(vehicle, "PERMIT", today().plusDays(60));  // outside the default window
        document(vehicle, "REGISTRATION", null);             // never expires

        getJson("/api/v1/expiries").andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].kind", is("DRIVER_LICENSE")))
                .andExpect(jsonPath("$[0].subject", is("Expired Ed")))
                .andExpect(jsonPath("$[0].status", is("EXPIRED")))
                .andExpect(jsonPath("$[0].daysRemaining", is(-4)))
                .andExpect(jsonPath("$[1].kind", is("VEHICLE_DOCUMENT")))
                .andExpect(jsonPath("$[1].title", is("Insurance")))
                .andExpect(jsonPath("$[1].subject", is("AAA 1")))
                .andExpect(jsonPath("$[2].subject", is("Karim")))
                .andExpect(jsonPath("$[2].status", is("EXPIRING_SOON")))
                .andExpect(jsonPath("$[3].title", is("Road tax")));
    }

    @Test
    void expiriesCanBeNarrowedByWindowAndStatus() throws Exception {
        long vehicle = newVehicle("AAA 1");
        document(vehicle, "INSURANCE", today().minusDays(2));
        document(vehicle, "ROAD_TAX", today().plusDays(20));
        document(vehicle, "PERMIT", today().plusDays(60));

        getJson("/api/v1/expiries?days=90").andExpect(jsonPath("$", hasSize(3)));
        getJson("/api/v1/expiries?days=10").andExpect(jsonPath("$", hasSize(1)));
        getJson("/api/v1/expiries?status=EXPIRED").andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].title", is("Insurance")));
        getJson("/api/v1/expiries?status=EXPIRING_SOON&days=90").andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void outOfServiceVehiclesAndDriversAreLeftOutOfAlerts() throws Exception {
        long retired = newVehicle("OLD 1", "Truck", "Acme", VehicleStatus.INACTIVE);
        document(retired, "INSURANCE", today().minusDays(100));
        drivers.save(new com.vms.entity.Driver("Gone", null, null, "DL 9", today().minusDays(100), DriverStatus.INACTIVE));

        getJson("/api/v1/expiries").andExpect(jsonPath("$", hasSize(0)));
        getJson("/api/v1/dashboard").andExpect(jsonPath("$.documents.expired", is(0)))
                .andExpect(jsonPath("$.licenses.expired", is(0)));
    }

    @Test
    void invalidParametersReturn400() throws Exception {
        getJson("/api/v1/expiries?days=0").andExpect(status().isBadRequest());
        getJson("/api/v1/expiries?days=366").andExpect(status().isBadRequest());
        getJson("/api/v1/expiries?days=abc").andExpect(status().isBadRequest());
        getJson("/api/v1/expiries?status=VALID").andExpect(status().isBadRequest());
        getJson("/api/v1/expiries?status=NOPE").andExpect(status().isBadRequest());
    }
}
