package com.brinza.notary.service;

import com.brinza.notary.config.LoginAttemptService;
import com.brinza.notary.domain.AdminRole;
import com.brinza.notary.domain.AdminUser;
import com.brinza.notary.repository.AdminUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TotpServiceTest {

    private static final Instant NOW = Instant.ofEpochSecond(1_700_000_000L);
    private static final String SECRET = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";

    @Mock
    private AdminUserRepository adminUserRepository;
    @Mock
    private LoginAttemptService loginAttemptService;

    private final TotpSecretCipher cipher = new TotpSecretCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private TotpService service;
    private AdminUser adminUser;

    @BeforeEach
    void setUp() {
        service = new TotpService(adminUserRepository, cipher, loginAttemptService, Clock.fixed(NOW, ZoneOffset.UTC));
        adminUser = new AdminUser("titi", "hash", "Titi", AdminRole.ADMIN);
    }

    private static String codeAt(long step) {
        return Totp.code(Totp.base32Decode(SECRET), step, 6);
    }

    private static long currentStep() {
        return Totp.stepAt(NOW);
    }

    private void enrolled() {
        adminUser.enableTotp(cipher.encrypt(SECRET), currentStep() - 5);
        when(adminUserRepository.findByUsername("titi")).thenReturn(Optional.of(adminUser));
    }

    @Test
    void enableWithValidCodeStoresEncryptedSecretAndUsedStep() {
        when(adminUserRepository.findByUsername("titi")).thenReturn(Optional.of(adminUser));

        service.enable("titi", SECRET, codeAt(currentStep()));

        assertThat(adminUser.isTotpEnabled()).isTrue();
        assertThat(adminUser.getTotpSecret()).isNotEqualTo(SECRET);
        assertThat(cipher.decrypt(adminUser.getTotpSecret())).isEqualTo(SECRET);
        assertThat(adminUser.getTotpLastStep()).isEqualTo(currentStep());
    }

    @Test
    void enableWithInvalidCodeLeavesTotpOff() {
        when(adminUserRepository.findByUsername("titi")).thenReturn(Optional.of(adminUser));

        assertThatThrownBy(() -> service.enable("titi", SECRET, "000000"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(adminUser.isTotpEnabled()).isFalse();
        assertThat(adminUser.getTotpSecret()).isNull();
    }

    @Test
    void enableIsRejectedWhenAlreadyEnabled() {
        enrolled();

        assertThatThrownBy(() -> service.enable("titi", SECRET, codeAt(currentStep())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void disableRequiresAValidCode() {
        enrolled();

        assertThatThrownBy(() -> service.disable("titi", "000000")).isInstanceOf(IllegalArgumentException.class);
        assertThat(adminUser.isTotpEnabled()).isTrue();

        service.disable("titi", codeAt(currentStep()));
        assertThat(adminUser.isTotpEnabled()).isFalse();
        assertThat(adminUser.getTotpSecret()).isNull();
        assertThat(adminUser.getTotpLastStep()).isNull();
    }

    @Test
    void verifyLoginAcceptsValidCodeAndRecordsTheStep() {
        enrolled();

        assertThat(service.verifyLogin("titi", codeAt(currentStep()))).isEqualTo(TotpService.LoginVerification.ACCEPTED);
        assertThat(adminUser.getTotpLastStep()).isEqualTo(currentStep());
        verify(loginAttemptService, never()).recordFailure("titi");
    }

    @Test
    void verifyLoginRejectsAReplayedCode() {
        enrolled();
        String code = codeAt(currentStep());
        service.verifyLogin("titi", code);

        assertThat(service.verifyLogin("titi", code)).isEqualTo(TotpService.LoginVerification.REJECTED);
        verify(loginAttemptService).recordFailure("titi");
    }

    @Test
    void verifyLoginCountsWrongCodesTowardTheLockout() {
        enrolled();

        assertThat(service.verifyLogin("titi", "000000")).isEqualTo(TotpService.LoginVerification.REJECTED);
        verify(loginAttemptService).recordFailure("titi");
    }

    @Test
    void verifyLoginReportsLockedOnceTheWrongCodeTripsTheLock() {
        enrolled();
        when(loginAttemptService.isLocked("titi")).thenReturn(false, true);

        assertThat(service.verifyLogin("titi", "000000")).isEqualTo(TotpService.LoginVerification.LOCKED);
    }

    @Test
    void verifyLoginOnALockedAccountDoesNotEvenCheckTheCode() {
        when(loginAttemptService.isLocked("titi")).thenReturn(true);

        assertThat(service.verifyLogin("titi", "123456")).isEqualTo(TotpService.LoginVerification.LOCKED);
        verify(adminUserRepository, never()).findByUsername("titi");
    }

    @Test
    void verifyLoginRejectsWhenTotpWasDisabledMeanwhile() {
        when(adminUserRepository.findByUsername("titi")).thenReturn(Optional.of(adminUser));

        assertThat(service.verifyLogin("titi", "123456")).isEqualTo(TotpService.LoginVerification.REJECTED);
    }

    @Test
    void newEnrollmentRendersAQrCodeForTheSecret() {
        var enrollment = service.newEnrollment("titi", SECRET);

        assertThat(enrollment.secret()).isEqualTo(SECRET);
        assertThat(enrollment.qrDataUri()).startsWith("data:image/png;base64,");
    }
}
