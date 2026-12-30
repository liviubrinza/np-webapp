package com.brinza.notary.config;

import com.brinza.notary.config.properties.UmamiSettings;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityConfigTest {

    @Test
    void passwordEncoderIsBCryptAndRoundTrips() {
        PasswordEncoder encoder = new SecurityConfig().passwordEncoder();

        assertThat(encoder).isInstanceOf(BCryptPasswordEncoder.class);
        String encoded = encoder.encode("secret");
        assertThat(encoded).isNotEqualTo("secret");
        assertThat(encoder.matches("secret", encoded)).isTrue();
        assertThat(encoder.matches("wrong", encoded)).isFalse();
    }

    @Test
    void cspAllowsTheUmamiOriginForScriptsAndConnectionsOnlyWhenTrackingIsConfigured() {
        String withUmami = SecurityConfig.cspDirectives(
                new UmamiSettings("https://stats.example.com/script.js", "abc"));
        assertThat(withUmami)
                .contains("script-src 'self' 'unsafe-inline' https://cdn.jsdelivr.net https://stats.example.com;")
                .contains("connect-src 'self' https://stats.example.com;");

        for (String without : new String[]{
                SecurityConfig.cspDirectives(null),
                SecurityConfig.cspDirectives(new UmamiSettings("https://stats.example.com/script.js", ""))}) {
            assertThat(without)
                    .contains("script-src 'self' 'unsafe-inline' https://cdn.jsdelivr.net;")
                    .contains("connect-src 'self';")
                    .doesNotContain("stats.example.com");
        }
    }
}
