package com.vms.fleet;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vms.entity.VehicleStatus;
import com.vms.support.FleetApiTestBase;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Every list sorts on the server, combines sorting with filters, and pages the sorted result. */
class SortingApiIntegrationTest extends FleetApiTestBase {

    @Test
    void vehiclesSortByNumberCompanyAndStatusBothWays() throws Exception {
        newVehicle("CCC 3", "Van", "beta Co", VehicleStatus.ACTIVE);
        newVehicle("AAA 1", "Truck", "Zeta Co", VehicleStatus.MAINTENANCE);
        newVehicle("BBB 2", "Car", "alpha Co", VehicleStatus.INACTIVE);

        getJson("/api/v1/vehicles?sort=vehicleNumber,asc").andExpect(jsonPath("$.content[*].vehicleNumber", contains("AAA 1", "BBB 2", "CCC 3")));
        getJson("/api/v1/vehicles?sort=vehicleNumber,desc").andExpect(jsonPath("$.content[*].vehicleNumber", contains("CCC 3", "BBB 2", "AAA 1")));
        getJson("/api/v1/vehicles?sort=company,asc,ignorecase").andExpect(jsonPath("$.content[*].company", contains("alpha Co", "beta Co", "Zeta Co")));
        getJson("/api/v1/vehicles?sort=status,asc&sort=vehicleNumber,asc").andExpect(jsonPath("$.content[*].vehicleNumber", contains("CCC 3", "BBB 2", "AAA 1")));
        getJson("/api/v1/vehicles?sort=type,asc").andExpect(jsonPath("$.content[*].type", contains("Car", "Truck", "Van")));
    }

    @Test
    void sortingWorksTogetherWithFiltersAndPaging() throws Exception {
        for (int i = 1; i <= 5; i++) {
            newVehicle("ACT " + i, "Truck", "Acme", VehicleStatus.ACTIVE);
        }
        newVehicle("OFF 1", "Truck", "Acme", VehicleStatus.INACTIVE);

        getJson("/api/v1/vehicles?status=ACTIVE&sort=vehicleNumber,desc&size=2&page=1")
                .andExpect(jsonPath("$.content[*].vehicleNumber", contains("ACT 3", "ACT 2")))
                .andExpect(jsonPath("$.totalElements", is(5)))
                .andExpect(jsonPath("$.totalPages", is(3)));
        getJson("/api/v1/vehicles?q=act&sort=vehicleNumber,asc&size=2")
                .andExpect(jsonPath("$.content[*].vehicleNumber", contains("ACT 1", "ACT 2")));
    }

    @Test
    void driversSortByNameAndLicenceExpiry() throws Exception {
        newDriver("Zed", "DL 1", LocalDate.now().plusDays(300));
        newDriver("Amir", "DL 2", LocalDate.now().plusDays(500));
        newDriver("Mona", "DL 3", LocalDate.now().plusDays(100));

        getJson("/api/v1/drivers?sort=fullName,desc").andExpect(jsonPath("$.content[*].fullName", contains("Zed", "Mona", "Amir")));
        getJson("/api/v1/drivers?sort=licenseExpiryDate,asc").andExpect(jsonPath("$.content[*].fullName", contains("Mona", "Zed", "Amir")));
        getJson("/api/v1/drivers?sort=licenseNumber,desc").andExpect(jsonPath("$.content[*].licenseNumber", contains("DL 3", "DL 2", "DL 1")));
    }

    @Test
    void documentsSortByExpiryTypeAndVehicleNumber() throws Exception {
        long b = newVehicle("BBB 2");
        long a = newVehicle("AAA 1");
        for (Object[] row : new Object[][] {{b, "INSURANCE", 50}, {a, "PERMIT", 10}, {a, "INSURANCE", 90}}) {
            postJson("/api/v1/documents", "{\"vehicleId\":" + row[0] + ",\"type\":\"" + row[1] + "\",\"expiryDate\":\""
                    + LocalDate.now().plusDays((int) row[2]) + "\"}").andExpect(status().isCreated());
        }

        getJson("/api/v1/documents?sort=expiryDate,desc").andExpect(jsonPath("$.content[*].daysRemaining", contains(90, 50, 10)));
        getJson("/api/v1/documents?sort=type,asc&sort=expiryDate,asc").andExpect(jsonPath("$.content[*].type", contains("INSURANCE", "INSURANCE", "PERMIT")));
        getJson("/api/v1/documents?sort=vehicle.vehicleNumber,asc&sort=expiryDate,asc")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].vehicleNumber", contains("AAA 1", "AAA 1", "BBB 2")));
    }

    @Test
    void maintenanceSortsByDateCostAndStatus() throws Exception {
        long v = newVehicle("AAA 1");
        List<String[]> rows = List.of(new String[] {"mid", "5", "30.00"}, new String[] {"first", "1", "90.00"}, new String[] {"last", "9", "10.00"});
        for (String[] r : rows) {
            postJson("/api/v1/maintenance", "{\"vehicleId\":" + v + ",\"type\":\"REPAIR\",\"description\":\"" + r[0]
                    + "\",\"scheduledDate\":\"" + LocalDate.now().plusDays(Integer.parseInt(r[1])) + "\",\"cost\":" + r[2] + "}")
                    .andExpect(status().isCreated());
        }

        getJson("/api/v1/maintenance?sort=scheduledDate,asc").andExpect(jsonPath("$.content[*].description", contains("first", "mid", "last")));
        getJson("/api/v1/maintenance?sort=cost,desc").andExpect(jsonPath("$.content[*].description", contains("first", "mid", "last")));
        getJson("/api/v1/maintenance?sort=cost,asc").andExpect(jsonPath("$.content[*].description", contains("last", "mid", "first")));
        getJson("/api/v1/maintenance?sort=vehicle.vehicleNumber,asc&sort=scheduledDate,desc").andExpect(status().isOk());
    }

    @Test
    void assignmentsSortByDriverAndVehicle() throws Exception {
        long v2 = newVehicle("BBB 2");
        long v1 = newVehicle("AAA 1");
        long zed = newDriver("Zed", "DL 1", LocalDate.now().plusYears(1));
        long amir = newDriver("Amir", "DL 2", LocalDate.now().plusYears(1));
        postJson("/api/v1/assignments", "{\"vehicleId\":" + v2 + ",\"driverId\":" + amir + "}").andExpect(status().isCreated());
        postJson("/api/v1/assignments", "{\"vehicleId\":" + v1 + ",\"driverId\":" + zed + "}").andExpect(status().isCreated());

        getJson("/api/v1/assignments?sort=driver.fullName,asc").andExpect(jsonPath("$.content[*].driverName", contains("Amir", "Zed")));
        getJson("/api/v1/assignments?sort=vehicle.vehicleNumber,asc").andExpect(jsonPath("$.content[*].vehicleNumber", contains("AAA 1", "BBB 2")));
    }

    @Test
    void unknownSortFieldsAreA400OnEveryList() throws Exception {
        for (String list : List.of("vehicles", "drivers", "documents", "maintenance", "assignments")) {
            getJson("/api/v1/" + list + "?sort=nope,asc").andExpect(status().isBadRequest());
        }
    }
}
