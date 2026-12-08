package com.example.hardwarestore.common.exception;

import com.example.hardwarestore.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Client mistakes that are not tied to one feature: every one must come back as our JSON error body
 * with a helpful message, never as a 500 or an HTML page.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ErrorResponseIT {

    private static String adminToken;

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void logInAdminOnce() throws Exception {
        if (adminToken == null) {
            String body = mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email": "admin@hardwarestore.local", "password": "Admin@12345"}
                                    """))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            adminToken = JsonPath.read(body, "$.accessToken");
        }
    }

    @Test
    void unknownEndpoint_returns404() throws Exception {
        asAdmin(get("/api/v1/graphics-cards"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Endpoint not found"))
                .andExpect(jsonPath("$.path").value("/api/v1/graphics-cards"));
    }

    @Test
    void wrongHttpMethod_returns405() throws Exception {
        mockMvc.perform(delete("/api/v1/auth/login"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.message").value(containsString("DELETE")));
    }

    @Test
    void parameterOfWrongType_returns400NamingTheParameter() throws Exception {
        asAdmin(get("/api/v1/admin/orders").param("status", "LOST"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value 'LOST' for parameter 'status'"));
    }

    @Test
    void sortByUnknownField_returns400() throws Exception {
        // must not reach the database as "ORDER BY password" or fail with a 500
        asAdmin(get("/api/v1/admin/users").param("sort", "password"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unknown sort property 'password'"));
    }

    @Test
    void malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or missing request body"));
    }

    private ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken));
    }
}
