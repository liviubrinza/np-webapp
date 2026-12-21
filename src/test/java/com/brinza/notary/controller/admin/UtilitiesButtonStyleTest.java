package com.brinza.notary.controller.admin;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every button on the Utilitare tabs, including the row templates fees.html clones in JavaScript,
 * uses the burgundy {@code btn-primary} style. The pop-up's "×" ({@code btn-close}) is an icon,
 * not a styled button, so it's the one exception.
 */
class UtilitiesButtonStyleTest {

    private static final Path UTILITIES = Path.of("src/main/resources/templates/admin/utilities");
    private static final Pattern BUTTON_VARIANT = Pattern.compile("\\bbtn-(?!sm\\b|lg\\b|close\\b)[a-z-]+");

    @Test
    void everyUtilitiesButtonIsPrimary() throws IOException {
        for (String template : List.of("exchange-rates.html", "fees.html")) {
            Matcher matcher = BUTTON_VARIANT.matcher(Files.readString(UTILITIES.resolve(template)));
            int buttons = 0;
            while (matcher.find()) {
                assertThat(matcher.group()).as(template).isEqualTo("btn-primary");
                buttons++;
            }
            assertThat(buttons).as(template).isPositive();
        }
    }
}
