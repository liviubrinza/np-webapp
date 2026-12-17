package com.brinza.notary.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TotpTest {

    // RFC 6238 appendix B, SHA1 rows: the shared secret is the ASCII string "12345678901234567890".
    private static final byte[] RFC_KEY = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @ParameterizedTest
    @CsvSource({
            "59, 94287082",
            "1111111109, 07081804",
            "1111111111, 14050471",
            "1234567890, 89005924",
            "2000000000, 69279037",
            "20000000000, 65353130"
    })
    void matchesRfc6238TestVectors(long epochSeconds, String expected) {
        long step = Totp.stepAt(Instant.ofEpochSecond(epochSeconds));

        assertThat(Totp.code(RFC_KEY, step, 8)).isEqualTo(expected);
    }

    @Test
    void sixDigitCodeIsTheLastSixDigitsOfTheRfcValue() {
        assertThat(Totp.code(RFC_KEY, Totp.stepAt(Instant.ofEpochSecond(59)), 6)).isEqualTo("287082");
    }

    @Test
    void base32RoundTripsAndMatchesRfc4648() {
        assertThat(Totp.base32Encode("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
        assertThat(new String(Totp.base32Decode("MZXW6YTBOI======"), StandardCharsets.US_ASCII)).isEqualTo("foobar");
        assertThat(Totp.base32Decode("mzxw 6ytb oi")).isEqualTo("foobar".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void base32DecodeRejectsInvalidCharacters() {
        assertThatThrownBy(() -> Totp.base32Decode("ABC1")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void generatedSecretIs160BitBase32() {
        String secret = Totp.generateSecret();

        assertThat(secret).matches("[A-Z2-7]{32}");
        assertThat(Totp.base32Decode(secret)).hasSize(20);
        assertThat(Totp.generateSecret()).isNotEqualTo(secret);
    }

    @Test
    void verifyAcceptsCurrentAndAdjacentStepsOnly() {
        String secret = Totp.base32Encode(RFC_KEY);
        Instant now = Instant.ofEpochSecond(1_000_000_000L);
        long step = Totp.stepAt(now);

        assertThat(Totp.verify(secret, Totp.code(RFC_KEY, step, 6), now, null)).hasValue(step);
        assertThat(Totp.verify(secret, Totp.code(RFC_KEY, step - 1, 6), now, null)).hasValue(step - 1);
        assertThat(Totp.verify(secret, Totp.code(RFC_KEY, step + 1, 6), now, null)).hasValue(step + 1);
        assertThat(Totp.verify(secret, Totp.code(RFC_KEY, step - 2, 6), now, null)).isEmpty();
        assertThat(Totp.verify(secret, Totp.code(RFC_KEY, step + 2, 6), now, null)).isEmpty();
    }

    @Test
    void verifyRejectsAlreadyUsedSteps() {
        String secret = Totp.base32Encode(RFC_KEY);
        Instant now = Instant.ofEpochSecond(1_000_000_000L);
        long step = Totp.stepAt(now);
        String code = Totp.code(RFC_KEY, step, 6);

        assertThat(Totp.verify(secret, code, now, step)).isEmpty();
        assertThat(Totp.verify(secret, code, now, step - 1)).hasValue(step);
    }

    @Test
    void verifyToleratesASpaceAndRejectsMalformedCodes() {
        String secret = Totp.base32Encode(RFC_KEY);
        Instant now = Instant.ofEpochSecond(1_000_000_000L);
        String code = Totp.code(RFC_KEY, Totp.stepAt(now), 6);

        assertThat(Totp.verify(secret, code.substring(0, 3) + " " + code.substring(3), now, null)).isPresent();
        assertThat(Totp.verify(secret, null, now, null)).isEmpty();
        assertThat(Totp.verify(secret, "", now, null)).isEmpty();
        assertThat(Totp.verify(secret, "12345", now, null)).isEmpty();
        assertThat(Totp.verify(secret, "12345a", now, null)).isEmpty();
    }

    @Test
    void otpauthUriCarriesIssuerAccountAndParameters() {
        assertThat(Totp.otpauthUri("Notariat Admin", "titi", "ABCDEF"))
                .isEqualTo("otpauth://totp/Notariat%20Admin:titi?secret=ABCDEF&issuer=Notariat%20Admin"
                        + "&algorithm=SHA1&digits=6&period=30");
    }
}
