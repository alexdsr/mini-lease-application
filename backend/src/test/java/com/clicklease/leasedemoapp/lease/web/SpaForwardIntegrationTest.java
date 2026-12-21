package com.clicklease.leasedemoapp.lease.web;

import com.clicklease.leasedemoapp.PostgresContainerTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Client-side routes forward to the React app; API and mock-bureau paths keep real 404s.
 * The built index.html is only present in the Docker image, so this checks the forward itself;
 * serving the page is covered by the manual check against the Docker build.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SpaForwardIntegrationTest extends PostgresContainerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void applicationsListRouteForwardsToIndex() throws Exception {
        mvc.perform(get("/applications"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void applicationDetailRouteForwardsToIndex() throws Exception {
        mvc.perform(get("/applications/5"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void unknownApplicationIdInApiStillReturns404Json() throws Exception {
        mvc.perform(get("/api/applications/999999"))
                .andExpect(status().isNotFound())
                .andExpect(forwardedUrl(null))
                .andExpect(jsonPath("$.errors[0].message").value("Application not found"));
    }

    @Test
    void unknownApiPathIsNotForwarded() throws Exception {
        mvc.perform(get("/api/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(forwardedUrl(null));
    }

    @Test
    void unknownMockBureauPathIsNotForwarded() throws Exception {
        mvc.perform(get("/mock-bureau/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(forwardedUrl(null));
    }

    @Test
    void deeperPathsUnderApplicationsAreNotForwarded() throws Exception {
        mvc.perform(get("/applications/5/extra"))
                .andExpect(status().isNotFound())
                .andExpect(forwardedUrl(null));
    }
}
