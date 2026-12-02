package com.vms.fleet;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vms.support.FleetApiTestBase;
import org.junit.jupiter.api.Test;

class DriverApiIntegrationTest extends FleetApiTestBase {

    private static final String DRIVERS = "/api/v1/drivers";

    private static String body(String name, String license, String expiry, String status) {
        String statusField = status == null ? "" : ",\"status\":\"" + status + "\"";
        return """
                {"fullName":"%s","phone":"01700-000000","email":"Driver@Example.com","licenseNumber":"%s","licenseExpiryDate":"%s"%s}
                """.formatted(name, license, expiry, statusField);
    }

    private long create(String name, String license, String expiry) throws Exception {
        return idOf(postJson(DRIVERS, body(name, license, expiry, null)).andExpect(status().isCreated()));
    }

    @Test
    void createReturns201WithNormalizedFieldsAndLicenceState() throws Exception {
        postJson(DRIVERS, body("  Rahim Uddin ", " dl  123 ", today().plusDays(10).toString(), null))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith(DRIVERS + "/" + drivers.findAll().get(0).getId())))
                .andExpect(jsonPath("$.fullName", is("Rahim Uddin")))
                .andExpect(jsonPath("$.licenseNumber", is("DL 123")))
                .andExpect(jsonPath("$.email", is("driver@example.com")))
                .andExpect(jsonPath("$.status", is("ACTIVE")))
                .andExpect(jsonPath("$.licenseStatus", is("EXPIRING_SOON")))
                .andExpect(jsonPath("$.licenseDaysRemaining", is(10)))
                .andExpect(jsonPath("$.currentVehicleId", nullValue()));
    }

    @Test
    void duplicateLicenceReturns409EvenWithDifferentCaseOrSpacing() throws Exception {
        create("Rahim", "DL 1", today().plusYears(1).toString());

        postJson(DRIVERS, body("Other", " dl   1 ", today().plusYears(1).toString(), null))
                .andExpect(status().isConflict())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.title", is("Duplicate licence number")))
                .andExpect(jsonPath("$.licenseNumber", is("DL 1")));
        org.assertj.core.api.Assertions.assertThat(drivers.count()).isEqualTo(1);
    }

    @Test
    void missingAndInvalidFieldsReturn400WithFieldErrors() throws Exception {
        postJson(DRIVERS, "{\"email\":\"not-an-email\"}")
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.errors[*].field",
                        containsInAnyOrder("fullName", "licenseNumber", "licenseExpiryDate", "email")));
    }

    @Test
    void malformedDateReturns400() throws Exception {
        postJson(DRIVERS, body("Rahim", "DL 1", "31/12/2030", null)).andExpect(status().isBadRequest());
    }

    @Test
    void updateChangesFieldsAndKeepsStatusWhenOmitted() throws Exception {
        long id = idOf(postJson(DRIVERS, body("Rahim", "DL 1", today().plusYears(1).toString(), "ON_LEAVE"))
                .andExpect(status().isCreated()));

        putJson(DRIVERS + "/" + id, body("Rahim Uddin", "dl 1", today().plusYears(2).toString(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName", is("Rahim Uddin")))
                .andExpect(jsonPath("$.licenseNumber", is("DL 1")))
                .andExpect(jsonPath("$.status", is("ON_LEAVE")));
    }

    @Test
    void updateToAnotherDriversLicenceReturns409() throws Exception {
        create("A", "DL 1", today().plusYears(1).toString());
        long second = create("B", "DL 2", today().plusYears(1).toString());

        putJson(DRIVERS + "/" + second, body("B", "DL 1", today().plusYears(1).toString(), null))
                .andExpect(status().isConflict());
    }

    @Test
    void unknownDriverReturns404() throws Exception {
        getJson(DRIVERS + "/999999").andExpect(status().isNotFound());
        putJson(DRIVERS + "/999999", body("A", "DL 1", today().plusYears(1).toString(), null))
                .andExpect(status().isNotFound());
        deleteJson(DRIVERS + "/999999").andExpect(status().isNotFound());
    }

    @Test
    void deleteReturns204AndFreesTheLicence() throws Exception {
        long id = create("Rahim", "DL 1", today().plusYears(1).toString());

        deleteJson(DRIVERS + "/" + id).andExpect(status().isNoContent());
        getJson(DRIVERS + "/" + id).andExpect(status().isNotFound());
        create("Again", "DL 1", today().plusYears(1).toString());
    }

    @Test
    void listIsSortedByNameAndPaged() throws Exception {
        create("Zed", "DL 3", today().plusYears(1).toString());
        create("Amir", "DL 1", today().plusYears(1).toString());
        create("Mona", "DL 2", today().plusYears(1).toString());

        getJson(DRIVERS + "?size=2").andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].fullName", is(java.util.List.of("Amir", "Mona"))))
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.totalPages", is(2)));
    }

    @Test
    void searchMatchesNameLicencePhoneAndEmail() throws Exception {
        create("Rahim Uddin", "DL 111", today().plusYears(1).toString());
        create("Karim Ali", "XX 222", today().plusYears(1).toString());

        getJson(DRIVERS + "?q=rahim").andExpect(jsonPath("$.content", hasSize(1)));
        getJson(DRIVERS + "?q=xx 2").andExpect(jsonPath("$.content[0].fullName", is("Karim Ali")));
        getJson(DRIVERS + "?q=01700").andExpect(jsonPath("$.content", hasSize(2)));
        getJson(DRIVERS + "?q=driver@example").andExpect(jsonPath("$.content", hasSize(2)));
        getJson(DRIVERS + "?q=nobody").andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void filtersByStatusAndLicenceState() throws Exception {
        create("Expired", "DL 1", today().minusDays(5).toString());
        create("Soon", "DL 2", today().plusDays(5).toString());
        create("Fine", "DL 3", today().plusDays(200).toString());
        postJson(DRIVERS, body("Away", "DL 4", today().plusDays(200).toString(), "ON_LEAVE"))
                .andExpect(status().isCreated());

        getJson(DRIVERS + "?licenseStatus=EXPIRED").andExpect(jsonPath("$.content[*].fullName", is(java.util.List.of("Expired"))));
        getJson(DRIVERS + "?licenseStatus=EXPIRING_SOON").andExpect(jsonPath("$.content[*].fullName", is(java.util.List.of("Soon"))));
        getJson(DRIVERS + "?licenseStatus=VALID").andExpect(jsonPath("$.content", hasSize(2)));
        getJson(DRIVERS + "?status=ON_LEAVE").andExpect(jsonPath("$.content[*].fullName", is(java.util.List.of("Away"))));
        getJson(DRIVERS + "?status=ON_LEAVE&licenseStatus=EXPIRED").andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void invalidFilterValuesReturn400() throws Exception {
        getJson(DRIVERS + "?status=FLYING").andExpect(status().isBadRequest());
        getJson(DRIVERS + "?licenseStatus=NOPE").andExpect(status().isBadRequest());
        getJson(DRIVERS + "?sort=nope,asc").andExpect(status().isBadRequest());
    }
}
