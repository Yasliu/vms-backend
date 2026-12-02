package com.vms.support;

import com.jayway.jsonpath.JsonPath;
import com.vms.entity.Driver;
import com.vms.entity.DriverStatus;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleStatus;
import com.vms.repository.AssignmentRepository;
import com.vms.repository.DriverRepository;
import com.vms.repository.MaintenanceRecordRepository;
import com.vms.repository.VehicleDocumentRepository;
import com.vms.repository.VehicleRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Full-stack tests as an authenticated user (HTTP, controller, service, JPA, H2). Every table is emptied before
 * and after each test, children first, because all test classes share one in-memory database.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@WithMockUser
public abstract class FleetApiTestBase {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected VehicleRepository vehicles;

    @Autowired
    protected DriverRepository drivers;

    @Autowired
    protected AssignmentRepository assignments;

    @Autowired
    protected VehicleDocumentRepository documents;

    @Autowired
    protected MaintenanceRecordRepository maintenance;

    @BeforeEach
    @AfterEach
    protected void cleanDatabase() {
        assignments.deleteAll();
        maintenance.deleteAll();
        documents.deleteAll();
        drivers.deleteAll();
        vehicles.deleteAll();
    }

    /** The test clock is the real clock in UTC; dates are chosen at least two days from "today" to avoid midnight flakes. */
    protected static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    protected long newVehicle(String number) {
        return vehicles.save(new Vehicle(number, "Acme", "Truck", "Volvo", "FH16", VehicleStatus.ACTIVE)).getId();
    }

    protected long newVehicle(String number, String type, String company, VehicleStatus status) {
        return vehicles.save(new Vehicle(number, company, type, "Brand", "Model", status)).getId();
    }

    protected long newDriver(String name, String license, LocalDate licenseExpiry) {
        return drivers.save(new Driver(name, null, null, license, licenseExpiry, DriverStatus.ACTIVE)).getId();
    }

    protected ResultActions postJson(String path, String json) throws Exception {
        return mvc.perform(withJson(post(path), json));
    }

    protected ResultActions putJson(String path, String json) throws Exception {
        return mvc.perform(withJson(put(path), json));
    }

    protected ResultActions getJson(String path) throws Exception {
        return mvc.perform(get(path));
    }

    protected ResultActions deleteJson(String path) throws Exception {
        return mvc.perform(delete(path));
    }

    protected ResultActions postNoBody(String path) throws Exception {
        return mvc.perform(post(path));
    }

    protected static long idOf(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static MockHttpServletRequestBuilder withJson(MockHttpServletRequestBuilder builder, String json) {
        return builder.contentType(MediaType.APPLICATION_JSON).content(json);
    }
}
