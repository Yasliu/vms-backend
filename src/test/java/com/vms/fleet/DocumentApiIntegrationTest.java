package com.vms.fleet;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vms.support.FleetApiTestBase;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class DocumentApiIntegrationTest extends FleetApiTestBase {

    private static final String DOCS = "/api/v1/documents";

    private static String body(long vehicleId, String type, String title, String number, LocalDate issue,
            LocalDate expiry) {
        return """
                {"vehicleId":%d,"type":"%s","title":%s,"documentNumber":%s,"issueDate":%s,"expiryDate":%s}
                """.formatted(vehicleId, type, quote(title), quote(number), quote(issue), quote(expiry));
    }

    private static String quote(Object value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private long create(long vehicleId, String type, String number, LocalDate expiry) throws Exception {
        return idOf(postJson(DOCS, body(vehicleId, type, null, number, null, expiry)).andExpect(status().isCreated()));
    }

    @Test
    void createReturnsTheDocumentWithItsExpiryStateAndVehicle() throws Exception {
        long vehicle = newVehicle("DHAKA 1");

        postJson(DOCS, body(vehicle, "INSURANCE", null, "  POL-77 ", today().minusYears(1), today().plusDays(10)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.vehicleId", is((int) vehicle)))
                .andExpect(jsonPath("$.vehicleNumber", is("DHAKA 1")))
                .andExpect(jsonPath("$.type", is("INSURANCE")))
                .andExpect(jsonPath("$.documentNumber", is("POL-77")))
                .andExpect(jsonPath("$.expiryStatus", is("EXPIRING_SOON")))
                .andExpect(jsonPath("$.daysRemaining", is(10)));
    }

    @Test
    void documentsWithoutAnExpiryDateHaveNone() throws Exception {
        long vehicle = newVehicle("DHAKA 1");

        postJson(DOCS, body(vehicle, "REGISTRATION", null, null, null, null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.expiryStatus", is("NO_EXPIRY")))
                .andExpect(jsonPath("$.daysRemaining", nullValue()));
    }

    @Test
    void validationErrorsReturn400() throws Exception {
        postJson(DOCS, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("vehicleId", "type")));

        long vehicle = newVehicle("DHAKA 1");
        postJson(DOCS, body(vehicle, "INSURANCE", null, null, today(), today().minusDays(1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field", is("expiryDate")));
        postJson(DOCS, body(vehicle, "OTHER", "  ", null, null, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field", is("title")));
        postJson(DOCS, body(vehicle, "BOGUS", null, null, null, null)).andExpect(status().isBadRequest());
        org.assertj.core.api.Assertions.assertThat(documents.count()).isZero();
    }

    @Test
    void unknownVehicleOrDocumentReturns404() throws Exception {
        postJson(DOCS, body(999999, "INSURANCE", null, null, null, null)).andExpect(status().isNotFound());
        getJson(DOCS + "/999999").andExpect(status().isNotFound());
        deleteJson(DOCS + "/999999").andExpect(status().isNotFound());
    }

    @Test
    void updateChangesFieldsButCannotMoveToAnotherVehicle() throws Exception {
        long first = newVehicle("DHAKA 1");
        long second = newVehicle("DHAKA 2");
        long id = create(first, "INSURANCE", "POL-1", today().plusDays(100));

        putJson(DOCS + "/" + id, body(first, "INSURANCE", null, "POL-2", null, today().plusDays(5)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentNumber", is("POL-2")))
                .andExpect(jsonPath("$.expiryStatus", is("EXPIRING_SOON")));

        putJson(DOCS + "/" + id, body(second, "INSURANCE", null, "POL-2", null, null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title", is("Business rule violation")));
    }

    @Test
    void deleteRemovesTheDocument() throws Exception {
        long id = create(newVehicle("DHAKA 1"), "INSURANCE", "POL-1", null);

        deleteJson(DOCS + "/" + id).andExpect(status().isNoContent());
        getJson(DOCS + "/" + id).andExpect(status().isNotFound());
    }

    @Test
    void filtersByVehicleTypeExpiryStateAndText() throws Exception {
        long a = newVehicle("AAA 1");
        long b = newVehicle("BBB 2");
        create(a, "INSURANCE", "POL-A", today().minusDays(3));      // expired
        create(a, "TAX_TOKEN", "TAX-A", today().plusDays(7));        // expiring soon
        create(b, "INSURANCE", "POL-B", today().plusDays(300));     // valid
        create(b, "REGISTRATION", "REG-B", null);                    // no expiry

        getJson(DOCS + "?vehicleId=" + a).andExpect(jsonPath("$.content", hasSize(2)));
        getJson(DOCS + "?type=INSURANCE").andExpect(jsonPath("$.content", hasSize(2)));
        getJson(DOCS + "?expiryStatus=EXPIRED").andExpect(jsonPath("$.content[*].documentNumber", is(java.util.List.of("POL-A"))));
        getJson(DOCS + "?expiryStatus=EXPIRING_SOON").andExpect(jsonPath("$.content[*].documentNumber", is(java.util.List.of("TAX-A"))));
        getJson(DOCS + "?expiryStatus=VALID").andExpect(jsonPath("$.content[*].documentNumber", is(java.util.List.of("POL-B"))));
        getJson(DOCS + "?expiryStatus=NO_EXPIRY").andExpect(jsonPath("$.content[*].documentNumber", is(java.util.List.of("REG-B"))));
        getJson(DOCS + "?q=bbb").andExpect(jsonPath("$.content", hasSize(2)));
        getJson(DOCS + "?q=tax-a").andExpect(jsonPath("$.content", hasSize(1)));
        getJson(DOCS + "?vehicleId=" + a + "&type=INSURANCE&expiryStatus=EXPIRED").andExpect(jsonPath("$.content", hasSize(1)));
        getJson(DOCS + "?vehicleId=" + b + "&expiryStatus=EXPIRED").andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void listsAreSortedByExpiryDateSoTheMostUrgentComesFirst() throws Exception {
        long vehicle = newVehicle("AAA 1");
        create(vehicle, "INSURANCE", "LATER", today().plusDays(50));
        create(vehicle, "TAX_TOKEN", "SOONER", today().plusDays(5));

        getJson(DOCS).andExpect(jsonPath("$.content[0].documentNumber", is("SOONER")));
    }

    @Test
    void invalidFilterValuesReturn400() throws Exception {
        getJson(DOCS + "?type=NOPE").andExpect(status().isBadRequest());
        getJson(DOCS + "?expiryStatus=NOPE").andExpect(status().isBadRequest());
        getJson(DOCS + "?vehicleId=abc").andExpect(status().isBadRequest());
    }
}
