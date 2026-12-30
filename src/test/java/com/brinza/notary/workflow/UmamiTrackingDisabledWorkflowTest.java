package com.brinza.notary.workflow;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Default config has no Umami website ID: no tracker, and the CSP stays at 'self'. */
@SpringBootTest
@AutoConfigureMockMvc
class UmamiTrackingDisabledWorkflowTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void noTrackerWithoutAWebsiteId() throws Exception {
        mockMvc.perform(get("/ro"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("data-website-id"))))
                .andExpect(header().string("Content-Security-Policy", containsString("connect-src 'self';")));
    }
}
