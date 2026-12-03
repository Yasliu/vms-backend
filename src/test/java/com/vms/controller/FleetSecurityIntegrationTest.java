package com.vms.controller;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Every fleet endpoint must refuse a caller who has no token, and must not change anything. */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class FleetSecurityIntegrationTest {

    @Autowired
    MockMvc mvc;

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b) {
        return b.contentType(MediaType.APPLICATION_JSON).content("{}");
    }

    @Test
    void everyFleetEndpointReturns401WithoutAToken() throws Exception {
        List<MockHttpServletRequestBuilder> calls = List.of(
                get("/api/v1/drivers"), get("/api/v1/drivers/1"), json(post("/api/v1/drivers")),
                json(put("/api/v1/drivers/1")), delete("/api/v1/drivers/1"),
                get("/api/v1/documents"), get("/api/v1/documents/1"), json(post("/api/v1/documents")),
                json(put("/api/v1/documents/1")), delete("/api/v1/documents/1"),
                get("/api/v1/maintenance"), get("/api/v1/maintenance/1"), json(post("/api/v1/maintenance")),
                json(put("/api/v1/maintenance/1")), delete("/api/v1/maintenance/1"),
                get("/api/v1/assignments"), get("/api/v1/assignments/1"), json(post("/api/v1/assignments")),
                post("/api/v1/assignments/1/end"), json(post("/api/v1/assignments/change")),
                get("/api/v1/documents/1/file"), delete("/api/v1/documents/1/file"),
                post("/api/v1/documents/1/file").contentType(MediaType.MULTIPART_FORM_DATA),
                get("/api/v1/dashboard"), get("/api/v1/expiries"));

        for (MockHttpServletRequestBuilder call : calls) {
            mvc.perform(call).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status", is(401)));
        }
    }
}
