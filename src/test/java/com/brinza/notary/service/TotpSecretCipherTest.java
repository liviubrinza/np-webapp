package com.brinza.notary.service;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TotpSecretCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String OTHER_KEY = Base64.getEncoder().encodeToString("x".repeat(32).getBytes());

    @Test
    void roundTripsAndNeverStoresThePlaintext() {
        TotpSecretCipher cipher = new TotpSecretCipher(KEY);

        String encrypted = cipher.encrypt("JBSWY3DPEHPK3PXP");

        assertThat(encrypted).doesNotContain("JBSWY3DPEHPK3PXP");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("JBSWY3DPEHPK3PXP");
    }

    @Test
    void usesAFreshIvForEveryEncryption() {
        TotpSecretCipher cipher = new TotpSecretCipher(KEY);

        assertThat(cipher.encrypt("SAME")).isNotEqualTo(cipher.encrypt("SAME"));
    }

    @Test
    void decryptingWithTheWrongKeyFails() {
        String encrypted = new TotpSecretCipher(KEY).encrypt("SECRET");

        assertThatThrownBy(() -> new TotpSecretCipher(OTHER_KEY).decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsAKeyThatIsNot32Bytes() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> new TotpSecretCipher(shortKey))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32-byte");
    }
}
