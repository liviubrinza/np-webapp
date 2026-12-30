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

/**
 * With Umami configured, every public page loads the tracker (and the CSP lets it load and report
 * back), while admin pages never do - staff activity must not show up in the visitor statistics.
 */
@SpringBootTest(properties = {
        "app.analytics.umami.script-url=https://stats.example.com/script.js",
        "app.analytics.umami.website-id=11111111-2222-3333-4444-555555555555"})
@AutoConfigureMockMvc
class UmamiTrackingWorkflowTest {


    @Autowired
    private MockMvc mockMvc;

    @Test
    void publicPagesLoadTheTrackerAndTheCspAllowsIt() throws Exception {
        for (String page : new String[]{"/ro", "/en/services", "/hu/contact", "/ro/book"}) {
            mockMvc.perform(get(page))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("<script defer src=\"https://stats.example.com/script.js\"")))
                    .andExpect(content().string(containsString("data-website-id=\"11111111-2222-3333-4444-555555555555\"")))
                    .andExpect(header().string("Content-Security-Policy",
                            containsString("connect-src 'self' https://stats.example.com")));
        }
    }

    @Test
    void adminPagesNeverLoadTheTracker() throws Exception {
        mockMvc.perform(get("/admin/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("stats.example.com/script.js"))));
    }
}
