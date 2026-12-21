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
 * Every button on the Utilitare tabs and on Configurare &gt; Onorarii (moved there from Utilitare) and Autentice,
 * including the row templates cloned in JavaScript, uses the burgundy {@code btn-primary} style.
 */
class UtilitiesButtonStyleTest {

    private static final Path ADMIN_TEMPLATES = Path.of("src/main/resources/templates/admin");
    private static final Pattern BUTTON_VARIANT = Pattern.compile("\\bbtn-(?!sm\\b|lg\\b)[a-z-]+");

    @Test
    void everyUtilitiesButtonIsPrimary() throws IOException {
        for (String template : List.of("utilities/exchange-rates.html", "utilities/fees.html", "settings/fees.html",
                "utilities/authentic-numbers.html", "settings/authentic-numbers.html")) {
            Matcher matcher = BUTTON_VARIANT.matcher(Files.readString(ADMIN_TEMPLATES.resolve(template)));
            int buttons = 0;
            while (matcher.find()) {
                assertThat(matcher.group()).as(template).isEqualTo("btn-primary");
                buttons++;
            }
            assertThat(buttons).as(template).isPositive();
        }
    }
}
