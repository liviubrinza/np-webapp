package com.brinza.notary.config.properties;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UmamiSettingsTest {

    @Test
    void enabledOnlyWhenBothScriptUrlAndWebsiteIdAreSet() {
        assertThat(new UmamiSettings("http://localhost:3000/script.js", "abc").enabled()).isTrue();
        assertThat(new UmamiSettings("http://localhost:3000/script.js", "").enabled()).isFalse();
        assertThat(new UmamiSettings("http://localhost:3000/script.js", null).enabled()).isFalse();
        assertThat(new UmamiSettings(" ", "abc").enabled()).isFalse();
        assertThat(new UmamiSettings(null, "abc").enabled()).isFalse();
    }

    @Test
    void originIsSchemeHostAndPortOfTheScriptUrl() {
        assertThat(new UmamiSettings("http://localhost:3000/script.js", "abc").origin())
                .isEqualTo("http://localhost:3000");
        assertThat(new UmamiSettings("https://stats.example.com/script.js", "abc").origin())
                .isEqualTo("https://stats.example.com");
    }
}
