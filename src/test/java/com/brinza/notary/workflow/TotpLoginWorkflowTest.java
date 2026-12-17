package com.brinza.notary.workflow;

import com.brinza.notary.controller.admin.ProfileController;
import com.brinza.notary.domain.AdminRole;
import com.brinza.notary.domain.AdminUser;
import com.brinza.notary.repository.AdminUserRepository;
import com.brinza.notary.service.Totp;
import com.brinza.notary.service.TotpSecretCipher;
import com.brinza.notary.service.TotpTestCodes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * End-to-end opt-in TOTP login through the real filter chain. Deliberately NOT @Transactional
 * (same reason as LoginAttemptServicePersistenceTest): one test-wide Hibernate session would hide
 * a missing @Transactional on the TOTP step's replay/lockout writes. Accounts are cleaned up by hand.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TotpLoginWorkflowTest {

    private static final String PASSWORD = "correct-password";
    private static final String SECRET = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AdminUserRepository adminUserRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private TotpSecretCipher cipher;

    private final List<String> createdUsernames = new ArrayList<>();

    @AfterEach
    void deleteCreatedAccounts() {
        createdUsernames.forEach(username -> adminUserRepository.findByUsername(username)
                .ifPresent(adminUserRepository::delete));
    }

    private AdminUser createUser(String username, boolean totpEnabled) {
        AdminUser adminUser = new AdminUser(username, passwordEncoder.encode(PASSWORD), username, AdminRole.ADMIN);
        if (totpEnabled) {
            adminUser.enableTotp(cipher.encrypt(SECRET), Totp.stepAt(Instant.now()) - 10);
        }
        createdUsernames.add(username);
        return adminUserRepository.save(adminUser);
    }

    private static String currentCode() {
        return TotpTestCodes.currentCode(SECRET);
    }

    private MockHttpSession passwordLogin(String username) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/admin/login").with(csrf()).session(session)
                        .param("username", username)
                        .param("password", PASSWORD))
                .andExpect(redirectedUrl("/admin"));
        return session;
    }

    private void postCode(MockHttpSession session, String code, String expectedRedirect) throws Exception {
        mockMvc.perform(post("/admin/login/totp").with(csrf()).session(session).param("code", code))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectsTo(expectedRedirect));
    }

    // Prefix match: the missing-factor redirect carries Spring's own query string
    // (?factor.type=totp&factor.reason=missing), and saved-request redirects may carry ?continue.
    private static ResultMatcher redirectsTo(String prefix) {
        return result -> assertThat(result.getResponse().getRedirectedUrl()).startsWith(prefix);
    }

    @Test
    void userWithoutTotpLogsInWithPasswordOnly() throws Exception {
        createUser("no-totp-user", false);
        MockHttpSession session = passwordLogin("no-totp-user");

        mockMvc.perform(get("/admin/appointments").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/login/totp").session(session)).andExpect(redirectedUrl("/admin/login"));
    }

    @Test
    void userWithTotpNeedsAValidCodeBeforeReachingTheAdminPanel() throws Exception {
        createUser("totp-user", true);
        MockHttpSession session = passwordLogin("totp-user");

        mockMvc.perform(get("/admin/appointments").session(session))
                .andExpect(redirectsTo("/admin/login/totp?factor"));
        mockMvc.perform(get("/admin/login/totp").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/login-totp"));

        postCode(session, "000000", "/admin/login/totp?error");
        mockMvc.perform(get("/admin/appointments").session(session))
                .andExpect(redirectsTo("/admin/login/totp?factor"));

        // Lands on the page originally requested (saved by the missing-factor redirect).
        postCode(session, currentCode(), "http://localhost/admin/appointments");
        mockMvc.perform(get("/admin/appointments").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/login/totp").session(session)).andExpect(redirectedUrl("/admin"));

        AdminUser reloaded = adminUserRepository.findByUsername("totp-user").orElseThrow();
        assertThat(reloaded.getLastLogin()).isNotNull();
        assertThat(reloaded.getTotpLastStep()).isGreaterThanOrEqualTo(Totp.stepAt(Instant.now()) - 1);
    }

    @Test
    void anAlreadyUsedCodeIsRejectedOnTheNextLogin() throws Exception {
        createUser("totp-replay", true);
        String code = currentCode();
        postCode(passwordLogin("totp-replay"), code, "/admin");

        postCode(passwordLogin("totp-replay"), code, "/admin/login/totp?error");
    }

    @Test
    void repeatedWrongCodesLockTheAccountAndEndTheHalfFinishedLogin() throws Exception {
        createUser("totp-lockout", true);
        MockHttpSession session = passwordLogin("totp-lockout");

        for (int i = 0; i < 4; i++) {
            postCode(session, "000000", "/admin/login/totp?error");
        }
        postCode(session, "000000", "/admin/login?locked");

        assertThat(adminUserRepository.findByUsername("totp-lockout").orElseThrow().isLocked()).isTrue();
        assertThat(session.isInvalid()).isTrue();
        mockMvc.perform(post("/admin/login").with(csrf())
                        .param("username", "totp-lockout")
                        .param("password", PASSWORD))
                .andExpect(redirectedUrl("/admin/login?locked"));
    }

    @Test
    void anonymousCannotUseTheTotpStep() throws Exception {
        mockMvc.perform(get("/admin/login/totp")).andExpect(redirectedUrl("/admin/login"));
        mockMvc.perform(post("/admin/login/totp").with(csrf()).param("code", "123456"))
                .andExpect(redirectedUrl("/admin/login"));
    }

    @Test
    void enrollingFromTheProfilePageMakesTheNextLoginAskForACode() throws Exception {
        createUser("totp-enroll", false);
        MockHttpSession session = passwordLogin("totp-enroll");

        mockMvc.perform(get("/admin/profile/totp").session(session)).andExpect(status().isOk());
        String secret = (String) session.getAttribute(ProfileController.PENDING_TOTP_SECRET);
        String code = TotpTestCodes.currentCode(secret);
        mockMvc.perform(post("/admin/profile/totp/enable").with(csrf()).session(session).param("code", code))
                .andExpect(redirectedUrl("/admin/profile"));

        AdminUser enrolled = adminUserRepository.findByUsername("totp-enroll").orElseThrow();
        assertThat(enrolled.isTotpEnabled()).isTrue();
        assertThat(enrolled.getTotpSecret()).isNotEqualTo(secret);
        // The session that just enrolled keeps working; the next login needs the code.
        mockMvc.perform(get("/admin/appointments").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/appointments").session(passwordLogin("totp-enroll")))
                .andExpect(redirectsTo("/admin/login/totp?factor"));
    }
}
