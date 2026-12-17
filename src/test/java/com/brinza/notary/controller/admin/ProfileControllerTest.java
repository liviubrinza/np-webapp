package com.brinza.notary.controller.admin;

import com.brinza.notary.config.AdminSessionRegistry;
import com.brinza.notary.domain.AdminTheme;
import com.brinza.notary.service.AdminActivityLogger;
import com.brinza.notary.service.ProfileService;
import com.brinza.notary.service.GeoLocationService;
import com.brinza.notary.service.TotpService;
import com.brinza.notary.service.TrafficStatsService;
import com.brinza.notary.dto.TotpEnrollment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ProfileController.class)
@Import({AdminSessionRegistry.class, TrafficStatsService.class, GeoLocationService.class})
@WithMockUser(username = "titi", roles = "TECHNICIAN")
class ProfileControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private ProfileService profileService;
    @MockitoBean
    private AdminActivityLogger adminActivityLogger;
    @MockitoBean
    private TotpService totpService;

    @BeforeEach
    void stubTheme() {
        when(profileService.getTheme("titi")).thenReturn(AdminTheme.LIGHT);
    }

    @Test
    void showRendersCurrentUsername() throws Exception {
        mockMvc.perform(get("/admin/profile"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/profile"))
                .andExpect(model().attribute("username", "titi"));
    }

    @Test
    void showRendersFullName() throws Exception {
        when(profileService.getFullName("titi")).thenReturn("Titi Full Name");

        mockMvc.perform(get("/admin/profile"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("fullName", "Titi Full Name"))
                .andExpect(content().string(containsString("Titi Full Name")));
    }

    @Test
    void allSectionTitlesUseTheGreyTitleBand() throws Exception {
        String html = mockMvc.perform(get("/admin/profile"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        for (String title : new String[]{"Profilul meu", "Temă", "Autentificare în doi pași"}) {
            assertThat(html).containsPattern("class=\"[^\"]*profile-section-title[^\"]*\">" + title + "<");
        }
    }

    @Test
    void accountDetailsHaveUnwrappedLabelsAndRightAlignedValues() throws Exception {
        when(profileService.getFullName("titi")).thenReturn("Titi Full Name");

        mockMvc.perform(get("/admin/profile"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<dt class=\"col-6 text-nowrap\">Nume de utilizator</dt>")))
                .andExpect(content().string(containsString("<dd class=\"col-6 text-end\">titi</dd>")))
                .andExpect(content().string(containsString("<dt class=\"col-6 text-nowrap\">Nume complet</dt>")))
                .andExpect(content().string(containsString("<dd class=\"col-6 text-end\">Titi Full Name</dd>")));
    }

    @Test
    void adminPageIsNoindexed() throws Exception {
        mockMvc.perform(get("/admin/profile"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"robots\" content=\"noindex,nofollow\"")));
    }

    @Test
    void changePasswordValidationErrorRedisplaysForm() throws Exception {
        mockMvc.perform(post("/admin/profile/password").with(csrf())
                        .param("currentPassword", "")
                        .param("newPassword", "newpw123")
                        .param("confirmNewPassword", "newpw123"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/profile"))
                .andExpect(model().attribute("openPasswordModal", true))
                .andExpect(content().string(containsString("data-open-on-load=\"true\"")));
    }

    @Test
    void passwordFormLivesInAPopupOpenedByAButton() throws Exception {
        String html = mockMvc.perform(get("/admin/profile"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"btn btn-primary\">Activează</a>")))
                .andExpect(content().string(containsString("class=\"modal fade\" id=\"changePasswordModal\"")))
                .andExpect(content().string(containsString("data-open-on-load=\"false\"")))
                .andReturn().getResponse().getContentAsString();

        // \s+ rather than a literal "\n": the attributes sit on two template lines, and a Windows
        // checkout (core.autocrlf) turns that line break into "\r\n".
        assertThat(html).containsPattern(
                "class=\"btn btn-primary\" data-bs-toggle=\"modal\"\\s+data-bs-target=\"#changePasswordModal\"");
    }

    @Test
    void changePasswordSuccessRedirectsWithFlash() throws Exception {
        mockMvc.perform(post("/admin/profile/password").with(csrf())
                        .param("currentPassword", "current")
                        .param("newPassword", "newpw123")
                        .param("confirmNewPassword", "newpw123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/profile"))
                .andExpect(flash().attributeExists("success"));
    }

    @Test
    void changePasswordWrongCurrentPasswordRedisplaysFormWithError() throws Exception {
        doThrow(new IllegalArgumentException("Parola curenta este incorecta."))
                .when(profileService).changePassword(anyString(), anyString(), anyString());

        mockMvc.perform(post("/admin/profile/password").with(csrf())
                        .param("currentPassword", "wrong")
                        .param("newPassword", "newpw123")
                        .param("confirmNewPassword", "newpw123"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/profile"))
                .andExpect(model().attribute("passwordError", "Parola curenta este incorecta."))
                .andExpect(model().attribute("openPasswordModal", true))
                .andExpect(content().string(containsString("data-open-on-load=\"true\"")))
                .andExpect(content().string(containsString("Parola curenta este incorecta.")));
    }

    @Test
    void showRendersThemeSelectorWithCurrentThemeChecked() throws Exception {
        when(profileService.getTheme("titi")).thenReturn(AdminTheme.DARK);

        mockMvc.perform(get("/admin/profile"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("theme", AdminTheme.DARK))
                .andExpect(content().string(containsString("action=\"/admin/profile/theme\"")))
                .andExpect(content().string(containsString("data-bs-theme=\"dark\"")))
                .andExpect(content().string(org.hamcrest.Matchers.matchesPattern(
                        "(?s).*value=\"DARK\"[^>]*checked.*")));
    }

    @Test
    void changeThemeSavesAndRedirectsWithFlash() throws Exception {
        mockMvc.perform(post("/admin/profile/theme").with(csrf()).param("theme", "DARK"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/profile"))
                .andExpect(flash().attributeExists("success"));

        verify(profileService).changeTheme("titi", AdminTheme.DARK);
    }

    @Test
    void changeThemeRejectsUnknownValue() throws Exception {
        mockMvc.perform(post("/admin/profile/theme").with(csrf()).param("theme", "PURPLE"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void showOffersTotpActivationWhenDisabled() throws Exception {
        mockMvc.perform(get("/admin/profile"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("totpEnabled", false))
                .andExpect(content().string(containsString("href=\"/admin/profile/totp\"")));
    }

    @Test
    void showOffersTotpDisableFormWhenEnabled() throws Exception {
        when(totpService.isEnabled("titi")).thenReturn(true);

        mockMvc.perform(get("/admin/profile"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"/admin/profile/totp/disable\"")));
    }

    @Test
    void totpSetupKeepsTheSamePendingSecretAcrossReloads() throws Exception {
        when(totpService.newEnrollment(eq("titi"), anyString()))
                .thenAnswer(inv -> new TotpEnrollment(inv.getArgument(1), "data:image/png;base64,AAAA"));
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get("/admin/profile/totp").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/profile-totp"))
                .andExpect(content().string(containsString("src=\"data:image/png;base64,AAAA\"")));
        Object secret = session.getAttribute(ProfileController.PENDING_TOTP_SECRET);
        assertThat(secret).isNotNull();

        mockMvc.perform(get("/admin/profile/totp").session(session))
                .andExpect(content().string(containsString((String) secret)));
        assertThat(session.getAttribute(ProfileController.PENDING_TOTP_SECRET)).isEqualTo(secret);
    }

    @Test
    void totpSetupRedirectsWhenAlreadyEnabled() throws Exception {
        when(totpService.isEnabled("titi")).thenReturn(true);

        mockMvc.perform(get("/admin/profile/totp"))
                .andExpect(redirectedUrl("/admin/profile"));
    }

    @Test
    void enableTotpWithValidCodeClearsPendingSecret() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(ProfileController.PENDING_TOTP_SECRET, "SECRET");

        mockMvc.perform(post("/admin/profile/totp/enable").with(csrf()).session(session).param("code", "123456"))
                .andExpect(redirectedUrl("/admin/profile"))
                .andExpect(flash().attributeExists("success"));

        verify(totpService).enable("titi", "SECRET", "123456");
        assertThat(session.getAttribute(ProfileController.PENDING_TOTP_SECRET)).isNull();
    }

    @Test
    void enableTotpWithInvalidCodeKeepsPendingSecretAndShowsError() throws Exception {
        doThrow(new IllegalArgumentException("Cod invalid.")).when(totpService).enable("titi", "SECRET", "000000");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(ProfileController.PENDING_TOTP_SECRET, "SECRET");

        mockMvc.perform(post("/admin/profile/totp/enable").with(csrf()).session(session).param("code", "000000"))
                .andExpect(redirectedUrl("/admin/profile/totp"))
                .andExpect(flash().attribute("error", "Cod invalid."));

        assertThat(session.getAttribute(ProfileController.PENDING_TOTP_SECRET)).isEqualTo("SECRET");
    }

    @Test
    void enableTotpWithoutPendingSecretRestartsSetup() throws Exception {
        mockMvc.perform(post("/admin/profile/totp/enable").with(csrf()).param("code", "123456"))
                .andExpect(redirectedUrl("/admin/profile/totp"));

        verify(totpService, never()).enable(anyString(), anyString(), anyString());
    }

    @Test
    void disableTotpWithInvalidCodeShowsError() throws Exception {
        doThrow(new IllegalArgumentException("Cod invalid.")).when(totpService).disable("titi", "000000");

        mockMvc.perform(post("/admin/profile/totp/disable").with(csrf()).param("code", "000000"))
                .andExpect(redirectedUrl("/admin/profile"))
                .andExpect(flash().attribute("error", "Cod invalid."));
    }

    @Test
    void disableTotpWithValidCodeRedirectsWithSuccess() throws Exception {
        mockMvc.perform(post("/admin/profile/totp/disable").with(csrf()).param("code", "123456"))
                .andExpect(redirectedUrl("/admin/profile"))
                .andExpect(flash().attributeExists("success"));

        verify(totpService).disable("titi", "123456");
    }
}
