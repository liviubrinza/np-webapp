package com.brinza.notary.workflow;

import com.brinza.notary.domain.AdminRole;
import com.brinza.notary.domain.AdminUser;
import com.brinza.notary.repository.AdminUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * UTILIZATOR - day-to-day staff - works in Calendar, Programări and Utilitare; Configurare and
 * Statistici (and everything TECHNICIAN-only) are closed to them, not just hidden.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UtilizatorRoleWorkflowTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AdminUserRepository adminUserRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @ParameterizedTest
    @WithMockUser(roles = "UTILIZATOR")
    @ValueSource(strings = {"/admin/calendar", "/admin/appointments", "/admin/appointments/new",
            "/admin/utilities/fees"})
    void canOpenTheirPages(String url) throws Exception {
        mockMvc.perform(get(url)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @WithMockUser(roles = "UTILIZATOR")
    @ValueSource(strings = {"/admin/statistics", "/admin/statistics/traffic", "/admin/statistics/activity",
            "/admin/statistics/logs", "/admin/settings", "/admin/settings/notification", "/admin/settings/fees",
            "/admin/settings/services", "/admin/users"})
    void isForbiddenFromConfigurareStatisticiAndTechnicianPages(String url) throws Exception {
        mockMvc.perform(get(url)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "UTILIZATOR")
    void cannotSaveConfigurationEither() throws Exception {
        mockMvc.perform(post("/admin/settings/fees/vat").with(csrf())
                        .param("rates[0].effectiveFrom", "2025-08-01").param("rates[0].ratePercent", "50"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/settings/notification").with(csrf()).param("enabled", "true").param("message", "x"))
                .andExpect(status().isForbidden());
    }

    @Test
    void realLoginLandsOnTheCalendar() throws Exception {
        adminUserRepository.save(new AdminUser("maria", passwordEncoder.encode("parola-maria"), "Maria Pop", AdminRole.UTILIZATOR));
        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/admin/login").with(csrf())
                        .param("username", "maria").param("password", "parola-maria"))
                .andExpect(redirectedUrl("/admin"))
                .andReturn().getRequest().getSession();

        mockMvc.perform(get("/admin").session(session)).andExpect(redirectedUrl("/admin/calendar"));
        mockMvc.perform(get("/admin/calendar").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/profile").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/statistics").session(session)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "titi", roles = "TECHNICIAN")
    void technicianCanCreateAUtilizator() throws Exception {
        mockMvc.perform(post("/admin/users").with(csrf())
                        .param("username", "ion").param("fullName", "Ion Pop").param("role", "UTILIZATOR")
                        .param("password", "parola-ion-1").param("confirmPassword", "parola-ion-1"))
                .andExpect(redirectedUrl("/admin/users"));

        org.assertj.core.api.Assertions.assertThat(adminUserRepository.findByUsername("ion").orElseThrow().getRole())
                .isEqualTo(AdminRole.UTILIZATOR);
    }
}
