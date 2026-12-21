package com.brinza.notary.workflow;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/** The admin navbar's page order, and Calendar as the page every login lands on. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminNavbarOrderWorkflowTest {

    private static final Pattern NAV_LINK = Pattern.compile("class=\"nav-link\" href=\"/admin/[^\"]*\">([^<]+)<");

    @Autowired
    private MockMvc mockMvc;

    private List<String> navbarLinks() throws Exception {
        String html = mockMvc.perform(get("/admin/calendar")).andReturn().getResponse().getContentAsString();
        String navbar = html.substring(html.indexOf("id=\"adminNavbarNav\""), html.indexOf("user-menu"));
        List<String> labels = new ArrayList<>();
        Matcher matcher = NAV_LINK.matcher(navbar);
        while (matcher.find()) {
            labels.add(matcher.group(1));
        }
        return labels;
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminSeesCalendarFirst() throws Exception {
        assertThat(navbarLinks()).containsExactly("Calendar", "Programări", "Utilitare", "Configurare", "Statistici");
    }

    @Test
    @WithMockUser(roles = "TECHNICIAN")
    void technicianAlsoGetsAdminUsersLast() throws Exception {
        assertThat(navbarLinks())
                .containsExactly("Calendar", "Programări", "Utilitare", "Configurare", "Statistici", "Utilizatori Admin");
    }

    @Test
    @WithMockUser(roles = "UTILIZATOR")
    void utilizatorSeesOnlyCalendarProgramariAndUtilitare() throws Exception {
        assertThat(navbarLinks()).containsExactly("Calendar", "Programări", "Utilitare");
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminHomeIsTheCalendar() throws Exception {
        mockMvc.perform(get("/admin")).andExpect(redirectedUrl("/admin/calendar"));
    }
}
