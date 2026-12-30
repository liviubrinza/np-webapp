package com.brinza.notary.controller.admin;

import com.brinza.notary.config.AdminSessionRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// @WebMvcTest registers Filter-type @Component beans (unlike plain @Components), so the global
// AdminSessionCorrelationFilter gets pulled into the slice; it needs AdminSessionRegistry, which is
// otherwise not part of this slice - every admin-controller @WebMvcTest needs this same import.
@WebMvcTest(AdminHomeController.class)
@Import(AdminSessionRegistry.class)
class AdminHomeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "TECHNICIAN")
    void technicianLandsOnCalendar() throws Exception {
        mockMvc.perform(get("/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/calendar"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminLandsOnCalendar() throws Exception {
        mockMvc.perform(get("/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/calendar"));
    }
}
