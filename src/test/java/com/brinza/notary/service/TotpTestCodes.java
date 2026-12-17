package com.brinza.notary.service;

import java.time.Instant;

/** Test-only access to {@link Totp}'s package-private code generator, for tests outside this package. */
public final class TotpTestCodes {

    private TotpTestCodes() {
    }

    public static String currentCode(String base32Secret) {
        return Totp.code(Totp.base32Decode(base32Secret), Totp.stepAt(Instant.now()), Totp.DIGITS);
    }
}
