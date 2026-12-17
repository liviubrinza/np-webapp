package com.brinza.notary.service;

import com.brinza.notary.config.LoginAttemptService;
import com.brinza.notary.domain.AdminUser;
import com.brinza.notary.dto.TotpEnrollment;
import com.brinza.notary.repository.AdminUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.NoSuchElementException;
import java.util.OptionalLong;

/**
 * Per-user, opt-in TOTP second factor: enrollment and disabling from the Profile page, and code
 * verification for the login step ({@code TotpAuthenticationFilter}).
 */
@org.springframework.stereotype.Service
public class TotpService {

    /** Shown as the account's title in the authenticator app. */
    static final String ISSUER = "Notariat Admin";

    public enum LoginVerification { ACCEPTED, REJECTED, LOCKED }

    private static final Logger log = LoggerFactory.getLogger(TotpService.class);

    private final AdminUserRepository adminUserRepository;
    private final TotpSecretCipher cipher;
    private final LoginAttemptService loginAttemptService;
    private final Clock clock;

    @Autowired
    public TotpService(AdminUserRepository adminUserRepository, TotpSecretCipher cipher,
                       LoginAttemptService loginAttemptService) {
        this(adminUserRepository, cipher, loginAttemptService, Clock.systemUTC());
    }

    TotpService(AdminUserRepository adminUserRepository, TotpSecretCipher cipher,
                LoginAttemptService loginAttemptService, Clock clock) {
        this.adminUserRepository = adminUserRepository;
        this.cipher = cipher;
        this.loginAttemptService = loginAttemptService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public boolean isEnabled(String username) {
        return adminUserRepository.findByUsername(username).map(AdminUser::isTotpEnabled).orElse(false);
    }

    /** A fresh, not-yet-persisted secret plus its QR code; nothing is saved until {@link #enable}. */
    public TotpEnrollment newEnrollment(String username, String secret) {
        return new TotpEnrollment(secret, TotpQrCode.pngDataUri(Totp.otpauthUri(ISSUER, username, secret)));
    }

    /** Turns TOTP on, but only once the user proves their app produces valid codes for {@code secret}. */
    @Transactional
    public void enable(String username, String secret, String code) {
        AdminUser adminUser = getByUsername(username);
        if (adminUser.isTotpEnabled()) {
            throw new IllegalArgumentException("Autentificarea în doi pași este deja activă.");
        }
        OptionalLong step = Totp.verify(secret, code, clock.instant(), null);
        if (step.isEmpty()) {
            log.debug("Rejected TOTP enrollment for username={}: invalid code", username);
            throw new IllegalArgumentException("Cod invalid. Verificați ora telefonului și încercați din nou.");
        }
        adminUser.enableTotp(cipher.encrypt(secret), step.getAsLong());
        log.debug("TOTP enabled for username={}", username);
    }

    /** Self-service disable: requires a currently valid code, so an unattended session can't do it. */
    @Transactional
    public void disable(String username, String code) {
        AdminUser adminUser = getByUsername(username);
        if (!adminUser.isTotpEnabled()) {
            return;
        }
        if (acceptCode(adminUser, code).isEmpty()) {
            log.debug("Rejected TOTP disable for username={}: invalid code", username);
            throw new IllegalArgumentException("Cod invalid.");
        }
        adminUser.disableTotp();
        log.debug("TOTP disabled for username={}", username);
    }

    /**
     * The login step. Wrong codes count toward the same lockout as wrong passwords, otherwise a
     * stolen password would allow unlimited guesses at a 6-digit code.
     */
    @Transactional
    public LoginVerification verifyLogin(String username, String code) {
        if (loginAttemptService.isLocked(username)) {
            return LoginVerification.LOCKED;
        }
        AdminUser adminUser = getByUsername(username);
        if (adminUser.isTotpEnabled() && acceptCode(adminUser, code).isPresent()) {
            return LoginVerification.ACCEPTED;
        }
        log.debug("Rejected TOTP login code for username={}", username);
        loginAttemptService.recordFailure(username);
        return loginAttemptService.isLocked(username) ? LoginVerification.LOCKED : LoginVerification.REJECTED;
    }

    private OptionalLong acceptCode(AdminUser adminUser, String code) {
        String secret = cipher.decrypt(adminUser.getTotpSecret());
        OptionalLong step = Totp.verify(secret, code, clock.instant(), adminUser.getTotpLastStep());
        step.ifPresent(adminUser::setTotpLastStep);
        return step;
    }

    private AdminUser getByUsername(String username) {
        return adminUserRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("No admin user with username " + username));
    }
}
